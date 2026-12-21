package com.swift.browser.extensionengine

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Swift Browser-owned adapter for `chrome.tabCapture.*`.
 * Tracks real Android [MediaProjection] capture sessions and exposes host hooks for
 * launching the system screen-capture consent dialog.
 */
class ExtensionTabCaptureAdapter(
    private val registry: ExtensionRegistry
) {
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
        updateCaptureState(tabId, status, fullscreen)
    }

    companion object {
        private val activeCaptures = ConcurrentHashMap<Int, JSONObject>()
        private val activeProjections = ConcurrentHashMap<Int, MediaProjection>()

        fun canHandleApi(api: String): Boolean = api == "tabCapture.getCapturedTabs"

        /** Creates the system Android MediaProjection consent Intent for the host Activity. */
        fun createScreenCaptureIntent(context: Context): Intent? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return null
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return null
            return mpm.createScreenCaptureIntent()
        }

        /** Binds a user-approved MediaProjection result to a specific tabId. */
        fun attachProjectionResult(
            context: Context,
            tabId: Int,
            resultCode: Int,
            data: Intent
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return false
            val projection = runCatching { mpm.getMediaProjection(resultCode, data) }.getOrNull() ?: return false
            activeProjections.put(tabId, projection)?.let { old -> runCatching { old.stop() } }
            updateCaptureState(tabId, "active", false)
            return true
        }

        fun stopCapture(tabId: Int) {
            activeProjections.remove(tabId)?.let { proj -> runCatching { proj.stop() } }
            activeCaptures.remove(tabId)
        }

        fun updateCaptureState(tabId: Int, status: String, fullscreen: Boolean = false) {
            if (status == "stopped" || status == "error") {
                activeProjections.remove(tabId)?.let { proj -> runCatching { proj.stop() } }
                activeCaptures.remove(tabId)
            } else {
                activeCaptures[tabId] = JSONObject().apply {
                    put("tabId", tabId)
                    put("status", status)
                    put("fullscreen", fullscreen)
                }
            }
        }
    }
}
