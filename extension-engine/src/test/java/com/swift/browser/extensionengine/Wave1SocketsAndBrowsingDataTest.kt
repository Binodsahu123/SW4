package com.swift.browser.extensionengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave1SocketsAndBrowsingDataTest {

    @Test
    fun `decodePayloadBytes handles byte array json and utf8 string`() {
        val arr = JSONArray().put(65).put(66).put(67)
        assertArrayEquals(byteArrayOf(65, 66, 67), ExtensionSocketsAdapter.decodePayloadBytes(arr))
        assertArrayEquals("hello".toByteArray(), ExtensionSocketsAdapter.decodePayloadBytes("hello"))
        assertArrayEquals(ByteArray(0), ExtensionSocketsAdapter.decodePayloadBytes(null))
        assertArrayEquals(
            "hi".toByteArray(),
            ExtensionSocketsAdapter.decodePayloadBytes(JSONObject().put("data", "hi"))
        )
    }

    @Test
    fun `sockets adapter declares exact wave1 namespaces`() {
        assertTrue(ExtensionSocketsAdapter.canHandleApi("sockets.tcp.create"))
        assertTrue(ExtensionSocketsAdapter.canHandleApi("sockets.tcpServer.listen"))
        assertTrue(ExtensionSocketsAdapter.canHandleApi("sockets.udp.bind"))
        assertTrue(ExtensionSocketsAdapter.canHandleApi("socket.connect"))
        assertTrue(ExtensionSocketsAdapter.canHandleApi("cast.channel.open"))
        assertTrue(ExtensionSocketsAdapter.canHandleApi("diagnostics.sendPacket"))
        assertFalse(ExtensionSocketsAdapter.canHandleApi("dns.resolve"))
        assertFalse(ExtensionSocketsAdapter.canHandleApi("tabs.query"))
    }
}
