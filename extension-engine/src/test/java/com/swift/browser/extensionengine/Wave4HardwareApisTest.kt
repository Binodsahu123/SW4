package com.swift.browser.extensionengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave4HardwareApisTest {

    @Test
    fun `audio adapter declares all methods`() {
        assertTrue(ExtensionAudioAdapter.canHandleApi("audio.getDevices"))
        assertTrue(ExtensionAudioAdapter.canHandleApi("audio.getMute"))
        assertTrue(ExtensionAudioAdapter.canHandleApi("audio.setActiveDevices"))
        assertTrue(ExtensionAudioAdapter.canHandleApi("audio.setMute"))
        assertFalse(ExtensionAudioAdapter.canHandleApi("tts.speak"))
    }

    @Test
    fun `bluetooth adapter declares classic ble and socket methods`() {
        assertTrue(ExtensionBluetoothAdapter.canHandleApi("bluetooth.getAdapterState"))
        assertTrue(ExtensionBluetoothAdapter.canHandleApi("bluetooth.getDevices"))
        assertTrue(ExtensionBluetoothAdapter.canHandleApi("bluetoothLowEnergy.connect"))
        assertTrue(ExtensionBluetoothAdapter.canHandleApi("bluetoothSocket.create"))
        assertFalse(ExtensionBluetoothAdapter.canHandleApi("usb.getDevices"))
    }

    @Test
    fun `usb hid serial adapter declares all methods`() {
        assertTrue(ExtensionUsbHidSerialAdapter.canHandleApi("usb.getDevices"))
        assertTrue(ExtensionUsbHidSerialAdapter.canHandleApi("hid.connect"))
        assertTrue(ExtensionUsbHidSerialAdapter.canHandleApi("serial.getConnections"))
        assertFalse(ExtensionUsbHidSerialAdapter.canHandleApi("bluetooth.getDevices"))
    }

    @Test
    fun `device media adapter declares all methods`() {
        assertTrue(ExtensionDeviceMediaAdapter.canHandleApi("documentScan.scan"))
        assertTrue(ExtensionDeviceMediaAdapter.canHandleApi("displaySource.getAvailableSinks"))
        assertTrue(ExtensionDeviceMediaAdapter.canHandleApi("virtualKeyboard.restrictFeatures"))
        assertTrue(ExtensionDeviceMediaAdapter.canHandleApi("webcamPrivate.get"))
        assertFalse(ExtensionDeviceMediaAdapter.canHandleApi("tabs.query"))
    }
}
