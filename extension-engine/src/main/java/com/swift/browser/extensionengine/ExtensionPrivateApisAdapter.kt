package com.swift.browser.extensionengine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Swift Browser-owned adapter for Chrome internal/private API namespaces:
 *   - `activityLogPrivate.getExtensionActivities` (real ExtensionDebuggerEngine logs)
 *   - `developerPrivate.{getExtensionsInfo, reload}` (real ExtensionRegistry + reload hook)
 *   - `metricsPrivate.{recordPercentage, recordUserAction}` (local in-memory ring buffer)
 *   - `settingsPrivate.{getAllPrefs, getPref, setPref}` (allowlisted local SharedPreferences)
 *   - `webstorePrivate.{getBrowserLogin, getStoreLogin}` (honest empty login on Android WebView)
 *   - `autofillPrivate.*` & `passwordsPrivate.*` (strictly blocked for 3rd-party extensions)
 */
class ExtensionPrivateApisAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager,
    private val onReloadRequested: ((String) -> Unit)? = null
) {
    private val prefs by lazy {
        context.getSharedPreferences("swift_ext_settings_private", Context.MODE_PRIVATE)
    }

    private val localMetrics = CopyOnWriteArrayList<JSONObject>()

    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")

        return when (api) {
            "activityLogPrivate.getExtensionActivities" -> getExtensionActivities(args.optJSONObject(0) ?: JSONObject())
            "developerPrivate.getExtensionsInfo" -> getExtensionsInfo(args.optJSONObject(0) ?: JSONObject())
            "developerPrivate.reload" -> reloadExtension(args.optString(0, "").ifBlank { extId })
            "metricsPrivate.recordPercentage" -> recordMetric("percentage", args.optString(0, ""), args.optInt(1, 0))
            "metricsPrivate.recordUserAction" -> recordMetric("action", args.optString(0, ""), 1)
            "settingsPrivate.getAllPrefs" -> getAllPrefs()
            "settingsPrivate.getPref" -> getPref(args.optString(0, ""))
            "settingsPrivate.setPref" -> setPref(extId, args.optString(0, ""), args.opt(1))
            "webstorePrivate.getBrowserLogin",
            "webstorePrivate.getStoreLogin" -> JSONObject().put("login", "")
            "autofillPrivate.getAddressList",
            "autofillPrivate.getCreditCardList" -> throw SecurityException(
                "SecurityError: autofillPrivate is restricted to built-in browser UI"
            )
            "passwordsPrivate.getSavedPasswordList",
            "passwordsPrivate.getPasswordExceptionList" -> throw SecurityException(
                "SecurityError: passwordsPrivate is restricted to built-in browser UI"
            )
            else -> throw UnsupportedOperationException("Unsupported private API: $api")
        }
    }

    private fun getExtensionActivities(filter: JSONObject): JSONObject {
        val targetExtId = filter.optString("extensionId", "").lowercase().trim()
        val apiFilter = filter.optString("apiCall", "").trim()
        val activities = JSONArray()
        for (evt in ExtensionDebuggerEngine.instance.events.value) {
            if (targetExtId.isNotEmpty() && !evt.extensionId.equals(targetExtId, ignoreCase = true)) continue
            if (apiFilter.isNotEmpty() && !evt.apiOrEventName.contains(apiFilter, ignoreCase = true)) continue
            activities.put(JSONObject().apply {
                put("extensionId", evt.extensionId)
                put("time", evt.timestamp)
                put("activityType", evt.category.lowercase())
                put("apiCall", evt.apiOrEventName)
                put("args", evt.details)
                put("count", 1)
                if (!evt.errorMessage.isNullOrBlank()) put("error", evt.errorMessage)
            })
        }
        return JSONObject().put("activities", activities)
    }

    private fun getExtensionsInfo(options: JSONObject): JSONArray {
        val out = JSONArray()
        for (ext in registry.getEnabledExtensions()) {
            out.put(JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("description", ext.description)
                put("state", "ENABLED")
                put("type", "EXTENSION")
                put("manifestVersion", ext.manifestVersion)
            })
        }
        return out
    }

    private fun reloadExtension(targetId: String): Any? {
        val cleanId = targetId.lowercase().trim()
        registry.getExtension(cleanId)
            ?: throw IllegalArgumentException("EXTENSION_NOT_FOUND: $cleanId")
        onReloadRequested?.invoke(cleanId)
        return null
    }

    private fun recordMetric(kind: String, name: String, value: Int): Any? {
        if (name.isBlank()) return null
        localMetrics.add(JSONObject().apply {
            put("kind", kind)
            put("name", name)
            put("value", value)
            put("timestamp", System.currentTimeMillis())
        })
        while (localMetrics.size > 200) {
            runCatching { localMetrics.removeAt(0) }
        }
        return null
    }

    private fun getAllPrefs(): JSONArray {
        val out = JSONArray()
        for (key in ALLOWED_SETTINGS_KEYS) {
            out.put(buildPrefObject(key))
        }
        return out
    }

    private fun getPref(key: String): JSONObject {
        if (key !in ALLOWED_SETTINGS_KEYS) {
            throw SecurityException("SecurityError: Preference '$key' is not exposed to extensions")
        }
        return buildPrefObject(key)
    }

    private fun setPref(extId: String, key: String, value: Any?): Boolean {
        if (key !in ALLOWED_SETTINGS_KEYS) {
            throw SecurityException("SecurityError: Preference '$key' cannot be modified by extensions")
        }
        prefs.edit().putString(key, value?.toString() ?: "").apply()
        val updated = JSONArray().put(buildPrefObject(key))
        eventManager.triggerEventForExtension(
            extId,
            "settingsPrivate.onPrefsChanged",
            JSONObject().put("prefs", updated)
        )
        return true
    }

    private fun buildPrefObject(key: String): JSONObject = JSONObject().apply {
        put("key", key)
        put("type", "STRING")
        put("value", prefs.getString(key, "") ?: "")
    }

    companion object {
        val ALLOWED_SETTINGS_KEYS = setOf(
            "intl.accept_languages",
            "homepage",
            "enable_do_not_track",
            "search.suggest_enabled",
            "browser.show_home_button"
        )

        fun canHandleApi(api: String): Boolean {
            return api == "activityLogPrivate.getExtensionActivities" ||
                api == "developerPrivate.getExtensionsInfo" ||
                api == "developerPrivate.reload" ||
                api == "metricsPrivate.recordPercentage" ||
                api == "metricsPrivate.recordUserAction" ||
                api == "settingsPrivate.getAllPrefs" ||
                api == "settingsPrivate.getPref" ||
                api == "settingsPrivate.setPref" ||
                api == "webstorePrivate.getBrowserLogin" ||
                api == "webstorePrivate.getStoreLogin" ||
                api == "autofillPrivate.getAddressList" ||
                api == "autofillPrivate.getCreditCardList" ||
                api == "passwordsPrivate.getSavedPasswordList" ||
                api == "passwordsPrivate.getPasswordExceptionList"
        }
    }
}
