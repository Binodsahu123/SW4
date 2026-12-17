package com.swift.browser.extensionengine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Chrome `chrome.desktopCapture` API adapter (`chooseDesktopMedia` / `cancelChooseDesktopMedia`).
 * Connects extension desktop/tab capture requests to Android's MediaProjection / tab capture pipeline.
 */
class ExtensionDesktopCaptureAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry
) {
    data class DesktopCaptureRequestRecord(
        val requestId: Int,
        val extensionId: String,
        val sources: List<String>,
        val targetTabId: String?,
        val streamId: String,
        val createdAt: Long = System.currentTimeMillis()
    )

    companion object {
        private val nextRequestId = java.util.concurrent.atomic.AtomicInteger(1000)
        private val activeRequests = ConcurrentHashMap<Int, DesktopCaptureRequestRecord>()

        fun getActiveRequest(requestId: Int): DesktopCaptureRequestRecord? = activeRequests[requestId]
    }

    private fun verifyDesktopCapturePermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found")
        if (!registry.isExtensionEnabled(sender.extensionId)) {
            throw SecurityException("SecurityError: Extension ${sender.extensionId} is disabled")
        }
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "desktopCapture")) {
            throw SecurityException("SecurityError: Extension does not have 'desktopCapture' permission")
        }
    }

    fun chooseDesktopMedia(sender: ExtensionSender, sourcesArr: JSONArray?, targetTabObj: JSONObject?): JSONObject {
        verifyDesktopCapturePermission(sender)
        throw UnsupportedOperationException(
            "DESKTOP_CAPTURE_UNSUPPORTED: Android WebView host has no connected MediaProjection consent/capture pipeline; no synthetic streamId is created"
        )
    }

    fun cancelChooseDesktopMedia(sender: ExtensionSender, desktopMediaRequestId: Int): JSONObject {
        verifyDesktopCapturePermission(sender)
        throw UnsupportedOperationException(
            "DESKTOP_CAPTURE_UNSUPPORTED: no real desktop-capture request exists to cancel"
        )
    }

}
