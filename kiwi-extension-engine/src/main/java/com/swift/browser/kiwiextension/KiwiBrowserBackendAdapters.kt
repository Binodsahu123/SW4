package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.CookieManager
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import com.swift.browser.adblockrustengine.BraveAdBlockEngine
import com.swift.browser.bookmarkengine.api.BookmarkEngineApi
import com.swift.browser.bookmarkengine.api.BookmarkEngineImpl
import com.swift.browser.downloadengine.DownloadEngineProvider
import com.swift.browser.historyengine.api.HistoryEngineProvider
import com.swift.browser.tabengine.api.TabEngineProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/**
 * Modular backend adapter layer for `:kiwi-extension-engine`.
 *
 * Connects ported Kiwi extension APIs (`tabs`, `cookies`, `proxy`, `bookmarks`,
 * `history`, `downloads`, `declarativeNetRequest`) to Swift Browser's dedicated
 * Gradle modules without touching the legacy `:extension-engine`.
 */
class KiwiBrowserBackendAdapters(private val context: Context) {

    private val appContext = context.applicationContext
    private val adapterScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val bookmarkEngine: BookmarkEngineApi by lazy {
        BookmarkEngineImpl(appContext, adapterScope)
    }
    private val dynamicDnrRulesByExt = ConcurrentHashMap<String, List<String>>()
    private val sessionStorageByExt = ConcurrentHashMap<String, ConcurrentHashMap<String, Any?>>()
    private val alarmsByExt = ConcurrentHashMap<String, ConcurrentHashMap<String, JSONObject>>()
    private val grantedPermsByExt = ConcurrentHashMap<String, MutableSet<String>>()
    private val declaredOptionalPermsByExt = ConcurrentHashMap<String, Set<String>>()
    private val storagePrefs by lazy {
        appContext.getSharedPreferences("kiwi_extension_storage", Context.MODE_PRIVATE)
    }

    fun queryTabsJson(): JSONArray {
        val out = JSONArray()
        val tabEngine = runCatching { TabEngineProvider.getEngine(appContext) }.getOrNull() ?: return out
        val tabs = runCatching { tabEngine.groups.value.flatMap { it.tabs } }.getOrNull() ?: return out
        val activeId = runCatching { tabEngine.getActiveTab()?.id }.getOrNull()
        for ((index, tab) in tabs.withIndex()) {
            out.put(JSONObject().apply {
                put("id", KiwiTabIdMapper.getIntId(tab.id))
                put("tabUuid", tab.id)
                put("index", index)
                put("url", tab.url)
                put("title", tab.title)
                put("active", tab.id == activeId)
                put("incognito", tab.isPrivate)
            })
        }
        return out
    }

    fun getCookiesForUrl(url: String): String {
        return runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
    }

    fun getCookiesListJson(url: String): JSONArray {
        val out = JSONArray()
        val raw = getCookiesForUrl(url)
        if (raw.isBlank()) return out
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        for (pair in raw.split(";")) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val name = pair.substring(0, idx).trim()
            val value = pair.substring(idx + 1).trim()
            if (name.isEmpty()) continue
            out.put(JSONObject().apply {
                put("name", name)
                put("value", value)
                put("domain", host)
                put("path", "/")
                put("secure", url.startsWith("https://", ignoreCase = true))
                put("httpOnly", false)
            })
        }
        return out
    }

    fun searchBookmarksJson(query: String, limit: Int = 50): JSONArray {
        val out = JSONArray()
        val results = runCatching {
            runBlocking(Dispatchers.IO) { bookmarkEngine.searchBookmarks(query, limit) }
        }.getOrDefault(emptyList())
        for (b in results) {
            out.put(JSONObject().apply {
                put("id", b.id.toString())
                put("title", b.title)
                put("url", b.url)
            })
        }
        return out
    }

    fun addBookmarkJson(url: String, title: String): JSONObject {
        val created = runCatching {
            runBlocking(Dispatchers.IO) { bookmarkEngine.addBookmarkAndGet(url, title) }
        }.getOrNull() ?: return JSONObject()
        return JSONObject().apply {
            put("id", created.id.toString())
            put("title", created.title)
            put("url", created.url)
        }
    }

    fun searchHistoryJson(query: String, startTime: Long, endTime: Long, limit: Int = 100): JSONArray {
        val out = JSONArray()
        if (!HistoryEngineProvider.isInitialized()) return out
        val results = runCatching {
            runBlocking(Dispatchers.IO) {
                HistoryEngineProvider.api.queryHistory(query, startTime, endTime, limit)
            }
        }.getOrDefault(emptyList())
        for (item in results) {
            out.put(JSONObject().apply {
                put("id", item.id.toString())
                put("url", item.url)
                put("title", item.title)
                put("lastVisitTime", item.timestamp)
            })
        }
        return out
    }

    fun startDownload(url: String, fileName: String, mimeType: String = "application/octet-stream"): Long {
        if (url.isBlank()) return -1L
        val resolvedName = fileName.ifBlank { url.substringAfterLast('/').substringBefore('?').ifBlank { "download.bin" } }
        return runCatching {
            runBlocking(Dispatchers.IO) {
                DownloadEngineProvider.getEngine(appContext).startDownload(
                    url = url,
                    fileName = resolvedName,
                    mimeType = mimeType,
                    threads = 4
                )
            }
        }.getOrDefault(-1L)
    }

    fun listDownloadsJson(): JSONArray {
        val out = JSONArray()
        val items = runCatching {
            runBlocking(Dispatchers.IO) {
                DownloadEngineProvider.getEngine(appContext).getDownloadsFlow().first()
            }
        }.getOrDefault(emptyList())
        for (d in items) {
            out.put(JSONObject().apply {
                put("id", d.id)
                put("url", d.url)
                put("filename", d.title)
                put("state", d.status)
            })
        }
        return out
    }

    fun syncDnrDynamicRules(extensionId: String, addRules: JSONArray?): Int {
        val lines = mutableListOf<String>()
        if (addRules != null) {
            for (i in 0 until addRules.length()) {
                val rule = addRules.optJSONObject(i) ?: continue
                val actionType = rule.optJSONObject("action")?.optString("type", "") ?: ""
                val urlFilter = rule.optJSONObject("condition")?.optString("urlFilter", "") ?: ""
                if (urlFilter.isBlank()) continue
                when (actionType) {
                    "block" -> lines.add(urlFilter)
                    "allow", "allowAllRequests" -> lines.add("@@$urlFilter")
                }
            }
        }
        dynamicDnrRulesByExt[extensionId] = lines
        val combined = dynamicDnrRulesByExt.values.flatten().joinToString("\n")
        runCatching {
            BraveAdBlockEngine.getInstance(appContext).updateCustomRulesAndReload(combined)
        }
        return lines.size
    }

    fun applyWebViewProxy(
        host: String,
        port: Int,
        scheme: String = "http",
        bypassRules: List<String> = emptyList(),
        executor: Executor = Executor { it.run() },
        onDone: () -> Unit = {}
    ): Boolean {
        return runCatching {
            val builder = ProxyConfig.Builder()
                .addProxyRule("$scheme://$host:$port")
            for (rule in bypassRules) {
                if (rule.isNotBlank()) builder.addBypassRule(rule)
            }
            ProxyController.getInstance().setProxyOverride(builder.build(), executor, onDone)
            true
        }.getOrDefault(false)
    }

    fun clearWebViewProxy(
        executor: Executor = Executor { it.run() },
        onDone: () -> Unit = {}
    ): Boolean {
        return runCatching {
            ProxyController.getInstance().clearProxyOverride(executor, onDone)
            true
        }.getOrDefault(false)
    }

    fun storageGet(extensionId: String, area: String, keys: JSONArray?): JSONObject {
        val out = JSONObject()
        if (area == "session") {
            val map = sessionStorageByExt[extensionId] ?: return out
            if (keys == null || keys.length() == 0) {
                for ((k, v) in map) out.put(k, v)
            } else {
                for (i in 0 until keys.length()) {
                    val k = keys.optString(i)
                    if (map.containsKey(k)) out.put(k, map[k])
                }
            }
            return out
        }
        val raw = storagePrefs.getString("local_$extensionId", "{}") ?: "{}"
        val stored = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        if (keys == null || keys.length() == 0) return stored
        for (i in 0 until keys.length()) {
            val k = keys.optString(i)
            if (stored.has(k)) out.put(k, stored.opt(k))
        }
        return out
    }

    fun storageSet(extensionId: String, area: String, items: JSONObject) {
        if (area == "session") {
            val map = sessionStorageByExt.computeIfAbsent(extensionId) { ConcurrentHashMap() }
            val keys = items.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = items.opt(k)
            }
            return
        }
        val raw = storagePrefs.getString("local_$extensionId", "{}") ?: "{}"
        val stored = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        val keys = items.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            stored.put(k, items.opt(k))
        }
        storagePrefs.edit().putString("local_$extensionId", stored.toString()).apply()
    }

    fun storageClear(extensionId: String, area: String) {
        if (area == "session") {
            sessionStorageByExt.remove(extensionId)
        } else {
            storagePrefs.edit().remove("local_$extensionId").apply()
        }
    }

    fun setDeclaredOptionalPermissions(extensionId: String, optionalPermissions: List<String>) {
        declaredOptionalPermsByExt[extensionId] = optionalPermissions.toSet()
    }

    fun areOptionalPermissionsDeclared(extensionId: String, requested: List<String>): Boolean {
        if (requested.isEmpty()) return false
        val declared = declaredOptionalPermsByExt[extensionId].orEmpty()
        return requested.all { it in declared }
    }

    fun getPermissions(extensionId: String): List<String> =
        grantedPermsByExt[extensionId]?.toList().orEmpty()

    fun grantPermissions(extensionId: String, permissions: List<String>) {
        val set = grantedPermsByExt.computeIfAbsent(extensionId) { ConcurrentHashMap.newKeySet() }
        set.addAll(permissions)
        KiwiNativeCoreBridge.setGrantedPermissions(extensionId, set.toList())
    }

    fun createAlarm(extensionId: String, name: String, alarmInfo: JSONObject) {
        val map = alarmsByExt.computeIfAbsent(extensionId) { ConcurrentHashMap() }
        map[name] = JSONObject(alarmInfo.toString()).put("name", name)
    }

    fun getAllAlarms(extensionId: String): JSONArray {
        val out = JSONArray()
        alarmsByExt[extensionId]?.values?.forEach { out.put(it) }
        return out
    }

    fun clearAlarm(extensionId: String, name: String): Boolean =
        alarmsByExt[extensionId]?.remove(name) != null
}
