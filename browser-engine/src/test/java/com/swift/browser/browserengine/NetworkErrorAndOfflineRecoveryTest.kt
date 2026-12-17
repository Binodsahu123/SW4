package com.swift.browser.browserengine

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkErrorAndOfflineRecoveryTest {

    @After
    fun tearDown() {
        ErrorPageEngine.onlineCheckerOverride = null
        ErrorPageEngine.recoveryNavigatorOverride = null
    }

    @Test
    fun classifyNetworkErrorNeverReportsOfflineWhenDeviceIsOnline() {
        assertEquals(
            "connection_error",
            ErrorPageEngine.classifyNetworkError(
                WebViewClient.ERROR_IO,
                "net::ERR_CONNECTION_RESET",
                isOnline = true
            )
        )
        assertEquals(
            "dns_error",
            ErrorPageEngine.classifyNetworkError(
                WebViewClient.ERROR_HOST_LOOKUP,
                "net::ERR_NAME_NOT_RESOLVED",
                isOnline = true
            )
        )
        assertEquals(
            "timeout",
            ErrorPageEngine.classifyNetworkError(
                WebViewClient.ERROR_TIMEOUT,
                "net::ERR_TIMED_OUT",
                isOnline = true
            )
        )
        assertEquals(
            "offline",
            ErrorPageEngine.classifyNetworkError(
                WebViewClient.ERROR_CONNECT,
                "net::ERR_INTERNET_DISCONNECTED",
                isOnline = true
            )
        )
        assertEquals(
            "offline",
            ErrorPageEngine.classifyNetworkError(
                WebViewClient.ERROR_IO,
                "net::ERR_CONNECTION_FAILED",
                isOnline = false
            )
        )
    }

    @Test
    fun transientNetworkErrorsAreIdentifiedForChromeStyleSilentRetry() {
        assertTrue(ErrorPageEngine.isTransientNetworkError(WebViewClient.ERROR_IO, "net::ERR_NETWORK_CHANGED"))
        assertTrue(ErrorPageEngine.isTransientNetworkError(-1, "net::ERR_CONNECTION_RESET"))
        assertTrue(ErrorPageEngine.isTransientNetworkError(-1, "net::ERR_QUIC_PROTOCOL_ERROR"))
        assertTrue(ErrorPageEngine.isTransientNetworkError(WebViewClient.ERROR_HOST_LOOKUP, "net::ERR_NAME_NOT_RESOLVED"))
        assertFalse(ErrorPageEngine.isTransientNetworkError(WebViewClient.ERROR_TIMEOUT, "net::ERR_TIMED_OUT"))
    }

    @Test
    fun reloadOrRecoverRestoresRealFailingUrlEvenAfterSyntheticErrorPageFinished() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webView = WebView(context)
        val youtubeUrl = "https://m.youtube.com/watch?v=H5EBDYrAgRg"

        ErrorPageEngine.loadErrorPage(
            webView = webView,
            errorType = "connection_error",
            failingUrl = youtubeUrl,
            errorCode = WebViewClient.ERROR_IO,
            errorDescription = "net::ERR_CONNECTION_RESET"
        )
        assertTrue(ErrorPageEngine.isShowingErrorPage(webView))
        assertEquals(youtubeUrl, ErrorPageEngine.getFailingUrl(webView))

        // First onPageFinished is the synthetic loadDataWithBaseURL of the error page itself:
        // error state MUST remain intact so Reload / Try Again still knows the real failing URL!
        ErrorPageEngine.onPageFinished(webView, youtubeUrl)
        assertTrue(ErrorPageEngine.isShowingErrorPage(webView))
        assertEquals(youtubeUrl, ErrorPageEngine.getFailingUrl(webView))

        var recoveredUrl: String? = null
        ErrorPageEngine.recoveryNavigatorOverride = { _, targetUrl, _ ->
            recoveredUrl = targetUrl
        }
        ErrorPageEngine.reloadOrRecover(webView, tabId = "tab-1")

        assertEquals(youtubeUrl, recoveredUrl)
        assertFalse(ErrorPageEngine.isShowingErrorPage(webView))
        assertNull(ErrorPageEngine.getFailingUrl(webView))
    }

    @Test
    fun shouldOverrideUrlLoadingHandlesSwiftRetryBeforeSameDomainShortCircuit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webView = WebView(context)
        val callbackEngine = WebViewCoreCallbackEngine()
        val targetUrl = "https://m.youtube.com/watch?v=H5EBDYrAgRg"
        val retryUri = Uri.parse("swift://retry?url=${Uri.encode(targetUrl)}")

        val request = object : WebResourceRequest {
            override fun getUrl(): Uri = retryUri
            override fun isForMainFrame(): Boolean = true
            override fun isRedirect(): Boolean = false
            override fun hasGesture(): Boolean = true
            override fun getMethod(): String = "GET"
            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
        }

        var loadedUrl: String? = null
        val intercepted = callbackEngine.shouldOverrideUrlLoading(
            view = webView,
            request = request,
            isUASwitchPending = false,
            lastManualLoadUrl = "swift://retry",
            safeLoadUrl = { _, url -> loadedUrl = url },
            tabId = "tab-1"
        )

        assertTrue("swift://retry must always be intercepted", intercepted)
        assertEquals(targetUrl, loadedUrl)
    }

    @Test
    fun browserNavigationEngineDoesNotSkipSameUrlWhenRecoveringFromErrorPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webView = WebView(context)
        val targetUrl = "https://m.youtube.com/watch?v=H5EBDYrAgRg"

        webView.loadUrl(targetUrl)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        ErrorPageEngine.loadErrorPage(webView, "offline", targetUrl)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(ErrorPageEngine.isShowingErrorPage(webView))

        BrowserNavigationEngine.navigate(
            NavigationRequest(
                tabId = "tab-1",
                url = targetUrl,
                source = NavigationSource.USER_INPUT,
                forceReload = false,
                webView = webView
            )
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        // Navigating to the failing URL while showing an error page MUST proceed & clear error state
        assertFalse(ErrorPageEngine.isShowingErrorPage(webView))
    }
}
