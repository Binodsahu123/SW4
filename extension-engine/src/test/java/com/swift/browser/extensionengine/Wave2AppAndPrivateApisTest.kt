package com.swift.browser.extensionengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave2AppAndPrivateApisTest {

    @Test
    fun `pageCapture and processes route declarations match expected methods`() {
        assertTrue(ExtensionPageCaptureAdapter.canHandleApi("pageCapture.saveAsMHTML"))
        assertTrue(ExtensionPageCaptureAdapter.canHandleApi("processes.getProcessIdForTab"))
        assertTrue(ExtensionPageCaptureAdapter.canHandleApi("processes.getProcessInfo"))
        assertFalse(ExtensionPageCaptureAdapter.canHandleApi("tabs.query"))
    }

    @Test
    fun `appPlatform route declarations and path extraction work`() {
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("app.window.create"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("app.window.current"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("app.window.getAll"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("fileSystem.retainEntry"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("fileSystem.restoreEntry"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("fileSystem.isRestorable"))
        assertTrue(ExtensionAppPlatformAdapter.canHandleApi("fileSystem.getDisplayPath"))
        assertEquals("/storage/doc.txt", ExtensionAppPlatformAdapter.extractEntryPath("/storage/doc.txt"))
        assertEquals("/storage/a.txt", ExtensionAppPlatformAdapter.extractEntryPath(JSONObject().put("fullPath", "/storage/a.txt")))
    }

    @Test
    fun `privateApis allowlist and route declarations match expected methods`() {
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("activityLogPrivate.getExtensionActivities"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("developerPrivate.getExtensionsInfo"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("developerPrivate.reload"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("metricsPrivate.recordPercentage"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("settingsPrivate.getPref"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("webstorePrivate.getBrowserLogin"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("autofillPrivate.getCreditCardList"))
        assertTrue(ExtensionPrivateApisAdapter.canHandleApi("passwordsPrivate.getSavedPasswordList"))
        assertFalse(ExtensionPrivateApisAdapter.ALLOWED_SETTINGS_KEYS.contains("passwords.master_key"))
    }
}
