package com.swift.browser.extensionengine

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebView
import com.swift.browser.tabengine.api.TabEngineApi
import org.json.JSONObject

/**
 * Real implementation of chrome.privacy API with persistent state management
 * and deep integration into WebView settings and privacy controls.
 */
class ExtensionPrivacyAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager? = null,
    private val tabEngine: TabEngineApi? = null
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("extension_privacy_settings", Context.MODE_PRIVATE)
    }

    private fun verifyPrivacyPermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found.")
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "privacy")) {
            throw SecurityException("SecurityError: Extension does not have 'privacy' permission.")
        }
    }

    fun getSetting(sender: ExtensionSender, settingKey: String, details: JSONObject?): JSONObject {
        verifyPrivacyPermission(sender)
        requireSupportedSetting(settingKey)
        val defaultValue = getDefaultSettingValue(settingKey)
        val currentValue = prefs.getString(settingKey, defaultValue) ?: defaultValue
        val controllingExt = prefs.getString("${settingKey}_controller", null)
        val levelOfControl = when {
            controllingExt == sender.extensionId -> "controlled_by_this_extension"
            controllingExt != null -> "controlled_by_other_extensions"
            else -> "controllable_by_this_extension"
        }
        val typedValue: Any = if (settingKey == "websites.thirdPartyCookiesAllowed") {
            currentValue.equals("true", ignoreCase = true)
        } else currentValue
        return JSONObject().apply {
            put("value", typedValue)
            put("levelOfControl", levelOfControl)
            put("incognitoSpecific", false)
        }
    }

    fun setSetting(sender: ExtensionSender, settingKey: String, details: JSONObject) {
        verifyPrivacyPermission(sender)
        requireSupportedSetting(settingKey)
        val value = details.opt("value") ?: throw IllegalArgumentException("Setting value required")
        val scope = details.optString("scope", "regular")
        if (!scope.equals("regular", ignoreCase = true)) {
            throw UnsupportedOperationException("Incognito-specific privacy setting scope is not implemented")
        }
        val normalized = when (settingKey) {
            "websites.thirdPartyCookiesAllowed" -> {
                if (value !is Boolean) throw IllegalArgumentException("thirdPartyCookiesAllowed.value must be boolean")
                value.toString()
            }
            "network.webRTCIPHandlingPolicy" -> {
                val raw = value.toString()
                if (raw !in setOf(POLICY_DEFAULT, POLICY_DEFAULT_PUBLIC_AND_PRIVATE, POLICY_DEFAULT_PUBLIC_ONLY, POLICY_DISABLE_NON_PROXIED_UDP)) {
                    throw IllegalArgumentException("Invalid WebRTC IP handling policy: $raw")
                }
                raw
            }
            else -> throw UnsupportedOperationException("Privacy setting '$settingKey' has no live browser backend")
        }
        // Apply the underlying browser policy first. If the host cannot apply it, do not persist a false success.
        applyPrivacyPolicy(settingKey, normalized)
        prefs.edit().putString(settingKey, normalized).putString("${settingKey}_controller", sender.extensionId).apply()
        eventManager?.triggerEvent("privacy.$settingKey.onChange", JSONObject().apply {
            put("value", value)
            put("levelOfControl", "controlled_by_this_extension")
            put("incognitoSpecific", false)
        })
    }

    fun clearSetting(sender: ExtensionSender, settingKey: String, details: JSONObject?) {
        verifyPrivacyPermission(sender)
        requireSupportedSetting(settingKey)
        val controllingExt = prefs.getString("${settingKey}_controller", null)
        if (controllingExt != null && controllingExt != sender.extensionId) return
        val defaultValue = getDefaultSettingValue(settingKey)
        applyPrivacyPolicy(settingKey, defaultValue)
        prefs.edit().remove(settingKey).remove("${settingKey}_controller").apply()
        val typedDefault: Any = if (settingKey == "websites.thirdPartyCookiesAllowed") {
            defaultValue.equals("true", ignoreCase = true)
        } else defaultValue
        eventManager?.triggerEvent("privacy.$settingKey.onChange", JSONObject().apply {
            put("value", typedDefault)
            put("levelOfControl", "controllable_by_this_extension")
            put("incognitoSpecific", false)
        })
    }


    fun removeExtensionSettings(extensionId: String) {
        require(extensionId.isNotBlank()) { "extensionId is required" }
        for (settingKey in supportedSettingKeys) {
            if (prefs.getString("${settingKey}_controller", null) != extensionId) continue
            applyPrivacyPolicy(settingKey, getDefaultSettingValue(settingKey))
            if (!prefs.edit().remove(settingKey).remove("${settingKey}_controller").commit()) {
                throw IllegalStateException("Unable to remove privacy setting '$settingKey' owned by $extensionId")
            }
        }
    }

    private fun requireSupportedSetting(settingKey: String) {
        if (settingKey !in supportedSettingKeys) {
            throw UnsupportedOperationException("Privacy setting '$settingKey' is not backed by a live Android browser control")
        }
    }

    var onWebRtcPolicyChanged: ((String) -> Unit)? = null

    private fun applyPrivacyPolicy(settingKey: String, value: String) {
        when (settingKey) {
            "websites.thirdPartyCookiesAllowed" -> {
                val allowThirdParty = value.equals("true", ignoreCase = true)
                val views = tabEngine?.getAllWebViews()?.values?.distinct().orEmpty()
                val apply = {
                    val manager = CookieManager.getInstance()
                    views.forEach { manager.setAcceptThirdPartyCookies(it, allowThirdParty) }
                }
                val main = android.os.Looper.getMainLooper()
                if (main != null && android.os.Looper.myLooper() != main) {
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var failure: Throwable? = null
                    android.os.Handler(main).post {
                        try { apply() } catch (t: Throwable) { failure = t } finally { latch.countDown() }
                    }
                    if (!latch.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                        throw IllegalStateException("Timed out applying third-party-cookie policy to browser WebViews")
                    }
                    failure?.let { throw IllegalStateException("Unable to apply third-party-cookie policy", it) }
                } else apply()
                thirdPartyCookiesListeners.forEach { listener ->
                    try { listener(allowThirdParty) } catch (_: Throwable) {}
                }
            }
            "network.webRTCIPHandlingPolicy" -> {
                val normalized = normalizeWebRtcIpHandlingPolicy(value)
                notifyWebRtcPolicyChanged(normalized)
            }
            else -> throw UnsupportedOperationException("Privacy setting '$settingKey' has no live browser backend")
        }
    }

    private fun notifyWebRtcPolicyChanged(normalizedPolicy: String) {
        var failure: Throwable? = null
        try { onWebRtcPolicyChanged?.invoke(normalizedPolicy) } catch (t: Throwable) { failure = t }
        webRtcPolicyListeners.forEach { listener ->
            try { listener(normalizedPolicy) } catch (t: Throwable) {
                if (failure == null) failure = t else failure?.addSuppressed(t)
            }
        }
        failure?.let { throw IllegalStateException("Unable to apply WebRTC IP handling policy", it) }
        currentWebRtcIpHandlingPolicy = normalizedPolicy
    }

    fun getWebRtcIpHandlingPolicy(): String {
        val defaultValue = getDefaultSettingValue("network.webRTCIPHandlingPolicy")
        val stored = prefs.getString("network.webRTCIPHandlingPolicy", defaultValue) ?: defaultValue
        return normalizeWebRtcIpHandlingPolicy(stored)
    }

    fun isThirdPartyCookiesAllowed(): Boolean {
        val defaultValue = getDefaultSettingValue("websites.thirdPartyCookiesAllowed")
        return prefs.getString("websites.thirdPartyCookiesAllowed", defaultValue).equals("true", ignoreCase = true)
    }

    fun isSafeBrowsingEnabled(): Boolean {
        val defaultValue = getDefaultSettingValue("services.safeBrowsingEnabled")
        return prefs.getString("services.safeBrowsingEnabled", defaultValue).equals("true", ignoreCase = true)
    }

    fun isPasswordSavingEnabled(): Boolean {
        val defaultValue = getDefaultSettingValue("services.passwordSavingEnabled")
        return prefs.getString("services.passwordSavingEnabled", defaultValue).equals("true", ignoreCase = true)
    }

    private fun getDefaultSettingValue(settingKey: String): String {
        return when (settingKey) {
            "websites.thirdPartyCookiesAllowed" -> {
                val browserDefault = runCatching {
                    !com.swift.browser.adblockrustengine.BraveAdBlockEngine.getInstance(context)
                        .shouldBlockThirdPartyCookiesForPage(null)
                }.getOrDefault(false)
                browserDefault.toString()
            }
            "network.webRTCIPHandlingPolicy" -> POLICY_DEFAULT
            else -> throw UnsupportedOperationException("Privacy setting '$settingKey' is not supported")
        }
    }

    companion object {
        val supportedSettingKeys: Set<String> = setOf(
            "websites.thirdPartyCookiesAllowed",
            "network.webRTCIPHandlingPolicy"
        )

        fun resolveThirdPartyCookiesAllowed(context: Context, browserDefault: Boolean): Boolean {
            val stored = context.getSharedPreferences("extension_privacy_settings", Context.MODE_PRIVATE)
                .getString("websites.thirdPartyCookiesAllowed", null)
            return stored?.toBooleanStrictOrNull() ?: browserDefault
        }

        const val POLICY_DEFAULT = "default"
        const val POLICY_DEFAULT_PUBLIC_AND_PRIVATE = "default_public_and_private_interfaces"
        const val POLICY_DEFAULT_PUBLIC_ONLY = "default_public_interface_only"
        const val POLICY_DISABLE_NON_PROXIED_UDP = "disable_non_proxied_udp"

        @Volatile
        var currentWebRtcIpHandlingPolicy: String = POLICY_DEFAULT
            private set

        private val webRtcPolicyListeners = java.util.concurrent.CopyOnWriteArrayList<(String) -> Unit>()
        private val thirdPartyCookiesListeners = java.util.concurrent.CopyOnWriteArrayList<(Boolean) -> Unit>()

        fun addThirdPartyCookiesListener(listener: (Boolean) -> Unit) {
            thirdPartyCookiesListeners.addIfAbsent(listener)
        }

        fun removeThirdPartyCookiesListener(listener: (Boolean) -> Unit) {
            thirdPartyCookiesListeners.remove(listener)
        }

        fun addWebRtcPolicyListener(listener: (String) -> Unit) {
            webRtcPolicyListeners.addIfAbsent(listener)
        }

        fun removeWebRtcPolicyListener(listener: (String) -> Unit) {
            webRtcPolicyListeners.remove(listener)
        }

        fun normalizeWebRtcIpHandlingPolicy(raw: String?): String {
            return when (raw?.trim()?.lowercase()) {
                POLICY_DISABLE_NON_PROXIED_UDP -> POLICY_DISABLE_NON_PROXIED_UDP
                POLICY_DEFAULT_PUBLIC_ONLY -> POLICY_DEFAULT_PUBLIC_ONLY
                POLICY_DEFAULT_PUBLIC_AND_PRIVATE -> POLICY_DEFAULT_PUBLIC_AND_PRIVATE
                else -> POLICY_DEFAULT
            }
        }
    }
}
