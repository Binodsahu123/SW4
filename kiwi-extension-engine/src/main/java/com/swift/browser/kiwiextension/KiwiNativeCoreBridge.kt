package com.swift.browser.kiwiextension

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * JNI bridge to `libkiwi_extension_core.so` (C++17 Kiwi ManifestHandler,
 * ExtensionRegistry, and UI ActionStore).
 */
object KiwiNativeCoreBridge {
    private const val TAG = "KiwiNativeCoreBridge"
    private const val LIB = "kiwi_extension_core"
    private val loadAttempted = AtomicBoolean(false)
    @Volatile private var loaded = false

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        if (loadAttempted.compareAndSet(false, true)) {
            loaded = try {
                System.loadLibrary(LIB)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "libkiwi_extension_core.so unavailable; using Kotlin fallback", t)
                false
            }
        }
        return loaded
    }

    fun registerEnabled(extId: String, version: String, installPath: String, manifestVersion: Int): Int {
        if (extId.isBlank() || !ensureLoaded()) return 0
        return runCatching { nativeRegisterEnabled(extId, version, installPath, manifestVersion) }.getOrDefault(0)
    }

    fun disableExtension(extId: String): Boolean {
        if (extId.isBlank() || !ensureLoaded()) return false
        return runCatching { nativeDisableExtension(extId) }.getOrDefault(false)
    }

    fun removeExtension(extId: String): Boolean {
        if (extId.isBlank() || !ensureLoaded()) return false
        return runCatching { nativeRemoveExtension(extId) }.getOrDefault(false)
    }

    fun getRegistryJson(includeMask: Int = 31): JSONArray {
        if (!ensureLoaded()) return JSONArray()
        return runCatching { JSONArray(nativeGetRegistryJson(includeMask)) }.getOrDefault(JSONArray())
    }

    fun registerManifest(
        extId: String,
        manifestVersion: Int,
        name: String,
        version: String,
        defaultLocale: String = "",
        incognitoMode: Int = 0,
        extensionPagesCsp: String = "",
        sandboxCsp: String = "",
        sandboxPages: List<String> = emptyList(),
        optionsPage: String = "",
        optionsOpenInTab: Boolean = false,
        defaultPopup: String = "",
        defaultTitle: String = "",
        iconPath: String = "",
        backgroundServiceWorker: String = "",
        backgroundIsModule: Boolean = false,
        backgroundPage: String = "",
        backgroundPersistent: Boolean = false,
        warEntriesEncoded: String = ""
    ) {
        if (extId.isBlank() || !ensureLoaded()) return
        runCatching {
            nativeRegisterManifest(
                extId, manifestVersion, name, version, defaultLocale,
                incognitoMode, extensionPagesCsp, sandboxCsp, sandboxPages.joinToString("\n"),
                optionsPage, optionsOpenInTab, defaultPopup, defaultTitle, iconPath,
                backgroundServiceWorker, backgroundIsModule, backgroundPage, backgroundPersistent,
                warEntriesEncoded
            )
        }
    }

    fun isResourceWebAccessible(extId: String, relativePath: String, initiatorUrl: String): Boolean? {
        if (extId.isBlank() || relativePath.isBlank() || !ensureLoaded()) return null
        return runCatching { nativeIsResourceWebAccessible(extId, relativePath, initiatorUrl) }.getOrNull()
    }

    fun getResourceCsp(extId: String, relativePath: String): String? {
        if (extId.isBlank() || !ensureLoaded()) return null
        return runCatching { nativeGetResourceCsp(extId, relativePath) }.getOrNull()
    }

    fun setActionBadgeText(extId: String, text: String) {
        if (extId.isBlank() || !ensureLoaded()) return
        runCatching { nativeSetActionBadgeText(extId, text) }
    }

    fun getActionStateJson(extId: String): JSONObject? {
        if (extId.isBlank() || !ensureLoaded()) return null
        return runCatching { JSONObject(nativeGetActionStateJson(extId)) }.getOrNull()
    }

    fun setGrantedPermissions(extId: String, permissions: List<String>) {
        if (extId.isBlank() || !ensureLoaded()) return
        runCatching { nativeSetGrantedPermissions(extId, permissions.joinToString("\n")) }
    }

    fun resolveApiRoute(extId: String, apiName: String): JSONObject? {
        if (extId.isBlank() || apiName.isBlank() || !ensureLoaded()) return null
        return runCatching { JSONObject(nativeResolveApiRouteJson(extId, apiName)) }.getOrNull()
    }

    fun registerContentScripts(extId: String, rulesEncoded: String) {
        if (extId.isBlank() || !ensureLoaded()) return
        runCatching { nativeRegisterContentScripts(extId, rulesEncoded) }
    }

    fun matchContentScripts(url: String, runAt: String): JSONArray {
        if (url.isBlank() || !ensureLoaded()) return JSONArray()
        return runCatching { JSONArray(nativeMatchContentScriptsJson(url, runAt)) }.getOrDefault(JSONArray())
    }

    fun getUpstreamConstants(): JSONObject? {
        if (!ensureLoaded()) return null
        return runCatching { JSONObject(nativeGetUpstreamConstantsJson()) }.getOrNull()
    }

    fun matchesUpstreamUrlPattern(pattern: String, url: String): Boolean? {
        if (pattern.isBlank() || url.isBlank() || !ensureLoaded()) return null
        return runCatching { nativeMatchesUpstreamUrlPattern(pattern, url) }.getOrNull()
    }

    fun isExtensionDownload(url: String, mimeType: String = "", contentDisposition: String = ""): Boolean? {
        if (url.isBlank() || !ensureLoaded()) return null
        return runCatching { nativeIsExtensionDownload(url, mimeType, contentDisposition) }.getOrNull()
    }

    fun buildWebstoreCrxUrl(extensionId: String, prodVersion: String = "124.0.0.0"): String? {
        if (extensionId.isBlank() || !ensureLoaded()) return null
        return runCatching { nativeBuildWebstoreCrxUrl(extensionId, prodVersion) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun inspectCrxHeader(packageBytes: ByteArray): JSONObject? {
        if (packageBytes.isEmpty() || !ensureLoaded()) return null
        return runCatching { JSONObject(nativeInspectCrxHeaderJson(packageBytes)) }.getOrNull()
    }

    fun isSafeArchiveEntryPath(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (!ensureLoaded()) return !entryName.contains("..") && !entryName.startsWith("/")
        return runCatching { nativeIsSafeArchiveEntryPath(entryName) }.getOrDefault(false)
    }

    private external fun nativeIsExtensionDownload(url: String, mimeType: String, contentDisposition: String): Boolean
    private external fun nativeBuildWebstoreCrxUrl(extensionId: String, prodVersion: String): String
    private external fun nativeInspectCrxHeaderJson(packageBytes: ByteArray): String
    private external fun nativeIsSafeArchiveEntryPath(entryName: String): Boolean

    private external fun nativeRegisterEnabled(extId: String, version: String, installPath: String, manifestVersion: Int): Int
    private external fun nativeDisableExtension(extId: String): Boolean
    private external fun nativeRemoveExtension(extId: String): Boolean
    private external fun nativeGetRegistryJson(includeMask: Int): String
    private external fun nativeRegisterManifest(
        extId: String,
        manifestVersion: Int,
        name: String,
        version: String,
        defaultLocale: String,
        incognitoMode: Int,
        extensionPagesCsp: String,
        sandboxCsp: String,
        sandboxPagesJoined: String,
        optionsPage: String,
        optionsOpenInTab: Boolean,
        defaultPopup: String,
        defaultTitle: String,
        iconPath: String,
        backgroundServiceWorker: String,
        backgroundIsModule: Boolean,
        backgroundPage: String,
        backgroundPersistent: Boolean,
        warEntriesEncoded: String
    )
    private external fun nativeIsResourceWebAccessible(extId: String, relativePath: String, initiatorUrl: String): Boolean
    private external fun nativeGetResourceCsp(extId: String, relativePath: String): String
    private external fun nativeSetActionBadgeText(extId: String, text: String)
    private external fun nativeGetActionStateJson(extId: String): String
    private external fun nativeSetGrantedPermissions(extId: String, permissionsJoined: String)
    private external fun nativeResolveApiRouteJson(extId: String, apiName: String): String
    private external fun nativeRegisterContentScripts(extId: String, rulesEncoded: String)
    private external fun nativeMatchContentScriptsJson(url: String, runAt: String): String
    private external fun nativeGetUpstreamConstantsJson(): String
    private external fun nativeMatchesUpstreamUrlPattern(pattern: String, url: String): Boolean
}
