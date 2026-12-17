package com.swift.browser.extensionengine

import com.swift.browser.historyengine.HistoryDao
import com.swift.browser.historyengine.HistoryItem
import com.swift.browser.historyengine.HistoryVisitItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class TestHistoryDao : HistoryDao {
    private val lock = Any()
    private val nextHistoryId = AtomicInteger(1)
    private val nextVisitId = AtomicLong(1L)
    private val items = mutableListOf<HistoryItem>()
    private val visits = mutableListOf<HistoryVisitItem>()
    private val itemsFlow = MutableStateFlow<List<HistoryItem>>(emptyList())

    private fun publish() {
        itemsFlow.value = synchronized(lock) { items.sortedByDescending { it.timestamp } }
    }

    override fun getAllHistory(): Flow<List<HistoryItem>> = itemsFlow

    override suspend fun getHistoryPaged(limit: Int, offset: Int): List<HistoryItem> =
        synchronized(lock) { items.sortedByDescending { it.timestamp }.drop(offset).take(limit) }

    override fun getRecentHistory(limit: Int): Flow<List<HistoryItem>> =
        itemsFlow.map { list -> list.take(limit) }

    override suspend fun getHistoryByUrl(url: String): HistoryItem? =
        synchronized(lock) { items.firstOrNull { it.url == url } }

    override suspend fun getHistoryById(id: Int): HistoryItem? =
        synchronized(lock) { items.firstOrNull { it.id == id } }

    override suspend fun insertHistory(historyItem: HistoryItem): Long {
        val assignedId = synchronized(lock) {
            val id = if (historyItem.id > 0) historyItem.id else nextHistoryId.getAndIncrement()
            items.removeAll { it.id == id }
            items.add(historyItem.copy(id = id))
            id
        }
        publish()
        return assignedId.toLong()
    }

    override suspend fun insertVisit(visit: HistoryVisitItem): Long {
        return synchronized(lock) {
            val id = if (visit.visitId > 0L) visit.visitId else nextVisitId.getAndIncrement()
            visits.add(visit.copy(visitId = id))
            id
        }
    }

    override suspend fun getVisitsForUrl(url: String): List<HistoryVisitItem> =
        synchronized(lock) {
            visits.filter { it.url == url }.sortedWith(compareBy<HistoryVisitItem> { it.visitTime }.thenBy { it.visitId })
        }

    override suspend fun getUrlsWithVisitsInRange(startTime: Long, endTime: Long): List<String> =
        synchronized(lock) {
            visits.filter { it.visitTime in startTime..endTime }.map { it.url }.distinct()
        }

    override suspend fun getLatestVisitForUrl(url: String): HistoryVisitItem? =
        synchronized(lock) {
            visits.filter { it.url == url }.maxWithOrNull(compareBy<HistoryVisitItem> { it.visitTime }.thenBy { it.visitId })
        }

    override suspend fun getVisitCountForUrl(url: String): Int =
        synchronized(lock) { visits.count { it.url == url } }

    override suspend fun deleteVisitsForHistoryItem(historyItemId: Int) {
        synchronized(lock) { visits.removeAll { it.historyItemId == historyItemId } }
    }

    override suspend fun deleteVisitsForUrl(url: String) {
        synchronized(lock) { visits.removeAll { it.url == url } }
    }

    override suspend fun deleteVisitsSince(timestamp: Long) {
        synchronized(lock) { visits.removeAll { it.visitTime >= timestamp } }
    }

    override suspend fun deleteVisitsRange(startTime: Long, endTime: Long) {
        synchronized(lock) { visits.removeAll { it.visitTime in startTime..endTime } }
    }

    override suspend fun clearAllVisits() {
        synchronized(lock) { visits.clear() }
    }

    override suspend fun deleteLegacyHistoryRangeWithoutVisits(startTime: Long, endTime: Long) {
        synchronized(lock) {
            val referenced = visits.map { it.historyItemId }.toSet()
            items.removeAll { it.timestamp in startTime..endTime && it.id !in referenced }
        }
        publish()
    }

    override suspend fun deleteLegacyHistorySinceWithoutVisits(timestamp: Long) {
        synchronized(lock) {
            val referenced = visits.map { it.historyItemId }.toSet()
            items.removeAll { it.timestamp >= timestamp && it.id !in referenced }
        }
        publish()
    }

    override suspend fun updateHistory(historyItem: HistoryItem) {
        synchronized(lock) {
            val idx = items.indexOfFirst { it.id == historyItem.id }
            if (idx >= 0) items[idx] = historyItem else items.add(historyItem)
        }
        publish()
    }

    override suspend fun clearAllHistory() {
        synchronized(lock) { items.clear() }
        publish()
    }

    override suspend fun deleteHistoryItem(id: Int) {
        synchronized(lock) { items.removeAll { it.id == id } }
        publish()
    }

    override suspend fun deleteHistorySince(timestamp: Long) {
        synchronized(lock) { items.removeAll { it.timestamp >= timestamp } }
        publish()
    }

    override suspend fun deleteHistoryRange(startTime: Long, endTime: Long) {
        synchronized(lock) { items.removeAll { it.timestamp in startTime..endTime } }
        publish()
    }

    override suspend fun searchHistory(query: String, startTime: Long, endTime: Long, limit: Int): List<HistoryItem> =
        synchronized(lock) {
            items.asSequence()
                .filter { it.timestamp in startTime..endTime }
                .filter {
                    query.isEmpty() ||
                        it.title.contains(query, ignoreCase = true) ||
                        it.url.contains(query, ignoreCase = true)
                }
                .sortedByDescending { it.timestamp }
                .take(limit)
                .toList()
        }
}

internal fun resetExtensionSingletonsForTest() {
    ExtensionDirectoryResolver.bootstrapProvider = null
    runCatching {
        ExtensionDirectoryResolver::class.java.getDeclaredField("globalRegistry").apply {
            isAccessible = true
            set(ExtensionDirectoryResolver, null)
        }
    }
    runCatching {
        ExtensionDirectoryResolver::class.java.getDeclaredField("globalPermissionManager").apply {
            isAccessible = true
            set(ExtensionDirectoryResolver, null)
        }
    }
    runCatching {
        ExtensionEngineApi::class.java.getDeclaredField("instance").apply {
            isAccessible = true
            set(null, null)
        }
    }
}

