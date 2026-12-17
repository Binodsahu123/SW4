package com.swift.browser.kiwiextension

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Serves the untouched upstream Kiwi WebUI (`assets/kiwi_extensions_ui/`),
 * extension popup/options pages, and WebView content script/CSS injection
 * (replacing Blink IsolatedWorld) wired to [KiwiExtensionEngine].
 */
class KiwiExtensionUiHost(
    private val context: Context,
    private val engine: KiwiExtensionEngine
) {
    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain("kiwi-extensions.local")
        .addPathHandler("/ui/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun attachToWebView(webView: WebView) {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.addJavascriptInterface(KiwiWebUiJsBridge(), "KiwiExtensionsBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return null
                val urlStr = uri.toString()
                if (uri.host == "kiwi-extensions.local") {
                    return assetLoader.shouldInterceptRequest(uri)
                }
                val initiator = request.requestHeaders["Origin"]
                    ?: request.requestHeaders["Referer"]
                    ?: ""
                return engine.interceptWebViewRequest(urlStr, initiator)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (view != null && !url.isNullOrBlank()) {
                    injectMatchedContentScripts(view, url, "document_start")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view != null && !url.isNullOrBlank()) {
                    injectMatchedContentScripts(view, url, "document_end")
                    injectMatchedContentScripts(view, url, "document_idle")
                }
            }
        }
    }

    fun getManagerPageUrl(): String =
        "https://kiwi-extensions.local/ui/kiwi_extensions_ui/extensions.html"

    fun openManagerInWebView(webView: WebView) {
        attachToWebView(webView)
        webView.loadUrl(getManagerPageUrl())
    }

    fun buildExtensionsUiStateJson(): JSONArray {
        val registry = engine.getRegistrySnapshot()
        val result = JSONArray()
        for (i in 0 until registry.length()) {
            val item = registry.optJSONObject(i) ?: continue
            val extId = item.optString("extensionId")
            val action = engine.getActionState(extId) ?: JSONObject()
            result.put(JSONObject().apply {
                put("id", extId)
                put("version", item.optString("version"))
                put("state", item.optString("state"))
                put("action", action)
            })
        }
        return result
    }

    private fun injectMatchedContentScripts(webView: WebView, url: String, runAt: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val matched = KiwiNativeCoreBridge.matchContentScripts(url, runAt)
        if (matched.length() == 0) return

        val installPaths = mutableMapOf<String, String>()
        val reg = engine.getRegistrySnapshot()
        for (i in 0 until reg.length()) {
            val o = reg.optJSONObject(i) ?: continue
            installPaths[o.optString("extensionId")] = o.optString("installPath")
        }

        for (i in 0 until matched.length()) {
            val entry = matched.optJSONObject(i) ?: continue
            val extId = entry.optString("extensionId")
            val rootPath = installPaths[extId].orEmpty()
            if (rootPath.isBlank()) continue
            val rootDir = File(rootPath).canonicalFile

            val cssArr = entry.optJSONArray("css")
            if (cssArr != null) {
                for (j in 0 until cssArr.length()) {
                    val cssText = readSafeExtensionText(rootDir, cssArr.optString(j)) ?: continue
                    val js = "(function(){var s=document.createElement('style');s.textContent=" +
                        JSONObject.quote(cssText) + ";(document.head||document.documentElement).appendChild(s);})();"
                    webView.evaluateJavascript(js, null)
                }
            }

            val jsArr = entry.optJSONArray("js")
            if (jsArr != null) {
                for (j in 0 until jsArr.length()) {
                    val code = readSafeExtensionText(rootDir, jsArr.optString(j)) ?: continue
                    val wrapped = "(function(){try{$code}catch(e){console.error('[KiwiContentScript]',e);}})();"
                    webView.evaluateJavascript(wrapped, null)
                }
            }
        }
    }

    private fun readSafeExtensionText(rootDir: File, relativePath: String): String? {
        if (relativePath.isBlank()) return null
        return runCatching {
            val f = File(rootDir, relativePath).canonicalFile
            if (f.path.startsWith(rootDir.path + File.separator) && f.isFile) f.readText() else null
        }.getOrNull()
    }

    inner class KiwiWebUiJsBridge {
        @JavascriptInterface
        fun getExtensionsJson(): String = buildExtensionsUiStateJson().toString()

        @JavascriptInterface
        fun disableExtension(extensionId: String): Boolean = engine.disableExtension(extensionId)

        @JavascriptInterface
        fun removeExtension(extensionId: String): Boolean = engine.removeExtension(extensionId)
    }
}
