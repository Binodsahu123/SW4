package com.swift.browser.extensionengine

import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class WebRequestData(
    val requestId: String,
    val url: String,
    val method: String,
    val type: String,
    val tabId: Int,
    val frameId: Int = 0,
    val documentId: String? = null,
    val timeStamp: Long = System.currentTimeMillis(),
    val isPrivate: Boolean = false,
    val windowId: Int? = null
)

data class AuthRequiredResolution(
    val username: String? = null,
    val password: String? = null,
    val cancel: Boolean = false,
    val handled: Boolean = false
)

sealed class WebRequestInterceptResult {
    object Continue : WebRequestInterceptResult()
    object Blocked : WebRequestInterceptResult()
    data class Redirect(val redirectUrl: String) : WebRequestInterceptResult()
    data class ModifyHeaders(
        val requestHeaders: List<DnrHeader> = emptyList(),
        val responseHeaders: List<DnrHeader> = emptyList()
    ) : WebRequestInterceptResult()
    data class Unsupported(val code: String) : WebRequestInterceptResult()
}

/**
 * Adapter implementing Chrome WebRequest API (chrome.webRequest.*) and network interception.
 * Uses the canonical ExtensionPermissionAdapter, unified ExtensionDnrAdapter,
 * WebRequestSubscriptionRegistry, and WebRequestIdMapper.
 */
class ExtensionWebRequestAdapter(
    val permissionAdapter: ExtensionPermissionAdapter,
    val registry: ExtensionRegistry,
    val eventManager: EventManager,
    val dnrAdapter: ExtensionDnrAdapter,
    val subscriptionRegistry: WebRequestSubscriptionRegistry = WebRequestSubscriptionRegistry(),
    val requestRegistry: WebRequestRegistry = WebRequestRegistry(),
    val idMapper: WebRequestIdMapper = WebRequestIdMapper()
) {
    private data class PendingAuthRequest(
        val authRequestId: String,
        val completed: AtomicBoolean = AtomicBoolean(false),
        val onResult: (AuthRequiredResolution) -> Unit,
        @Volatile var timeoutFuture: ScheduledFuture<*>? = null
    )

    private val pendingAuthRequests = ConcurrentHashMap<String, PendingAuthRequest>()
    private val authTimeoutScheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "SwiftWebRequestAuthTimeout").apply { isDaemon = true }
    }

    /**
     * Dispatches `chrome.webRequest.onAuthRequired` to eligible VPN / proxy extensions
     * (supporting MV3 `webRequestAuthProvider`, `webRequestBlocking`, `webRequest`, or `proxy`).
     * Invokes [onResult] exactly once when an extension replies with `{ authCredentials }` or
     * `{ cancel: true }`, or falls back with `handled = false` upon timeout.
     */
    fun requestAuthCredentials(
        host: String,
        port: Int = 0,
        realm: String? = null,
        url: String = "",
        isProxy: Boolean = false,
        tabId: Int = -1,
        isPrivate: Boolean = false,
        timeoutMs: Long = 3_500L,
        onResult: (AuthRequiredResolution) -> Unit
    ) {
        val enabledExts = registry.getEnabledExtensions()
        val eligibleExtIds = enabledExts.mapNotNull { ext ->
            val extId = ext.id.lowercase().trim()
            if (isPrivate && !permissionAdapter.isAllowedInPrivate(extId)) return@mapNotNull null
            val hasAuthPerm = permissionAdapter.hasApiPermission(extId, "webRequestAuthProvider", isPrivate) ||
                permissionAdapter.hasApiPermission(extId, "webRequestBlocking", isPrivate) ||
                permissionAdapter.hasApiPermission(extId, "webRequest", isPrivate) ||
                permissionAdapter.hasApiPermission(extId, "proxy", isPrivate)
            if (hasAuthPerm) extId else null
        }

        if (eligibleExtIds.isEmpty()) {
            onResult(AuthRequiredResolution(handled = false))
            return
        }

        val authRequestId = "auth_${UUID.randomUUID()}"
        val pending = PendingAuthRequest(
            authRequestId = authRequestId,
            onResult = onResult
        )
        pendingAuthRequests[authRequestId] = pending

        val safeTimeout = timeoutMs.coerceIn(100L, 15_000L)
        pending.timeoutFuture = authTimeoutScheduler.schedule({
            completePendingAuth(authRequestId, AuthRequiredResolution(handled = false))
        }, safeTimeout, TimeUnit.MILLISECONDS)

        val resolvedUrl = url.ifBlank {
            if (port > 0) "https://$host:$port/" else "https://$host/"
        }
        val details = JSONObject().apply {
            put("requestId", authRequestId)
            put("url", resolvedUrl)
            put("method", "GET")
            put("type", "main_frame")
            put("isProxy", isProxy)
            put("scheme", "basic")
            put("realm", realm.orEmpty())
            put("statusCode", if (isProxy) 407 else 401)
            put("statusLine", if (isProxy) "HTTP/1.1 407 Proxy Authentication Required" else "HTTP/1.1 401 Unauthorized")
            put("tabId", tabId)
            put("frameId", 0)
            put("timeStamp", System.currentTimeMillis().toDouble())
            put("challenger", JSONObject().apply {
                put("host", host)
                put("port", port)
            })
        }
        val payload = JSONObject().apply {
            put("authRequestId", authRequestId)
            put("details", details)
        }

        for (extId in eligibleExtIds) {
            eventManager.triggerEventForExtension(
                extensionId = extId,
                eventName = "webRequest.onAuthRequired",
                params = payload,
                isPrivate = isPrivate,
                wakeWithoutListener = true
            )
        }
    }

    /**
     * Completes an in-flight [requestAuthCredentials] call from an extension Service Worker
     * replying to `chrome.webRequest.onAuthRequired`.
     */
    fun resolveAuthRequired(
        sender: ExtensionSender,
        authRequestId: String,
        response: JSONObject?
    ): JSONObject {
        if (authRequestId.isBlank()) {
            return JSONObject().put("resolved", false)
        }
        val extId = sender.extensionId.lowercase().trim()
        val hasPerm = permissionAdapter.hasApiPermission(extId, "webRequestAuthProvider", sender.isPrivate) ||
            permissionAdapter.hasApiPermission(extId, "webRequestBlocking", sender.isPrivate) ||
            permissionAdapter.hasApiPermission(extId, "webRequest", sender.isPrivate) ||
            permissionAdapter.hasApiPermission(extId, "proxy", sender.isPrivate)
        if (!hasPerm) {
            throw SecurityException("SecurityError: Extension $extId lacks webRequestAuthProvider/proxy permission")
        }

        val cancel = response?.optBoolean("cancel", false) == true
        val creds = response?.optJSONObject("authCredentials")
        val username = creds?.optString("username", "")?.takeIf { creds.has("username") }
        val password = creds?.optString("password", "")

        val resolution = when {
            cancel -> AuthRequiredResolution(cancel = true, handled = true)
            username != null -> AuthRequiredResolution(
                username = username,
                password = password.orEmpty(),
                cancel = false,
                handled = true
            )
            else -> return JSONObject().put("resolved", false)
        }
        val resolved = completePendingAuth(authRequestId, resolution)
        return JSONObject().put("resolved", resolved)
    }

    private fun completePendingAuth(authRequestId: String, resolution: AuthRequiredResolution): Boolean {
        val pending = pendingAuthRequests.remove(authRequestId) ?: return false
        if (!pending.completed.compareAndSet(false, true)) return false
        pending.timeoutFuture?.cancel(false)
        runCatching { pending.onResult(resolution) }
        return true
    }

    fun notifyEvent(eventName: String, request: ExtensionNetworkRequestContext, extraDetails: JSONObject? = null) {
        if (KiwiDesktopPolicy.isProtectedFromExtensionAccess(request.url)) return
        val enabledExts = registry.getEnabledExtensions()
        val cleanEvent = if (eventName.startsWith("webRequest.")) eventName else "webRequest.$eventName"

        // Track lifecycle in the canonical state machine. Terminal transitions are CAS-like.
        when (eventName.removePrefix("webRequest.")) {
            "onBeforeRequest" -> requestRegistry.trackRequest(request)
            "onBeforeSendHeaders" -> requestRegistry.updateStage(request.requestId, WebRequestRegistry.RequestStage.BEFORE_SEND_HEADERS)
            "onSendHeaders" -> requestRegistry.updateStage(request.requestId, WebRequestRegistry.RequestStage.SEND_HEADERS)
            "onHeadersReceived" -> requestRegistry.updateStage(request.requestId, WebRequestRegistry.RequestStage.HEADERS_RECEIVED)
            "onResponseStarted" -> requestRegistry.updateStage(request.requestId, WebRequestRegistry.RequestStage.RESPONSE_STARTED)
            "onBeforeRedirect" -> requestRegistry.updateStage(request.requestId, WebRequestRegistry.RequestStage.BEFORE_REDIRECT)
            "onCompleted" -> { if (!requestRegistry.completeRequest(request.requestId)) return; idMapper.releaseRequestId(request.requestId) }
            "onErrorOccurred" -> { if (!requestRegistry.errorRequest(request.requestId, extraDetails?.optString("error", "unknown") ?: "error")) return; idMapper.releaseRequestId(request.requestId) }
        }

        // Get matching subscriptions
        val matchingSubs = subscriptionRegistry.getMatchingSubscriptions(cleanEvent, request)
        val subscribedExtIds = matchingSubs.map { it.extensionId.lowercase().trim() }.toSet()

        for (ext in enabledExts) {
            val extId = ext.id.lowercase().trim()
            if (request.isPrivate && !permissionAdapter.isAllowedInPrivate(extId)) continue

            // Canonical Permission Checks via ExtensionPermissionAdapter ONLY
            val hasWebRequestPerm = permissionAdapter.hasApiPermission(extId, "webRequest", request.isPrivate) ||
                    permissionAdapter.hasApiPermission(extId, "webRequestBlocking", request.isPrivate) ||
                    permissionAdapter.hasApiPermission(extId, "webRequestAuthProvider", request.isPrivate) ||
                    permissionAdapter.hasApiPermission(extId, "declarativeNetRequest", request.isPrivate) ||
                    permissionAdapter.hasApiPermission(extId, "declarativeNetRequestWithHostAccess", request.isPrivate)

            if (!hasWebRequestPerm) continue

            val hasHostPerm = permissionAdapter.hasHostPermission(extId, request.url, request.isPrivate)
            if (!hasHostPerm) continue

            // If extension registered explicit subscription with filters, ensure it matches
            if (subscriptionRegistry.hasSubscribers(cleanEvent) && !subscribedExtIds.contains(extId)) continue

            val extensionSubscriptions = matchingSubs.filter { it.extensionId.equals(extId, ignoreCase = true) }
            val includeRequestHeaders = extensionSubscriptions.any {
                it.extraInfoSpec.any { spec -> spec.equals("requestHeaders", ignoreCase = true) || spec.equals("extraHeaders", ignoreCase = true) }
            }
            val includeResponseHeaders = extensionSubscriptions.any {
                it.extraInfoSpec.any { spec -> spec.equals("responseHeaders", ignoreCase = true) || spec.equals("extraHeaders", ignoreCase = true) }
            }
            val payload = request.toEventPayload(
                extraDetails = extraDetails,
                includeRequestHeaders = includeRequestHeaders,
                includeResponseHeaders = includeResponseHeaders
            )
            eventManager.triggerEventForExtension(extId, cleanEvent, payload)
        }
    }

    fun notifyEvent(eventName: String, request: WebRequestData, extraDetails: JSONObject? = null) {
        val context = ExtensionNetworkRequestContext.fromWebRequestData(request)
        notifyEvent(eventName, context, extraDetails)
    }

    fun interceptRequest(
        request: ExtensionNetworkRequestContext,
        dispatchBeforeRequest: Boolean = true
    ): WebRequestInterceptResult {
        if (KiwiDesktopPolicy.isProtectedFromExtensionAccess(request.url)) {
            return WebRequestInterceptResult.Continue
        }
        val dnrMatch = dnrAdapter.evaluateRequest(
            url = request.url,
            resourceType = request.resourceType,
            requestHeaders = request.requestHeaders,
            isPrivate = request.isPrivate,
            initiator = request.initiator,
            method = request.method
        )

        if (dispatchBeforeRequest) notifyEvent("onBeforeRequest", request)

        if (dnrMatch != null) {
            when (dnrMatch.actionType.lowercase()) {
                "block" -> {
                    // The execution owner emits the terminal error only after it has
                    // actually cancelled the request. The adapter is decision-only.
                    return WebRequestInterceptResult.Blocked
                }
                "redirect", "upgradescheme" -> {
                    val redirectUrl = dnrMatch.redirectUrl
                    if (!redirectUrl.isNullOrBlank()) {
                        return WebRequestInterceptResult.Redirect(redirectUrl)
                    }
                }
                "modifyheaders" -> {
                    return WebRequestInterceptResult.ModifyHeaders(
                        requestHeaders = dnrMatch.requestHeaders,
                        responseHeaders = dnrMatch.responseHeaders
                    )
                }
                "allow", "allowallrequests" -> {
                    return WebRequestInterceptResult.Continue
                }
            }
        }

        return WebRequestInterceptResult.Continue
    }

    fun interceptRequest(request: WebRequestData): WebRequestInterceptResult {
        val context = ExtensionNetworkRequestContext.fromWebRequestData(request)
        return interceptRequest(context)
    }
}
