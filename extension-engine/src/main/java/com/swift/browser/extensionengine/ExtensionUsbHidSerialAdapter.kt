package com.swift.browser.extensionengine

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * Swift Browser-owned adapter for USB/HID/Serial APIs backed by Android [UsbManager]
 * and the module's native handle registry via [NativeExtensionCoreBridge]:
 *   - `usb.{getDevices, openDevice, closeDevice}`
 *   - `hid.{getDevices, connect, disconnect}`
 *   - `serial.{getDevices, getConnections, connect, disconnect}`
 */
class ExtensionUsbHidSerialAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry
) {
    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager

        return when (api) {
            "usb.getDevices" -> listUsbDevices(usb, filterClass = null)
            "usb.openDevice" -> {
                val dev = args.optJSONObject(0) ?: JSONObject()
                val key = dev.optString("deviceName", dev.optInt("device", 0).toString())
                val handle = NativeExtensionCoreBridge.hwOpenHandle(extId, "usb", key)
                    ?: throw IllegalStateException("NATIVE_HARDWARE_BRIDGE_UNAVAILABLE")
                JSONObject().apply {
                    put("handle", handle)
                    put("vendor", dev.optInt("vendorId", 0))
                    put("product", dev.optInt("productId", 0))
                }
            }
            "usb.closeDevice" -> {
                val conn = args.optJSONObject(0)
                val handle = conn?.optInt("handle", -1) ?: args.optInt(0, -1)
                NativeExtensionCoreBridge.hwCloseHandle(extId, handle) ?: false
                null
            }
            "hid.getDevices" -> listUsbDevices(usb, filterClass = UsbConstants.USB_CLASS_HID)
            "hid.connect" -> {
                val deviceId = args.optString(0, "").ifBlank { args.optInt(0, 0).toString() }
                val handle = NativeExtensionCoreBridge.hwOpenHandle(extId, "hid", deviceId)
                    ?: throw IllegalStateException("NATIVE_HARDWARE_BRIDGE_UNAVAILABLE")
                JSONObject().put("connectionId", handle)
            }
            "hid.disconnect" -> {
                val id = args.optInt(0, -1)
                NativeExtensionCoreBridge.hwCloseHandle(extId, id) ?: false
                null
            }
            "serial.getDevices" -> listUsbDevices(usb, filterClass = UsbConstants.USB_CLASS_COMM)
            "serial.getConnections" ->
                NativeExtensionCoreBridge.hwListHandles(extId, "serial") ?: JSONArray()
            "serial.connect" -> {
                val path = args.optString(0, "").trim()
                val opts = args.optJSONObject(1) ?: JSONObject()
                val bitrate = opts.optInt("bitrate", 9600).coerceIn(110, 4_000_000)
                val handle = NativeExtensionCoreBridge.hwOpenHandle(extId, "serial", path, bitrate)
                    ?: throw IllegalStateException("NATIVE_HARDWARE_BRIDGE_UNAVAILABLE")
                JSONObject().apply {
                    put("connectionId", handle)
                    put("bitrate", bitrate)
                    put("paused", false)
                    put("persistent", opts.optBoolean("persistent", false))
                    put("name", opts.optString("name", ""))
                }
            }
            "serial.disconnect" -> {
                val id = args.optInt(0, -1)
                NativeExtensionCoreBridge.hwCloseHandle(extId, id) ?: false
            }
            else -> throw UnsupportedOperationException("Unsupported usb/hid/serial API: $api")
        }
    }

    private fun listUsbDevices(usb: UsbManager?, filterClass: Int?): JSONArray {
        val out = JSONArray()
        val deviceMap = runCatching { usb?.deviceList }.getOrNull() ?: return out
        for (device in deviceMap.values) {
            if (filterClass != null && !matchesClass(device, filterClass)) continue
            out.put(JSONObject().apply {
                put("device", device.deviceId)
                put("deviceId", device.deviceId)
                put("path", device.deviceName ?: "")
                put("vendorId", device.vendorId)
                put("productId", device.productId)
                put("productName", runCatching { device.productName.orEmpty() }.getOrDefault(""))
                put("manufacturerName", runCatching { device.manufacturerName.orEmpty() }.getOrDefault(""))
            })
        }
        return out
    }

    private fun matchesClass(device: UsbDevice, targetClass: Int): Boolean {
        if (device.deviceClass == targetClass) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == targetClass) return true
        }
        return false
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "usb.getDevices" ||
                api == "usb.openDevice" ||
                api == "usb.closeDevice" ||
                api == "hid.getDevices" ||
                api == "hid.connect" ||
                api == "hid.disconnect" ||
                api == "serial.getDevices" ||
                api == "serial.getConnections" ||
                api == "serial.connect" ||
                api == "serial.disconnect"
        }
    }
}
