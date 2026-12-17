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

// Compat flows & helper objects (member APIs live on KiwiExtensionEngine)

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

object KiwiCompatFlows {
    val uiState = kotlinx.coroutines.flow.MutableStateFlow(
        com.swift.browser.kiwiextension.ui.KiwiUiState()
    )
    val actionStateVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
    val omniboxSuggestionsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
}

