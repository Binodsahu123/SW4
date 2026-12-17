package com.swift.browser.extensionengine

import com.swift.browser.historyengine.HistoryBrowsingContext
import com.swift.browser.historyengine.HistoryItem
import com.swift.browser.historyengine.HistoryEngine
import org.json.JSONArray
import org.json.JSONObject

/**
 * ExtensionHistoryAdapter bridges chrome.history.* calls to Orion's history-engine.
 * Enforces strict Private Mode boundaries (no history logging or leaks in private mode).
 */
class ExtensionHistoryAdapter(
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager,
    private val historyApi: HistoryEngine
) {

    private fun verifyHistoryPermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found.")
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "history")) {
            throw SecurityException("SecurityError: Extension does not have 'history' permission in manifest.")
        }
    }

    private suspend fun formatHistoryItem(item: HistoryItem): JSONObject {
        val typedCount = historyApi.getVisits(item.url).count { it.transition == "typed" }
        return JSONObject().apply {
            put("id", item.id.toString())
            put("url", item.url)
            put("title", item.title)
            put("lastVisitTime", item.timestamp)
            put("visitCount", item.visitCount)
            put("typedCount", typedCount)
        }
    }

    suspend fun search(sender: ExtensionSender, queryInfo: JSONObject): JSONArray {
        verifyHistoryPermission(sender)

        // Strict Private Mode boundary check: private sessions do not expose history
        if (sender.isPrivate) {
            return JSONArray()
        }

        val text = queryInfo.optString("text", "")
        val maxResults = queryInfo.optInt("maxResults", 100)
        val startTime = if (queryInfo.has("startTime")) queryInfo.getLong("startTime") else 0L
        val endTime = if (queryInfo.has("endTime")) queryInfo.getLong("endTime") else Long.MAX_VALUE

        if (maxResults < 0) throw IllegalArgumentException("history.search maxResults must be non-negative")
        val results = historyApi.queryHistory(
            query = text,
            startTime = startTime,
            endTime = endTime,
            limit = maxResults.coerceIn(0, 10_000)
        )

        val array = JSONArray()
        for (item in results) {
            array.put(formatHistoryItem(item))
        }
        return array
    }

    suspend fun getVisits(sender: ExtensionSender, details: JSONObject): JSONArray {
        verifyHistoryPermission(sender)
        if (sender.isPrivate) return JSONArray()

        val url = details.optString("url", "").trim()
        if (url.isBlank()) throw IllegalArgumentException("history.getVisits requires a non-empty URL")
        val visits = JSONArray()
        historyApi.getVisits(url).forEach { visit ->
            visits.put(JSONObject().apply {
                put("id", visit.historyItemId.toString())
                put("visitId", visit.visitId.toString())
                put("visitTime", visit.visitTime)
                put("referringVisitId", visit.referringVisitId)
                put("transition", visit.transition)
                put("isLocal", visit.isLocal)
            })
        }
        return visits
    }

    suspend fun addUrl(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyHistoryPermission(sender)
        if (sender.isPrivate) return JSONObject()

        val url = details.optString("url", "").trim()
        if (url.isBlank()) throw IllegalArgumentException("history.addUrl requires a non-empty URL")
        val parsed = android.net.Uri.parse(url)
        if (parsed.scheme !in setOf("http", "https", "ftp")) {
            throw IllegalArgumentException("history.addUrl only accepts navigable http, https, or ftp URLs")
        }
        val title = details.optString("title", "")
        val persisted = historyApi.addHistoryItemAndGet(
            url = url,
            title = title,
            browsingContext = HistoryBrowsingContext(transition = "link")
        ) ?: throw IllegalStateException("History engine rejected this URL; no visit was recorded")

        eventManager.triggerEvent("history.onVisited", JSONObject().apply {
            put("id", persisted.id.toString())
            put("url", persisted.url)
            put("title", persisted.title)
            put("lastVisitTime", persisted.timestamp)
            put("visitCount", persisted.visitCount)
            put("typedCount", historyApi.getVisits(persisted.url).count { it.transition == "typed" })
        })
        return JSONObject()
    }

    suspend fun deleteUrl(sender: ExtensionSender, details: JSONObject): JSONObject {
        verifyHistoryPermission(sender)
        if (sender.isPrivate) return JSONObject()

        val url = details.optString("url", "").trim()
        if (url.isBlank()) throw IllegalArgumentException("history.deleteUrl requires a non-empty URL")
        val match = historyApi.queryHistory(url, 10_000).firstOrNull { it.url == url }
        if (match != null) {
            historyApi.deleteHistoryItem(match.id)
            eventManager.triggerEvent("history.onVisitRemoved", JSONObject().apply {
                put("allHistory", false)
                put("urls", JSONArray().put(url))
            })
        }
        return JSONObject()
    }

    suspend fun deleteRange(sender: ExtensionSender, range: JSONObject): JSONObject {
        verifyHistoryPermission(sender)
        if (sender.isPrivate) return JSONObject()

        val startTime = range.optLong("startTime", 0L)
        val endTime = range.optLong("endTime", Long.MAX_VALUE)
        if (startTime < 0L || endTime < startTime) {
            throw IllegalArgumentException("history.deleteRange requires startTime <= endTime and non-negative times")
        }
        val removed = historyApi.queryHistory("", startTime, endTime, 10_000)
        historyApi.deleteHistoryRange(startTime, endTime)
        if (removed.isNotEmpty()) {
            eventManager.triggerEvent("history.onVisitRemoved", JSONObject().apply {
                put("allHistory", false)
                put("urls", JSONArray().apply { removed.map { it.url }.distinct().forEach(::put) })
            })
        }
        return JSONObject()
    }

    suspend fun deleteAll(sender: ExtensionSender): JSONObject {
        verifyHistoryPermission(sender)
        if (sender.isPrivate) return JSONObject()

        val hadHistory = historyApi.queryHistory("", 10_000).isNotEmpty()
        historyApi.clearAllHistory()
        if (hadHistory) {
            eventManager.triggerEvent("history.onVisitRemoved", JSONObject().apply {
                put("allHistory", true)
                put("urls", JSONArray())
            })
        }
        return JSONObject()
    }

}
