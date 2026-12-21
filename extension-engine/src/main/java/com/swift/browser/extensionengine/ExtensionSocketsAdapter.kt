package com.swift.browser.extensionengine

import android.util.Base64
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Swift Browser-owned adapter for POSIX/C++ socket & network diagnostic APIs:
 *   - `sockets.tcp.*` (11 methods)
 *   - `sockets.tcpServer.*` (8 methods)
 *   - `sockets.udp.*` (13 methods)
 *   - `socket.*` (legacy 6 methods)
 *   - `cast.channel.*` (3 methods)
 *   - `diagnostics.sendPacket` (1 method)
 *
 * All socket handles are backed by the module's native POSIX engine via
 * [NativeExtensionCoreBridge] and isolated per extensionId. Zero dependency
 * on `:kiwi-extension-engine`.
 */
class ExtensionSocketsAdapter(
    private val registry: ExtensionRegistry,
    private val permissionAdapter: ExtensionPermissionAdapter,
    private val eventManager: EventManager
) {
    private val pollerStarted = AtomicBoolean(false)
    private var pollFuture: ScheduledFuture<*>? = null
    private val pollExecutor by lazy {
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "SwiftExtSocketsPoll").apply { isDaemon = true }
        }
    }

    private val castChannels = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")

        return when {
            api.startsWith("sockets.tcp.") -> {
                ensureEventPoller()
                handleTcp(extId, api.removePrefix("sockets.tcp."), args)
            }
            api.startsWith("sockets.tcpServer.") -> {
                ensureEventPoller()
                handleTcpServer(extId, api.removePrefix("sockets.tcpServer."), args)
            }
            api.startsWith("sockets.udp.") -> {
                ensureEventPoller()
                handleUdp(extId, api.removePrefix("sockets.udp."), args)
            }
            api.startsWith("socket.") -> {
                ensureEventPoller()
                handleLegacySocket(extId, api.removePrefix("socket."), args)
            }
            api.startsWith("cast.channel.") -> {
                ensureEventPoller()
                handleCastChannel(extId, api.removePrefix("cast.channel."), args)
            }
            api == "diagnostics.sendPacket" -> handleDiagnosticsSendPacket(args)
            else -> throw UnsupportedOperationException("Unsupported socket API: $api")
        }
    }

    fun cleanupExtension(extensionId: String) {
        val extId = extensionId.lowercase().trim()
        val prefix = "$extId:"
        castChannels.keys.filter { it.startsWith(prefix) }.forEach { key ->
            val socketId = castChannels.remove(key) ?: return@forEach
            NativeExtensionCoreBridge.socketClose(extId, socketId)
        }
    }

    fun stopPolling() {
        pollFuture?.cancel(false)
        pollFuture = null
        pollerStarted.set(false)
    }

    private fun ensureEventPoller() {
        if (!pollerStarted.compareAndSet(false, true)) return
        pollFuture = pollExecutor.scheduleWithFixedDelay({
            try {
                val events = NativeExtensionCoreBridge.socketsPollEvents() ?: return@scheduleWithFixedDelay
                for (i in 0 until events.length()) {
                    val evt = events.optJSONObject(i) ?: continue
                    val targetExt = evt.optString("extensionId", "").lowercase().trim()
                    val eventName = evt.optString("eventName", "")
                    val payload = evt.optJSONObject("payload") ?: continue
                    if (targetExt.isNotBlank() && eventName.isNotBlank()) {
                        eventManager.triggerEventForExtension(targetExt, eventName, payload)
                    }
                }
            } catch (_: Throwable) {
                // Keep daemon poller alive across transient native/IPC faults
            }
        }, 50L, 50L, TimeUnit.MILLISECONDS)
    }

    private fun requireNative(): Nothing =
        throw IllegalStateException("NATIVE_SOCKETS_UNAVAILABLE: libkiwi_extension_core.so not loaded")

    private fun handleTcp(extId: String, method: String, args: JSONArray): Any? = when (method) {
        "create" -> {
            val props = args.optJSONObject(0) ?: JSONObject()
            val id = NativeExtensionCoreBridge.socketCreate(
                extId,
                SOCKET_TYPE_TCP,
                props.optBoolean("persistent", false),
                props.optString("name", ""),
                props.optInt("bufferSize", 4096).coerceIn(256, 1024 * 1024)
            ) ?: requireNative()
            if (id <= 0) throw IllegalStateException("SOCKET_CREATE_FAILED: code=$id")
            JSONObject().put("socketId", id)
        }
        "update" -> {
            val socketId = args.optInt(0, -1)
            val props = args.optJSONObject(1) ?: JSONObject()
            val ok = NativeExtensionCoreBridge.socketUpdate(
                extId, socketId,
                props.has("persistent"), props.optBoolean("persistent", false),
                props.has("name"), props.optString("name", ""),
                props.has("bufferSize"), props.optInt("bufferSize", 4096)
            ) ?: requireNative()
            if (!ok) throw IllegalArgumentException("SOCKET_NOT_FOUND: $socketId")
            null
        }
        "setPaused" -> {
            val socketId = args.optInt(0, -1)
            val paused = args.optBoolean(1, false)
            val ok = NativeExtensionCoreBridge.socketSetPaused(extId, socketId, paused) ?: requireNative()
            if (!ok) throw IllegalArgumentException("SOCKET_NOT_FOUND: $socketId")
            null
        }
        "setKeepAlive" -> {
            val socketId = args.optInt(0, -1)
            val enable = args.optBoolean(1, false)
            val delay = args.optInt(2, 0).coerceAtLeast(0)
            NativeExtensionCoreBridge.socketSetKeepAlive(extId, socketId, enable, delay) ?: requireNative()
        }
        "setNoDelay" -> {
            val socketId = args.optInt(0, -1)
            val noDelay = args.optBoolean(1, false)
            NativeExtensionCoreBridge.socketSetNoDelay(extId, socketId, noDelay) ?: requireNative()
        }
        "connect" -> {
            val socketId = args.optInt(0, -1)
            val peerAddress = args.optString(1, "").trim()
            val peerPort = args.optInt(2, 0)
            if (peerAddress.isEmpty() || peerPort !in 1..65535) {
                throw IllegalArgumentException("INVALID_SOCKET_ENDPOINT: $peerAddress:$peerPort")
            }
            NativeExtensionCoreBridge.tcpConnect(extId, socketId, peerAddress, peerPort) ?: requireNative()
        }
        "send" -> {
            val socketId = args.optInt(0, -1)
            val bytes = decodePayloadBytes(args.opt(1))
            NativeExtensionCoreBridge.tcpSend(extId, socketId, bytes) ?: requireNative()
        }
        "disconnect" -> {
            val socketId = args.optInt(0, -1)
            NativeExtensionCoreBridge.socketDisconnect(extId, socketId) ?: requireNative()
            null
        }
        "close" -> {
            val socketId = args.optInt(0, -1)
            NativeExtensionCoreBridge.socketClose(extId, socketId) ?: requireNative()
            null
        }
        "getInfo" -> {
            val socketId = args.optInt(0, -1)
            NativeExtensionCoreBridge.socketGetInfo(extId, socketId)
                ?: throw IllegalArgumentException("SOCKET_NOT_FOUND: $socketId")
        }
        "getSockets" -> NativeExtensionCoreBridge.socketGetAll(extId, SOCKET_TYPE_TCP) ?: JSONArray()
        else -> throw UnsupportedOperationException("Unsupported sockets.tcp API: $method")
    }

    private fun handleTcpServer(extId: String, method: String, args: JSONArray): Any? = when (method) {
        "create" -> {
            val props = args.optJSONObject(0) ?: JSONObject()
            val id = NativeExtensionCoreBridge.socketCreate(
                extId,
                SOCKET_TYPE_TCP_SERVER,
                props.optBoolean("persistent", false),
                props.optString("name", ""),
                props.optInt("bufferSize", 4096).coerceIn(256, 1024 * 1024)
            ) ?: requireNative()
            if (id <= 0) throw IllegalStateException("SOCKET_CREATE_FAILED: code=$id")
            JSONObject().put("socketId", id)
        }
        "update" -> handleTcp(extId, "update", args)
        "setPaused" -> handleTcp(extId, "setPaused", args)
        "listen" -> {
            val socketId = args.optInt(0, -1)
            val address = args.optString(1, "127.0.0.1").ifBlank { "127.0.0.1" }
            val port = args.optInt(2, 0).coerceIn(0, 65535)
            val backlog = args.optInt(3, 16).coerceIn(1, 128)
            NativeExtensionCoreBridge.tcpServerListen(extId, socketId, address, port, backlog) ?: requireNative()
        }
        "disconnect" -> handleTcp(extId, "disconnect", args)
        "close" -> handleTcp(extId, "close", args)
        "getInfo" -> handleTcp(extId, "getInfo", args)
        "getSockets" -> NativeExtensionCoreBridge.socketGetAll(extId, SOCKET_TYPE_TCP_SERVER) ?: JSONArray()
        else -> throw UnsupportedOperationException("Unsupported sockets.tcpServer API: $method")
    }

    private fun handleUdp(extId: String, method: String, args: JSONArray): Any? = when (method) {
        "create" -> {
            val props = args.optJSONObject(0) ?: JSONObject()
            val id = NativeExtensionCoreBridge.socketCreate(
                extId,
                SOCKET_TYPE_UDP,
                props.optBoolean("persistent", false),
                props.optString("name", ""),
                props.optInt("bufferSize", 4096).coerceIn(256, 1024 * 1024)
            ) ?: requireNative()
            if (id <= 0) throw IllegalStateException("SOCKET_CREATE_FAILED: code=$id")
            JSONObject().put("socketId", id)
        }
        "update" -> handleTcp(extId, "update", args)
        "setPaused" -> handleTcp(extId, "setPaused", args)
        "bind" -> {
            val socketId = args.optInt(0, -1)
            val address = args.optString(1, "0.0.0.0").ifBlank { "0.0.0.0" }
            val port = args.optInt(2, 0).coerceIn(0, 65535)
            NativeExtensionCoreBridge.udpBind(extId, socketId, address, port) ?: requireNative()
        }
        "send" -> {
            val socketId = args.optInt(0, -1)
            val bytes = decodePayloadBytes(args.opt(1))
            val address = args.optString(2, "").trim()
            val port = args.optInt(3, 0)
            if (address.isEmpty() || port !in 1..65535) {
                throw IllegalArgumentException("INVALID_UDP_ENDPOINT: $address:$port")
            }
            NativeExtensionCoreBridge.udpSend(extId, socketId, bytes, address, port) ?: requireNative()
        }
        "close" -> handleTcp(extId, "close", args)
        "getInfo" -> handleTcp(extId, "getInfo", args)
        "getSockets" -> NativeExtensionCoreBridge.socketGetAll(extId, SOCKET_TYPE_UDP) ?: JSONArray()
        "joinGroup" -> {
            val socketId = args.optInt(0, -1)
            val address = args.optString(1, "").trim()
            NativeExtensionCoreBridge.udpControl(extId, socketId, UDP_OP_JOIN_GROUP, address, 0) ?: requireNative()
        }
        "leaveGroup" -> {
            val socketId = args.optInt(0, -1)
            val address = args.optString(1, "").trim()
            NativeExtensionCoreBridge.udpControl(extId, socketId, UDP_OP_LEAVE_GROUP, address, 0) ?: requireNative()
        }
        "setMulticastTimeToLive" -> {
            val socketId = args.optInt(0, -1)
            val ttl = args.optInt(1, 1).coerceIn(0, 255)
            NativeExtensionCoreBridge.udpControl(extId, socketId, UDP_OP_SET_MULTICAST_TTL, "", ttl) ?: requireNative()
        }
        "setMulticastLoopbackMode" -> {
            val socketId = args.optInt(0, -1)
            val enabled = args.optBoolean(1, false)
            NativeExtensionCoreBridge.udpControl(extId, socketId, UDP_OP_SET_MULTICAST_LOOPBACK, "", if (enabled) 1 else 0)
                ?: requireNative()
        }
        "setBroadcast" -> {
            val socketId = args.optInt(0, -1)
            val enabled = args.optBoolean(1, false)
            NativeExtensionCoreBridge.udpControl(extId, socketId, UDP_OP_SET_BROADCAST, "", if (enabled) 1 else 0)
                ?: requireNative()
        }
        else -> throw UnsupportedOperationException("Unsupported sockets.udp API: $method")
    }

    private fun handleLegacySocket(extId: String, method: String, args: JSONArray): Any? = when (method) {
        "create" -> {
            val typeStr = args.optString(0, "tcp").lowercase()
            val socketType = if (typeStr == "udp") SOCKET_TYPE_UDP else SOCKET_TYPE_TCP
            val id = NativeExtensionCoreBridge.socketCreate(extId, socketType, false, "legacy", 4096) ?: requireNative()
            JSONObject().put("socketId", id)
        }
        "connect" -> handleTcp(extId, "connect", args)
        "write" -> handleTcp(extId, "send", args)
        "disconnect" -> handleTcp(extId, "disconnect", args)
        "destroy" -> handleTcp(extId, "close", args)
        "getInfo" -> handleTcp(extId, "getInfo", args)
        else -> throw UnsupportedOperationException("Unsupported legacy socket API: $method")
    }

    private fun handleCastChannel(extId: String, method: String, args: JSONArray): Any? = when (method) {
        "open" -> {
            val info = args.optJSONObject(0) ?: JSONObject()
            val ipAddress = info.optString("ipAddress", "").trim()
            val port = info.optInt("port", 8009).coerceIn(1, 65535)
            if (ipAddress.isEmpty()) throw IllegalArgumentException("cast.channel.open requires ipAddress")
            val socketId = NativeExtensionCoreBridge.socketCreate(extId, SOCKET_TYPE_TCP, false, "cast", 16384)
                ?: requireNative()
            val rc = NativeExtensionCoreBridge.tcpConnect(extId, socketId, ipAddress, port) ?: requireNative()
            val channelId = "cast_$socketId"
            if (rc == 0) {
                castChannels["$extId:$channelId"] = socketId
            } else {
                NativeExtensionCoreBridge.socketClose(extId, socketId)
            }
            JSONObject().apply {
                put("channelId", channelId)
                put("connectInfo", info)
                put("readyState", if (rc == 0) "open" else "closed")
                if (rc != 0) put("errorState", "connect_error")
            }
        }
        "send" -> {
            val channel = args.optJSONObject(0) ?: JSONObject()
            val channelId = channel.optString("channelId", "")
            val message = args.opt(1)
            val socketId = castChannels["$extId:$channelId"]
                ?: throw IllegalArgumentException("CAST_CHANNEL_NOT_FOUND: $channelId")
            val bytes = decodePayloadBytes(message)
            val sendRes = NativeExtensionCoreBridge.tcpSend(extId, socketId, bytes) ?: requireNative()
            JSONObject().apply {
                put("channelId", channelId)
                put("readyState", if (sendRes.optInt("resultCode", -1) >= 0) "open" else "closed")
                put("bytesSent", sendRes.optInt("bytesSent", 0))
            }
        }
        "close" -> {
            val channel = args.optJSONObject(0) ?: JSONObject()
            val channelId = channel.optString("channelId", "")
            val socketId = castChannels.remove("$extId:$channelId")
            if (socketId != null) {
                NativeExtensionCoreBridge.socketClose(extId, socketId)
            }
            JSONObject().apply {
                put("channelId", channelId)
                put("readyState", "closed")
            }
        }
        else -> throw UnsupportedOperationException("Unsupported cast.channel API: $method")
    }

    private fun handleDiagnosticsSendPacket(args: JSONArray): JSONObject {
        val options = args.optJSONObject(0) ?: JSONObject()
        val ip = options.optString("ip", "").trim()
        val timeoutMs = options.optInt("timeout", 2).coerceIn(1, 10) * 1000
        if (ip.isEmpty()) throw IllegalArgumentException("diagnostics.sendPacket requires ip")
        val startMs = System.currentTimeMillis()
        val reachable = runCatching {
            val addr = InetAddress.getByName(ip)
            addr.isReachable(timeoutMs) || runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(addr, 443), timeoutMs.coerceAtMost(2000))
                    true
                }
            }.getOrDefault(false)
        }.getOrDefault(false)
        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        return JSONObject().apply {
            put("ip", ip)
            put("latency", if (reachable) elapsedMs else -1)
        }
    }

    companion object {
        const val SOCKET_TYPE_TCP = 0
        const val SOCKET_TYPE_TCP_SERVER = 1
        const val SOCKET_TYPE_UDP = 2

        const val UDP_OP_JOIN_GROUP = 0
        const val UDP_OP_LEAVE_GROUP = 1
        const val UDP_OP_SET_MULTICAST_TTL = 2
        const val UDP_OP_SET_MULTICAST_LOOPBACK = 3
        const val UDP_OP_SET_BROADCAST = 4

        fun canHandleApi(api: String): Boolean {
            return api.startsWith("sockets.tcp.") ||
                api.startsWith("sockets.tcpServer.") ||
                api.startsWith("sockets.udp.") ||
                api.startsWith("socket.") ||
                api.startsWith("cast.channel.") ||
                api == "diagnostics.sendPacket"
        }

        /**
         * Accepts Base64 string, raw UTF-8 string, JSONArray of byte ints, or JSONObject
         * containing `dataBase64` / `data` (standard JS bridge transport formats).
         */
        fun decodePayloadBytes(raw: Any?): ByteArray {
            return when (raw) {
                null, JSONObject.NULL -> ByteArray(0)
                is ByteArray -> raw
                is JSONArray -> ByteArray(raw.length()) { i -> raw.optInt(i, 0).toByte() }
                is JSONObject -> {
                    val b64 = raw.optString("dataBase64", "")
                    if (b64.isNotEmpty()) {
                        runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrDefault(b64.toByteArray(Charsets.UTF_8))
                    } else if (raw.has("data")) {
                        decodePayloadBytes(raw.opt("data"))
                    } else {
                        raw.toString().toByteArray(Charsets.UTF_8)
                    }
                }
                is String -> {
                    runCatching {
                        val trimmed = raw.trim()
                        if (trimmed.startsWith("base64:")) {
                            Base64.decode(trimmed.removePrefix("base64:"), Base64.DEFAULT)
                        } else {
                            trimmed.toByteArray(Charsets.UTF_8)
                        }
                    }.getOrDefault(raw.toByteArray(Charsets.UTF_8))
                }
                else -> raw.toString().toByteArray(Charsets.UTF_8)
            }
        }
    }
}
