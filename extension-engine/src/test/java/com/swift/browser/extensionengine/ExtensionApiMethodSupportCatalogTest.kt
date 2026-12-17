package com.swift.browser.extensionengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExtensionApiMethodSupportCatalogTest {
    @Test
    fun partialNamespaceDoesNotAdvertiseUnknownMethods() {
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.tabs.query"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.storage.local.get"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.privacy.websites.thirdPartyCookiesAllowed.set"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.contentSettings.javascript.set"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.tabs.detectLanguage"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.history.getVisits"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("chrome.action.getUserSettings"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.windows.create"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.tabs.discard"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.devtools.network.getHAR"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.tabs.notARealMethod"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.contentSettings.cookies.set"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.contentSettings.javascript.getResourceIdentifiers"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.runtime.notARealMethod"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.downloads.show"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.downloads.setShelfEnabled"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.downloads.acceptDanger"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.desktopCapture.chooseDesktopMedia"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("chrome.tts.pause"))
    }

    @Test
    fun supportJsonListsExactMethodsOnly() {
        val json = ExtensionApiMethodSupportCatalog.toJson()
        val methods = json.getJSONArray("methods")
        val exact = (0 until methods.length()).map { methods.getJSONObject(it).getString("api") }.toSet()
        assertTrue("tabs.query" in exact)
        assertTrue("contentSettings.javascript.get" in exact)
        assertFalse("contentSettings.cookies.set" in exact)
        assertTrue("windows.create" in exact) // declared-but-unsupported routes are reported explicitly
        assertEquals(CapabilityStatus.UNSUPPORTED, ExtensionApiMethodSupportCatalog.getSupport("windows.create"))
        assertEquals(CapabilityStatus.PARTIAL, ExtensionApiMethodSupportCatalog.getSupport("devtools.panels.create"))
        assertEquals(CapabilityStatus.UNSUPPORTED, ExtensionApiMethodSupportCatalog.getSupport("desktopCapture.chooseDesktopMedia"))
        assertEquals(CapabilityStatus.UNSUPPORTED, ExtensionApiMethodSupportCatalog.getSupport("downloads.show"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("downloads.showDefaultFolder"))
        assertFalse(ExtensionApiMethodSupportCatalog.isRouted("idle.setDetectionInterval"))
        assertTrue(ExtensionApiMethodSupportCatalog.isRouted("downloads.getFileIcon"))
    }
}
