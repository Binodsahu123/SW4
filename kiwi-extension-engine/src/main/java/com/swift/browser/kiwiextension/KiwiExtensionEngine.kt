package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebResourceResponse
import com.swift.browser.adblockrustengine.BraveAdBlockEngine
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import com.swift.browser.extensionv8.V8RuntimeConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Modular Kiwi-style Extension Engine (`:kiwi-extension-engine`), completely separate
 * from the legacy `:extension-engine`.
 *
 * Connects:
 * 1. Native C++17 core (`libkiwi_extension_core.so` via [KiwiNativeCoreBridge])
 * 2. Isolated V8 Worker engine (`:extension-v8-runtime` via [RemoteV8WorkerClient])
 * 3. AdBlock Rust engine (`:adblock-rust-engine` via [BraveAdBlockEngine])
 * 4. WebView surfaces (replacing Blink for tabs, popups, options, and resource interception)
 */
class KiwiExtensionEngine(private val context: Context) {

    private val appContext = context.applicationContext
    val v8WorkerClient: RemoteV8WorkerClient by lazy {
        RemoteV8WorkerClient(appContext, V8RuntimeConfig())
    }
    val adBlockEngine: BraveAdBlockEngine by lazy {
        BraveAdBlockEngine.getInstance(appContext)
    }

    fun initialize(): Boolean = KiwiNativeCoreBridge.ensureLoaded()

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
                ?: false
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
        if (installPath.isBlank()) return null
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

    // --- Browser / UI compatibility surface (member APIs for direct resolution) ---

    val uiState: kotlinx.coroutines.flow.StateFlow<com.swift.browser.kiwiextension.ui.KiwiUiState>
        get() = KiwiCompatFlows.uiState

    val actionStateVersion: kotlinx.coroutines.flow.StateFlow<Int>
        get() = KiwiCompatFlows.actionStateVersion

    val omniboxSuggestionsVersion: kotlinx.coroutines.flow.StateFlow<Int>
        get() = KiwiCompatFlows.omniboxSuggestionsVersion

    fun openManagerUi() {
        KiwiExtensionManagerState.openManagerUi()
    }

    fun closeManagerUi() {
        KiwiExtensionManagerState.closeManagerUi()
    }

    fun resolveActiveUrlOverride(overrideType: String, isPrivate: Boolean = false): KiwiUrlOverride? = null

    fun onCreatedNavigationTarget(
        sourceTabId: String,
        newTabId: String,
        url: String,
        isPrivate: Boolean
    ) {
        val payload = JSONObject()
            .put("sourceTabId", KiwiTabIdMapper.getIntId(sourceTabId))
            .put("tabId", KiwiTabIdMapper.getIntId(newTabId))
            .put("url", url)
            .put("isPrivate", isPrivate)
            .toString()
        val reg = getRegistrySnapshot()
        for (i in 0 until reg.length()) {
            val extId = reg.optJSONObject(i)?.optString("extensionId").orEmpty()
            if (extId.isNotBlank()) {
                val gen = v8WorkerClient.getWorkerGeneration(extId)
                if (gen > 0) {
                    v8WorkerClient.evaluateEvent(extId, gen, "webNavigation.onCreatedNavigationTarget", payload)
                }
            }
        }
    }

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
    ) {
        val payload = JSONObject()
            .put("menuItemId", menuItemId)
            .put("pageUrl", pageUrl)
            .put("editable", isEditable)
            .put("frameId", frameId)
            .apply {
                selectionText?.let { put("selectionText", it) }
                linkUrl?.let { put("linkUrl", it) }
                srcUrl?.let { put("srcUrl", it) }
                frameUrl?.let { put("frameUrl", it) }
                mediaType?.let { put("mediaType", it) }
            }
            .toString()
        val gen = v8WorkerClient.getWorkerGeneration(extensionId)
        if (gen > 0) {
            v8WorkerClient.evaluateEvent(extensionId, gen, "contextMenus.onClicked", payload)
        }
    }

    fun onPageStarted(view: android.webkit.WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
    fun onPageCommitVisible(view: android.webkit.WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
    fun onPageFinished(view: android.webkit.WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
    fun doUpdateVisitedHistory(view: android.webkit.WebView?, url: String?, isReload: Boolean, tabId: String, isPrivate: Boolean) {}
    fun onReceivedError(view: android.webkit.WebView?, url: String, errorCode: Int, description: String, tabId: String, isPrivate: Boolean) {}
    fun onReceivedHttpError(webView: android.webkit.WebView?, url: String, statusCode: Int, reasonPhrase: String, tabId: String, isPrivate: Boolean) {}
    fun getExplicitContentSetting(settingType: String, url: String): String? = null

    fun promptCrxUrlInstall(url: String) {
        KiwiExtensionManagerState.openManagerUi()
    }

    fun handleHttpAuthRequest(
        host: String,
        port: Int,
        realm: String?,
        url: String,
        isProxy: Boolean?,
        tabId: String,
        isPrivate: Boolean,
        callback: (String?, String?, Boolean, Boolean) -> Unit
    ) {
        callback(null, null, false, false)
    }

    fun notifyTabUpdated(tabId: String, url: String) {}
    fun notifyTabCreated(tabId: String, url: String) {}
    fun notifyTabActivated(tabId: String) {}
    fun notifyTabWillRemove(tabId: String) {}
    fun notifyTabRemoved(tabId: String) {}

    fun setupWebView(webView: android.webkit.WebView, tabId: String) {
        KiwiExtensionUiHost(webView.context, this).attachToWebView(webView)
    }

    fun injectContentScripts(
        webView: android.webkit.WebView,
        url: String,
        runAt: String,
        isPrivate: Boolean,
        tabId: String?
    ) {}

    fun closePopup() {}
    fun closeSidePanel() {
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
            showSidePanel = false,
            activeSidePanelExtension = null,
            activeSidePanelUrl = null
        )
    }

    fun openSidePanel(extensionId: String, tabId: String) {}
    fun syncActiveSidePanelForTab(tabId: String) {}
    fun closeExtensionPage() {}
    fun closeActiveHub() {}
    fun closeStoreScreen() {}

    fun getOmniboxSuggestions(keyword: String, query: String): List<com.swift.browser.kiwiextension.ui.KiwiOmniboxSuggestion> = emptyList()
    fun findOmniboxKeywordOwner(keyword: String): String? = null
    fun triggerOmniboxInputEntered(extensionId: String, text: String, disposition: String) {}
    fun deleteOmniboxSuggestion(extensionId: String, content: String) {}
    fun triggerOmniboxInputStarted(extensionId: String) {}
    fun triggerOmniboxInputChanged(extensionId: String, text: String) {}
    fun triggerOmniboxInputCancelled(extensionId: String) {}

    fun getActionState(extensionId: String, tabId: String?): com.swift.browser.kiwiextension.ui.KiwiActionUiState {
        val st = getActionState(extensionId)
        return com.swift.browser.kiwiextension.ui.KiwiActionUiState(
            enabled = st?.optBoolean("enabled", true) ?: true,
            title = st?.optString("title", "").orEmpty(),
            badgeText = st?.optString("badgeText", "").orEmpty()
        )
    }

    fun getExtensionIconFile(extension: com.swift.browser.kiwiextension.ui.KiwiExtensionEntry, tabId: String?): File? = null

    fun launchExtension(extensionId: String, tabId: String?) {
        openManagerUi()
    }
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
