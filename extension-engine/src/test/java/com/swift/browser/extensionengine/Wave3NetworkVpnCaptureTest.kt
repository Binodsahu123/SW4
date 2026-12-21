package com.swift.browser.extensionengine

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave3NetworkVpnCaptureTest {

    @Test
    fun `networking and mdns route declarations match expected methods`() {
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("networking.config.setNetworkFilter"))
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("networking.config.finishAuthentication"))
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("networking.private.getEnabledNetworkTypes"))
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("networking.private.getNetworks"))
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("networking.private.getState"))
        assertTrue(ExtensionNetworkingAdapter.canHandleApi("mdns.forceDiscovery"))
        assertFalse(ExtensionNetworkingAdapter.canHandleApi("tabs.query"))
    }

    @Test
    fun `vpnProvider route declarations and list parsing work`() {
        assertTrue(ExtensionVpnProviderAdapter.canHandleApi("vpnProvider.createConfig"))
        assertTrue(ExtensionVpnProviderAdapter.canHandleApi("vpnProvider.destroyConfig"))
        assertTrue(ExtensionVpnProviderAdapter.canHandleApi("vpnProvider.setParameters"))
        assertTrue(ExtensionVpnProviderAdapter.canHandleApi("vpnProvider.notifyConnectionStateChanged"))
        assertTrue(ExtensionVpnProviderAdapter.canHandleApi("vpnProvider.sendPacket"))
        assertEquals(
            listOf("1.1.1.1", "8.8.8.8"),
            ExtensionVpnProviderAdapter.jsonArrayToList(JSONArray().put("1.1.1.1").put(" ").put("8.8.8.8"))
        )
    }

    @Test
    fun `tabCapture route declaration matches expected method`() {
        assertTrue(ExtensionTabCaptureAdapter.canHandleApi("tabCapture.getCapturedTabs"))
        assertFalse(ExtensionTabCaptureAdapter.canHandleApi("desktopCapture.chooseDesktopMedia"))
    }
}
