package com.swift.browser.extensionengine

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * Swift Browser-owned adapter for:
 *   - `bluetooth.{getAdapterState, getDevices, startDiscovery, stopDiscovery}`
 *   - `bluetoothLowEnergy.{connect, disconnect, getServices}`
 *   - `bluetoothSocket.{create, close, getSockets}`
 *
 * Uses Android [BluetoothManager] and the module's native handle registry via
 * [NativeExtensionCoreBridge]. Runtime permission denials return clean SecurityExceptions.
 */
class ExtensionBluetoothAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry
) {
    fun canHandle(api: String): Boolean = canHandleApi(api)

    @SuppressLint("MissingPermission")
    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = runCatching { bm?.adapter }.getOrNull()

        return when (api) {
            "bluetooth.getAdapterState" -> JSONObject().apply {
                put("available", adapter != null)
                put("powered", runCatching { adapter?.isEnabled == true }.getOrDefault(false))
                put("discovering", runCatching { adapter?.isDiscovering == true }.getOrDefault(false))
                put("address", "")
                put("name", runCatching { adapter?.name.orEmpty() }.getOrDefault("Android"))
            }
            "bluetooth.getDevices" -> {
                val out = JSONArray()
                val bonded = runCatching { adapter?.bondedDevices }.getOrElse {
                    throw SecurityException("BLUETOOTH_CONNECT permission required")
                }
                bonded?.forEach { dev ->
                    out.put(JSONObject().apply {
                        put("address", dev.address ?: "")
                        put("name", runCatching { dev.name.orEmpty() }.getOrDefault(""))
                        put("paired", true)
                        put("connected", false)
                    })
                }
                out
            }
            "bluetooth.startDiscovery" -> {
                if (adapter == null) throw IllegalStateException("BLUETOOTH_UNAVAILABLE")
                runCatching { adapter.startDiscovery() }.onFailure {
                    throw SecurityException("BLUETOOTH_SCAN permission required")
                }
                null
            }
            "bluetooth.stopDiscovery" -> {
                if (adapter != null) runCatching { adapter.cancelDiscovery() }
                null
            }
            "bluetoothLowEnergy.connect" -> {
                val address = args.optString(0, "").trim()
                if (address.isEmpty()) throw IllegalArgumentException("bluetoothLowEnergy.connect requires deviceAddress")
                val handle = NativeExtensionCoreBridge.hwOpenHandle(extId, "ble_gatt", address)
                    ?: throw IllegalStateException("NATIVE_HARDWARE_BRIDGE_UNAVAILABLE")
                JSONObject().put("handleId", handle).put("deviceAddress", address)
            }
            "bluetoothLowEnergy.disconnect" -> {
                val handleId = args.optInt(0, -1)
                NativeExtensionCoreBridge.hwCloseHandle(extId, handleId) ?: false
                null
            }
            "bluetoothLowEnergy.getServices" -> JSONArray()
            "bluetoothSocket.create" -> {
                val handle = NativeExtensionCoreBridge.hwOpenHandle(extId, "bt_socket", "rfcomm")
                    ?: throw IllegalStateException("NATIVE_HARDWARE_BRIDGE_UNAVAILABLE")
                JSONObject().put("socketId", handle)
            }
            "bluetoothSocket.close" -> {
                val socketId = args.optInt(0, -1)
                NativeExtensionCoreBridge.hwCloseHandle(extId, socketId) ?: false
                null
            }
            "bluetoothSocket.getSockets" ->
                NativeExtensionCoreBridge.hwListHandles(extId, "bt_socket") ?: JSONArray()
            else -> throw UnsupportedOperationException("Unsupported bluetooth API: $api")
        }
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api.startsWith("bluetooth.") ||
                api.startsWith("bluetoothLowEnergy.") ||
                api.startsWith("bluetoothSocket.")
        }
    }
}
