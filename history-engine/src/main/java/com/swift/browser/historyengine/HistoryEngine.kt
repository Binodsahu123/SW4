package com.swift.browser.historyengine

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history")
data class HistoryItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val url: String,
    val title: String,
    val timestamp: Long,
    val visitCount: Int = 1
)

/** Persistent per-navigation record used by chrome.history.getVisits(). */
@Entity(
    tableName = "history_visits",
    indices = [Index(value = ["url"]), Index(value = ["visitTime"]), Index(value = ["historyItemId"])]
)
data class HistoryVisitItem(
    @PrimaryKey(autoGenerate = true) val visitId: Long = 0L,
    val historyItemId: Int,
    val url: String,
    val visitTime: Long,
    val referringVisitId: String = "",
    val transition: String = "link",
    val isLocal: Boolean = true
)

/**
 * Encapsulates browsing context and privacy state for history operations.
 */
data class HistoryBrowsingContext(
    val isPrivate: Boolean = false,
    val sessionId: String? = null,
    /** Chromium transition type supplied by the navigation source when known. */
    val transition: String = "link",
    /** The previous visit id when the host has a real referrer visit relationship. */
    val referringVisitId: String = ""
) {
    companion object {
        val NORMAL = HistoryBrowsingContext(isPrivate = false)
        val PRIVATE = HistoryBrowsingContext(isPrivate = true)
        fun private(sessionId: String? = null) = HistoryBrowsingContext(isPrivate = true, sessionId = sessionId)
    }
}

typealias BrowsingContext = HistoryBrowsingContext

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<HistoryItem>>

    @Query("SELECT * FROM history ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    suspend fun getHistoryPaged(limit: Int, offset: Int): List<HistoryItem>

    @Query("SELECT * FROM history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentHistory(limit: Int): Flow<List<HistoryItem>>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun getHistoryByUrl(url: String): HistoryItem?

    @Query("SELECT * FROM history WHERE id = :id LIMIT 1")
    suspend fun getHistoryById(id: Int): HistoryItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(historyItem: HistoryItem): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVisit(visit: HistoryVisitItem): Long

    @Query("SELECT * FROM history_visits WHERE url = :url ORDER BY visitTime ASC, visitId ASC")
    suspend fun getVisitsForUrl(url: String): List<HistoryVisitItem>

    @Query("SELECT url FROM history_visits WHERE visitTime >= :startTime AND visitTime <= :endTime GROUP BY url")
    suspend fun getUrlsWithVisitsInRange(startTime: Long, endTime: Long): List<String>

    @Query("SELECT * FROM history_visits WHERE url = :url ORDER BY visitTime DESC, visitId DESC LIMIT 1")
    suspend fun getLatestVisitForUrl(url: String): HistoryVisitItem?

    @Query("SELECT COUNT(*) FROM history_visits WHERE url = :url")
    suspend fun getVisitCountForUrl(url: String): Int

    @Query("DELETE FROM history_visits WHERE historyItemId = :historyItemId")
    suspend fun deleteVisitsForHistoryItem(historyItemId: Int)

    @Query("DELETE FROM history_visits WHERE url = :url")
    suspend fun deleteVisitsForUrl(url: String)

    @Query("DELETE FROM history_visits WHERE visitTime >= :timestamp")
    suspend fun deleteVisitsSince(timestamp: Long)

    @Query("DELETE FROM history_visits WHERE visitTime >= :startTime AND visitTime <= :endTime")
    suspend fun deleteVisitsRange(startTime: Long, endTime: Long)

    @Query("DELETE FROM history_visits")
    suspend fun clearAllVisits()

    @Query("DELETE FROM history WHERE timestamp >= :startTime AND timestamp <= :endTime AND id NOT IN (SELECT DISTINCT historyItemId FROM history_visits)")
    suspend fun deleteLegacyHistoryRangeWithoutVisits(startTime: Long, endTime: Long)

    @Query("DELETE FROM history WHERE timestamp >= :timestamp AND id NOT IN (SELECT DISTINCT historyItemId FROM history_visits)")
    suspend fun deleteLegacyHistorySinceWithoutVisits(timestamp: Long)

    @Update
    suspend fun updateHistory(historyItem: HistoryItem)

    @Query("DELETE FROM history")
    suspend fun clearAllHistory()

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Int)

    @Query("DELETE FROM history WHERE timestamp >= :timestamp")
    suspend fun deleteHistorySince(timestamp: Long)

    @Query("DELETE FROM history WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun deleteHistoryRange(startTime: Long, endTime: Long)

    @Query("""
        SELECT * FROM history
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%')
          AND timestamp >= :startTime
          AND timestamp <= :endTime
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    suspend fun searchHistory(query: String, startTime: Long, endTime: Long, limit: Int): List<HistoryItem>

    @Transaction
    suspend fun deleteHistoryItemAndVisits(historyItemId: Int) {
        deleteVisitsForHistoryItem(historyItemId)
        deleteHistoryItem(historyItemId)
    }

    @Transaction
    suspend fun clearAllHistoryAndVisits() {
        clearAllVisits()
        clearAllHistory()
    }

    /** Atomically updates the aggregate HistoryItem and appends its immutable visit record. */
    @Transaction
    suspend fun recordVisit(
        url: String,
        title: String,
        transition: String,
        referringVisitId: String
    ): HistoryItem? {
        if (url.isBlank() || url.startsWith("data:") || url.startsWith("about:")) return null
        val now = System.currentTimeMillis()
        val existing = getHistoryByUrl(url)
        val updated = if (existing != null) {
            existing.copy(
                timestamp = now,
                visitCount = existing.visitCount + 1,
                title = title.ifBlank { existing.title.ifBlank { url } }
            )
        } else {
            HistoryItem(url = url, title = title.ifBlank { url }, timestamp = now, visitCount = 1)
        }
        val historyId = if (existing != null) {
            updateHistory(updated)
            existing.id
        } else {
            insertHistory(updated).toInt()
        }
        val persisted = updated.copy(id = historyId)
        insertVisit(
            HistoryVisitItem(
                historyItemId = historyId,
                url = url,
                visitTime = now,
                referringVisitId = referringVisitId,
                transition = transition.ifBlank { "link" },
                isLocal = true
            )
        )
        return persisted
    }

    /** Removes visit rows and rebuilds aggregate history for URLs touched by the range. */
    @Transaction
    suspend fun deleteHistoryRangeAndVisits(startTime: Long, endTime: Long) {
        val safeStart = startTime.coerceAtLeast(0L)
        val safeEnd = endTime.coerceAtLeast(safeStart)
        val affectedUrls = getUrlsWithVisitsInRange(safeStart, safeEnd)
        deleteVisitsRange(safeStart, safeEnd)
        deleteLegacyHistoryRangeWithoutVisits(safeStart, safeEnd)
        affectedUrls.forEach { url ->
            val item = getHistoryByUrl(url) ?: return@forEach
            val count = getVisitCountForUrl(url)
            val latest = getLatestVisitForUrl(url)
            if (count <= 0 || latest == null) {
                deleteHistoryItem(item.id)
            } else {
                updateHistory(item.copy(timestamp = latest.visitTime, visitCount = count))
            }
        }
    }

    @Transaction
    suspend fun deleteHistorySinceAndVisits(timestamp: Long) {
        val safeTimestamp = timestamp.coerceAtLeast(0L)
        val affectedUrls = getUrlsWithVisitsInRange(safeTimestamp, Long.MAX_VALUE)
        deleteVisitsSince(safeTimestamp)
        deleteLegacyHistorySinceWithoutVisits(safeTimestamp)
        affectedUrls.forEach { url ->
            val item = getHistoryByUrl(url) ?: return@forEach
            val count = getVisitCountForUrl(url)
            val latest = getLatestVisitForUrl(url)
            if (count <= 0 || latest == null) {
                deleteHistoryItem(item.id)
            } else {
                updateHistory(item.copy(timestamp = latest.visitTime, visitCount = count))
            }
        }
    }
}

interface HistoryEngine {
    fun getHistoryFlow(): Flow<List<HistoryItem>>
    fun getRecentHistory(limit: Int): Flow<List<HistoryItem>>
    suspend fun addHistoryItem(url: String, title: String) {
        addHistoryItem(url, title, HistoryBrowsingContext.NORMAL)
    }
    suspend fun addHistoryItem(url: String, title: String, isPrivate: Boolean) {
        addHistoryItem(url, title, HistoryBrowsingContext(isPrivate = isPrivate))
    }
    suspend fun addHistoryItem(url: String, title: String, browsingContext: HistoryBrowsingContext)
    suspend fun addHistoryItemAndGet(url: String, title: String, browsingContext: HistoryBrowsingContext): HistoryItem?
    suspend fun getVisits(url: String): List<HistoryVisitItem> =
        throw UnsupportedOperationException("history.getVisits requires a persistent visit ledger")
    suspend fun clearAllHistory()
    suspend fun deleteHistoryItem(id: Int)
    suspend fun deleteHistorySince(timestamp: Long)
    suspend fun deleteHistoryRange(startTime: Long, endTime: Long)
    suspend fun queryHistory(query: String): List<HistoryItem>
    suspend fun queryHistory(query: String, limit: Int = 100): List<HistoryItem> {
        return queryHistory(query).take(limit.coerceIn(0, 10_000))
    }
    suspend fun queryHistory(
        query: String,
        startTime: Long,
        endTime: Long,
        limit: Int
    ): List<HistoryItem> {
        val safeStart = startTime.coerceAtLeast(0L)
        val safeEnd = endTime.coerceAtLeast(safeStart)
        return queryHistory(query, 10_000).filter { it.timestamp in safeStart..safeEnd }.take(limit.coerceIn(0, 10_000))
    }
    suspend fun queryHistorySemantic(query: String): List<HistoryItem>
}

class HistoryRepository(private val historyDao: HistoryDao) : HistoryEngine {
    override fun getHistoryFlow(): Flow<List<HistoryItem>> {
        return historyDao.getAllHistory()
    }
    
    override fun getRecentHistory(limit: Int): Flow<List<HistoryItem>> {
        return historyDao.getRecentHistory(limit)
    }

    override suspend fun addHistoryItem(url: String, title: String) {
        addHistoryItem(url, title, HistoryBrowsingContext.NORMAL)
    }

    override suspend fun addHistoryItem(url: String, title: String, isPrivate: Boolean) {
        addHistoryItem(url, title, HistoryBrowsingContext(isPrivate = isPrivate))
    }

    override suspend fun addHistoryItem(url: String, title: String, browsingContext: HistoryBrowsingContext) {
        addHistoryItemAndGet(url, title, browsingContext)
    }

    override suspend fun addHistoryItemAndGet(url: String, title: String, browsingContext: HistoryBrowsingContext): HistoryItem? {
        // Private visits are never persisted to either aggregate history or the visit ledger.
        if (browsingContext.isPrivate) return null
        return historyDao.recordVisit(
            url = url,
            title = title,
            transition = browsingContext.transition,
            referringVisitId = browsingContext.referringVisitId
        )
    }

    override suspend fun getVisits(url: String): List<HistoryVisitItem> {
        if (url.isBlank()) return emptyList()
        return historyDao.getVisitsForUrl(url)
    }

    override suspend fun clearAllHistory() {
        historyDao.clearAllHistoryAndVisits()
    }
    
    override suspend fun deleteHistoryItem(id: Int) {
        historyDao.deleteHistoryItemAndVisits(id)
    }

    override suspend fun deleteHistorySince(timestamp: Long) {
        historyDao.deleteHistorySinceAndVisits(timestamp)
    }

    override suspend fun deleteHistoryRange(startTime: Long, endTime: Long) {
        historyDao.deleteHistoryRangeAndVisits(startTime, endTime)
    }

    override suspend fun queryHistory(query: String): List<HistoryItem> {
        return historyDao.searchHistory(query, 0L, Long.MAX_VALUE, 50)
    }

    override suspend fun queryHistory(query: String, limit: Int): List<HistoryItem> {
        return historyDao.searchHistory(query, 0L, Long.MAX_VALUE, limit.coerceIn(0, 10_000))
    }

    override suspend fun queryHistory(
        query: String,
        startTime: Long,
        endTime: Long,
        limit: Int
    ): List<HistoryItem> {
        val safeStart = startTime.coerceAtLeast(0L)
        val safeEnd = endTime.coerceAtLeast(safeStart)
        return historyDao.searchHistory(
            query = query,
            startTime = safeStart,
            endTime = safeEnd,
            limit = limit.coerceIn(0, 10_000)
        )
    }

    override suspend fun queryHistorySemantic(query: String): List<HistoryItem> {
        val basic = queryHistory(query).toMutableList()
        val semanticMatch = HistorySearch.classifySemanticIntent(query)
        if (semanticMatch.isNotEmpty()) {
            val allHistory = getHistoryPagedList()
            for (item in allHistory) {
                if (basic.none { it.id == item.id }) {
                    for (keyword in semanticMatch) {
                        if (item.url.contains(keyword, ignoreCase = true) || item.title.contains(keyword, ignoreCase = true)) {
                            basic.add(item)
                            break
                        }
                    }
                }
            }
        }
        return basic
    }

    private suspend fun getHistoryPagedList(): List<HistoryItem> {
        return try {
            historyDao.getHistoryPaged(100, 0)
        } catch (e: Exception) {
            emptyList()
        }
    }
}

object HistorySearch {
    fun classifySemanticIntent(query: String): List<String> {
        val normalized = query.trim().lowercase()
        return when {
            normalized.contains("tech") || normalized.contains("code") || normalized.contains("developer") ->
                listOf("github", "stackoverflow", "medium", "reddit", "kotlin", "google")
            normalized.contains("social") || normalized.contains("chat") || normalized.contains("friends") ->
                listOf("twitter", "facebook", "instagram", "linkedin", "reddit", "tiktok")
            normalized.contains("finance") || normalized.contains("banking") || normalized.contains("money") ->
                listOf("paypal", "visa", "bank", "stripe", "chase", "finance")
            normalized.contains("mail") || normalized.contains("workspace") || normalized.contains("office") ->
                listOf("gmail", "yahoo", "outlook", "mail", "drive", "docs")
            normalized.contains("video") || normalized.contains("watch") || normalized.contains("movie") || normalized.contains("stream") ->
                listOf("netflix", "twitch", "vimeo", "disney", "prime")
            else -> emptyList()
        }
    }
    
    fun rankSuggestions(history: List<HistoryItem>, query: String): List<HistoryItem> {
        val direct = history.filter { it.title.contains(query, ignoreCase = true) || it.url.contains(query, ignoreCase = true) }
        val semantic = classifySemanticIntent(query)
        if (semantic.isEmpty()) return direct
        val items = direct.toMutableList()
        for (item in history) {
            if (items.none { it.id == item.id }) {
                if (semantic.any { item.url.contains(it, ignoreCase = true) }) {
                    items.add(item)
                }
            }
        }
        return items
    }
}
