package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    fun isDirectCrxDownloadUrl(
        url: String,
        mimeType: String = "",
        contentDisposition: String = ""
    ): Boolean {
        KiwiNativeCoreBridge.isExtensionDownload(url, mimeType, contentDisposition)?.let { return it }
        val clean = url.substringBefore('?').substringBefore('#')
        return clean.endsWith(".crx", ignoreCase = true) ||
            clean.endsWith(".user.js", ignoreCase = true) ||
            mimeType.equals("application/x-chrome-extension", ignoreCase = true) ||
            contentDisposition.contains(".crx", ignoreCase = true) ||
            url.contains("clients2.google.com/service/update2/crx", ignoreCase = true)
    }
}

object KiwiFontSettingsRuntime {
    fun applyToWebView(context: Context, webView: WebView) {}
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
    val uiState = MutableStateFlow(com.swift.browser.kiwiextension.ui.KiwiUiState())
    val actionStateVersion = MutableStateFlow(0)
    val omniboxSuggestionsVersion = MutableStateFlow(0)
}
