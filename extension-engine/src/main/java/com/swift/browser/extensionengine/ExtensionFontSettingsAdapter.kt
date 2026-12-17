package com.swift.browser.extensionengine

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import com.swift.browser.tabengine.api.TabEngineApi

/**
 * Real implementation of Chrome `chrome.fontSettings` API backed by persistent
 * Android/WebView font preferences and system font family catalog.
 */
class ExtensionFontSettingsAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager? = null,
    private val tabEngine: TabEngineApi? = null
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(ExtensionFontSettingsRuntime.PREFERENCES, Context.MODE_PRIVATE)
    }

    private fun verifyPermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found")
        if (!registry.isExtensionEnabled(sender.extensionId)) {
            throw SecurityException("SecurityError: Extension ${sender.extensionId} is disabled")
        }
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "fontSettings")) {
            throw SecurityException("SecurityError: Extension does not have 'fontSettings' permission")
        }
    }

    private fun normalizeFamily(genericFamily: String): String = when (genericFamily.trim().lowercase()) {
        "standard" -> "standard"
        "serif" -> "serif"
        "sansserif", "sans-serif" -> "sansserif"
        "fixed", "monospace" -> "fixed"
        "cursive" -> "cursive"
        "fantasy" -> "fantasy"
        else -> throw IllegalArgumentException("FONT_SETTINGS_UNSUPPORTED_GENERIC_FAMILY: $genericFamily")
    }

    private fun fontKey(genericFamily: String, script: String?): String {
        if (!script.isNullOrBlank() && !script.equals("Zyyy", ignoreCase = true)) {
            throw UnsupportedOperationException("FONT_SETTINGS_SCRIPT_UNSUPPORTED: Android WebView exposes global font-family settings, not per-script font mapping")
        }
        return ExtensionFontSettingsRuntime.fontKey(normalizeFamily(genericFamily))
    }

    private fun defaultFontIdForFamily(genericFamily: String): String = when (normalizeFamily(genericFamily)) {
        "serif" -> "serif"
        "fixed" -> "monospace"
        "cursive" -> "cursive"
        "fantasy" -> "fantasy"
        else -> "sans-serif"
    }

    private fun applyRuntimeSettings() {
        ExtensionFontSettingsRuntime.applyToExistingWebViews(context, tabEngine)
    }

    private fun persistOrThrow(editor: SharedPreferences.Editor) {
        if (!editor.commit()) throw IllegalStateException("FONT_SETTINGS_PERSIST_FAILED")
        applyRuntimeSettings()
    }

    fun getFont(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val family = details.optString("genericFamily", "standard")
        val script = details.optString("script", "").takeIf { it.isNotBlank() }
        val key = fontKey(family, script)
        val fontId = prefs.getString(key, null) ?: defaultFontIdForFamily(family)
        val owner = prefs.getString("${key}_owner", null)
        val level = when {
            owner == null -> "controllable_by_this_extension"
            owner.equals(sender.extensionId, ignoreCase = true) -> "controlled_by_this_extension"
            else -> "controlled_by_other_extensions"
        }
        return JSONObject().apply {
            put("fontId", fontId)
            put("levelOfControl", level)
        }
    }

    fun setFont(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val family = details.optString("genericFamily", "standard")
        val script = details.optString("script", "").takeIf { it.isNotBlank() }
        val fontId = details.optString("fontId", "").trim()
        if (fontId.isBlank()) throw IllegalArgumentException("fontId is required")
        if (!ExtensionFontSettingsRuntime.isFontFamilyInstalled(fontId)) {
            throw IllegalArgumentException("FONT_SETTINGS_FONT_NOT_INSTALLED: $fontId")
        }
        val key = fontKey(family, script)
        persistOrThrow(
            prefs.edit()
                .putString(key, fontId)
                .putString("${key}_owner", sender.extensionId)
        )
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onFontChanged",
            JSONObject().apply {
                put("fontId", fontId)
                put("genericFamily", family)
                if (script != null) put("script", script)
                put("levelOfControl", "controlled_by_this_extension")
            }
        )
        return JSONObject().put("status", "success")
    }

    fun clearFont(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val family = details.optString("genericFamily", "standard")
        val script = details.optString("script", "").takeIf { it.isNotBlank() }
        val key = fontKey(family, script)
        persistOrThrow(prefs.edit().remove(key).remove("${key}_owner"))
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onFontChanged",
            JSONObject().apply {
                put("fontId", defaultFontIdForFamily(family))
                put("genericFamily", family)
                if (script != null) put("script", script)
                put("levelOfControl", "controllable_by_this_extension")
            }
        )
        return JSONObject().put("status", "success")
    }

    fun getFontList(sender: ExtensionSender): JSONArray {
        verifyPermission(sender)
        val fonts = ExtensionFontSettingsRuntime.availableFontFamilies()
        if (fonts.isEmpty()) throw IllegalStateException("FONT_SETTINGS_SYSTEM_FONT_CATALOG_UNAVAILABLE")
        return JSONArray().apply {
            fonts.forEach { font ->
                put(JSONObject().put("fontId", font).put("displayName", font))
            }
        }
    }

    fun getDefaultFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        val size = prefs.getInt("default_font_size", 16)
        val owner = prefs.getString("default_font_size_owner", null)
        return JSONObject().apply {
            put("pixelSize", size)
            put(
                "levelOfControl",
                when {
                    owner == null -> "controllable_by_this_extension"
                    owner.equals(sender.extensionId, ignoreCase = true) -> "controlled_by_this_extension"
                    else -> "controlled_by_other_extensions"
                }
            )
        }
    }

    fun setDefaultFontSize(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val pixelSize = details.optInt("pixelSize", 16).coerceIn(6, 72)
        persistOrThrow(
            prefs.edit()
                .putInt("default_font_size", pixelSize)
                .putString("default_font_size_owner", sender.extensionId)
        )
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onDefaultFontSizeChanged",
            JSONObject().put("pixelSize", pixelSize).put("levelOfControl", "controlled_by_this_extension")
        )
        return JSONObject().put("status", "success")
    }

    fun clearDefaultFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        persistOrThrow(prefs.edit().remove("default_font_size").remove("default_font_size_owner"))
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onDefaultFontSizeChanged",
            JSONObject().put("pixelSize", 16).put("levelOfControl", "controllable_by_this_extension")
        )
        return JSONObject().put("status", "success")
    }

    fun getDefaultFixedFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        val size = prefs.getInt("default_fixed_font_size", 13)
        val owner = prefs.getString("default_fixed_font_size_owner", null)
        return JSONObject().apply {
            put("pixelSize", size)
            put(
                "levelOfControl",
                when {
                    owner == null -> "controllable_by_this_extension"
                    owner.equals(sender.extensionId, ignoreCase = true) -> "controlled_by_this_extension"
                    else -> "controlled_by_other_extensions"
                }
            )
        }
    }

    fun setDefaultFixedFontSize(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val pixelSize = details.optInt("pixelSize", 13).coerceIn(6, 72)
        persistOrThrow(
            prefs.edit()
                .putInt("default_fixed_font_size", pixelSize)
                .putString("default_fixed_font_size_owner", sender.extensionId)
        )
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onDefaultFixedFontSizeChanged",
            JSONObject().put("pixelSize", pixelSize).put("levelOfControl", "controlled_by_this_extension")
        )
        return JSONObject().put("status", "success")
    }

    fun clearDefaultFixedFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        persistOrThrow(prefs.edit().remove("default_fixed_font_size").remove("default_fixed_font_size_owner"))
        return JSONObject().put("status", "success")
    }

    fun getMinimumFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        val size = prefs.getInt("minimum_font_size", 8)
        val owner = prefs.getString("minimum_font_size_owner", null)
        return JSONObject().apply {
            put("pixelSize", size)
            put(
                "levelOfControl",
                when {
                    owner == null -> "controllable_by_this_extension"
                    owner.equals(sender.extensionId, ignoreCase = true) -> "controlled_by_this_extension"
                    else -> "controlled_by_other_extensions"
                }
            )
        }
    }

    fun setMinimumFontSize(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyPermission(sender)
        val pixelSize = details.optInt("pixelSize", 8).coerceIn(0, 72)
        persistOrThrow(
            prefs.edit()
                .putInt("minimum_font_size", pixelSize)
                .putString("minimum_font_size_owner", sender.extensionId)
        )
        eventManager?.triggerEventForExtension(
            sender.extensionId,
            "fontSettings.onMinimumFontSizeChanged",
            JSONObject().put("pixelSize", pixelSize).put("levelOfControl", "controlled_by_this_extension")
        )
        return JSONObject().put("status", "success")
    }

    fun clearMinimumFontSize(sender: ExtensionSender): JSONObject {
        verifyPermission(sender)
        persistOrThrow(prefs.edit().remove("minimum_font_size").remove("minimum_font_size_owner"))
        return JSONObject().put("status", "success")
    }
}
