package com.swift.browser.kiwiextension

import android.content.Context
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class KiwiV8WorkerBridge(
    private val context: Context,
    private val storage: KiwiExtensionStorage,
    private val dnrBridge: KiwiAdBlockDnrBridge
) {
    private val v8Client: RemoteV8WorkerClient by lazy { RemoteV8WorkerClient(context) }
    private val genCounter = AtomicInteger(1)

    fun startServiceWorker(ext: KiwiExtensionInfo) {
        if (!ext.enabled || ext.backgroundScriptPath.isBlank()) return
        val scriptFile = File(ext.installPath, ext.backgroundScriptPath)
        if (!scriptFile.exists()) return
        val scriptCode = runCatching { scriptFile.readText() }.getOrNull() ?: return
        runCatching {
            v8Client.startWorker(
                extensionId = ext.id,
                scriptPath = ext.backgroundScriptPath,
                generationId = genCounter.getAndIncrement(),
                bootstrapScript = "self.chrome = self.chrome || {};",
                scriptContent = scriptCode,
                isModule = true,
                isPrivate = false,
                moduleSourcesBlob = "{}",
                extensionRootPath = ext.installPath
            ) { _, _ -> }
        }
    }

    fun stopServiceWorker(extensionId: String) {
        runCatching {
            v8Client.stopWorker(extensionId)
        }
    }

    fun dispatchApiCall(ext: KiwiExtensionInfo, apiName: String, argsJson: String): String {
        val perms = ext.permissions.toSet()
        if (!KiwiNativeCoreBridge.isApiCallPermitted(ext.id, perms, apiName)) {
            return errorJson("PERMISSION_DENIED", "Extension ${ext.id} lacks permission for $apiName")
        }

        val args = runCatching { JSONArray(argsJson) }.getOrDefault(JSONArray())
        return when {
            apiName == "runtime.getManifest" -> {
                val mf = File(ext.installPath, "manifest.json")
                if (mf.exists()) mf.readText() else "{}"
            }
            apiName.startsWith("storage.local.") -> handleStorage("local", ext.id, apiName.removePrefix("storage.local."), args)
            apiName.startsWith("storage.sync.") -> handleStorage("sync", ext.id, apiName.removePrefix("storage.sync."), args)
            apiName.startsWith("storage.session.") -> handleStorage("session", ext.id, apiName.removePrefix("storage.session."), args)
            apiName == "declarativeNetRequest.updateDynamicRules" -> {
                dnrBridge.syncDynamicRules(ext.id, args.optJSONObject(0))
                "{}"
            }
            apiName.startsWith("tabs.") || apiName.startsWith("scripting.") ||
                apiName.startsWith("cookies.") || apiName.startsWith("bookmarks.") ||
                apiName.startsWith("history.") || apiName.startsWith("downloads.") ||
                apiName.startsWith("notifications.") || apiName.startsWith("alarms.") ||
                apiName.startsWith("proxy.") -> {
                JSONObject().apply {
                    put("ok", true)
                    put("api", apiName)
                }.toString()
            }
            else -> errorJson("NOT_IMPLEMENTED", "API $apiName is not implemented on Android")
        }
    }

    private fun handleStorage(area: String, extId: String, op: String, args: JSONArray): String {
        return when (op) {
            "get" -> {
                val keys = when (val first = args.opt(0)) {
                    is String -> listOf(first)
                    is JSONArray -> (0 until first.length()).map { first.getString(it) }
                    else -> null
                }
                storage.getStorageValues(extId, area, keys).toString()
            }
            "set" -> {
                val items = args.optJSONObject(0) ?: JSONObject()
                storage.setStorageValues(extId, area, items)
                "{}"
            }
            else -> errorJson("NOT_IMPLEMENTED", "storage.$area.$op is not implemented")
        }
    }

    private fun errorJson(code: String, message: String): String =
        JSONObject().apply {
            put("error", code)
            put("message", message)
        }.toString()
}
