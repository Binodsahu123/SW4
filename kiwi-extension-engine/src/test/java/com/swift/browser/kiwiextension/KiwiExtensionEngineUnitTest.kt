package com.swift.browser.kiwiextension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KiwiExtensionEngineUnitTest {

    @Test
    fun extensionUrl_roundTripsToWebViewHostAndBack() {
        val extId = "cjpalhdlnbpafiamejdnhcphjbkeiagm"
        val webViewUrl = KiwiExtensionUrl.toWebViewUrl(extId, "popup.html")
        assertEquals("https://$extId.chromiumapp.local/popup.html", webViewUrl)

        val parsed = KiwiExtensionUrl.parseExtensionUrl("chrome-extension://$extId/options.html?tab=1")
        assertNotNull(parsed)
        assertEquals(extId, parsed?.extensionId)
        assertEquals("options.html?tab=1", parsed?.relativePath)
    }

    @Test
    fun tabIdMapper_assignsStableCollisionFreeIds() {
        val id1 = KiwiTabIdMapper.getIntId("tab-alpha")
        val id2 = KiwiTabIdMapper.getIntId("tab-beta")
        assertEquals(id1, KiwiTabIdMapper.getIntId("tab-alpha"))
        assertNotEquals(id1, id2)
        assertEquals("tab-alpha", KiwiTabIdMapper.getUuidFromInt(id1))
    }

    @Test
    fun desktopPolicy_protectsInternalAndFileSchemes() {
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("chrome://settings"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("swift://newtab"))
        assertTrue(KiwiDesktopPolicy.isProtectedFromExtensionAccess("file:///sdcard/test.html"))
        assertFalse(KiwiDesktopPolicy.isProtectedFromExtensionAccess("https://example.com"))
    }

    @Test
    fun webStoreAndIdentityHelpers_detectExpectedUrls() {
        assertTrue(KiwiWebStoreHelper.isDirectCrxDownloadUrl("https://example.com/test.crx"))
        assertTrue(
            KiwiWebStoreHelper.isDirectCrxDownloadUrl(
                "https://clients2.google.com/service/update2/crx?response=redirect&x=id%3Dabc%26uc"
            )
        )
        assertFalse(KiwiWebStoreHelper.isDirectCrxDownloadUrl("https://example.com/index.html"))
        assertTrue(KiwiIdentityBridge.onWebAuthRedirect("https://abc.chromiumapp.org/cb"))
    }
}
