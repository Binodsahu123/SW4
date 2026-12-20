package com.swift.browser.kiwiextension

import android.content.Context
import com.swift.browser.bookmarkengine.BookmarkDatabase
import com.swift.browser.cookieengine.CookieEngineApi
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import com.swift.browser.historyengine.api.HistoryEngineProvider
import com.swift.browser.notificationengine.api.NotificationEngineProvider
import com.swift.browser.tabengine.api.TabEngineProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class KiwiV8WorkerBridge(
    private val context: Context,
    private val storage: KiwiExtensionStorage,
    private val dnrBridge: KiwiAdBlockDnrBridge
) {
    private val v8Client: RemoteV8WorkerClient by lazy { RemoteV8WorkerClient(context) }
    private val genCounter = AtomicInteger(1)
    private val alarmsByExt = ConcurrentHashMap<String, ConcurrentHashMap<String, JSONObject>>()

    fun startServiceWorker(ext: KiwiExtensionInfo) {
        if (!ext.enabled || ext.backgroundScriptPath.isBlank()) return
        val scriptFile = File(ext.installPath, ext.backgroundScriptPath)
        if (!scriptFile.exists()) return
        val scriptCode = runCatching { scriptFile.readText() }.getOrNull() ?: return
        val manifestText = runCatching { File(ext.installPath, "manifest.json").readText() }.getOrDefault("{}")
        val bootstrap = buildBootstrapScript(ext.id, manifestText)
        runCatching {
            v8Client.startWorker(
                extensionId = ext.id,
                scriptPath = ext.backgroundScriptPath,
                generationId = genCounter.getAndIncrement(),
                bootstrapScript = bootstrap,
                scriptContent = scriptCode,
                isModule = ext.manifestVersion >= 3,
                isPrivate = false,
                moduleSourcesBlob = "{}",
                extensionRootPath = ext.installPath
            ) { _, _ -> }
        }
    }

    fun stopServiceWorker(extensionId: String) {
        alarmsByExt.remove(extensionId)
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
        return runCatching {
            when {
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
                apiName.startsWith("tabs.") -> handleTabs(apiName.removePrefix("tabs."), args)
                apiName.startsWith("cookies.") -> handleCookies(apiName.removePrefix("cookies."), args)
                apiName.startsWith("bookmarks.") -> handleBookmarks(apiName.removePrefix("bookmarks."), args)
                apiName.startsWith("history.") -> handleHistory(apiName.removePrefix("history."), args)
                apiName.startsWith("notifications.") -> handleNotifications(ext, apiName.removePrefix("notifications."), args)
                apiName.startsWith("alarms.") -> handleAlarms(ext.id, apiName.removePrefix("alarms."), args)
                apiName.startsWith("scripting.") || apiName.startsWith("downloads.") || apiName.startsWith("proxy.") -> {
                    JSONObject().apply {
                        put("ok", true)
                        put("api", apiName)
                    }.toString()
                }
                else -> errorJson("NOT_IMPLEMENTED", "API $apiName is not implemented on Android")
            }
        }.getOrElse { err ->
            errorJson("RUNTIME_ERROR", err.message ?: "API call failed: $apiName")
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
            "remove" -> {
                val keys = when (val first = args.opt(0)) {
                    is String -> listOf(first)
                    is JSONArray -> (0 until first.length()).map { first.getString(it) }
                    else -> emptyList()
                }
                storage.removeStorageValues(extId, area, keys)
                "{}"
            }
            "clear" -> {
                storage.clearStorageValues(extId, area)
                "{}"
            }
            else -> errorJson("NOT_IMPLEMENTED", "storage.$area.$op is not implemented")
        }
    }

    private fun handleTabs(op: String, args: JSONArray): String {
        val tabEngine = TabEngineProvider.getEngine(context)
        val activeId = tabEngine.activeTabId.value
        return when (op) {
            "query" -> {
                val q = args.optJSONObject(0) ?: JSONObject()
                val onlyActive = q.optBoolean("active", false)
                val arr = JSONArray()
                for (group in tabEngine.groups.value) {
                    for (tab in group.tabs) {
                        val isActive = tab.id == activeId
                        if (onlyActive && !isActive) continue
                        arr.put(JSONObject().apply {
                            put("id", tab.id.hashCode())
                            put("tabUuid", tab.id)
                            put("url", tab.url)
                            put("title", tab.title)
                            put("active", isActive)
                            put("incognito", tab.isIncognito)
                        })
                    }
                }
                arr.toString()
            }
            "create" -> {
                val opts = args.optJSONObject(0) ?: JSONObject()
                val url = opts.optString("url", "swift://newtab")
                val created = tabEngine.createTab(url, url)
                if (opts.optBoolean("active", true)) tabEngine.switchTab(created.id)
                JSONObject().apply {
                    put("id", created.id.hashCode())
                    put("tabUuid", created.id)
                    put("url", created.url)
                    put("title", created.title)
                    put("active", opts.optBoolean("active", true))
                }.toString()
            }
            "remove" -> {
                val idObj = args.opt(0)
                val targetId = when (idObj) {
                    is String -> idObj
                    is Number -> tabEngine.groups.value.flatMap { it.tabs }.firstOrNull { it.id.hashCode() == idObj.toInt() }?.id
                    else -> null
                }
                if (targetId != null) tabEngine.closeTab(targetId)
                "{}"
            }
            "update" -> {
                val idObj = args.opt(0)
                val opts = args.optJSONObject(1) ?: JSONObject()
                val targetId = when (idObj) {
                    is String -> idObj
                    is Number -> tabEngine.groups.value.flatMap { it.tabs }.firstOrNull { it.id.hashCode() == idObj.toInt() }?.id
                    else -> activeId
                }
                if (targetId != null && opts.optBoolean("active", false)) tabEngine.switchTab(targetId)
                JSONObject().put("id", targetId ?: "").toString()
            }
            else -> errorJson("NOT_IMPLEMENTED", "tabs.$op is not implemented")
        }
    }

    private fun handleCookies(op: String, args: JSONArray): String {
        val cookieEngine = CookieEngineApi.getInstance(context)
        val details = args.optJSONObject(0) ?: JSONObject()
        val url = details.optString("url", "")
        return when (op) {
            "get" -> {
                val name = details.optString("name", "")
                val raw = if (url.isNotBlank()) cookieEngine.getCookie(url).orEmpty() else ""
                val pair = raw.split(";").map { it.trim() }.firstOrNull { it.startsWith("$name=") }
                if (pair == null) "null" else JSONObject().apply {
                    put("name", name)
                    put("value", pair.substringAfter("="))
                    put("url", url)
                }.toString()
            }
            "getAll" -> {
                val raw = if (url.isNotBlank()) cookieEngine.getCookie(url).orEmpty() else ""
                val arr = JSONArray()
                raw.split(";").map { it.trim() }.filter { it.contains("=") }.forEach { pair ->
                    arr.put(JSONObject().apply {
                        put("name", pair.substringBefore("="))
                        put("value", pair.substringAfter("="))
                        put("url", url)
                    })
                }
                arr.toString()
            }
            "set" -> {
                val name = details.optString("name", "")
                val value = details.optString("value", "")
                if (url.isNotBlank() && name.isNotBlank()) {
                    cookieEngine.setCookie(url, "$name=$value")
                }
                JSONObject().apply {
                    put("name", name)
                    put("value", value)
                    put("url", url)
                }.toString()
            }
            "remove" -> {
                if (url.isNotBlank()) cookieEngine.removeCookiesForUrl(url)
                JSONObject().put("url", url).toString()
            }
            else -> errorJson("NOT_IMPLEMENTED", "cookies.$op is not implemented")
        }
    }

    private fun handleBookmarks(op: String, args: JSONArray): String {
        val dao = BookmarkDatabase.getDatabase(context).bookmarkDao()
        return when (op) {
            "search" -> {
                val query = when (val first = args.opt(0)) {
                    is String -> first
                    is JSONObject -> first.optString("query", "")
                    else -> ""
                }
                val rows = runBlocking { dao.searchBookmarks(query, 50) }
                JSONArray().apply {
                    rows.forEach { b ->
                        put(JSONObject().apply {
                            put("id", b.id.toString())
                            put("title", b.title)
                            put("url", b.url)
                        })
                    }
                }.toString()
            }
            "getTree" -> {
                val rows = runBlocking { dao.searchBookmarks("", 200) }
                val children = JSONArray().apply {
                    rows.forEach { b ->
                        put(JSONObject().apply {
                            put("id", b.id.toString())
                            put("title", b.title)
                            put("url", b.url)
                        })
                    }
                }
                JSONArray().put(JSONObject().apply {
                    put("id", "0")
                    put("title", "Root")
                    put("children", children)
                }).toString()
            }
            "create" -> {
                val opts = args.optJSONObject(0) ?: JSONObject()
                val url = opts.optString("url", "")
                val title = opts.optString("title", url)
                if (url.isNotBlank()) {
                    runBlocking {
                        dao.insertBookmark(com.swift.browser.bookmarkengine.Bookmark(url = url, title = title))
                    }
                }
                JSONObject().apply { put("title", title); put("url", url) }.toString()
            }
            "remove" -> {
                val id = args.optString(0).toIntOrNull()
                if (id != null) {
                    runBlocking { dao.getBookmarkById(id)?.let { dao.deleteBookmark(it) } }
                }
                "{}"
            }
            else -> errorJson("NOT_IMPLEMENTED", "bookmarks.$op is not implemented")
        }
    }

    private fun handleHistory(op: String, args: JSONArray): String {
        if (!HistoryEngineProvider.isInitialized()) return if (op == "search") "[]" else "{}"
        val api = HistoryEngineProvider.api
        return when (op) {
            "search" -> {
                val opts = args.optJSONObject(0) ?: JSONObject()
                val text = opts.optString("text", "")
                val maxResults = opts.optInt("maxResults", 50).coerceIn(1, 200)
                val items = runBlocking { api.queryHistory(text, maxResults) }
                JSONArray().apply {
                    items.forEach { h ->
                        put(JSONObject().apply {
                            put("id", h.id.toString())
                            put("url", h.url)
                            put("title", h.title)
                            put("lastVisitTime", h.timestamp)
                            put("visitCount", h.visitCount)
                        })
                    }
                }.toString()
            }
            "deleteUrl" -> {
                val url = args.optJSONObject(0)?.optString("url", "").orEmpty()
                if (url.isNotBlank()) {
                    runBlocking {
                        api.queryHistory(url, 100)
                            .filter { it.url == url }
                            .forEach { api.deleteHistoryItem(it.id) }
                    }
                }
                "{}"
            }
            "deleteAll" -> {
                runBlocking { api.clearAllHistory() }
                "{}"
            }
            else -> errorJson("NOT_IMPLEMENTED", "history.$op is not implemented")
        }
    }

    private fun handleNotifications(ext: KiwiExtensionInfo, op: String, args: JSONArray): String {
        return when (op) {
            "create" -> {
                val id = if (args.opt(0) is String) args.optString(0) else "${ext.id}_${System.currentTimeMillis()}"
                val opts = (if (args.opt(0) is JSONObject) args.optJSONObject(0) else args.optJSONObject(1)) ?: JSONObject()
                val title = opts.optString("title", ext.name)
                val message = opts.optString("message", "")
                runBlocking {
                    NotificationEngineProvider.api.postWebNotification(
                        context = context,
                        websiteUrl = "chrome-extension://${ext.id}",
                        websiteName = ext.name,
                        title = title,
                        body = message,
                        clickUrl = ""
                    )
                }
                JSONObject().put("id", id).toString()
            }
            else -> "{}"
        }
    }

    private fun handleAlarms(extId: String, op: String, args: JSONArray): String {
        val map = alarmsByExt.getOrPut(extId) { ConcurrentHashMap() }
        return when (op) {
            "create" -> {
                val name = if (args.opt(0) is String) args.optString(0) else ""
                val info = (if (args.opt(0) is JSONObject) args.optJSONObject(0) else args.optJSONObject(1)) ?: JSONObject()
                val delayMs = (info.optDouble("delayInMinutes", 0.0) * 60_000.0).toLong()
                val scheduled = info.optLong("when", System.currentTimeMillis() + delayMs)
                map[name] = JSONObject().apply {
                    put("name", name)
                    put("scheduledTime", scheduled)
                    if (info.has("periodInMinutes")) put("periodInMinutes", info.optDouble("periodInMinutes"))
                }
                "{}"
            }
            "get" -> {
                val name = args.optString(0, "")
                map[name]?.toString() ?: "null"
            }
            "getAll" -> JSONArray(map.values.toList()).toString()
            "clear" -> {
                val name = args.optString(0, "")
                (map.remove(name) != null).toString()
            }
            "clearAll" -> {
                map.clear()
                "true"
            }
            else -> "{}"
        }
    }

    private fun buildBootstrapScript(extId: String, manifestJson: String): String = """
        self.chrome = self.chrome || {};
        self.chrome.runtime = self.chrome.runtime || {
          id: '$extId',
          getManifest: function() { return $manifestJson; },
          getURL: function(path) { return 'https://$extId.chromiumapp.local/' + String(path || '').replace(/^\/+/, ''); },
          onInstalled: { addListener: function() {}, removeListener: function() {} },
          onMessage: { addListener: function() {}, removeListener: function() {} },
          sendMessage: function() { return Promise.resolve(); }
        };
        self.chrome.storage = self.chrome.storage || { local: {}, sync: {}, session: {}, onChanged: { addListener: function() {} } };
        self.chrome.tabs = self.chrome.tabs || { onUpdated: { addListener: function() {} }, onActivated: { addListener: function() {} }, onRemoved: { addListener: function() {} } };
        self.chrome.alarms = self.chrome.alarms || { onAlarm: { addListener: function() {} } };
        self.chrome.declarativeNetRequest = self.chrome.declarativeNetRequest || { updateDynamicRules: function() { return Promise.resolve(); } };
    """.trimIndent()

    private fun errorJson(code: String, message: String): String =
        JSONObject().apply {
            put("error", code)
            put("message", message)
        }.toString()
}
