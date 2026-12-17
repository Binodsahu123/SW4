package com.swift.browser.browserengine

import android.content.Context
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.swift.browser.kiwiextension.KiwiDesktopPolicy
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionUrl
import com.swift.browser.kiwiextension.KiwiIdentityBridge
import com.swift.browser.securityengine.SecurityEngineProvider
import java.io.ByteArrayInputStream

/**
 * Single authoritative network interception coordinator for Swift Browser.
 * Enforces security policy, Brave AdBlock Rust policy, and `:kiwi-extension-engine` rules.
 */
object WebResourceInterceptionCoordinator {
    private const val TAG = "WebResourceInterception"

    sealed class MainFrameNavigationDecision {
        object Continue : MainFrameNavigationDecision()
        object Blocked : MainFrameNavigationDecision()
        data class Redirect(val url: String) : MainFrameNavigationDecision()
    }

    fun shouldInterceptRequest(
        context: Context,
        view: WebView?,
        request: WebResourceRequest?,
        currentDocUrl: String?,
        onAdBlocked: () -> Unit
    ): WebResourceResponse? {
        return try {
            val urlStr = request?.url?.toString() ?: return null

            // 1. Kiwi Extension Asset Resolver (chrome-extension://, swift-extension://)
            if (KiwiExtensionUrl.isExtensionUrl(urlStr)) {
                KiwiExtensionEngineProvider
                    .getInstance(context)
                    .interceptWebViewRequest(urlStr, currentDocUrl.orEmpty())
                    ?.let { return it }
            }

            // 2. Subresource Security Policy Check
            if (request != null && !request.isForMainFrame) {
                val isSafe = SecurityEngineProvider.api.isSubresourceSafe(urlStr, currentDocUrl)
                if (!isSafe) {
                    Log.w(TAG, "Subresource blocked by Security Engine: $urlStr")
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        403,
                        "Blocked by Security Policy",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
            }

            // 2.5 Brave adblock-rust Engine Evaluation
            if (request != null) {
                val resolvedTabId = (view as? BrowserWebView)?.tabId
                val adBlockResponse = com.swift.browser.adblockrustengine.webview.AdBlockWebViewHook.interceptRequest(
                    context = context,
                    url = urlStr,
                    pageUrl = currentDocUrl,
                    resourceType = guessResourceType(request),
                    isMainFrame = request.isForMainFrame,
                    tabId = resolvedTabId,
                    onAdBlocked = onAdBlocked
                )
                if (adBlockResponse != null) return adBlockResponse
            }

            // 3. Kiwi Extension DNR & WebRequest Interception (bypassed on protected hosts/schemes)
            if (request != null && !KiwiDesktopPolicy.isProtectedFromExtensionAccess(urlStr)) {
                val kiwiResp = KiwiExtensionEngineProvider
                    .getInstance(context)
                    .interceptWebViewRequest(urlStr, currentDocUrl.orEmpty(), guessResourceType(request))
                if (kiwiResp != null) {
                    onAdBlocked()
                    return kiwiResp
                }
            }
            null
        } catch (e: Throwable) {
            Log.e(TAG, "Error in interception coordinator: ${e.message}", e)
            null
        }
    }

    fun resolveMainFrameNavigationDecision(
        context: Context,
        view: WebView?,
        request: WebResourceRequest?,
        currentDocUrl: String?
    ): MainFrameNavigationDecision {
        if (request == null || !request.isForMainFrame) return MainFrameNavigationDecision.Continue
        val url = request.url?.toString().orEmpty()
        if (url.isBlank()) return MainFrameNavigationDecision.Continue

        if (KiwiIdentityBridge.onWebAuthRedirect(url)) {
            return MainFrameNavigationDecision.Blocked
        }

        val resolvedTabId = (view as? BrowserWebView)?.tabId
        when (val braveNav = com.swift.browser.adblockrustengine.webview.AdBlockWebViewHook.evaluateMainFrameNavigation(
            context = context,
            targetUrl = url,
            currentDocUrl = currentDocUrl,
            tabId = resolvedTabId
        )) {
            is com.swift.browser.adblockrustengine.BraveAdBlockEngine.MainFrameNavEvaluation.Block -> {
                return MainFrameNavigationDecision.Blocked
            }
            is com.swift.browser.adblockrustengine.BraveAdBlockEngine.MainFrameNavEvaluation.Redirect -> {
                if (braveNav.cleanUrl != url) {
                    com.swift.browser.adblockrustengine.webview.AdBlockWebViewHook.updateTabUrl(resolvedTabId, braveNav.cleanUrl)
                    return MainFrameNavigationDecision.Redirect(braveNav.cleanUrl)
                }
            }
            is com.swift.browser.adblockrustengine.BraveAdBlockEngine.MainFrameNavEvaluation.Allow -> Unit
        }
        com.swift.browser.adblockrustengine.webview.AdBlockWebViewHook.updateTabUrl(resolvedTabId, url)

        if (!KiwiDesktopPolicy.isProtectedFromExtensionAccess(url)) {
            val blocked = KiwiExtensionEngineProvider
                .getInstance(context)
                .interceptWebViewRequest(url, currentDocUrl.orEmpty(), "main_frame") != null
            if (blocked) return MainFrameNavigationDecision.Blocked
        }
        return MainFrameNavigationDecision.Continue
    }

    fun resolveMainFrameNavigationRedirect(
        context: Context,
        view: WebView?,
        request: WebResourceRequest?,
        currentDocUrl: String?
    ): String? =
        (resolveMainFrameNavigationDecision(context, view, request, currentDocUrl)
            as? MainFrameNavigationDecision.Redirect)?.url

    fun onMainFrameCompleted(context: Context, tabId: String, url: String, statusCode: Int? = null) {}

    fun onMainFrameError(context: Context, tabId: String, url: String, error: String) {}

    private fun guessResourceType(request: WebResourceRequest?): String {
        if (request == null) return "other"
        if (request.isForMainFrame) return "main_frame"
        val headers = request.requestHeaders ?: emptyMap()
        val secFetchDest = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value?.lowercase()?.trim()
        when (secFetchDest) {
            "document" -> return "main_frame"
            "iframe", "frame", "fencedframe" -> return "sub_frame"
            "script", "worker", "sharedworker", "serviceworker" -> return "script"
            "style" -> return "stylesheet"
            "image" -> return "image"
            "font" -> return "font"
            "audio", "video", "track" -> return "media"
            "object", "embed" -> return "object"
            "empty" -> return "xmlhttprequest"
        }
        val xRequestedWith = headers.entries.firstOrNull { it.key.equals("X-Requested-With", ignoreCase = true) }?.value?.lowercase()
        if (xRequestedWith?.contains("xmlhttprequest") == true) return "xmlhttprequest"

        val path = request.url?.path?.lowercase() ?: ""
        return when {
            path.endsWith(".js") || path.endsWith(".mjs") -> "script"
            path.endsWith(".css") -> "stylesheet"
            path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
                path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".svg") ||
                path.endsWith(".avif") || path.endsWith(".ico") -> "image"
            path.endsWith(".woff") || path.endsWith(".woff2") || path.endsWith(".ttf") ||
                path.endsWith(".otf") -> "font"
            path.endsWith(".mp4") || path.endsWith(".mp3") || path.endsWith(".webm") ||
                path.endsWith(".m3u8") || path.endsWith(".ogg") -> "media"
            path.endsWith(".html") || path.endsWith(".htm") -> "sub_frame"
            else -> {
                val accept = headers.entries.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value?.lowercase() ?: ""
                when {
                    accept.contains("text/html") -> "sub_frame"
                    accept.contains("text/css") -> "stylesheet"
                    accept.contains("javascript") || accept.contains("application/x-javascript") -> "script"
                    accept.contains("image/") -> "image"
                    accept.contains("application/json") -> "xmlhttprequest"
                    else -> "other"
                }
            }
        }
    }
}
