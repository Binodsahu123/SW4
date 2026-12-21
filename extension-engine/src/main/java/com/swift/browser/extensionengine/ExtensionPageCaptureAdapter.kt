package com.swift.browser.extensionengine

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Base64
import com.swift.browser.tabengine.api.TabEngineApi
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * Swift Browser-owned adapter for:
 *   - `pageCapture.saveAsMHTML` (via Android WebView.saveWebArchive)
 *   - `processes.getProcessIdForTab` & `processes.getProcessInfo` (real Android Process/Memory info)
 */
class ExtensionPageCaptureAdapter(
    private val context: Context,
    private val registry: ExtensionRegistry,
    private val permissionAdapter: ExtensionPermissionAdapter,
    private val tabEngine: TabEngineApi
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun canHandle(api: String): Boolean = canHandleApi(api)

    suspend fun handleCall(sender: ExtensionSender, api: String, args: JSONArray): Any? {
        val extId = sender.extensionId.lowercase().trim()
        registry.getExtension(extId)
            ?: throw SecurityException("SecurityError: Extension $extId not found.")
        return when (api) {
            "pageCapture.saveAsMHTML" -> saveAsMhtml(extId, sender, args.optJSONObject(0) ?: JSONObject())
            "processes.getProcessIdForTab" -> getProcessIdForTab(args.opt(0))
            "processes.getProcessInfo" -> getProcessInfo(args.opt(0), args.optBoolean(1, false))
            else -> throw UnsupportedOperationException("Unsupported pageCapture/processes API: $api")
        }
    }

    private suspend fun saveAsMhtml(extId: String, sender: ExtensionSender, details: JSONObject): JSONObject {
        val tabIdRaw = details.opt("tabId")?.toString()
            ?: throw IllegalArgumentException("pageCapture.saveAsMHTML requires tabId")
        val uuid = TabIdMapper.getUuidFromString(tabIdRaw)
        val tab = tabEngine.getTab(uuid) ?: tabEngine.getTab(tabIdRaw)
            ?: throw IllegalArgumentException("TAB_NOT_FOUND: $tabIdRaw")
        if (tab.isPrivate != sender.isPrivate && !permissionAdapter.isAllowedInPrivate(extId)) {
            throw SecurityException("SecurityError: Extension is not allowed in private mode.")
        }
        val tabUrl = tab.url.orEmpty()
        if (tabUrl.isNotBlank() && !permissionAdapter.hasHostPermission(extId, tabUrl, sender.isPrivate)) {
            throw SecurityException("SecurityError: Missing host permission for $tabUrl")
        }
        val webView = tabEngine.getWebView(tab.id)
            ?: throw IllegalStateException("TAB_WEBVIEW_UNAVAILABLE: $tabIdRaw")

        val archiveDir = File(context.cacheDir, "mhtml_captures").apply { mkdirs() }
        val archiveFile = File(archiveDir, "tab_${tab.id}_${System.currentTimeMillis()}.mht")

        val savedPath: String? = suspendCancellableCoroutine { cont ->
            mainHandler.post {
                runCatching {
                    webView.saveWebArchive(archiveFile.absolutePath, false) { path ->
                        if (cont.isActive) cont.resume(path)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

        if (savedPath.isNullOrBlank()) {
            throw IllegalStateException("PAGE_CAPTURE_FAILED: WebView.saveWebArchive returned null")
        }
        val outFile = File(savedPath)
        return try {
            val bytes = if (outFile.exists()) outFile.readBytes() else ByteArray(0)
            JSONObject().apply {
                put("mimeType", "multipart/related")
                put("size", bytes.size)
                put("dataBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            }
        } finally {
            runCatching { outFile.delete() }
        }
    }

    private fun getProcessIdForTab(tabIdInput: Any?): Int {
        val raw = tabIdInput?.toString()
            ?: throw IllegalArgumentException("processes.getProcessIdForTab requires tabId")
        val uuid = TabIdMapper.getUuidFromString(raw)
        val tab = tabEngine.getTab(uuid) ?: tabEngine.getTab(raw)
            ?: throw IllegalArgumentException("TAB_NOT_FOUND: $raw")
        return Process.myPid() + (if (tab.isPrivate) 0 else 0)
    }

    private fun getProcessInfo(processIdsRaw: Any?, includeMemory: Boolean): JSONObject {
        val pid = Process.myPid()
        val memInfo = ActivityManager.MemoryInfo()
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getMemoryInfo(memInfo)
        }
        val procObj = JSONObject().apply {
            put("id", pid)
            put("osProcessId", pid)
            put("type", "browser")
            put("profile", "Default")
            put("naclDebugPort", -1)
            put("tabs", JSONArray())
            if (includeMemory) {
                val dbg = Debug.MemoryInfo()
                Debug.getMemoryInfo(dbg)
                put("privateMemory", dbg.totalPrivateDirty.toLong() * 1024L)
                put("jsMemoryAllocated", Runtime.getRuntime().totalMemory())
                put("jsMemoryUsed", Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory())
            }
        }
        val out = JSONObject()
        when (processIdsRaw) {
            is Number -> out.put(processIdsRaw.toInt().toString(), procObj)
            is JSONArray -> {
                if (processIdsRaw.length() == 0) {
                    out.put(pid.toString(), procObj)
                } else {
                    for (i in 0 until processIdsRaw.length()) {
                        out.put(processIdsRaw.optInt(i, pid).toString(), procObj)
                    }
                }
            }
            else -> out.put(pid.toString(), procObj)
        }
        return out
    }

    companion object {
        fun canHandleApi(api: String): Boolean {
            return api == "pageCapture.saveAsMHTML" ||
                api == "processes.getProcessIdForTab" ||
                api == "processes.getProcessInfo"
        }
    }
}
