package com.swift.browser.extensionengine

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Swift Browser-owned adapter for Android device/media APIs:
 *   - `documentScan.scan` (explicitly reports interactive camera/scanner intent requirement)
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

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "documentScan.scan" -> throw UnsupportedOperationException(
                "DOCUMENT_SCAN_REQUIRES_ACTIVITY: Interactive camera scan UI is not active"
            )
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
