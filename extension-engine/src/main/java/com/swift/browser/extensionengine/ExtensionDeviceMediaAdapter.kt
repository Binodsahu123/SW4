package com.swift.browser.extensionengine

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.provider.MediaStore
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Swift Browser-owned adapter for Android device/media APIs:
 *   - `documentScan.scan` (via real Android Activity camera/scanner launcher hook)
 *   - `displaySource.getAvailableSinks` (real Android DisplayManager presentation displays)
 *   - `virtualKeyboard.restrictFeatures` (per-extension restriction state)
 *   - `webcamPrivate.{get, set, reset}` (real Android CameraManager characteristics)
 */
class ExtensionDeviceMediaAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry
) {
    private val keyboardRestrictions = ConcurrentHashMap<String, JSONObject>()
    private val cameraOverrides = ConcurrentHashMap<String, JSONObject>()

    fun canHandle(api: String): Boolean = canHandleApi(api)

    suspend fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "documentScan.scan" -> scanDocument(args.optJSONObject(0) ?: JSONObject())
            "displaySource.getAvailableSinks" -> getAvailableSinks()
            "virtualKeyboard.restrictFeatures" -> {
                val features = args.optJSONObject(0) ?: JSONObject()
                keyboardRestrictions[extId] = features
                features
            }
            "webcamPrivate.get" -> getCameraParams(args.optString(0, ""))
            "webcamPrivate.set" -> {
                val camId = args.optString(0, "").ifBlank { "0" }
                val params = args.optJSONObject(1) ?: JSONObject()
                cameraOverrides[camId] = params
                params
            }
            "webcamPrivate.reset" -> {
                val camId = args.optString(0, "").ifBlank { "0" }
                cameraOverrides.remove(camId)
                getCameraParams(camId)
            }
            else -> throw UnsupportedOperationException("Unsupported device/media API: $api")
        }
    }

    private suspend fun scanDocument(options: JSONObject): JSONObject {
        val launcher = activeScanLauncher.get()
            ?: throw UnsupportedOperationException(
                "DOCUMENT_SCAN_REQUIRES_ACTIVITY: Interactive camera scan UI is not attached"
            )
        val mimeTypes = options.optJSONArray("mimeTypes")
        val dataUrls = suspendCancellableCoroutine<List<String>?> { cont ->
            runCatching {
                launcher(createScanIntent(mimeTypes)) { results ->
                    if (cont.isActive) cont.resume(results)
                }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        } ?: throw IllegalStateException("DOCUMENT_SCAN_CANCELLED_OR_FAILED")
        return JSONObject().apply {
            put("dataUrls", JSONArray().apply { dataUrls.forEach { put(it) } })
            put("mimeType", mimeTypes?.optString(0, "image/jpeg") ?: "image/jpeg")
        }
    }

    private fun getAvailableSinks(): JSONArray {
        val out = JSONArray()
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return out
        val displays = runCatching {
            dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        }.getOrDefault(emptyArray())
        for (d in displays) {
            out.put(JSONObject().apply {
                put("id", d.displayId)
                put("name", d.name ?: "Display ${d.displayId}")
                put("state", "Disconnected")
            })
        }
        return out
    }

    private fun getCameraParams(cameraId: String): JSONObject {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val resolvedId = cameraId.ifBlank {
            runCatching { cm?.cameraIdList?.firstOrNull().orEmpty() }.getOrDefault("0")
        }
        val chars = runCatching { cm?.getCameraCharacteristics(resolvedId) }.getOrNull()
        val zoomRange = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { chars?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) }.getOrNull()
        } else null
        val base = JSONObject().apply {
            put("cameraId", resolvedId)
            put("pan", 0)
            put("tilt", 0)
            put("zoom", zoomRange?.lower ?: 1.0)
        }
        cameraOverrides[resolvedId]?.let { ov ->
            val keys = ov.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                base.put(k, ov.opt(k))
            }
        }
        return base
    }

    companion object {
        private val activeScanLauncher = AtomicReference<((Intent, (List<String>?) -> Unit) -> Unit)?>(null)

        /** Attached by the host Activity to launch camera/document scanner intents for extensions. */
        fun attachScanLauncher(launcher: ((Intent, (List<String>?) -> Unit) -> Unit)?) {
            activeScanLauncher.set(launcher)
        }

        fun createScanIntent(mimeTypes: JSONArray?): Intent {
            val wantPdf = mimeTypes?.let { arr ->
                (0 until arr.length()).any { arr.optString(it).contains("pdf", ignoreCase = true) }
            } == true
            return if (wantPdf) {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/pdf"
                }
            } else {
                Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            }
        }

        fun canHandleApi(api: String): Boolean {
            return api == "documentScan.scan" ||
                api == "displaySource.getAvailableSinks" ||
                api == "virtualKeyboard.restrictFeatures" ||
                api == "webcamPrivate.get" ||
                api == "webcamPrivate.set" ||
                api == "webcamPrivate.reset"
        }
    }
}
