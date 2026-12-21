package com.swift.browser.extensionengine

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Swift Browser-owned adapter for `chrome.tabCapture.getCapturedTabs`.
 * Tracks only real active MediaProjection capture sessions (empty when none are active).
 */
class ExtensionTabCaptureAdapter(
    private val registry: ExtensionRegistry
) {
    private val activeCaptures = ConcurrentHashMap<Int, JSONObject>()

    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "tabCapture.getCapturedTabs" -> {
                val arr = JSONArray()
                activeCaptures.values.forEach { arr.put(it) }
                arr
            }
            else -> throw UnsupportedOperationException("Unsupported tabCapture API: $api")
        }
    }

    fun markCaptureState(tabId: Int, status: String, fullscreen: Boolean = false) {
        if (status == "stopped" || status == "error") {
            activeCaptures.remove(tabId)
        } else {
            activeCaptures[tabId] = JSONObject().apply {
                put("tabId", tabId)
                put("status", status)
                put("fullscreen", fullscreen)
            }
        }
    }

    companion object {
        fun canHandleApi(api: String): Boolean = api == "tabCapture.getCapturedTabs"
    }
}
