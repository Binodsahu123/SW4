package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class KiwiExtensionContextMenuItem(
    val id: String,
    val extensionId: String,
    val title: String,
    val type: String = "normal",
    val checked: Boolean = false
)

object KiwiExtensionContextMenus {
    fun getMatchingItems(
        isImage: Boolean = false,
        isImageLink: Boolean = false,
        hasLink: Boolean = false,
        hasSelection: Boolean = false,
        isEditable: Boolean = false,
        isVideo: Boolean = false,
        isAudio: Boolean = false,
        isFrame: Boolean = false,
        pageUrl: String = "",
        targetUrl: String = ""
    ): List<KiwiExtensionContextMenuItem> = emptyList()
}

data class KiwiUrlOverride(
    val extensionId: String,
    val fullUrl: String
)

object KiwiExtensionManagerState {
    private val _showManager = MutableStateFlow(false)
    val showManager: StateFlow<Boolean> = _showManager.asStateFlow()

    fun openManagerUi() {
        _showManager.value = true
    }

    fun closeManagerUi() {
        _showManager.value = false
    }
}

object KiwiExtensionPageLoader {
    fun loadExtensionPage(
        webView: WebView,
        extensionId: String,
        pageUrl: String,
        engine: KiwiExtensionEngine
    ) {
        val uiHost = KiwiExtensionUiHost(webView.context, engine)
        uiHost.attachToWebView(webView)
        val parsed = KiwiExtensionUrl.parseExtensionUrl(pageUrl)
        if (parsed != null) {
            webView.loadUrl(KiwiExtensionUrl.toWebViewUrl(extensionId, parsed.relativePath))
        } else {
            webView.loadUrl(pageUrl)
        }
    }
}

fun KiwiExtensionEngine.openManagerUi() {
    KiwiExtensionManagerState.openManagerUi()
}

fun KiwiExtensionEngine.resolveActiveUrlOverride(
    overrideType: String,
    isPrivate: Boolean = false
): KiwiUrlOverride? = null

fun KiwiExtensionEngine.onCreatedNavigationTarget(
    sourceTabId: String,
    newTabId: String,
    url: String,
    isPrivate: Boolean
) {
    v8WorkerClient.let { client ->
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
                val gen = client.getWorkerGeneration(extId)
                if (gen > 0) {
                    client.evaluateEvent(extId, gen, "nav_${System.nanoTime()}", "webNavigation.onCreatedNavigationTarget", payload)
                }
            }
        }
    }
}

fun KiwiExtensionEngine.triggerContextMenuClick(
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
        v8WorkerClient.evaluateEvent(extensionId, gen, "cm_${System.nanoTime()}", "contextMenus.onClicked", payload)
    }
}

object KiwiDesktopPolicy {
    fun isProtectedFromExtensionAccess(url: String): Boolean =
        url.startsWith("chrome://", ignoreCase = true) ||
            url.startsWith("swift://", ignoreCase = true) ||
            url.startsWith("file://", ignoreCase = true)
}

object KiwiIdentityBridge {
    fun onWebAuthRedirect(url: String): Boolean =
        url.contains(".chromiumapp.org/", ignoreCase = true)
}

object KiwiWebStoreHelper {
    fun isDirectCrxDownloadUrl(url: String): Boolean =
        url.endsWith(".crx", ignoreCase = true) ||
            url.contains("clients2.google.com/service/update2/crx", ignoreCase = true)
}

object KiwiFontSettingsRuntime {
    fun applyToWebView(context: Context, webView: WebView) {
        // Default Android WebView font settings preserved.
    }
}

object KiwiWebViewBridge {
    fun prepare(webView: WebView, tabId: String) {}
    fun prepareExtensionWorld(webView: WebView, tabId: String) {}
    fun onNavigation(webView: WebView?, tabId: String, url: String) {}
    fun execute(webView: WebView, code: String, world: String = "ISOLATED") {
        webView.post { webView.evaluateJavascript(code, null) }
    }
}

fun KiwiExtensionEngine.onPageStarted(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.onPageCommitVisible(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.onPageFinished(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.onReceivedError(view: WebView?, url: String, errorCode: Int, description: String, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.onReceivedHttpError(webView: WebView?, url: String, statusCode: Int, reasonPhrase: String, tabId: String, isPrivate: Boolean) {}
fun KiwiExtensionEngine.getExplicitContentSetting(settingType: String, url: String): String? = null
fun KiwiExtensionEngine.promptCrxUrlInstall(url: String) {
    KiwiExtensionManagerState.openManagerUi()
}
fun KiwiExtensionEngine.handleHttpAuthRequest(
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

object KiwiCompatFlows {
    val uiState = kotlinx.coroutines.flow.MutableStateFlow(
        com.swift.browser.kiwiextension.ui.KiwiUiState()
    )
    val actionStateVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
    val omniboxSuggestionsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
}

val KiwiExtensionEngine.uiState: kotlinx.coroutines.flow.StateFlow<com.swift.browser.kiwiextension.ui.KiwiUiState>
    get() = KiwiCompatFlows.uiState

val KiwiExtensionEngine.actionStateVersion: kotlinx.coroutines.flow.StateFlow<Int>
    get() = KiwiCompatFlows.actionStateVersion

val KiwiExtensionEngine.omniboxSuggestionsVersion: kotlinx.coroutines.flow.StateFlow<Int>
    get() = KiwiCompatFlows.omniboxSuggestionsVersion

fun KiwiExtensionEngine.notifyTabUpdated(tabId: String, url: String) {}
fun KiwiExtensionEngine.notifyTabCreated(tabId: String, url: String) {}
fun KiwiExtensionEngine.notifyTabActivated(tabId: String) {}
fun KiwiExtensionEngine.setupWebView(webView: WebView, tabId: String) {
    KiwiExtensionUiHost(webView.context, this).attachToWebView(webView)
}
fun KiwiExtensionEngine.injectContentScripts(
    webView: WebView,
    url: String,
    runAt: String,
    isPrivate: Boolean,
    tabId: String
) {}
fun KiwiExtensionEngine.closePopup() {}
fun KiwiExtensionEngine.closeSidePanel() {
    KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
        showSidePanel = false,
        activeSidePanelExtension = null,
        activeSidePanelUrl = null
    )
}
fun KiwiExtensionEngine.openSidePanel(extensionId: String, tabId: String) {}
fun KiwiExtensionEngine.syncActiveSidePanelForTab(tabId: String) {}
fun KiwiExtensionEngine.closeExtensionPage() {}
fun KiwiExtensionEngine.closeActiveHub() {}
fun KiwiExtensionEngine.closeManagerUi() {
    KiwiExtensionManagerState.closeManagerUi()
}
fun KiwiExtensionEngine.closeStoreScreen() {}
fun KiwiExtensionEngine.getOmniboxSuggestions(keyword: String, query: String): List<com.swift.browser.kiwiextension.ui.KiwiOmniboxSuggestion> = emptyList()
fun KiwiExtensionEngine.findOmniboxKeywordOwner(keyword: String): String? = null
fun KiwiExtensionEngine.triggerOmniboxInputEntered(extensionId: String, text: String, disposition: String) {}
fun KiwiExtensionEngine.deleteOmniboxSuggestion(extensionId: String, content: String) {}
fun KiwiExtensionEngine.triggerOmniboxInputStarted(extensionId: String) {}
fun KiwiExtensionEngine.triggerOmniboxInputChanged(extensionId: String, text: String) {}
fun KiwiExtensionEngine.triggerOmniboxInputCancelled(extensionId: String) {}
fun KiwiExtensionEngine.getActionState(extensionId: String, tabId: String): com.swift.browser.kiwiextension.ui.KiwiActionUiState {
    val st = getActionState(extensionId)
    return com.swift.browser.kiwiextension.ui.KiwiActionUiState(
        enabled = st?.optBoolean("enabled", true) ?: true,
        title = st?.optString("title", "").orEmpty(),
        badgeText = st?.optString("badgeText", "").orEmpty()
    )
}
fun KiwiExtensionEngine.getExtensionIconFile(extension: com.swift.browser.kiwiextension.ui.KiwiExtensionEntry, tabId: String): java.io.File? = null
fun KiwiExtensionEngine.launchExtension(extensionId: String, tabId: String) {
    openManagerUi()
}

