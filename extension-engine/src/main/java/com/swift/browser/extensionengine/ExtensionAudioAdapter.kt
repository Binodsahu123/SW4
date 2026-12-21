package com.swift.browser.extensionengine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Swift Browser-owned adapter for `chrome.audio.*` using Android [AudioManager].
 */
class ExtensionAudioAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry
) {
    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: throw IllegalStateException("AUDIO_SERVICE_UNAVAILABLE")

        return when (api) {
            "audio.getDevices" -> getDevices(am, args.optJSONObject(0))
            "audio.getMute" -> {
                val streamType = args.optString(0, "INPUT").uppercase()
                if (streamType == "OUTPUT") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.isStreamMute(AudioManager.STREAM_MUSIC)
                    else am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
                } else {
                    am.isMicrophoneMute
                }
            }
            "audio.setMute" -> {
                val streamType = args.optString(0, "INPUT").uppercase()
                val isMuted = args.optBoolean(1, false)
                runCatching {
                    if (streamType == "OUTPUT") {
                        val dir = if (isMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
                    } else {
                        am.isMicrophoneMute = isMuted
                    }
                }.onFailure {
                    throw SecurityException("AUDIO_PERMISSION_DENIED: ${it.message}")
                }
                null
            }
            "audio.setActiveDevices" -> {
                // Best-effort speakerphone / communication device routing on API 31+
                val ids = args.optJSONObject(0) ?: JSONObject()
                val outputIds = ids.optJSONArray("output")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && outputIds != null && outputIds.length() > 0) {
                    val targetId = outputIds.optString(0, "").toIntOrNull()
                    if (targetId != null) {
                        val match = am.availableCommunicationDevices.firstOrNull { it.id == targetId }
                        if (match != null) runCatching { am.setCommunicationDevice(match) }
                    }
                }
                null
            }
            else -> throw UnsupportedOperationException("Unsupported audio API: $api")
        }
    }

    private fun getDevices(am: AudioManager, filter: JSONObject?): JSONArray {
        val out = JSONArray()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return out
        val wantInput = filter?.optBoolean("input", true) ?: true
        val wantOutput = filter?.optBoolean("output", true) ?: true
        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_ALL) }.getOrDefault(emptyArray())
        for (d in devices) {
            val isInput = d.isSource
            if (isInput && !wantInput) continue
            if (!isInput && !wantOutput) continue
            out.put(JSONObject().apply {
                put("id", d.id.toString())
                put("streamType", if (isInput) "INPUT" else "OUTPUT")
                put("deviceType", mapAudioDeviceType(d.type))
                put("displayName", d.productName?.toString().orEmpty().ifBlank { mapAudioDeviceType(d.type) })
                put("deviceName", d.productName?.toString().orEmpty())
                put("isActive", true)
                put("level", 100)
            })
        }
        return out
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "audio.getDevices" ||
                api == "audio.getMute" ||
                api == "audio.setActiveDevices" ||
                api == "audio.setMute"
        }

        fun mapAudioDeviceType(type: Int): String = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "INTERNAL_SPEAKER"
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "INTERNAL_MIC"
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "HEADPHONE"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BLUETOOTH"
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            else -> "OTHER"
        }
    }
}
