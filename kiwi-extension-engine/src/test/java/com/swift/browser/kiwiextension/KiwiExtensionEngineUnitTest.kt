package com.swift.browser.kiwiextension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KiwiExtensionEngineUnitTest {

    @Test
    fun testCrxMagicAndHeaderParsing() {
        val invalid = KiwiNativeCoreBridge.parseCrxHeader("NOT_CRX_DATA_1234".toByteArray())
        assertFalse(invalid.valid)

        // Minimal CRX3 header: Cr24 + version(3) + headerLen(4) + 4 dummy header bytes
        val crx3 = byteArrayOf(
            'C'.code.toByte(), 'r'.code.toByte(), '2'.code.toByte(), '4'.code.toByte(),
            3, 0, 0, 0,
            4, 0, 0, 0,
            0, 0, 0, 0
        )
        val parsed = KiwiNativeCoreBridge.parseCrxHeader(crx3)
        assertTrue(parsed.valid)
        assertEquals(3, parsed.version)
        assertEquals(16, parsed.zipOffset)
    }

    @Test
    fun testSafeArchiveEntryPathBlocksTraversal() {
        assertTrue(KiwiNativeCoreBridge.isSafeArchiveEntryPath("manifest.json"))
        assertTrue(KiwiNativeCoreBridge.isSafeArchiveEntryPath("js/content.js"))
        assertFalse(KiwiNativeCoreBridge.isSafeArchiveEntryPath("../evil.js"))
        assertFalse(KiwiNativeCoreBridge.isSafeArchiveEntryPath("/etc/passwd"))
        assertFalse(KiwiNativeCoreBridge.isSafeArchiveEntryPath("sub/../../escape.txt"))
    }

    @Test
    fun testDenyByDefaultApiPermissionGate() {
        assertTrue(KiwiNativeCoreBridge.isApiCallPermitted("abcd", emptySet(), "runtime.getManifest"))
        assertFalse(KiwiNativeCoreBridge.isApiCallPermitted("abcd", emptySet(), "tabs.query"))
        assertTrue(KiwiNativeCoreBridge.isApiCallPermitted("abcd", setOf("tabs"), "tabs.query"))
        assertFalse(KiwiNativeCoreBridge.isApiCallPermitted("abcd", emptySet(), "developerPrivate.getExtensionsInfo"))
        assertTrue(KiwiNativeCoreBridge.isApiCallPermitted("kiwi-extensions-webui", emptySet(), "developerPrivate.getExtensionsInfo"))
    }

    @Test
    fun testWebstoreCrxUrlAndDownloadDetection() {
        val url = KiwiNativeCoreBridge.buildWebstoreCrxUrl("cjpalhdlnbpafiamejdnhcphjbkeiagm", "130.0.6723.58")
        assertTrue(url.contains("clients2.google.com/service/update2/crx"))
        assertTrue(url.contains("cjpalhdlnbpafiamejdnhcphjbkeiagm"))
        assertTrue(KiwiNativeCoreBridge.isExtensionDownload("https://example.com/ublock.crx", "", ""))
        assertTrue(KiwiNativeCoreBridge.isExtensionDownload("https://example.com/dl", "application/x-chrome-extension", ""))
        assertFalse(KiwiNativeCoreBridge.isExtensionDownload("https://example.com/video.mp4", "video/mp4", ""))
    }
}
