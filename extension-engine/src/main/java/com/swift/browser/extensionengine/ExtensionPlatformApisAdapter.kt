package com.swift.browser.extensionengine

import android.content.Context
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * Platform API boundary for the Android WebView host.
 *
 * IMPORTANT: Chromium does not expose Chrome Apps' sockets/hardware/window
 * namespaces to ordinary Android extensions. Older versions of this adapter
 * returned fabricated success objects for unsupported ChromeOS/Chrome-App
 * methods. Only the real, permission-gated `dns.resolve` operation is exposed
 * here. Other methods fail explicitly until a matching Android host backend
 * and Chrome-compatible permission model exist.
 */
class ExtensionPlatformApisAdapter(
    @Suppress("UNUSED_PARAMETER") private val context: Context,
    @Suppress("UNUSED_PARAMETER") private val registry: ExtensionRegistry,
    private val permissionManager: PermissionManager,
    @Suppress("UNUSED_PARAMETER") private val eventManager: EventManager
) {
    private val supportedMethods = setOf("dns.resolve")

    fun canHandle(api: String): Boolean = api in supportedMethods

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        if (!canHandle(api)) {
            throw UnsupportedOperationException(
                "Chrome API '$api' is not implemented for the Android WebView host; no simulated result was returned"
            )
        }
        if (!permissionManager.hasApiPermission(sender.extensionId, "dns")) {
            throw SecurityException("Missing required extension permission: dns")
        }

        return when (api) {
            "dns.resolve" -> resolveDns(args)
            else -> throw UnsupportedOperationException("Chrome API '$api' is not implemented")
        }
    }

    private fun resolveDns(args: JSONArray): JSONObject {
        val hostname = args.optString(0, "").trim()
        if (hostname.isEmpty()) throw IllegalArgumentException("dns.resolve requires a hostname")
        if (hostname.contains("://") || hostname.contains('/') || hostname.contains(' ')) {
            throw IllegalArgumentException("dns.resolve expects a hostname or IP literal, not a URL")
        }
        if (hostname.length > 255) throw IllegalArgumentException("dns.resolve hostname exceeds 255 characters")

        val result = NativeExtensionCoreBridge.dnsResolve(hostname)
            ?: return JSONObject().put("resultCode", -105)
        val resultCode = result.optInt("resultCode", -105)
        if (resultCode == 0 && result.optString("address").isBlank()) {
            return JSONObject().put("resultCode", -105)
        }
        return JSONObject(result.toString())
    }
}
