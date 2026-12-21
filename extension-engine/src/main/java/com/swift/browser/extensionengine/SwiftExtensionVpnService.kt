package com.swift.browser.extensionengine

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Swift Browser-owned Android [VpnService] host for `chrome.vpnProvider`.
 * Holds the live TUN descriptor only while explicitly consented & started.
 */
class SwiftExtensionVpnService : VpnService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_CONNECT
        if (action == ACTION_DISCONNECT) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }
        val cidr = intent?.getStringExtra(EXTRA_ADDRESS_CIDR).orEmpty().ifBlank { "10.8.0.2/24" }
        val parts = cidr.split("/")
        val ip = parts.getOrNull(0)?.ifBlank { "10.8.0.2" } ?: "10.8.0.2"
        val prefix = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 32) ?: 24
        val mtu = intent?.getIntExtra(EXTRA_MTU, 1400)?.coerceIn(576, 9000) ?: 1400
        val dnsList = intent?.getStringArrayListExtra(EXTRA_DNS_SERVERS).orEmpty()

        stopTunnel()
        val builder = Builder()
            .setSession("SwiftExtensionVPN")
            .setMtu(mtu)
            .addAddress(ip, prefix)
        dnsList.forEach { dns -> runCatching { builder.addDnsServer(dns) } }

        val pfd = runCatching { builder.establish() }.getOrNull()
        activeTun.set(pfd)
        return START_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun stopTunnel() {
        runCatching { activeTun.getAndSet(null)?.close() }
    }

    companion object {
        const val ACTION_CONNECT = "com.swift.browser.extensionengine.VPN_CONNECT"
        const val ACTION_DISCONNECT = "com.swift.browser.extensionengine.VPN_DISCONNECT"
        const val EXTRA_ADDRESS_CIDR = "address_cidr"
        const val EXTRA_MTU = "mtu"
        const val EXTRA_DNS_SERVERS = "dns_servers"

        private val activeTun = AtomicReference<ParcelFileDescriptor?>(null)

        fun isTunnelActive(): Boolean = activeTun.get() != null

        fun writePacket(bytes: ByteArray): Boolean {
            val pfd = activeTun.get() ?: return false
            if (bytes.isEmpty()) return false
            return runCatching {
                FileOutputStream(pfd.fileDescriptor).write(bytes)
                true
            }.getOrDefault(false)
        }
    }
}
