package com.swift.browser.extensionengine

import android.content.Context
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import com.swift.browser.extensionv8.V8WorkerBootstrap
import com.swift.browser.historyengine.api.HistoryEngineProvider
import com.swift.browser.permissionengine.ExtensionHostPatternMatcher
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KiwiDesktopExtensionParityTest {

    private lateinit var context: Context
    private lateinit var engine: ExtensionEngineImpl
    private lateinit var extDir: File
    private val extId = "kiwidesktopparityextension000001"
    private lateinit var sender: ExtensionSender

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetExtensionSingletonsForTest()
        KiwiDesktopPolicy.clearCustomProtectedHosts()
        HistoryEngineProvider.initialize(TestHistoryDao())

        extDir = File(context.cacheDir, "kiwi_desktop_ext_$extId").apply {
            deleteRecursively()
            mkdirs()
        }
        File(extDir, "popup.html").writeText("<html><body>Desktop Popup</body></html>")
        File(extDir, "background.js").writeText("self.addEventListener('install', () => {});")
        File(extDir, "content.js").writeText("window.__injectedTestMarker = true;")

        engine = ExtensionEngineImpl(context, null)
        engine.coreServices.initializeCoreEngines()

        val manifestJson = JSONObject().apply {
            put("manifest_version", 3)
            put("name", "Kiwi Desktop Parity Test")
            put("version", "1.0.0")
            put("permissions", JSONArray(listOf("scripting", "declarativeNetRequest", "webRequest", "activeTab")))
            put("host_permissions", JSONArray(listOf("<all_urls>")))
            put("action", JSONObject().put("default_popup", "popup.html"))
            put("background", JSONObject().put("service_worker", "background.js"))
        }.toString()

        val ext = ParsedExtension(
            id = extId,
            name = "Kiwi Desktop Parity Test",
            version = "1.0.0",
            manifestVersion = 3,
            permissions = listOf("scripting", "declarativeNetRequest", "webRequest", "activeTab"),
            hostPermissions = listOf("<all_urls>"),
            contentScripts = listOf(
                ContentScriptSpec(
                    matches = listOf("<all_urls>"),
                    js = listOf("content.js"),
                    css = emptyList(),
                    runAt = "document_end"
                )
            ),
            backgroundScripts = listOf("background.js"),
            isServiceWorker = true,
            actionPopup = "popup.html",
            manifestJson = manifestJson,
            installPath = extDir.absolutePath
        )

        engine.registry.register(ext)
        engine.permissionAdapter.onExtensionRegistered(ext)
        engine.contentScriptManager.registerManifestScripts(ext)

        sender = ExtensionSender(
            extensionId = extId,
            url = "chrome-extension://$extId/popup.html",
            contextType = ExtensionContextType.POPUP
        )
    }

    @After
    fun tearDown() {
        KiwiDesktopPolicy.clearCustomProtectedHosts()
        resetExtensionSingletonsForTest()
    }

    @Test
    fun v8WorkerBootstrapExposesDesktopChromiumNavigatorIdentity() {
        val bootstrap = V8WorkerBootstrap.buildDefaultBootstrapScript(extId)

        assertTrue(bootstrap.contains("Mozilla/5.0 (X11; Linux x86_64)"))
        assertTrue(bootstrap.contains("platform: 'Linux x86_64'"))
        assertTrue(bootstrap.contains("maxTouchPoints: 0"))
        assertTrue(bootstrap.contains("mobile: false"))
        assertTrue(bootstrap.contains("platform: 'Linux'"))
        assertFalse(bootstrap.contains("Linux; Android 14; Mobile"))
        assertFalse(bootstrap.contains("Linux armv8l"))
        assertFalse(bootstrap.contains("platform: 'Android'"))
    }

    @Test
    fun extensionWebViewsAndBootstrapInjectDesktopNavigatorParity() {
        val shim = KiwiDesktopPolicy.buildDesktopNavigatorShimJs()
        assertTrue(shim.contains("Linux x86_64"))
        assertTrue(shim.contains("maxTouchPoints"))
        assertTrue(shim.contains("mobile: false"))

        val compiledBootstrap = engine.compileBootstrapScript(extId)
        assertTrue(compiledBootstrap.contains("__swiftDesktopNavigatorApplied"))
        assertTrue(compiledBootstrap.contains("Linux x86_64"))

        val webView = WebView(context)
        ExtensionPageLoader.configureExtensionWebView(
            webView = webView,
            extensionId = extId,
            api = engine,
            contextType = ExtensionContextType.POPUP,
            preserveHostClients = true
        )
        assertEquals(KiwiDesktopPolicy.DESKTOP_USER_AGENT, webView.settings.userAgentString)
        assertTrue(webView.settings.useWideViewPort)
    }

    @Test
    fun kiwiProtectedHostsIsolationBlocksStoresAndInternalSchemes() {
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://chromewebstore.google.com/detail/ublock"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://chrome.google.com/webstore/category/extensions"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://microsoftedge.microsoft.com/addons/detail/abc"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://addons.mozilla.org/en-US/firefox/"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("swift://settings"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("chrome://flags"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://abc.extension.orion.invalid/popup.html"))

        assertFalse(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://example.com/article"))
        assertFalse(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://chrome.google.com/other"))

        KiwiDesktopPolicy.addProtectedHost("search.swift-internal.example")
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://search.swift-internal.example/q?x=1"))
    }

    @Test
    fun protectedHostsDeniedAcrossPermissionsScriptingContentScriptsAndWebRequestEvenWithAllUrls() {
        val protectedUrl = "https://chromewebstore.google.com/detail/test"
        val normalUrl = "https://example.com/page"

        // 1. Permission adapter enforces protected host denial despite <all_urls>
        assertFalse(engine.permissionAdapter.hasHostPermission(extId, protectedUrl))
        assertTrue(engine.permissionAdapter.hasHostPermission(extId, normalUrl))

        // 2. Scripting executeScript denies protected tab target
        val fakeDelegate = object : BrowserDelegate {
            override fun queryTabs(queryInfo: JSONObject): JSONArray = JSONArray().put(
                JSONObject().put("id", 77).put("url", protectedUrl).put("active", true)
            )
            override fun createTab(url: String, active: Boolean) {}
            override fun removeTab(tabId: String) {}
            override fun reloadTab(tabId: String) {}
            override fun updateTab(tabId: String, url: String) {}
            override fun showNotification(title: String, message: String) {}
            override fun downloadFile(url: String, filename: String?) {}
            override fun getActiveTabId(): String = "77"
            override fun executeScriptOnTab(tabId: String, code: String, callback: (String?) -> Unit) {
                callback("unexpected")
            }
            override fun checkExtensionPermission(extensionId: String, permission: String, callback: (Boolean) -> Unit) {
                callback(true)
            }
        }

        val latch = CountDownLatch(1)
        var scriptErr: String? = null
        engine.scriptingAdapter.executeScript(
            sender = sender,
            spec = JSONObject()
                .put("target", JSONObject().put("tabId", 77))
                .put("func", "() => document.title"),
            delegate = fakeDelegate,
            context = context
        ) { _, err ->
            scriptErr = err
            latch.countDown()
        }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        assertNotNull(scriptErr)
        assertTrue(scriptErr!!.contains("SCRIPTING_HOST_DENIED"))

        // 3. ContentScriptManager does not inject into protected URLs
        val evaluatedScripts = mutableListOf<String>()
        val evaluator = object : ScriptEvaluator {
            override fun evaluateJavascript(code: String, callback: ((String?) -> Unit)?) {
                evaluatedScripts.add(code)
                callback?.invoke("null")
            }
            override fun post(action: () -> Unit) {
                action()
            }
        }
        engine.contentScriptManager.matchAndInject(
            evaluator = evaluator,
            url = protectedUrl,
            parsedExtensions = engine.registry.getEnabledExtensions(),
            runAtFilter = "document_end",
            bootstrapScriptProvider = { engine.compileBootstrapScript(it) }
        )
        assertTrue("Content scripts must never inject on protected URLs", evaluatedScripts.isEmpty())

        // 4. WebRequest + DNR interception bypasses protected URLs even when a broad block rule exists
        engine.dnrAdapter.updateDynamicRules(
            sender,
            JSONObject().put(
                "addRules",
                JSONArray().put(
                    JSONObject()
                        .put("id", 901)
                        .put("priority", 1)
                        .put("action", JSONObject().put("type", "block"))
                        .put("condition", JSONObject().put("urlFilter", "https://"))
                )
            )
        )

        val blockedResult = engine.webRequestAdapter.interceptRequest(
            ExtensionNetworkRequestContext(requestId = "req-normal", url = normalUrl, resourceType = "main_frame")
        )
        assertTrue(blockedResult is WebRequestInterceptResult.Blocked)

        val protectedResult = engine.webRequestAdapter.interceptRequest(
            ExtensionNetworkRequestContext(requestId = "req-protected", url = protectedUrl, resourceType = "main_frame")
        )
        assertTrue(protectedResult is WebRequestInterceptResult.Continue)
    }

    @Test
    fun urlPatternMatcherHonorsChromiumPortTrailingDotAndIpv6EdgeCases() {
        assertTrue(ExtensionHostPatternMatcher.matches("*://localhost:8080/*", "http://localhost:8080/app"))
        assertFalse(ExtensionHostPatternMatcher.matches("*://localhost:8080/*", "http://localhost:9999/app"))
        assertTrue(ExtensionHostPatternMatcher.matches("https://example.com/*", "https://example.com./index.html"))
        assertTrue(ExtensionHostPatternMatcher.matches("http://[::1]:8443/api/*", "http://[::1]:8443/api/v1"))
        assertFalse(ExtensionHostPatternMatcher.matches("http://[::1]:8443/api/*", "http://[::1]:80/api/v1"))
        assertEquals("http://localhost:8080/*", ExtensionHostPatternMatcher.normalizePattern("HTTP://LOCALHOST:8080/*"))
        assertTrue(ExtensionHostPatternMatcher.isSubsetPattern("http://localhost:8080/api/*", "*://localhost:8080/*"))
        assertFalse(ExtensionHostPatternMatcher.isSubsetPattern("http://localhost:9999/api/*", "*://localhost:8080/*"))
    }
}
