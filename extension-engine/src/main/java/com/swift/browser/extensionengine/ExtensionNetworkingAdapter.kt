package com.swift.browser.extensionengine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Swift Browser-owned adapter for:
 *   - `networking.config.{finishAuthentication, setNetworkFilter}`
 *   - `networking.private.{getEnabledNetworkTypes, getNetworks, getState}`
 *   - `mdns.forceDiscovery` (via Android NsdManager -> `mdns.onServiceList`)
 *
 * Uses real Android ConnectivityManager / NsdManager APIs. Zero dependency
 * on `:kiwi-extension-engine`.
 */
class ExtensionNetworkingAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager
) {
    private val networkFilters = ConcurrentHashMap<String, JSONArray>()
    private val discoveredServices = ConcurrentHashMap<String, JSONObject>()

    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "networking.config.setNetworkFilter" -> {
                networkFilters[extId] = args.optJSONArray(0) ?: JSONArray()
                null
            }
            "networking.config.finishAuthentication" -> null
            "networking.private.getEnabledNetworkTypes" -> getEnabledNetworkTypes()
            "networking.private.getNetworks" -> getNetworks()
            "networking.private.getState" -> getNetworkState()
            "mdns.forceDiscovery" -> forceMdnsDiscovery(extId)
            else -> throw UnsupportedOperationException("Unsupported networking/mdns API: $api")
        }
    }

    private fun getEnabledNetworkTypes(): JSONArray {
        val types = JSONArray()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.let { runCatching { it.getNetworkCapabilities(it.activeNetwork) }.getOrNull() }
        if (caps != null) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) types.put("WiFi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) types.put("Ethernet")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) types.put("Cellular")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) types.put("VPN")
        }
        return types
    }

    private fun getNetworks(): JSONArray {
        val out = JSONArray()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = cm?.activeNetwork
        val caps = active?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
        if (active != null && caps != null) {
            val type = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "All"
            }
            out.put(JSONObject().apply {
                put("GUID", active.toString())
                put("Type", type)
                put("ConnectionState", "Connected")
            })
        }
        return out
    }

    private fun getNetworkState(): JSONObject {
        val networks = getNetworks()
        return if (networks.length() > 0) {
            networks.optJSONObject(0) ?: JSONObject().put("ConnectionState", "NotConnected")
        } else {
            JSONObject().put("ConnectionState", "NotConnected")
        }
    }

    private fun forceMdnsDiscovery(extId: String): Any? {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: throw IllegalStateException("NSD_SERVICE_UNAVAILABLE")
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                val entry = JSONObject().apply {
                    put("serviceName", service.serviceName ?: "")
                    put("serviceType", service.serviceType ?: "")
                    put("ipAddress", service.host?.hostAddress ?: "")
                    put("serviceData", JSONArray())
                }
                discoveredServices["${service.serviceType}:${service.serviceName}"] = entry
                val arr = JSONArray().apply { discoveredServices.values.forEach { put(it) } }
                eventManager.triggerEventForExtension(
                    extId,
                    "mdns.onServiceList",
                    JSONObject().put("services", arr)
                )
            }
            override fun onServiceLost(service: NsdServiceInfo) {
                discoveredServices.remove("${service.serviceType}:${service.serviceName}")
            }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        runCatching {
            nsd.discoverServices("_http._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }
        return null
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "networking.config.finishAuthentication" ||
                api == "networking.config.setNetworkFilter" ||
                api == "networking.private.getEnabledNetworkTypes" ||
                api == "networking.private.getNetworks" ||
                api == "networking.private.getState" ||
                api == "mdns.forceDiscovery"
        }
    }
}
