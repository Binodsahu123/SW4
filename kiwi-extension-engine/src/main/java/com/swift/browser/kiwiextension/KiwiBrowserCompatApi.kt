package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebView
import com.swift.browser.extensionengine.ContextMenuItem
import com.swift.browser.extensionengine.ExtensionContextMenusAdapter
import com.swift.browser.extensionengine.ExtensionFontSettingsRuntime
import com.swift.browser.extensionengine.ExtensionIdentityAdapter
import com.swift.browser.extensionengine.ExtensionPageLoader
import com.swift.browser.extensionengine.ExtensionWebStoreManager
import com.swift.browser.extensionengine.KiwiDesktopPolicy as EngineDesktopPolicy
import com.swift.browser.extensionengine.nativecore.WebViewCanonicalFrameBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    ): List<ContextMenuItem> = ExtensionContextMenusAdapter.getMatchingItems(
        isImage = isImage,
        isImageLink = isImageLink,
        hasLink = hasLink,
        hasSelection = hasSelection,
        isEditable = isEditable,
        isVideo = isVideo,
        isAudio = isAudio,
        isFrame = isFrame,
        pageUrl = pageUrl,
        targetUrl = targetUrl
    )
}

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
        ExtensionPageLoader.loadExtensionPage(
            webView = webView,
            extensionId = extensionId,
            pageUrl = pageUrl,
            api = engine.coreApi
        )
    }
}

object KiwiDesktopPolicy {
    fun isProtectedFromExtensionAccess(url: String): Boolean =
        EngineDesktopPolicy.isProtectedFromExtensionAccess(url)
}

object KiwiIdentityBridge {
    fun onWebAuthRedirect(url: String): Boolean =
        ExtensionIdentityAdapter.onWebAuthRedirect(url)
}

object KiwiWebStoreHelper {
    fun isDirectCrxDownloadUrl(url: String): Boolean =
        ExtensionWebStoreManager.isDirectCrxDownloadUrl(url)
}

object KiwiFontSettingsRuntime {
    fun applyToWebView(context: Context, webView: WebView) {
        ExtensionFontSettingsRuntime.applyToWebView(context, webView)
    }
}

object KiwiWebViewBridge {
    fun prepare(webView: WebView, tabId: String) {
        WebViewCanonicalFrameBridge.prepare(webView, tabId)
    }

    fun prepareExtensionWorld(webView: WebView, tabId: String) {
        WebViewCanonicalFrameBridge.prepare(webView, tabId)
    }

    fun onNavigation(webView: WebView?, tabId: String, url: String) {
        if (webView != null) {
            WebViewCanonicalFrameBridge.onNavigation(webView, tabId, url)
        }
    }

    fun execute(webView: WebView, code: String, world: String = "ISOLATED") {
        webView.post { webView.evaluateJavascript(code, null) }
    }
}
