package com.swift.browser.extensionengine

import android.content.Context
import android.webkit.WebView
import com.swift.browser.cookieengine.CookieEngine
import com.swift.browser.cookieengine.CookieEngineApi
import com.swift.browser.historyengine.HistoryEngine
import com.swift.browser.downloadengine.DownloadEngine
import com.swift.browser.tabengine.api.TabEngineApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlin.coroutines.resume
import org.json.JSONObject

/** Real browsingData operations over Orion's canonical persistence engines. */
class ExtensionBrowsingDataAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val history: HistoryEngine,
    private val downloads: DownloadEngine,
    private val cookies: CookieEngine = CookieEngineApi.getInstance(context),
    private val tabEngine: TabEngineApi? = null
) {
    private fun verify(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: extension not found")
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "browsingData")) {
            throw SecurityException("SecurityError: browsingData permission required")
        }
    }

    private val supportedRemovalTypes = setOf("cache", "cookies", "downloads", "history")
    private val knownRemovalTypes = supportedRemovalTypes + setOf(
        "appcache", "fileSystems", "formData", "indexedDB", "localStorage", "passwords",
        "pluginData", "serviceWorkers", "webSQL"
    )

    private fun requestedRemovalTypes(data: JSONObject): Set<String> {
        val keys = data.keys().asSequence().toList()
        val unknown = keys.filter { it !in knownRemovalTypes }
        if (unknown.isNotEmpty()) throw IllegalArgumentException("Unknown browsingData data type(s): ${unknown.joinToString()}")
        return keys.filter { data.optBoolean(it, false) }.toSet()
    }

    private suspend fun clearWebViewCache() {
        withContext(Dispatchers.Main) {
            val liveViews = tabEngine?.getAllWebViews()?.values?.distinct().orEmpty()
            if (liveViews.isNotEmpty()) {
                liveViews.forEach { it.clearCache(true) }
            } else {
                // WebView cache is app-wide. A temporary WebView is only used when no browser
                // WebView currently exists; no data is fabricated or reported before clearing.
                val temporary = WebView(context)
                try { temporary.clearCache(true) } finally { temporary.destroy() }
            }
        }
    }

    suspend fun remove(sender: ExtensionSender, options: JSONObject) {
        verify(sender)
        val since = options.optLong("since", 0L)
        if (since < 0L) throw IllegalArgumentException("browsingData.since must be a non-negative epoch-millisecond timestamp")
        val data = options.optJSONObject("dataToRemove") ?: throw IllegalArgumentException("browsingData.remove requires dataToRemove")
        val preserve = options.optJSONObject("dataToPreserve") ?: JSONObject()
        val requested = requestedRemovalTypes(data)
        val selected = requested.filterNot { preserve.optBoolean(it, false) }.toSet()
        val unsupported = selected - supportedRemovalTypes
        if (unsupported.isNotEmpty()) {
            throw UnsupportedOperationException(
                "This WebView host cannot truthfully remove browsing data type(s): ${unsupported.joinToString()}; no data was removed"
            )
        }
        if ("cookies" in selected && since != 0L) {
            throw UnsupportedOperationException("Cookie time-filtered removal is not exposed by Android WebView CookieManager; no data was removed")
        }
        if ("cache" in selected && since != 0L) {
            throw UnsupportedOperationException("Android WebView clearCache cannot restrict removal by timestamp; no data was removed")
        }

        // Preflight is complete before the first destructive operation. Cross-engine deletes
        // cannot be transactionally rolled back, so each backend exception is propagated.
        if ("history" in selected) {
            if (since == 0L) history.clearAllHistory() else history.deleteHistorySince(since)
        }
        if ("downloads" in selected) {
            val items = downloads.getDownloadsFlow().first()
            items.filter { since == 0L || it.timestamp >= since }.forEach { downloads.deleteDownload(it.id) }
        }
        if ("cookies" in selected) {
            suspendCancellableCoroutine<Unit> { cont ->
                cookies.removeAllCookies { if (cont.isActive) cont.resume(Unit) }
            }
        }
        if ("cache" in selected) clearWebViewCache()
    }

    suspend fun removeHistory(sender: ExtensionSender, options: JSONObject) = remove(
        sender, JSONObject().put("since", options.optLong("since", 0L)).put("dataToRemove", JSONObject().put("history", true))
    )

    suspend fun removeDownloads(sender: ExtensionSender, options: JSONObject) = remove(
        sender, JSONObject().put("since", options.optLong("since", 0L)).put("dataToRemove", JSONObject().put("downloads", true))
    )

    suspend fun removeCookies(sender: ExtensionSender, options: JSONObject) = remove(
        sender, JSONObject().put("since", options.optLong("since", 0L)).put("dataToRemove", JSONObject().put("cookies", true))
    )

    suspend fun removeCache(sender: ExtensionSender, options: JSONObject) = remove(
        sender, JSONObject().put("since", options.optLong("since", 0L)).put("dataToRemove", JSONObject().put("cache", true))
    )

    suspend fun removeBookmarks(sender: ExtensionSender, options: JSONObject) = remove(
        sender, JSONObject().put("since", options.optLong("since", 0L)).put("dataToRemove", JSONObject().put("bookmarks", true))
    )

    fun settings(sender: ExtensionSender): JSONObject {
        verify(sender)
        val dataTypes = JSONObject().apply {
            put("cache", true)
            put("cookies", true)
            put("downloads", true)
            put("history", true)
            put("appcache", false)
            put("fileSystems", false)
            put("formData", false)
            put("indexedDB", false)
            put("localStorage", false)
            put("passwords", false)
            put("pluginData", false)
            put("serviceWorkers", false)
            put("webSQL", false)
        }
        return JSONObject().apply {
            put("options", JSONObject().put("since", 0))
            put("dataToRemove", JSONObject(dataTypes.toString()))
            put("dataRemovalPermitted", JSONObject(dataTypes.toString()))
        }
    }
}
