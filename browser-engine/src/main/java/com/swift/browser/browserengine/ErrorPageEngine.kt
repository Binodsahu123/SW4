package com.swift.browser.browserengine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.URLEncoder
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Chrome-style error page renderer, connectivity verifier, and automatic network-recovery engine.
 *
 * Key guarantees:
 * 1. Never mislabels online transient errors as "You're offline" — checks live Android
 *    [ConnectivityManager] capabilities before choosing the error diagnosis.
 * 2. Tracks active error state per [WebView] so both the in-page "Try Again" button and
 *    browser toolbar/menu Reload buttons reload the real `failingUrl` instead of reloading
 *    the local error HTML document.
 * 3. Registers a process-wide [ConnectivityManager.NetworkCallback] to automatically reload
 *    tabs showing connectivity error pages as soon as internet connectivity is restored.
 */
object ErrorPageEngine {

    private const val TAG = "ErrorPageEngine"
    private const val AUTO_RELOAD_MIN_AGE_MS = 1_200L
    private const val AUTO_RELOAD_COOLDOWN_MS = 4_000L

    data class ErrorPageState(
        val failingUrl: String,
        val errorType: String,
        val errorCode: Int = 0,
        val errorDescription: String = "",
        val shownAtMs: Long = System.currentTimeMillis(),
        val pendingErrorRender: Boolean = true,
        val lastAutoReloadAttemptMs: Long = 0L
    )

    private val stateLock = Any()
    private val activeErrors = WeakHashMap<WebView, ErrorPageState>()
    private val networkCallbackRegistered = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    // Test hooks for deterministic Robolectric unit testing
    internal var onlineCheckerOverride: ((Context) -> Boolean)? = null
    internal var recoveryNavigatorOverride: ((WebView, String, String) -> Unit)? = null

    fun isNetworkOnline(context: Context?): Boolean {
        if (context == null) return true
        onlineCheckerOverride?.let { return it(context) }
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                if (!hasInternet) return false
                val hasValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                hasValidated || hasTransport
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ConnectivityManager check failed; assuming online", t)
            true
        }
    }

    /**
     * Returns true when a WebView error is a transient mobile-network/protocol hiccup that Chrome
     * silently retries before presenting an error interstitial while the device is online.
     */
    fun isTransientNetworkError(errorCode: Int, errorDescription: String): Boolean {
        val desc = errorDescription.uppercase()
        return errorCode == WebViewClient.ERROR_IO ||
            errorCode == WebViewClient.ERROR_CONNECT ||
            errorCode == WebViewClient.ERROR_HOST_LOOKUP ||
            desc.contains("ERR_NETWORK_CHANGED") ||
            desc.contains("ERR_CONNECTION_RESET") ||
            desc.contains("ERR_CONNECTION_CLOSED") ||
            desc.contains("ERR_CONNECTION_ABORTED") ||
            desc.contains("ERR_SOCKET_NOT_CONNECTED") ||
            desc.contains("ERR_HTTP2_PROTOCOL_ERROR") ||
            desc.contains("ERR_QUIC_PROTOCOL_ERROR") ||
            desc.contains("ERR_NAME_NOT_RESOLVED")
    }

    /**
     * Classifies a WebView main-frame error accurately using live connectivity status.
     * Never returns `"offline"` if the device actually has active internet connectivity unless
     * Chromium explicitly reported `ERR_INTERNET_DISCONNECTED`.
     */
    fun classifyNetworkError(
        errorCode: Int,
        errorDescription: String,
        isOnline: Boolean
    ): String {
        val desc = errorDescription.uppercase()
        if (desc.contains("ERR_INTERNET_DISCONNECTED") || !isOnline) {
            return "offline"
        }
        if (errorCode == WebViewClient.ERROR_TIMEOUT || desc.contains("ERR_TIMED_OUT")) {
            return "timeout"
        }
        if (errorCode == WebViewClient.ERROR_HOST_LOOKUP || desc.contains("ERR_NAME_NOT_RESOLVED")) {
            return "dns_error"
        }
        return "connection_error"
    }

    fun isShowingErrorPage(webView: WebView?): Boolean {
        if (webView == null) return false
        return synchronized(stateLock) {
            activeErrors.containsKey(webView)
        }
    }

    fun getErrorState(webView: WebView?): ErrorPageState? {
        if (webView == null) return null
        return synchronized(stateLock) {
            activeErrors[webView]
        }
    }

    fun getFailingUrl(webView: WebView?): String? = getErrorState(webView)?.failingUrl

    fun clearErrorState(webView: WebView?) {
        if (webView == null) return
        synchronized(stateLock) {
            activeErrors.remove(webView)
        }
    }

    /**
     * Called from WebViewClient.onPageFinished so the synthetic `loadDataWithBaseURL` completion
     * of the error page itself does NOT wipe out the active error state, whereas a subsequent
     * real page load clears it cleanly.
     */
    fun onPageFinished(webView: WebView?, url: String?) {
        if (webView == null) return
        synchronized(stateLock) {
            val state = activeErrors[webView] ?: return
            if (state.pendingErrorRender) {
                activeErrors[webView] = state.copy(pendingErrorRender = false)
            } else if (!url.isNullOrBlank() &&
                !url.startsWith("data:", ignoreCase = true) &&
                !url.equals("about:blank", ignoreCase = true)
            ) {
                activeErrors.remove(webView)
            }
        }
    }

    /**
     * Chrome-style Reload handler: if [webView] is currently displaying an error page, reloads the
     * real `failingUrl` with `forceReload = true` instead of calling `webView.reload()` on the
     * local error HTML page.
     */
    fun reloadOrRecover(webView: WebView?, tabId: String = "") {
        if (webView == null) return
        val failingUrl = getFailingUrl(webView)
        if (!failingUrl.isNullOrBlank()) {
            clearErrorState(webView)
            val customNav = recoveryNavigatorOverride
            if (customNav != null) {
                customNav(webView, failingUrl, tabId)
                return
            }
            BrowserNavigationApi.navigate(
                NavigationRequest(
                    tabId = tabId,
                    url = failingUrl,
                    source = NavigationSource.RECOVERY,
                    applyDesktopPolicy = false,
                    forceReload = true,
                    webView = webView
                )
            )
            return
        }
        webView.post {
            runCatching { webView.reload() }
        }
    }

    fun registerNetworkAutoReload(context: Context?) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: run {
                    networkCallbackRegistered.set(false)
                    return
                }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scheduleAutoReloadForOnlineRecovery(context.applicationContext)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    ) {
                        scheduleAutoReloadForOnlineRecovery(context.applicationContext)
                    }
                }
            })
        } catch (t: Throwable) {
            networkCallbackRegistered.set(false)
            Log.w(TAG, "Unable to register ConnectivityManager auto-reload callback", t)
        }
    }

    private fun scheduleAutoReloadForOnlineRecovery(appContext: Context) {
        mainHandler.postDelayed({
            if (!isNetworkOnline(appContext)) return@postDelayed
            val now = System.currentTimeMillis()
            val candidates = mutableListOf<Pair<WebView, String>>()
            synchronized(stateLock) {
                for ((wv, state) in activeErrors) {
                    val isRecoverableType = state.errorType == "offline" ||
                        state.errorType == "connection_error" ||
                        state.errorType == "dns_error" ||
                        state.errorType == "timeout"
                    val oldEnough = (now - state.shownAtMs) >= AUTO_RELOAD_MIN_AGE_MS
                    val outsideCooldown = (now - state.lastAutoReloadAttemptMs) >= AUTO_RELOAD_COOLDOWN_MS
                    if (isRecoverableType && oldEnough && outsideCooldown && state.failingUrl.startsWith("http", ignoreCase = true)) {
                        activeErrors[wv] = state.copy(lastAutoReloadAttemptMs = now)
                        candidates.add(wv to state.failingUrl)
                    }
                }
            }
            for ((wv, url) in candidates) {
                Log.i(TAG, "Network restored; auto-reloading recovered page: $url")
                reloadOrRecover(wv)
            }
        }, 650L)
    }

    fun loadErrorPage(
        webView: WebView?,
        errorType: String,
        failingUrl: String,
        errorCode: Int = 0,
        errorDescription: String = ""
    ) {
        if (webView == null) return

        synchronized(stateLock) {
            activeErrors[webView] = ErrorPageState(
                failingUrl = failingUrl,
                errorType = errorType,
                errorCode = errorCode,
                errorDescription = errorDescription,
                shownAtMs = System.currentTimeMillis(),
                pendingErrorRender = true
            )
        }

        if (errorType == "offline" || errorType == "connection_error" || errorType == "dns_error" || errorType == "timeout") {
            registerNetworkAutoReload(webView.context)
        }

        val escapedUrl = escapeHtml(failingUrl)
        val encodedRetryUrl = runCatching { URLEncoder.encode(failingUrl, "UTF-8") }.getOrDefault(failingUrl)
        val retryHref = "swift://retry?url=$encodedRetryUrl"

        val titleText = when (errorType) {
            "offline" -> "You're offline"
            "dns_error" -> "This site can't be reached"
            "connection_error" -> "This site can't be reached"
            "404" -> "Page not found"
            "ssl" -> "Connection not secure"
            "security" -> "Security Threat Blocked"
            "timeout" -> "Page took too long"
            else -> "Something went wrong"
        }

        val descText = when (errorType) {
            "offline" -> "Check your mobile data or Wi-Fi connection. The page will reload automatically when you're back online."
            "dns_error" -> "The server's DNS address could not be found. Check the web address or try reloading."
            "connection_error" -> "The connection to this site was interrupted. Your internet connection is active — tap Try Again to reload."
            "404" -> "The page you're looking for doesn't exist or has been moved."
            "ssl" -> "The site's security certificate is invalid. Your connection to this site is not private."
            "security" -> "Security Shield blocked access to this URL because it matches a known malware or phishing pattern."
            "timeout" -> "The server at ${escapeHtml(failingUrl.take(48))} is taking too long to respond."
            else -> "We encountered an error while trying to load this page."
        }

        val codeBadgeText = errorDescription.takeIf { it.isNotBlank() }?.let { escapeHtml(it) }.orEmpty()

        val iconSvg = when (errorType) {
            "offline" -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#BB86FC" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M17.5 19A3.5 3.5 0 0 0 21 15.5c0-2.79-2.54-4.5-5-4.5-.42-1.95-2-3.5-4-3.5a5.52 5.52 0 0 0-5.18 3.79c-1.3-.23-2.82.21-3.82 1.21A4.5 4.5 0 0 0 3 15.5c0 1.93 1.57 3.5 3.5 3.5h11z"/><path d="M15 11l-6 6"/><path d="M9 11l6 6"/></svg>"""
            "dns_error", "connection_error" -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#BB86FC" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/></svg>"""
            "ssl" -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#CF6679" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>"""
            "timeout" -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#BB86FC" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>"""
            "security" -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#CF6679" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>"""
            else -> """<svg width="80" height="80" viewBox="0 0 24 24" fill="none" stroke="#CF6679" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>"""
        }

        val codeSection = if (codeBadgeText.isNotEmpty()) {
            """<div class="err-code">$codeBadgeText</div>"""
        } else {
            ""
        }

        val htmlContent = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <style>
                    body {
                        background-color: #121212;
                        color: #E0E0E0;
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                        justify-content: center;
                        height: 100vh;
                        margin: 0;
                        padding: 24px;
                        box-sizing: border-box;
                        text-align: center;
                    }
                    .icon-container {
                        margin-bottom: 24px;
                    }
                    h1 {
                        font-size: 22px;
                        font-weight: 600;
                        margin: 0 0 12px 0;
                        color: #FFFFFF;
                    }
                    p {
                        font-size: 14px;
                        line-height: 1.5;
                        color: #A0A0A0;
                        margin: 0 0 24px 0;
                        max-width: 320px;
                    }
                    .btn {
                        background-color: #BB86FC;
                        color: #000000;
                        border: none;
                        padding: 12px 28px;
                        border-radius: 20px;
                        font-size: 14px;
                        font-weight: 600;
                        cursor: pointer;
                        text-decoration: none;
                        display: inline-block;
                        transition: opacity 0.2s;
                    }
                    .btn:active {
                        opacity: 0.8;
                    }
                    .err-code {
                        font-family: monospace;
                        font-size: 11px;
                        color: #888888;
                        margin-top: 16px;
                        letter-spacing: 0.3px;
                    }
                    .url-badge {
                        font-size: 11px;
                        color: #666666;
                        word-break: break-all;
                        margin-top: 12px;
                        max-width: 280px;
                    }
                </style>
            </head>
            <body>
                <div class="icon-container">
                    $iconSvg
                </div>
                <h1>$titleText</h1>
                <p>$descText</p>
                <a class="btn" href="$retryHref">Try Again</a>
                $codeSection
                <div class="url-badge">$escapedUrl</div>
            </body>
            </html>
        """.trimIndent()

        webView.post {
            try {
                webView.loadDataWithBaseURL(failingUrl, htmlContent, "text/html", "UTF-8", failingUrl)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun escapeHtml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
