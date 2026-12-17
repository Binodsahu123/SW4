package com.swift.browser.downloadengine

import android.content.Context
import kotlinx.coroutines.flow.Flow

interface DownloadEngine {
    fun getDownloadsFlow(): Flow<List<DownloadItem>>
    fun getDownloadsByCategory(category: String): Flow<List<DownloadItem>>
    suspend fun startDownload(
        url: String,
        fileName: String,
        mimeType: String,
        threads: Int = 4,
        isPrivate: Boolean = false,
        privateSessionId: String? = null
    ): Long = startDownload(url, fileName, mimeType, threads)
    suspend fun startDownload(url: String, fileName: String, mimeType: String, threads: Int): Long =
        throw UnsupportedOperationException("DOWNLOAD_BACKEND_NOT_CONNECTED")
    suspend fun pauseDownload(id: Long)
    suspend fun resumeDownload(id: Long)
    suspend fun cancelDownload(id: Long)
    suspend fun deleteDownload(id: Long)
    /** Remove the browser download-history row without deleting the downloaded file. */
    suspend fun eraseDownloadRecord(id: Long) {
        throw UnsupportedOperationException("DOWNLOAD_RECORD_ERASE_NOT_SUPPORTED")
    }
    suspend fun removeDownloadedFile(id: Long)
    suspend fun renameDownload(id: Long, newName: String)
    fun setConfig(config: DownloadConfig)
    fun getConfig(): DownloadConfig
    suspend fun insertOrUpdateDownload(item: DownloadItem)
    suspend fun cleanupPrivateSession(sessionId: String? = null, redactOnly: Boolean = false) {
        throw UnsupportedOperationException("DOWNLOAD_PRIVATE_CLEANUP_BACKEND_NOT_CONNECTED")
    }
}

@Deprecated("Use DownloadWorker.enqueueDownload(context, itemId) with a persisted download ID")
class DownloadWorkers {
    fun enqueueDownloadCheck() {
        throw UnsupportedOperationException(
            "DOWNLOAD_CHECK_REQUIRES_CONTEXT_AND_PERSISTED_ITEM_ID: use DownloadWorker.enqueueDownload(context, itemId)"
        )
    }
}
