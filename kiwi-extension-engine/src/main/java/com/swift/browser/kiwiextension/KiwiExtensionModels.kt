package com.swift.browser.kiwiextension

import android.net.Uri
import android.webkit.WebResourceResponse
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Browser-facing models & helpers for `:kiwi-extension-engine` to support migrating
 * `:browser-engine` call sites cleanly from legacy `:extension-engine`.
 */
object KiwiTabIdMapper {
    private val uuidToId = ConcurrentHashMap<String, Int>()
    private val idToUuid = ConcurrentHashMap<Int, String>()

    fun getIntId(uuid: String): Int {
        if (uuid.isBlank()) return -1
        return uuidToId.computeIfAbsent(uuid) { key ->
            val h = key.hashCode() and 0x7FFFFFFF
            val id = if (h == 0) 1 else h
            idToUuid[id] = key
            id
        }
    }

    fun getUuidFromInt(id: Int): String? = idToUuid[id]
    fun getUuidFromString(idStr: String): String? = idStr.toIntOrNull()?.let { idToUuid[it] }
}

data class KiwiParsedExtensionUrl(
    val extensionId: String,
    val relativePath: String
)

object KiwiExtensionUrl {
    fun isExtensionUrl(url: String?): Boolean =
        !url.isNullOrBlank() && url.startsWith("chrome-extension://", ignoreCase = true)

    fun parseExtensionUrl(url: String?): KiwiParsedExtensionUrl? {
        if (!isExtensionUrl(url)) return null
        val rest = url!!.substring("chrome-extension://".length)
        val slash = rest.indexOf('/')
        val extId = if (slash >= 0) rest.substring(0, slash) else rest
        if (extId.isBlank()) return null
        val rel = if (slash >= 0) rest.substring(slash + 1) else ""
        return KiwiParsedExtensionUrl(extId, rel)
    }

    fun toWebViewUrl(extensionId: String, relativePath: String): String {
        val clean = relativePath.trimStart('/')
        return "https://$extensionId.chromiumapp.local/$clean"
    }
}

class KiwiMatchPattern(private val pattern: String) {
    fun matches(url: String): Boolean =
        KiwiNativeCoreBridge.matchesUpstreamUrlPattern(pattern, url) ?: false
}

object KiwiPrivacySettings {
    const val POLICY_DEFAULT = "default"
    const val POLICY_DISABLE_NON_PROXIED_UDP = "disable_non_proxied_udp"
    private val webRtcListeners = CopyOnWriteArrayList<(String) -> Unit>()
    @Volatile var webRtcPolicy: String = POLICY_DEFAULT
        private set

    fun addWebRtcPolicyListener(listener: (String) -> Unit) {
        webRtcListeners.addIfAbsent(listener)
    }

    fun normalizeWebRtcIpHandlingPolicy(policy: String?): String = when (policy?.trim()) {
        POLICY_DISABLE_NON_PROXIED_UDP,
        "default_public_interface_only",
        "default_public_and_private_interfaces" -> policy.trim()
        else -> POLICY_DEFAULT
    }

    fun resolveThirdPartyCookiesAllowed(context: android.content.Context, browserDefault: Boolean): Boolean {
        val prefs = context.getSharedPreferences("kiwi_extension_privacy", android.content.Context.MODE_PRIVATE)
        return if (prefs.contains("third_party_cookies_allowed")) {
            prefs.getBoolean("third_party_cookies_allowed", browserDefault)
        } else {
            browserDefault
        }
    }

    fun updateWebRtcPolicy(policy: String) {
        webRtcPolicy = normalizeWebRtcIpHandlingPolicy(policy)
        webRtcListeners.forEach { runCatching { it(webRtcPolicy) } }
    }
}

data class KiwiWebRequestInterceptResult(
    val cancel: Boolean = false,
    val redirectUrl: String? = null,
    val syntheticResponse: WebResourceResponse? = null
)
