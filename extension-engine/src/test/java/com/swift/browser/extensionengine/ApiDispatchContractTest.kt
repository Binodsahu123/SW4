package com.swift.browser.extensionengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiDispatchContractTest {

    @Test
    fun serializeResultMatchesChromeJsonSemantics() {
        assertEquals("null", ApiErrorFormatter.serializeResult(null))
        assertEquals("\"hello\"", ApiErrorFormatter.serializeResult("hello"))
        assertEquals("42", ApiErrorFormatter.serializeResult(42))
        assertEquals("true", ApiErrorFormatter.serializeResult(true))
        assertEquals("{\"a\":1}", ApiErrorFormatter.serializeResult(JSONObject().put("a", 1)))
        assertEquals("[1,2]", ApiErrorFormatter.serializeResult(JSONArray().put(1).put(2)))
    }

    @Test
    fun toChromeErrorReturnsSingleLineWithoutStackTrace() {
        val err = SecurityException("Missing permission: cookies\n\tat com.swift.Fake.call(Fake.kt:10)")
        val msg = ApiErrorFormatter.toChromeError("cookies.getAll", err)
        assertEquals("Missing permission: cookies", msg)
        assertFalse(msg.contains("\n"))
        assertEquals("PERMISSION_DENIED", ApiErrorFormatter.errorCodeFor(err))

        val unsupported = UnsupportedOperationException()
        assertEquals("NOT_SUPPORTED", ApiErrorFormatter.errorCodeFor(unsupported))
        assertTrue(ApiErrorFormatter.toChromeError("usb.getDevices", unsupported).contains("usb.getDevices"))

        val invalid = IllegalArgumentException()
        assertEquals("INVALID_ARGUMENT", ApiErrorFormatter.errorCodeFor(invalid))
    }

    @Test
    fun resolveStorageRouteHandlesImplicitAndExplicitAreas() {
        val implicit = ApiArgNormalizer.resolveStorageRoute(
            "storage.local.get",
            JSONArray().put("theme")
        )
        assertEquals("local", implicit.area)
        assertEquals(0, implicit.payloadIndex)

        val implicitSync = ApiArgNormalizer.resolveStorageRoute(
            "storage.sync.getBytesInUse",
            JSONArray().put(JSONArray().put("k1"))
        )
        assertEquals("sync", implicitSync.area)
        assertEquals(0, implicitSync.payloadIndex)

        val explicit = ApiArgNormalizer.resolveStorageRoute(
            "storage.get",
            JSONArray().put("session").put("token")
        )
        assertEquals("session", explicit.area)
        assertEquals(1, explicit.payloadIndex)
    }

    @Test
    fun resolveAlarmCreateArgsHandlesBothChromeOverloads() {
        val unnamed = ApiArgNormalizer.resolveAlarmCreateArgs(
            JSONArray().put(JSONObject().put("delayInMinutes", 5))
        )
        assertEquals("", unnamed.name)
        assertEquals(5, unnamed.info.getInt("delayInMinutes"))

        val named = ApiArgNormalizer.resolveAlarmCreateArgs(
            JSONArray().put("refresh").put(JSONObject().put("periodInMinutes", 15))
        )
        assertEquals("refresh", named.name)
        assertEquals(15, named.info.getInt("periodInMinutes"))
    }

    @Test
    fun resolveWave2OverloadsMatchChromeSpec() {
        assertTrue(ApiArgNormalizer.resolveWindowPopulate(JSONArray().put(JSONObject().put("populate", true)), 0))
        assertTrue(ApiArgNormalizer.resolveWindowPopulate(JSONArray().put(true), 0))
        assertFalse(ApiArgNormalizer.resolveWindowPopulate(JSONArray(), 0))

        val capOptsOnly = ApiArgNormalizer.resolveCaptureVisibleTabArgs(
            JSONArray().put(JSONObject().put("format", "png"))
        )
        assertEquals(-1, capOptsOnly.windowId)
        assertEquals("png", capOptsOnly.options.getString("format"))

        val capWithWin = ApiArgNormalizer.resolveCaptureVisibleTabArgs(
            JSONArray().put(2).put(JSONObject().put("format", "jpeg"))
        )
        assertEquals(2, capWithWin.windowId)
        assertEquals("jpeg", capWithWin.options.getString("format"))

        val idsFromObj = ApiArgNormalizer.resolveUnregisterScriptIds(
            JSONArray().put(JSONObject().put("ids", JSONArray().put("s1")))
        )
        assertEquals(1, idsFromObj?.length())
        assertEquals("s1", idsFromObj?.getString(0))

        val idsFromArr = ApiArgNormalizer.resolveUnregisterScriptIds(JSONArray().put(JSONArray().put("s2")))
        assertEquals("s2", idsFromArr?.getString(0))
    }

    @Test
    fun resolveBrowsingDataRemoveArgsMergesTwoArgChromeForm() {
        val merged = ApiArgNormalizer.resolveBrowsingDataRemoveArgs(
            JSONArray()
                .put(JSONObject().put("since", 1000L))
                .put(JSONObject().put("history", true).put("cache", true))
        )
        assertEquals(1000L, merged.getLong("since"))
        assertTrue(merged.getJSONObject("dataToRemove").getBoolean("history"))
        assertTrue(merged.getJSONObject("dataToRemove").getBoolean("cache"))

        val alreadyNested = JSONObject()
            .put("since", 0L)
            .put("dataToRemove", JSONObject().put("downloads", true))
        val preserved = ApiArgNormalizer.resolveBrowsingDataRemoveArgs(JSONArray().put(alreadyNested))
        assertTrue(preserved.getJSONObject("dataToRemove").getBoolean("downloads"))
    }

    @Test
    fun resolveTabIdDetailsHandlesNumberAndObject() {
        val fromInt = ApiArgNormalizer.resolveTabIdDetails(JSONArray().put(42))
        assertEquals(42, fromInt.getInt("tabId"))

        val fromObj = ApiArgNormalizer.resolveTabIdDetails(JSONArray().put(JSONObject().put("tabId", 7)))
        assertEquals(7, fromObj.getInt("tabId"))

        val empty = ApiArgNormalizer.resolveTabIdDetails(JSONArray())
        assertEquals(0, empty.length())
    }

    @Test
    fun fileMatchPatternsAcceptWildcardHost() {
        assertTrue(ManifestParser.isValidMatchPattern("file://*/"))
        assertTrue(ManifestParser.isValidMatchPattern("file://*/*"))
        assertTrue(ManifestParser.isValidMatchPattern("file:///*"))
        assertTrue(ManifestParser.isValidMatchPattern("file:///tmp/page.html"))
        assertTrue(ManifestParser.isValidMatchPattern("ws://*/"))
        assertTrue(ManifestParser.isValidMatchPattern("wss://*/"))
        assertTrue(ManifestParser.isValidMatchPattern("wss://*.example.com/*"))
        assertFalse(ManifestParser.isValidMatchPattern("file:///"))
        assertFalse(ManifestParser.isValidMatchPattern("file://evil.com/*"))
    }

    @Test
    fun toStringListHandlesSingleAndArrayInputs() {
        assertEquals(listOf("a"), ApiArgNormalizer.toStringList("a"))
        assertEquals(listOf("x", "y"), ApiArgNormalizer.toStringList(JSONArray().put("x").put("").put("y")))
        assertEquals(emptyList<String>(), ApiArgNormalizer.toStringList(null))
        assertEquals(emptyList<String>(), ApiArgNormalizer.toStringList(""))
    }
}
