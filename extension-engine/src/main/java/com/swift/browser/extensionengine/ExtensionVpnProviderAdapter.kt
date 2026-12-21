package com.swift.browser.extensionengine

import android.content.Context
import android.net.VpnService
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * Swift Browser-owned adapter for `chrome.vpnProvider.*`:
 *   - `createConfig`, `destroyConfig`, `setParameters`, `notifyConnectionStateChanged`, `sendPacket`
 *
 * Config/CIDR state is managed natively inside `:extension-engine` via [NativeExtensionCoreBridge].
 * Packet transmission requires explicit Android [VpnService.prepare] user consent.
 */
class ExtensionVpnProviderAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager
) {
    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "vpnProvider.createConfig" -> {
                val name = args.optString(0, "").trim()
                if (name.isEmpty()) throw IllegalArgumentException("vpnProvider.createConfig requires name")
                NativeExtensionCoreBridge.vpnCreateConfig(extId, name)
                    ?: throw IllegalStateException("VPN_CREATE_CONFIG_FAILED")
            }
            "vpnProvider.destroyConfig" -> {
                val configId = args.optString(0, "").trim()
                if (configId.isEmpty()) throw IllegalArgumentException("vpnProvider.destroyConfig requires id")
                NativeExtensionCoreBridge.vpnDestroyConfig(extId, configId) ?: false
                null
            }
            "vpnProvider.setParameters" -> {
                val params = args.optJSONObject(0) ?: JSONObject()
                val address = params.optString("address", "").trim()
                val exclusion = jsonArrayToList(params.optJSONArray("exclusionList"))
                val inclusion = jsonArrayToList(params.optJSONArray("inclusionList"))
                val dns = jsonArrayToList(params.optJSONArray("dnsServers"))
                val mtu = params.optInt("mtu", 1400).coerceIn(576, 9000)
                val res = NativeExtensionCoreBridge.vpnSetParameters(extId, address, exclusion, inclusion, dns, mtu)
                if (res != null && res.has("error") && res.optString("error").isNotBlank()) {
                    throw IllegalArgumentException(res.optString("error"))
                }
                res ?: JSONObject().put("address", address).put("mtu", mtu)
            }
            "vpnProvider.notifyConnectionStateChanged" -> {
                val state = args.optString(0, "disconnected")
                eventManager.triggerEventForExtension(
                    extId,
                    "vpnProvider.onPlatformMessage",
                    JSONObject().put("id", extId).put("message", state)
                )
                null
            }
            "vpnProvider.sendPacket" -> {
                val needsConsent = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)
                if (needsConsent) {
                    throw SecurityException("VPN_CONSENT_REQUIRED: User must approve Android VpnService permission before sending tunnel packets")
                }
                if (!SwiftExtensionVpnService.isTunnelActive()) {
                    throw UnsupportedOperationException("VPN_TUNNEL_INTERFACE_NOT_ACTIVE: Call connect/start SwiftExtensionVpnService first")
                }
                val bytes = ExtensionSocketsAdapter.decodePayloadBytes(args.opt(0))
                val written = SwiftExtensionVpnService.writePacket(bytes)
                if (!written) throw IllegalStateException("VPN_PACKET_WRITE_FAILED")
                JSONObject().put("bytesSent", bytes.size)
            }
            else -> throw UnsupportedOperationException("Unsupported vpnProvider API: $api")
        }
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "vpnProvider.createConfig" ||
                api == "vpnProvider.destroyConfig" ||
                api == "vpnProvider.setParameters" ||
                api == "vpnProvider.notifyConnectionStateChanged" ||
                api == "vpnProvider.sendPacket"
        }

        fun jsonArrayToList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
    }
}
