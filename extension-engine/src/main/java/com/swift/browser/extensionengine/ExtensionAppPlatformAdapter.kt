package com.swift.browser.extensionengine

import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Swift Browser-owned adapter for legacy Chrome App platform APIs:
 *   - `app.window.{create, current, getAll}`
 *   - `fileSystem.{getDisplayPath, isRestorable, restoreEntry, retainEntry}`
 *
 * State is tracked natively inside `:extension-engine` via [NativeExtensionCoreBridge].
 * Zero dependency on `:kiwi-extension-engine`.
 */
class ExtensionAppPlatformAdapter(
    private val registry: ExtensionRegistry
) {
    fun canHandle(api: String): Boolean = canHandleApi(api)

    fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "app.window.create" -> createWindow(extId, args)
            "app.window.current" -> getCurrentWindow(extId)
            "app.window.getAll" -> NativeExtensionCoreBridge.appWindowList(extId) ?: JSONArray()
            "fileSystem.retainEntry" -> retainEntry(extId, args)
            "fileSystem.restoreEntry" -> restoreEntry(extId, args)
            "fileSystem.isRestorable" -> isRestorable(extId, args)
            "fileSystem.getDisplayPath" -> getDisplayPath(args)
            else -> throw UnsupportedOperationException("Unsupported app/fileSystem API: $api")
        }
    }

    private fun createWindow(extId: String, args: JSONArray): JSONObject {
        val rawUrl = args.optString(0, "").trim()
        val options = args.optJSONObject(1) ?: JSONObject()
        val winId = options.optString("id", "").ifBlank { "win_${System.currentTimeMillis()}" }
        val inner = options.optJSONObject("innerBounds") ?: options.optJSONObject("bounds")
        val width = inner?.optInt("width", 800) ?: 800
        val height = inner?.optInt("height", 600) ?: 600
        val resolvedUrl = when {
            rawUrl.isBlank() -> "chrome-extension://$extId/"
            rawUrl.startsWith("http://") || rawUrl.startsWith("https://") || rawUrl.startsWith("chrome-extension://") -> rawUrl
            else -> "chrome-extension://$extId/${rawUrl.removePrefix("/")}"
        }
        return NativeExtensionCoreBridge.appWindowCreate(extId, winId, resolvedUrl, width, height)
            ?: JSONObject().apply {
                put("id", winId)
                put("url", resolvedUrl)
                put("width", width)
                put("height", height)
                put("state", "normal")
            }
    }

    private fun getCurrentWindow(extId: String): Any {
        val list = NativeExtensionCoreBridge.appWindowList(extId) ?: return JSONObject.NULL
        return if (list.length() > 0) list.optJSONObject(0) ?: JSONObject.NULL else JSONObject.NULL
    }

    private fun retainEntry(extId: String, args: JSONArray): String {
        val path = extractEntryPath(args.opt(0))
        if (path.isBlank()) throw IllegalArgumentException("fileSystem.retainEntry requires an entry path")
        return NativeExtensionCoreBridge.fsRetain(extId, path)
            ?: throw IllegalStateException("FILESYSTEM_RETAIN_FAILED")
    }

    private fun restoreEntry(extId: String, args: JSONArray): JSONObject {
        val entryId = args.optString(0, "").trim()
        if (entryId.isEmpty()) throw IllegalArgumentException("fileSystem.restoreEntry requires entryId")
        val path = NativeExtensionCoreBridge.fsRestore(extId, entryId)
            ?: throw IllegalArgumentException("FILESYSTEM_ENTRY_NOT_FOUND: $entryId")
        return JSONObject().apply {
            put("id", entryId)
            put("fullPath", path)
            put("name", File(path).name)
            put("isFile", !File(path).isDirectory)
            put("isDirectory", File(path).isDirectory)
        }
    }

    private fun isRestorable(extId: String, args: JSONArray): Boolean {
        val entryId = args.optString(0, "").trim()
        if (entryId.isEmpty()) return false
        return !NativeExtensionCoreBridge.fsRestore(extId, entryId).isNullOrBlank()
    }

    private fun getDisplayPath(args: JSONArray): String {
        return extractEntryPath(args.opt(0))
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "app.window.create" ||
                api == "app.window.current" ||
                api == "app.window.getAll" ||
                api == "fileSystem.getDisplayPath" ||
                api == "fileSystem.isRestorable" ||
                api == "fileSystem.restoreEntry" ||
                api == "fileSystem.retainEntry"
        }

        fun extractEntryPath(raw: Any?): String {
            return when (raw) {
                is String -> raw.trim()
                is JSONObject -> raw.optString("fullPath", "").ifBlank { raw.optString("path", "") }.trim()
                else -> ""
            }
        }
    }
}
