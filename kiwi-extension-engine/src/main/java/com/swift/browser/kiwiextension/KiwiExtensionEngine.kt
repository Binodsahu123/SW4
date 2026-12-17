package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.swift.browser.adblockrustengine.BraveAdBlockEngine
import com.swift.browser.extensionengine.ExtensionActionState
import com.swift.browser.extensionengine.ExtensionEngineApi
import com.swift.browser.extensionengine.OmniboxSuggestion
import com.swift.browser.extensionengine.ParsedExtension
import com.swift.browser.extensionengine.ResolvedExtensionSurface
import com.swift.browser.extensionengine.ui.ExtensionUiState
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import com.swift.browser.extensionv8.V8RuntimeConfig
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Full Kiwi-backed Extension Engine (`:kiwi-extension-engine`).
 *
 * Combines:
 * 1. Full production Extension Engine ([ExtensionEngineApi] — CRX3/ZIP installer,
 *    Chrome Web Store catalog & 1-click install, Content Script injector, V8 Service Worker,
 *    Storage, DNR, Context Menus, SidePanel, Popup, Settings, DevTools)
 * 2. Native Kiwi Browser C++17 core (`libkiwi_extension_core.so` via [KiwiNativeCoreBridge])
 * 3. Isolated V8 Worker engine (`:extension-v8-runtime` via [RemoteV8WorkerClient])
 * 4. AdBlock Rust engine (`:adblock-rust-engine` via [BraveAdBlockEngine])
 */
class KiwiExtensionEngine(private val context: Context) {

    private val appContext = context.applicationContext

    /** Full production extension engine backing all UI, installs, content scripts, and V8 workers. */
    val coreApi: ExtensionEngineApi by lazy {
        ExtensionEngineApi.getInstance(appContext)
    }

    val v8WorkerClient: RemoteV8WorkerClient by lazy {
        RemoteV8WorkerClient(appContext, V8RuntimeConfig())
    }

    val adBlockEngine: BraveAdBlockEngine by lazy {
        BraveAdBlockEngine.getInstance(appContext)
    }

    fun initialize(): Boolean {
        val nativeOk = KiwiNativeCoreBridge.ensureLoaded()
        // Touch coreApi so installed extensions, V8 workers, and DNR rules load immediately.
        coreApi
        return nativeOk
    }

    fun registerExtension(
        extensionId: String,
        version: String,
        installPath: String,
        manifestJson: String
    ): Int {
        val root = runCatching { JSONObject(manifestJson) }.getOrDefault(JSONObject())
        val manifestVersion = root.optInt("manifest_version", 3)
        val name = root.optString("name", extensionId)
        val defaultLocale = root.optString("default_locale", "")
        val incognitoStr = root.optString("incognito", "spanning")
        val incognitoMode = when (incognitoStr) {
            "split" -> 1
            "not_allowed" -> 2
            else -> 0
        }

        val cspObj = root.opt("content_security_policy")
        val extensionPagesCsp = when (cspObj) {
            is JSONObject -> cspObj.optString("extension_pages", "")
            is String -> cspObj
            else -> ""
        }
        val sandboxCsp = (cspObj as? JSONObject)?.optString("sandbox", "").orEmpty()
        val sandboxPages = mutableListOf<String>()
        root.optJSONObject("sandbox")?.optJSONArray("pages")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let(sandboxPages::add)
            }
        }

        val optionsUi = root.optJSONObject("options_ui")
        val optionsPage = optionsUi?.optString("page")?.takeIf { it.isNotBlank() }
            ?: root.optString("options_page", "")
        val optionsOpenInTab = optionsUi?.optBoolean("open_in_tab", false) ?: false

        val actionObj = root.optJSONObject("action")
            ?: root.optJSONObject("browser_action")
            ?: root.optJSONObject("page_action")
        val defaultPopup = actionObj?.optString("default_popup", "").orEmpty()
        val defaultTitle = actionObj?.optString("default_title", name).orEmpty()

        val bgObj = root.optJSONObject("background")
        val bgSw = bgObj?.optString("service_worker", "").orEmpty()
        val bgIsModule = bgObj?.optString("type", "") == "module"
        val bgPage = bgObj?.optString("page", "").orEmpty()
        val bgPersistent = bgObj?.optBoolean("persistent", false) ?: false

        val warEncoded = encodeWebAccessibleResources(root.optJSONArray("web_accessible_resources"))

        val gen = KiwiNativeCoreBridge.registerEnabled(extensionId, version, installPath, manifestVersion)
        KiwiNativeCoreBridge.registerManifest(
            extId = extensionId,
            manifestVersion = manifestVersion,
            name = name,
            version = version,
            defaultLocale = defaultLocale,
            incognitoMode = incognitoMode,
            extensionPagesCsp = extensionPagesCsp,
            sandboxCsp = sandboxCsp,
            sandboxPages = sandboxPages,
            optionsPage = optionsPage,
            optionsOpenInTab = optionsOpenInTab,
            defaultPopup = defaultPopup,
            defaultTitle = defaultTitle,
            iconPath = "",
            backgroundServiceWorker = bgSw,
            backgroundIsModule = bgIsModule,
            backgroundPage = bgPage,
            backgroundPersistent = bgPersistent,
            warEntriesEncoded = warEncoded
        )
        return gen
    }

    fun disableExtension(extensionId: String): Boolean {
        v8WorkerClient.stopWorker(extensionId)
        return KiwiNativeCoreBridge.disableExtension(extensionId)
    }

    fun removeExtension(extensionId: String): Boolean {
        v8WorkerClient.stopWorker(extensionId)
        return KiwiNativeCoreBridge.removeExtension(extensionId)
    }

    fun getRegistrySnapshot(): JSONArray = KiwiNativeCoreBridge.getRegistryJson()

    fun getActionState(extensionId: String): JSONObject? =
        KiwiNativeCoreBridge.getActionStateJson(extensionId)

    /**
     * WebView `shouldInterceptRequest` entry point:
     * - For `chrome-extension://` subresources, enforces Kiwi C++ `web_accessible_resources` + CSP.
     * - For `http(s)://` network requests, delegates to `:adblock-rust-engine` (`BraveAdBlockEngine`).
     */
    fun interceptWebViewRequest(
        url: String,
        initiatorUrl: String,
        resourceType: String = "other"
    ): WebResourceResponse? {
        if (url.startsWith("chrome-extension://")) {
            val rest = url.removePrefix("chrome-extension://")
            val slash = rest.indexOf('/')
            if (slash <= 0) return blockedResponse()
            val extId = rest.substring(0, slash)
            val relPath = rest.substring(slash + 1)
            val allowed = KiwiNativeCoreBridge.isResourceWebAccessible(extId, relPath, initiatorUrl)
                ?: true
            if (!allowed) return blockedResponse()
            val csp = KiwiNativeCoreBridge.getResourceCsp(extId, relPath)
            return resolveLocalExtensionAsset(extId, relPath, csp)
        }

        val decision = adBlockEngine.checkNetworkRequest(url, initiatorUrl, resourceType)
        if (decision?.shouldBlock == true) {
            return blockedResponse()
        }
        return null
    }

    private fun resolveLocalExtensionAsset(
        extensionId: String,
        relativePath: String,
        csp: String?
    ): WebResourceResponse? {
        val registry = KiwiNativeCoreBridge.getRegistryJson()
        var installPath = ""
        for (i in 0 until registry.length()) {
            val obj = registry.optJSONObject(i) ?: continue
            if (obj.optString("extensionId") == extensionId) {
                installPath = obj.optString("installPath")
                break
            }
        }
        if (installPath.isBlank()) {
            installPath = com.swift.browser.extensionengine.ExtensionDirectoryResolver
                .getExtensionDir(appContext, extensionId).absolutePath
        }
        val rootDir = File(installPath).canonicalFile
        val target = File(rootDir, relativePath.substringBefore('?').substringBefore('#')).canonicalFile
        if (!target.path.startsWith(rootDir.path + File.separator) || !target.isFile) return null
        val mime = guessMimeType(target.name)
        val response = WebResourceResponse(mime, "UTF-8", target.inputStream())
        if (!csp.isNullOrBlank()) {
            response.responseHeaders = mapOf("Content-Security-Policy" to csp)
        }
        return response
    }

    private fun blockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))

    private fun guessMimeType(name: String): String = when {
        name.endsWith(".html", true) || name.endsWith(".htm", true) -> "text/html"
        name.endsWith(".js", true) || name.endsWith(".mjs", true) -> "application/javascript"
        name.endsWith(".css", true) -> "text/css"
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".svg", true) -> "image/svg+xml"
        else -> "application/octet-stream"
    }

    private fun encodeWebAccessibleResources(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        val lines = mutableListOf<String>()
        val mv2Resources = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> mv2Resources.add(item)
                is JSONObject -> {
                    val res = joinJsonStringArray(item.optJSONArray("resources"))
                    val matches = joinJsonStringArray(item.optJSONArray("matches"))
                    val extIdsArr = item.optJSONArray("extension_ids")
                    var allowAll = "0"
                    val extIds = mutableListOf<String>()
                    if (extIdsArr != null) {
                        for (j in 0 until extIdsArr.length()) {
                            val v = extIdsArr.optString(j)
                            if (v == "*") allowAll = "1" else if (v.isNotBlank()) extIds.add(v)
                        }
                    }
                    val useDyn = if (item.optBoolean("use_dynamic_url", false)) "1" else "0"
                    if (res.isNotBlank()) {
                        lines.add("$res\t$matches\t${extIds.joinToString("|")}\t$allowAll\t$useDyn")
                    }
                }
            }
        }
        if (mv2Resources.isNotEmpty()) {
            lines.add("${mv2Resources.joinToString("|")}\t\t\t0\t0")
        }
        return lines.joinToString("\n")
    }

    private fun joinJsonStringArray(arr: JSONArray?): String {
        if (arr == null) return ""
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let(list::add)
        }
        return list.joinToString("|")
    }

    // --- Full Production Delegation to ExtensionEngineApi ---

    val uiState: StateFlow<ExtensionUiState>
        get() = coreApi.uiState

    val actionStateVersion: StateFlow<Long>
        get() = coreApi.actionStateVersion

    val omniboxSuggestionsVersion: StateFlow<Int>
        get() = coreApi.omniboxSuggestionsVersion

    fun openManagerUi() = coreApi.openManagerUi()

    fun closeManagerUi() = coreApi.closeManagerUi()

    fun resolveActiveUrlOverride(overrideType: String, isPrivate: Boolean = false): ResolvedExtensionSurface? =
        coreApi.resolveActiveUrlOverride(overrideType, isPrivate)

    fun onCreatedNavigationTarget(
        sourceTabId: String,
        newTabId: String,
        url: String,
        isPrivate: Boolean
    ) = coreApi.onCreatedNavigationTarget(sourceTabId, newTabId, url, isPrivate)

    fun triggerContextMenuClick(
        extensionId: String,
        menuItemId: String,
        pageUrl: String,
        tabId: String,
        selectionText: String? = null,
        linkUrl: String? = null,
        srcUrl: String? = null,
        frameUrl: String? = null,
        isEditable: Boolean = false,
        mediaType: String? = null,
        frameId: Int = 0,
        documentId: String? = null,
        isPrivate: Boolean = false
    ) = coreApi.triggerContextMenuClick(
        extensionId = extensionId,
        menuItemId = menuItemId,
        pageUrl = pageUrl,
        tabId = tabId,
        selectionText = selectionText,
        linkUrl = linkUrl,
        srcUrl = srcUrl,
        frameUrl = frameUrl,
        isEditable = isEditable,
        mediaType = mediaType,
        frameId = frameId,
        documentId = documentId
    )

    fun onPageStarted(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            coreApi.onPageStarted(view, url, tabId, isPrivate)
        }
    }

    fun onPageCommitVisible(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            coreApi.onPageCommitVisible(view, url, tabId, isPrivate)
        }
    }

    fun onPageFinished(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            coreApi.onPageFinished(view, url, tabId, isPrivate)
        }
    }

    fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean, tabId: String, isPrivate: Boolean) =
        coreApi.doUpdateVisitedHistory(view, url, isReload, tabId, isPrivate)

    fun onReceivedError(view: WebView?, url: String, errorCode: Int, description: String, tabId: String, isPrivate: Boolean) =
        coreApi.onReceivedError(view, url, errorCode, description, tabId, isPrivate)

    fun onReceivedHttpError(webView: WebView?, url: String, statusCode: Int, reasonPhrase: String, tabId: String, isPrivate: Boolean) =
        coreApi.onReceivedHttpError(webView, url, statusCode, reasonPhrase, tabId, isPrivate)

    fun getExplicitContentSetting(settingType: String, url: String): String? =
        coreApi.getExplicitContentSetting(settingType, url)

    fun promptCrxUrlInstall(url: String, suggestedName: String? = null) =
        coreApi.promptCrxUrlInstall(url, suggestedName)

    fun handleHttpAuthRequest(
        host: String,
        port: Int,
        realm: String?,
        url: String,
        isProxy: Boolean?,
        tabId: String,
        isPrivate: Boolean,
        callback: (String?, String?, Boolean, Boolean) -> Unit
    ) = coreApi.handleHttpAuthRequest(host, port, realm, url, isProxy, tabId, isPrivate, callback)

    fun notifyTabUpdated(tabId: String, url: String, status: String = "complete") =
        coreApi.notifyTabUpdated(tabId, url, status)

    fun notifyTabCreated(tabId: String, url: String = "") =
        coreApi.notifyTabCreated(tabId, url)

    fun notifyTabActivated(tabId: String) =
        coreApi.notifyTabActivated(tabId)

    fun notifyTabWillRemove(tabId: String) =
        coreApi.notifyTabWillRemove(tabId)

    fun notifyTabRemoved(tabId: String) =
        coreApi.notifyTabRemoved(tabId)

    fun setupWebView(webView: WebView, tabId: String? = null) =
        coreApi.setupWebView(webView, tabId)

    fun injectContentScripts(
        webView: WebView,
        url: String,
        runAt: String,
        isPrivate: Boolean,
        tabId: String?
    ) = coreApi.injectContentScripts(webView, url, runAt, isPrivate, tabId)

    fun closePopup() = coreApi.closePopup()
    fun closeSidePanel() = coreApi.closeSidePanel()
    fun openSidePanel(extensionId: String, tabId: String? = null) = coreApi.openSidePanel(extensionId, tabId)
    fun syncActiveSidePanelForTab(tabId: String) = coreApi.syncActiveSidePanelForTab(tabId)
    fun closeExtensionPage() = coreApi.closeExtensionPage()
    fun closeActiveHub() = coreApi.closeActiveHub()
    fun closeStoreScreen() = coreApi.closeStoreScreen()

    fun getOmniboxSuggestions(keyword: String, query: String): List<OmniboxSuggestion> =
        coreApi.getOmniboxSuggestions(keyword, query)

    fun findOmniboxKeywordOwner(keyword: String): String? =
        coreApi.findOmniboxKeywordOwner(keyword)

    fun triggerOmniboxInputEntered(extensionId: String, text: String, disposition: String = "currentTab") =
        coreApi.triggerOmniboxInputEntered(extensionId, text, disposition)

    fun deleteOmniboxSuggestion(extensionId: String, content: String) =
        coreApi.deleteOmniboxSuggestion(extensionId, content)

    fun triggerOmniboxInputStarted(extensionId: String) =
        coreApi.triggerOmniboxInputStarted(extensionId)

    fun triggerOmniboxInputChanged(extensionId: String, text: String) =
        coreApi.triggerOmniboxInputChanged(extensionId, text)

    fun triggerOmniboxInputCancelled(extensionId: String) =
        coreApi.triggerOmniboxInputCancelled(extensionId)

    fun getActionState(extensionId: String, tabId: String? = null): ExtensionActionState =
        coreApi.getActionState(extensionId, tabId)

    fun getExtensionIconFile(extension: ParsedExtension, tabId: String? = null): File? =
        coreApi.getExtensionIconFile(extension, tabId)

    fun launchExtension(extensionId: String, tabId: String? = null) =
        coreApi.launchExtension(extensionId, tabId)
}

object KiwiExtensionEngineProvider {
    @Volatile
    private var instance: KiwiExtensionEngine? = null

    fun getInstance(context: Context): KiwiExtensionEngine {
        return instance ?: synchronized(this) {
            instance ?: KiwiExtensionEngine(context.applicationContext).also { instance = it }
        }
    }
}
