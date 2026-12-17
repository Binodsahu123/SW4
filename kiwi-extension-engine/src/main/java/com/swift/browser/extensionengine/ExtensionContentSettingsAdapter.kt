package com.swift.browser.extensionengine

import android.content.Context
import android.content.SharedPreferences
import android.webkit.WebView
import com.swift.browser.permissionengine.ExtensionHostPatternMatcher
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.WeakHashMap

/**
 * Android-WebView-backed implementation of the contentSettings subset that the host can
 * enforce per origin. Unsupported Chromium content types are rejected rather than persisted
 * as preferences that the browser cannot actually enforce.
 */
class ExtensionContentSettingsAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager? = null
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("extension_content_settings", Context.MODE_PRIVATE)
    }

    var onContentSettingsChanged: ((contentType: String, pattern: String?, setting: String?) -> Unit)? = null
    private data class WebViewDefaults(
        val javaScriptEnabled: Boolean,
        val loadsImagesAutomatically: Boolean,
        val javaScriptCanOpenWindowsAutomatically: Boolean
    )
    private val webViewDefaults = WeakHashMap<WebView, WebViewDefaults>()

    private fun verifyContentSettingsPermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found.")
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "contentSettings")) {
            throw SecurityException("SecurityError: Extension does not have 'contentSettings' permission.")
        }
    }

    fun getSetting(sender: ExtensionSender, contentType: String, details: JSONObject): JSONObject {
        verifyContentSettingsPermission(sender)
        val normalizedType = requireSupportedContentType(contentType)
        val primaryUrl = details.optString("primaryUrl", "*")
        if (primaryUrl.isNotBlank() && primaryUrl != "*" && primaryUrl != "<all_urls>" &&
            !android.webkit.URLUtil.isValidUrl(primaryUrl)) {
            throw IllegalArgumentException("Invalid primaryUrl for contentSettings.$normalizedType.get")
        }
        return JSONObject().put("setting", getContentSetting(normalizedType, primaryUrl))
    }

    /**
     * Returns the exact extension-owned rule for a URL. Browser defaults are not persisted here.
     */
    fun getExplicitSettingOrNull(contentType: String, url: String): String? {
        val normalizedType = requireSupportedContentType(contentType)
        data class Candidate(val value: String, val installedAt: Long, val extensionId: String, val patternLength: Int)
        val candidates = mutableListOf<Candidate>()
        val activeExtensions = registry.getAllActiveExtensions().associateBy { it.id }
        for (extension in activeExtensions.values) {
            val registered = registry.getRegisteredInfo(extension.id) ?: continue
            val prefix = rulePrefix(extension.id, normalizedType)
            for ((key, rawValue) in prefs.all) {
                if (!key.startsWith(prefix)) continue
                val pattern = key.removePrefix(prefix)
                val value = rawValue?.toString()?.trim()?.lowercase() ?: continue
                if (value !in valuesForType(normalizedType)) continue
                if (pattern == "*" || pattern == "<all_urls>" || matchesPattern(url, pattern)) {
                    candidates += Candidate(value, registered.installedTimestamp, extension.id, pattern.length)
                }
            }
        }
        return candidates.maxWithOrNull(
            compareBy<Candidate> { it.installedAt }.thenBy { it.extensionId }.thenBy { it.patternLength }
        )?.value
    }

    private fun rulePrefix(extensionId: String, contentType: String): String =
        "extension:$extensionId:$contentType:"

    private fun valuesForType(contentType: String): Set<String> = when (contentType) {
        "javascript", "images", "popups" -> setOf("allow", "block")
        "location", "microphone", "camera" -> setOf("allow", "block", "ask")
        else -> emptySet()
    }

    fun getContentSetting(contentType: String, url: String): String {
        val normalizedType = requireSupportedContentType(contentType)
        val defaultValue = if (normalizedType == "popups") "block" else "allow"
        return getExplicitSettingOrNull(normalizedType, url) ?: defaultValue
    }

    fun isContentAllowed(contentType: String, url: String): Boolean {
        val setting = getContentSetting(contentType, url)
        return setting.equals("allow", ignoreCase = true) || setting.equals("session_only", ignoreCase = true)
    }

    /** Applies the supported per-origin settings to the real Android WebView. */
    fun applySettingsToWebView(webView: WebView, url: String) {
        if (url.isBlank()) return
        val settings = webView.settings
        val defaults = synchronized(webViewDefaults) {
            webViewDefaults.getOrPut(webView) {
                WebViewDefaults(
                    javaScriptEnabled = settings.javaScriptEnabled,
                    loadsImagesAutomatically = settings.loadsImagesAutomatically,
                    javaScriptCanOpenWindowsAutomatically = settings.javaScriptCanOpenWindowsAutomatically
                )
            }
        }
        settings.javaScriptEnabled = getExplicitSettingOrNull("javascript", url)?.let {
            it.equals("allow", ignoreCase = true)
        } ?: defaults.javaScriptEnabled
        settings.loadsImagesAutomatically = getExplicitSettingOrNull("images", url)?.let {
            it.equals("allow", ignoreCase = true)
        } ?: defaults.loadsImagesAutomatically
        settings.javaScriptCanOpenWindowsAutomatically = getExplicitSettingOrNull("popups", url)?.let {
            it.equals("allow", ignoreCase = true)
        } ?: defaults.javaScriptCanOpenWindowsAutomatically
        // location/camera/microphone are enforced in WebChromeClient permission callbacks.
        // cookies are intentionally not advertised: Android's accept-cookie control is not
        // equivalent to Chrome's per-origin contentSettings contract.
    }

    private fun requireSupportedContentType(contentType: String): String {
        val normalized = contentType.trim().lowercase()
        if (normalized !in supportedContentTypes) {
            throw UnsupportedOperationException(
                "contentSettings.$normalized has no per-origin Android WebView enforcement backend"
            )
        }
        return normalized
    }

    private fun validatePattern(pattern: String, field: String) {
        if (pattern == "*" || pattern == "<all_urls>") return
        val normalized = normalizeContentPattern(pattern)
        if (!ExtensionHostPatternMatcher.isValidPattern(normalized)) {
            throw IllegalArgumentException("Invalid $field match pattern: $pattern")
        }
    }

    private fun normalizeContentPattern(pattern: String): String = when {
        pattern.startsWith("[*.]") && !pattern.contains("://") -> "*://*.${pattern.removePrefix("[*.]")}/*"
        !pattern.contains("://") && pattern != "*" && pattern != "<all_urls>" -> "*://$pattern/*"
        else -> pattern
    }

    private fun matchesPattern(url: String, pattern: String): Boolean {
        val cleanPattern = pattern.trim()
        if (cleanPattern == "*" || cleanPattern == "<all_urls>") return true
        if (url == cleanPattern) return true
        val normalizedPattern = normalizeContentPattern(cleanPattern)
        if (ExtensionHostPatternMatcher.isValidPattern(normalizedPattern)) {
            return ExtensionHostPatternMatcher.matches(normalizedPattern, url)
        }
        return false
    }

    fun setSetting(sender: ExtensionSender, contentType: String, details: JSONObject) {
        verifyContentSettingsPermission(sender)
        val normalizedType = requireSupportedContentType(contentType)
        val primaryPattern = details.optString("primaryPattern", "*").trim().ifBlank { "*" }
        validatePattern(primaryPattern, "primaryPattern")
        val secondaryPattern = details.optString("secondaryPattern", "<all_urls>").trim().ifBlank { "<all_urls>" }
        if (secondaryPattern != "<all_urls>" && secondaryPattern != "*") {
            throw UnsupportedOperationException("contentSettings secondaryPattern is not implemented by the Android WebView host")
        }
        val scope = details.optString("scope", "regular")
        if (!scope.equals("regular", ignoreCase = true)) {
            throw UnsupportedOperationException("Incognito contentSettings scope is not implemented")
        }
        val setting = details.optString("setting", "").trim().lowercase()
        val allowedValues = valuesForType(normalizedType)
        if (setting !in allowedValues) {
            throw IllegalArgumentException("Invalid setting '$setting' for contentSettings.$normalizedType; expected ${allowedValues.sorted()}")
        }
        val key = "${rulePrefix(sender.extensionId, normalizedType)}$primaryPattern"
        val hadPrevious = prefs.contains(key)
        val previous = prefs.getString(key, null)
        if (!prefs.edit().putString(key, setting).commit()) {
            throw IllegalStateException("Unable to persist contentSettings.$normalizedType rule")
        }
        try {
            notifySettingsChanged(normalizedType, primaryPattern, setting)
        } catch (failure: Throwable) {
            val rollback = prefs.edit()
            if (hadPrevious) rollback.putString(key, previous) else rollback.remove(key)
            if (!rollback.commit()) failure.addSuppressed(IllegalStateException("Unable to roll back contentSettings rule"))
            throw failure
        }
    }

    fun clearSetting(sender: ExtensionSender, contentType: String, details: JSONObject?) {
        verifyContentSettingsPermission(sender)
        val normalizedType = requireSupportedContentType(contentType)
        val primaryPattern = details?.optString("primaryPattern", null)?.takeIf { it.isNotBlank() }
        if (primaryPattern != null) {
            validatePattern(primaryPattern, "primaryPattern")
            val key = "${rulePrefix(sender.extensionId, normalizedType)}$primaryPattern"
            val previous = prefs.getString(key, null)
            if (!prefs.edit().remove(key).commit()) throw IllegalStateException("Unable to clear contentSettings rule")
            try {
                notifySettingsChanged(normalizedType, primaryPattern, null)
            } catch (failure: Throwable) {
                if (previous != null && !prefs.edit().putString(key, previous).commit()) {
                    failure.addSuppressed(IllegalStateException("Unable to restore contentSettings rule after apply failure"))
                }
                throw failure
            }
            return
        } else {
            val prefix = rulePrefix(sender.extensionId, normalizedType)
            val previous = prefs.all.filterKeys { it.startsWith(prefix) }
            val editor = prefs.edit()
            previous.keys.forEach(editor::remove)
            if (!editor.commit()) throw IllegalStateException("Unable to clear contentSettings rules")
            try {
                notifySettingsChanged(normalizedType, null, null)
            } catch (failure: Throwable) {
                val rollback = prefs.edit()
                previous.forEach { (key, value) -> if (value is String) rollback.putString(key, value) }
                if (!rollback.commit()) failure.addSuppressed(IllegalStateException("Unable to restore contentSettings rules after apply failure"))
                throw failure
            }
        }
    }


    fun removeExtensionRules(extensionId: String) {
        require(extensionId.isNotBlank()) { "extensionId is required" }
        val prefix = "extension:$extensionId:"
        val keys = prefs.all.keys.filter { it.startsWith(prefix) }
        if (keys.isEmpty()) return
        val editor = prefs.edit()
        keys.forEach(editor::remove)
        if (!editor.commit()) throw IllegalStateException("Unable to remove contentSettings rules for extension $extensionId")
        supportedContentTypes.forEach { type -> notifySettingsChanged(type, null, null) }
    }

    private fun notifySettingsChanged(contentType: String, pattern: String?, setting: String?) {
        onContentSettingsChanged?.invoke(contentType, pattern, setting)
        changeListeners.forEach { it(contentType, pattern, setting) }
        eventManager?.triggerEvent("contentSettings.$contentType.onChange", JSONObject().apply {
            if (pattern != null) put("primaryPattern", pattern)
            if (setting != null) put("setting", setting)
        })
    }

    fun getResourceIdentifiers(sender: ExtensionSender, contentType: String): JSONArray {
        verifyContentSettingsPermission(sender)
        requireSupportedContentType(contentType)
        throw UnsupportedOperationException("contentSettings.getResourceIdentifiers is not implemented by the Android WebView host")
    }

    companion object {
        val supportedContentTypes: Set<String> = setOf(
            "javascript", "images", "popups", "location", "microphone", "camera"
        )

        private val changeListeners = CopyOnWriteArrayList<(String, String?, String?) -> Unit>()

        fun addContentSettingsChangeListener(listener: (contentType: String, pattern: String?, setting: String?) -> Unit) {
            changeListeners.addIfAbsent(listener)
        }

        fun removeContentSettingsChangeListener(listener: (contentType: String, pattern: String?, setting: String?) -> Unit) {
            changeListeners.remove(listener)
        }
    }
}
