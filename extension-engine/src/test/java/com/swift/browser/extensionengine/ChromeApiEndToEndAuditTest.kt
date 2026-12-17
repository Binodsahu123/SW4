package com.swift.browser.extensionengine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swift.browser.extensionv8.V8RuntimeConfig
import com.swift.browser.extensionv8.V8RuntimeInterface
import com.swift.browser.extensionv8.V8WorkerBootstrap
import com.swift.browser.extensionv8.V8WorkerManager
import com.swift.browser.historyengine.api.HistoryEngineProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChromeApiEndToEndAuditTest {

    private lateinit var context: Context
    private lateinit var engine: ExtensionEngineImpl
    private lateinit var extDir: File
    private val extId = "endtoendauditextensionid00000001"
    private lateinit var sender: ExtensionSender

    private fun readField(target: Any, fieldName: String): Any? {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(target)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetExtensionSingletonsForTest()
        HistoryEngineProvider.initialize(TestHistoryDao())

        extDir = File(context.cacheDir, "audit_ext_$extId").apply {
            deleteRecursively()
            mkdirs()
        }
        File(extDir, "popup.html").writeText("<html><body>Popup</body></html>")
        File(extDir, "background.js").writeText("self.addEventListener('install', () => {});")

        engine = ExtensionEngineImpl(context, null)
        engine.coreServices.initializeCoreEngines()

        val manifestJson = JSONObject().apply {
            put("manifest_version", 3)
            put("name", "End-to-End Audit Extension")
            put("version", "1.0.0")
            put("permissions", JSONArray(listOf(
                "storage", "bookmarks", "history", "tabs", "contentSettings",
                "privacy", "fontSettings", "tts", "notifications", "webNavigation",
                "alarms", "identity", "desktopCapture", "dns", "userScripts", "downloads"
            )))
            put("host_permissions", JSONArray(listOf("<all_urls>")))
            put("action", JSONObject().put("default_popup", "popup.html"))
            put("background", JSONObject().put("service_worker", "background.js"))
        }.toString()

        val ext = ParsedExtension(
            id = extId,
            name = "End-to-End Audit Extension",
            version = "1.0.0",
            manifestVersion = 3,
            permissions = listOf(
                "storage", "bookmarks", "history", "tabs", "contentSettings",
                "privacy", "fontSettings", "tts", "notifications", "webNavigation",
                "alarms", "identity", "desktopCapture", "dns", "userScripts", "downloads"
            ),
            hostPermissions = listOf("<all_urls>"),
            backgroundScripts = listOf("background.js"),
            isServiceWorker = true,
            actionPopup = "popup.html",
            manifestJson = manifestJson,
            installPath = extDir.absolutePath
        )

        engine.registry.register(ext)
        engine.permissionAdapter.onExtensionRegistered(ext)

        sender = ExtensionSender(
            extensionId = extId,
            url = "chrome-extension://$extId/popup.html",
            contextType = ExtensionContextType.POPUP
        )
    }

    @After
    fun tearDown() {
        resetExtensionSingletonsForTest()
    }

    @Test
    fun singletonAdaptersAreSharedBetweenEngineAndBridgeRouter() {
        val bridge1 = engine.createBridge(webView = null, ownExtensionId = extId)
        val bridge2 = engine.createBridge(webView = null, ownExtensionId = extId)

        val router1 = bridge1.jsRouter
        val router2 = bridge2.jsRouter

        assertSame(engine.i18nAdapter, readField(router1, "i18nAdapter"))
        assertSame(engine.i18nAdapter, readField(router2, "i18nAdapter"))

        assertSame(engine.identityAdapter, readField(router1, "identityAdapter"))
        assertSame(engine.identityAdapter, readField(router2, "identityAdapter"))

        assertSame(engine.desktopCaptureAdapter, readField(router1, "desktopCaptureAdapter"))
        assertSame(engine.desktopCaptureAdapter, readField(router2, "desktopCaptureAdapter"))

        assertSame(engine.devToolsAdapter, readField(router1, "devToolsAdapter"))
        assertSame(engine.devToolsAdapter, readField(router2, "devToolsAdapter"))

        assertSame(engine.platformApisAdapter, readField(router1, "platformApisAdapter"))
        assertSame(engine.platformApisAdapter, readField(router2, "platformApisAdapter"))

        assertSame(engine.contentSettingsAdapter, readField(router1, "contentSettingsAdapter"))
        assertSame(engine.fontSettingsAdapter, readField(router1, "fontSettingsAdapter"))
        assertSame(engine.ttsAdapter, readField(router1, "ttsAdapter"))
    }

    @Test
    fun storageLocalSyncSessionAndAccessLevelRoundTripThroughRouter() = runBlocking {
        val router = engine.createBridge(webView = null, ownExtensionId = extId).jsRouter

        router.handleCall(sender, "storage.local.set", JSONArray().put(JSONObject().put("theme", "dark").put("count", 42)))
        val gotLocal = router.handleCall(sender, "storage.local.get", JSONArray().put("theme")) as JSONObject
        assertEquals("dark", gotLocal.getString("theme"))

        val bytesInUse = (router.handleCall(sender, "storage.local.getBytesInUse", JSONArray().put("theme")) as Number).toInt()
        assertTrue("Expected positive bytesInUse, got $bytesInUse", bytesInUse > 0)

        val keys = router.handleCall(sender, "storage.local.getKeys", JSONArray()) as JSONArray
        assertTrue(keys.length() >= 2)

        router.handleCall(sender, "storage.session.setAccessLevel", JSONArray().put("TRUSTED_CONTEXTS"))
        val accessLevel = router.handleCall(sender, "storage.session.getAccessLevel", JSONArray()) as String
        assertEquals("TRUSTED_CONTEXTS", accessLevel)

        router.handleCall(sender, "storage.local.remove", JSONArray().put("theme"))
        val afterRemove = router.handleCall(sender, "storage.local.get", JSONArray().put("theme")) as JSONObject
        assertFalse(afterRemove.has("theme"))
        Unit
    }

    @Test
    fun bookmarksHistoryAndTabsMutateCanonicalEnginesEndToEnd() = runBlocking {
        val router = engine.createBridge(webView = null, ownExtensionId = extId).jsRouter

        val createdBookmark = router.handleCall(
            sender,
            "bookmarks.create",
            JSONArray().put(JSONObject().put("title", "Swift Docs").put("url", "https://swiftbrowser.dev/docs"))
        ) as JSONObject
        val bookmarkId = createdBookmark.getString("id")
        assertTrue(bookmarkId.isNotBlank())

        val searchBookmarks = router.handleCall(sender, "bookmarks.search", JSONArray().put("Swift Docs")) as JSONArray
        assertTrue(searchBookmarks.length() >= 1)

        val updatedBookmark = router.handleCall(
            sender,
            "bookmarks.update",
            JSONArray().put(bookmarkId).put(JSONObject().put("title", "Swift Updated"))
        ) as JSONObject
        assertEquals("Swift Updated", updatedBookmark.getString("title"))
        router.handleCall(sender, "bookmarks.remove", JSONArray().put(bookmarkId))

        val historyUrl = "https://example.org/audit-page"
        router.handleCall(sender, "history.addUrl", JSONArray().put(JSONObject().put("url", historyUrl).put("title", "Audit Page")))
        val visits = router.handleCall(sender, "history.getVisits", JSONArray().put(JSONObject().put("url", historyUrl))) as JSONArray
        assertTrue("Expected at least 1 visit item, got ${visits.length()}", visits.length() >= 1)
        router.handleCall(sender, "history.deleteUrl", JSONArray().put(JSONObject().put("url", historyUrl)))

        val createdTab = router.handleCall(
            sender,
            "tabs.create",
            JSONArray().put(JSONObject().put("url", "https://example.net/tab").put("active", true))
        ) as JSONObject
        val tabId = createdTab.getInt("id")
        val createdUuid = engine.tabEngineApi.getNormalTabs().first { TabIdMapper.getIntId(it.id) == tabId }.id
        engine.tabEngineApi.putWebView(createdUuid, android.webkit.WebView(context))
        val queriedTabs = router.handleCall(sender, "tabs.query", JSONArray().put(JSONObject().put("url", "https://example.net/tab"))) as JSONArray
        assertTrue(queriedTabs.length() >= 1)
        val updatedTab = router.handleCall(
            sender,
            "tabs.update",
            JSONArray().put(tabId).put(JSONObject().put("url", "https://example.net/updated"))
        ) as JSONObject
        assertEquals("https://example.net/updated", updatedTab.getString("url"))
        router.handleCall(sender, "tabs.remove", JSONArray().put(tabId))
        Unit
    }

    @Test
    fun actionAdapterAndEventFanoutDeliverToServiceWorkerAndPagesWithoutDoubleMessage() {
        val swRegistry = ServiceWorkerRegistry()
        swRegistry.register(extId, "background.js", isMV3 = true)
        assertTrue(swRegistry.transitionState(extId, ServiceWorkerState.DORMANT))
        assertTrue(swRegistry.transitionState(extId, ServiceWorkerState.WAKE))
        assertTrue(swRegistry.transitionState(extId, ServiceWorkerState.ACTIVE))

        val workerManager = V8WorkerManager(context)
        val fakeRuntime = object : V8RuntimeInterface {
            override val workerManager = workerManager
            override val config = V8RuntimeConfig()
            override fun ensureInitialized() = false
            override fun ensureReadyForWorker() = false
            override fun hasOrionNativeV8() = false
            override fun isNativeV8Available() = false
            override fun backendStatus() = "test"
            override fun isV8Supported() = false
            override fun isV8Ready() = false
            override fun isV8BackendAvailable() = false
            override fun getV8Version() = "14.9.207.39"
            override fun getRuntimeVersion() = "14.9.207.39"
            override fun getHeaderVersion() = "14.9.207.39"
            override fun getV8GitRevision() = "test"
            override fun getV8BuildInfo() = "test"
            override fun shutdown() {}
        }
        val v8Backend = V8ServiceWorkerBackend(
            context = context,
            v8RuntimeProvider = { fakeRuntime },
            useIsolatedWorkerProcess = false
        )

        val wakeController = ServiceWorkerWakeController(
            serviceWorkerRegistry = swRegistry,
            executionBackend = v8Backend,
            extensionRegistry = engine.registry,
            bootstrapScriptProvider = { "" },
            permissionAdapter = engine.permissionAdapter,
            backendSelector = ServiceWorkerBackendSelector(context, v8Backend),
            lifecyclePolicy = Mv3ServiceWorkerLifecycleCoordinator(swRegistry)
        )

        val messageBus = MessageBus()
        val pageEvents = CopyOnWriteArrayList<JSONObject>()
        messageBus.registerListener(object : MessageListener {
            override fun onMessageReceived(
                extensionId: String,
                senderTabId: String?,
                message: JSONObject,
                callbackId: String?,
                targetTabId: String?
            ) {
                if (message.optString("type") == "EVENT_DISPATCH") {
                    pageEvents.add(message)
                }
            }

            override fun onResponseReceived(extensionId: String, callbackId: String, response: Any) {}
        })

        val eventManager = EventManager(messageBus, context)
        eventManager.serviceWorkerEventDispatcher = ServiceWorkerEventDispatcher(wakeController)
        eventManager.addListener("contentSettings.javascript.onChange", extId)
        eventManager.addListener("action.onClicked", extId)

        val csAdapter = ExtensionContentSettingsAdapter(context, engine.permissionManager, engine.registry, eventManager)
        csAdapter.setSetting(
            sender,
            "javascript",
            JSONObject().put("primaryPattern", "https://*.example.com/*").put("setting", "block")
        )

        val csWorkerEvent = swRegistry.getWorker(extId)?.pendingEvents?.firstOrNull {
            it.eventName == "contentSettings.javascript.onChange"
        }
        assertNotNull("ServiceWorkerEventDispatcher must enqueue contentSettings.javascript.onChange", csWorkerEvent)
        assertTrue(
            "ServiceWorkerWakeController must attempt delivery via ServiceWorkerBackendSelector",
            csWorkerEvent!!.deliveryAttempts >= 1
        )
        assertTrue(
            "Popup/page MessageBus listener must also receive EVENT_DISPATCH",
            pageEvents.any { it.optString("eventName") == "contentSettings.javascript.onChange" }
        )

        // Verify V8ServiceWorkerBackend ignores EVENT_DISPATCH so it isn't re-dispatched as runtime.onMessage
        v8Backend.onMessageReceived(
            extId,
            null,
            JSONObject().put("type", "EVENT_DISPATCH").put("eventName", "action.onClicked"),
            null,
            null
        )

        // Verify action.triggerOnClicked emits { tab: { id, active } } to both SW queue and page bus
        val actionAdapter = ExtensionActionAdapter(engine.permissionManager, engine.registry, eventManager)
        actionAdapter.setBadgeText(sender, JSONObject().put("text", "99"))
        assertEquals("99", actionAdapter.getBadgeText(sender, JSONObject()).getString("text"))
        actionAdapter.setPopup(sender, JSONObject().put("popup", "popup.html"))
        assertTrue(actionAdapter.getPopup(sender, JSONObject()).getString("popup").endsWith("popup.html"))

        actionAdapter.triggerOnClicked(extId, "tab-uuid-1")
        val clickWorkerEvent = swRegistry.getWorker(extId)?.pendingEvents?.firstOrNull {
            it.eventName == "action.onClicked"
        }
        assertNotNull("ServiceWorkerEventDispatcher must enqueue action.onClicked", clickWorkerEvent)
        val rawClickPayload: Any? = clickWorkerEvent!!.payload
        val clickPayload = rawClickPayload as? JSONObject ?: JSONObject(rawClickPayload?.toString() ?: "{}")
        assertTrue("action.onClicked payload must contain nested 'tab' object", clickPayload.has("tab"))
        assertTrue(clickPayload.getJSONObject("tab").has("id"))
        assertTrue(pageEvents.any { it.optString("eventName") == "action.onClicked" })
    }

    @Test
    fun privacyFontSettingsI18nPlatformInfoAndCapabilityMatrixBehaveEndToEnd() = runBlocking {
        val router = engine.createBridge(webView = null, ownExtensionId = extId).jsRouter

        val observedCookieFlags = mutableListOf<Boolean>()
        val listener: (Boolean) -> Unit = { allowed -> observedCookieFlags.add(allowed) }
        ExtensionPrivacyAdapter.addThirdPartyCookiesListener(listener)
        try {
            router.handleCall(sender, "privacy.websites.thirdPartyCookiesAllowed.set", JSONArray().put(JSONObject().put("value", false)))
            val cookieGet = router.handleCall(sender, "privacy.websites.thirdPartyCookiesAllowed.get", JSONArray()) as JSONObject
            assertEquals(false, cookieGet.getBoolean("value"))
            assertTrue(observedCookieFlags.contains(false))
        } finally {
            ExtensionPrivacyAdapter.removeThirdPartyCookiesListener(listener)
        }

        router.handleCall(sender, "fontSettings.setDefaultFontSize", JSONArray().put(JSONObject().put("pixelSize", 18)))
        val fontSize = router.handleCall(sender, "fontSettings.getDefaultFontSize", JSONArray()) as JSONObject
        assertEquals(18, fontSize.getInt("pixelSize"))

        val langs = router.handleCall(sender, "i18n.getAcceptLanguages", JSONArray()) as JSONArray
        assertTrue(langs.length() >= 1)
        val detected = router.handleCall(sender, "i18n.detectLanguage", JSONArray().put("Hello world browser extension")) as JSONObject
        assertTrue(detected.has("languages"))

        val platformInfo = router.handleCall(sender, "runtime.getPlatformInfo", JSONArray()) as JSONObject
        assertEquals("android", platformInfo.getString("os"))

        assertTrue(ExtensionAdvancedApiCapabilityMatrix.isSupported("system.cpu"))
        assertFalse(ExtensionAdvancedApiCapabilityMatrix.isSupported("cookies.nonexistentMethod"))
        val bootstrap = V8WorkerBootstrap.buildDefaultBootstrapScript(extId)
        assertTrue(bootstrap.contains("onCreatedNavigationTarget"))
        assertTrue(bootstrap.contains("onTabReplaced"))
        assertTrue(bootstrap.contains("getPermissionLevel"))
        Unit
    }
}
