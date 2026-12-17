package com.swift.browser.downloadengine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

class DownloadManagerImpl(private val context: Context) : DownloadEngine {
    private val repository = DownloadRepository(context)
    private val scope = CoroutineScope(Dispatchers.Default)
    private val downloadIdSequence = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

    private suspend fun allocateDownloadId(): Long {
        repeat(32) {
            val candidate = downloadIdSequence.updateAndGet { previous ->
                maxOf(previous + 1L, System.currentTimeMillis())
            }
            if (repository.getDownloadById(candidate) == null) return candidate
        }
        throw IllegalStateException("DOWNLOAD_ID_ALLOCATION_FAILED")
    }
    private var currentConfig = DownloadConfig(maxConcurrentDownloads = 3, maxThreadsPerDownload = 8)

    private fun startDownloadForegroundServiceSafely() {
        try {
            val intent = android.content.Intent().apply {
                setClassName(context.packageName, "com.swift.browser.notificationengine.download.DownloadForegroundService")
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    init {
        DownloadQueueManager.setProgressCallback { item ->
            scope.launch {
                // Persistence is owned by the task's suspend onUpdate callback. Do not write a
                // second asynchronous copy here: stale progress callbacks could overwrite the
                // terminal state or revive a row after erase/cancel.
                if (item.status == "RUNNING") {
                    startDownloadForegroundServiceSafely()
                }
                
                // Real-time developer diagnostic logging of download pipeline
                com.swift.browser.permissionengine.PermissionDiagnostics.updateEngineState(
                    engineId = "download_engine",
                    state = when (item.status) {
                        "FAILED" -> "FAIL"
                        "PAUSED" -> "WARN"
                        else -> "PASS"
                    },
                    health = when (item.status) {
                        "FAILED" -> 45
                        "PAUSED" -> 80
                        else -> 100
                    },
                    lastCallback = "onDownloadProgress(${item.status})",
                    lastError = if (item.status == "FAILED") "Socket connection terminated prematurely: ${item.speed}" else "",
                    lastSuccess = if (item.status == "COMPLETED") "Successfully saved chunk bytes to disk: ${item.title}" else "Downloading: ${item.title} (${item.progress}%) - Speed: ${item.speed}"
                )

                if (item.status == "COMPLETED" || item.status == "FAILED" || item.status == "CANCELLED") {
                    triggerQueueCheck()
                }
            }
        }

        scope.launch {
            while (true) {
                try {
                    delay(2000)
                    processScheduling()
                    processQueue()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun triggerQueueCheck() {
        scope.launch {
            try {
                processQueue()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private suspend fun processScheduling() {
        val now = System.currentTimeMillis()
        val scheduled = repository.getScheduledDownloads()
        for (item in scheduled) {
            if (item.scheduledTime > 0L && item.scheduledTime <= now) {
                val activated = item.copy(status = "PENDING", speed = "Processing scheduled...", scheduledTime = 0L)
                repository.insertOrUpdateDownload(activated)
                triggerQueueCheck()
            }
        }
    }

    private suspend fun processQueue() {
        val running = repository.getRunningDownloads()
        val runningCount = running.size
        val maxAllowed = currentConfig.maxConcurrentDownloads

        if (runningCount < maxAllowed) {
            val pending = repository.getPendingDownloadsSorted()
            if (pending.isNotEmpty()) {
                val neededSlots = maxAllowed - runningCount
                val toStart = pending.take(neededSlots)
                for (item in toStart) {
                    val loadingItem = item.copy(status = "RUNNING", speed = "Connecting...")
                    repository.insertOrUpdateDownload(loadingItem)
                    
                    DownloadQueueManager.startDownloadTask(context, loadingItem, currentConfig) { updated ->
                        repository.insertOrUpdateDownload(updated)
                    }
                }
            }
        }
    }

    override fun getDownloadsFlow(): Flow<List<DownloadItem>> {
        return repository.getAllDownloadsFlow()
    }

    override fun getDownloadsByCategory(category: String): Flow<List<DownloadItem>> {
        return repository.getDownloadsByCategoryFlow(category)
    }

    override suspend fun startDownload(url: String, fileName: String, mimeType: String, threads: Int): Long {
        return startDownload(url, fileName, mimeType, threads, isPrivate = false, privateSessionId = null)
    }

    override suspend fun startDownload(
        url: String,
        fileName: String,
        mimeType: String,
        threads: Int,
        isPrivate: Boolean,
        privateSessionId: String?
    ): Long {
        val id = allocateDownloadId()
        val category = DownloadScheduler.getCategoryForMimeType(mimeType)
        val activeThreads = threads.coerceIn(1, 32)

        val initialItem = DownloadItem(
            id = id,
            title = fileName,
            url = url,
            mimeType = mimeType,
            status = "PENDING",
            progress = 0,
            threads = activeThreads,
            category = category,
            isPrivate = isPrivate,
            privateSessionId = privateSessionId
        )
        repository.insertOrUpdateDownload(initialItem)
        startDownloadForegroundServiceSafely()
        triggerQueueCheck()
        try {
            DownloadWorker.enqueueDownload(context, id)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return id
    }

    override suspend fun cleanupPrivateSession(sessionId: String?, redactOnly: Boolean) {
        // Purges private download metadata or redacts origin URL from database on private session close,
        // while strictly preserving the actual downloaded physical files on device disk.
        repository.cleanupPrivateMetadata(sessionId, redactOnly)
        triggerQueueCheck()
    }

    override suspend fun pauseDownload(id: Long) {
        val existing = repository.getDownloadById(id) ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        if (existing.status.equals("COMPLETED", true) || existing.status.equals("FAILED", true) || existing.status.equals("CANCELLED", true)) {
            throw IllegalStateException("DOWNLOAD_PAUSE_INVALID_STATE:${existing.status}")
        }
        // Cancel the unique dispatcher first and wait for the in-process owner to flush progress.
        runCatching { androidx.work.WorkManager.getInstance(context).cancelUniqueWork("SwiftDownload_$id") }
            .onFailure { android.util.Log.w("DownloadManager", "Unable to cancel WorkManager dispatcher for pause $id", it) }
        DownloadQueueManager.cancelTask(id, "PAUSED")
        val latest = repository.getDownloadById(id) ?: existing
        repository.insertOrUpdateDownload(latest.copy(status = "PAUSED", speed = "Paused", endTime = null))
        triggerQueueCheck()
    }

    override suspend fun resumeDownload(id: Long) {
        val existing = repository.getDownloadById(id) ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        if (existing.status.equals("COMPLETED", true) || existing.status.equals("CANCELLED", true)) {
            throw IllegalStateException("DOWNLOAD_RESUME_INVALID_STATE:${existing.status}")
        }
        if (existing.status.equals("RUNNING", true) || existing.status.equals("PENDING", true)) return
        repository.insertOrUpdateDownload(existing.copy(status = "PENDING", speed = "Pending", endTime = null))
        startDownloadForegroundServiceSafely()
        DownloadWorker.enqueueDownload(context, id)
        triggerQueueCheck()
    }

    override suspend fun cancelDownload(id: Long) {
        val existing = repository.getDownloadById(id) ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        if (existing.status.equals("COMPLETED", true)) throw IllegalStateException("DOWNLOAD_ALREADY_COMPLETED")
        runCatching { androidx.work.WorkManager.getInstance(context).cancelUniqueWork("SwiftDownload_$id") }
            .onFailure { android.util.Log.w("DownloadManager", "Unable to cancel WorkManager dispatcher for cancel $id", it) }
        DownloadQueueManager.cancelTask(id, "CANCELLED")
        val latest = repository.getDownloadById(id) ?: existing
        repository.insertOrUpdateDownload(latest.copy(status = "CANCELLED", speed = "Cancelled", endTime = System.currentTimeMillis()))
        triggerQueueCheck()
    }

    override suspend fun renameDownload(id: Long, newName: String) {
        val existing = repository.getDownloadById(id)
        if (existing != null) {
            try {
                if (existing.filePath.isNotEmpty()) {
                    val oldFile = java.io.File(existing.filePath)
                    if (oldFile.exists()) {
                        val newFile = java.io.File(oldFile.parentFile, newName)
                        if (oldFile.renameTo(newFile)) {
                            repository.insertOrUpdateDownload(existing.copy(title = newName, filePath = newFile.absolutePath))
                            triggerQueueCheck()
                            return
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            repository.insertOrUpdateDownload(existing.copy(title = newName))
            triggerQueueCheck()
        }
    }

    override suspend fun removeDownloadedFile(id: Long) {
        val existing = repository.getDownloadById(id)
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        if (!existing.status.equals("COMPLETED", ignoreCase = true)) {
            throw IllegalStateException("DOWNLOAD_FILE_REMOVE_REQUIRES_COMPLETE")
        }
        val path = existing.filePath
        if (path.isNotBlank()) {
            val file = java.io.File(path).canonicalFile
            val root = context.filesDir.canonicalFile
            // Permit app-managed files and public Downloads; reject obviously unsafe traversal.
            val allowed = file.path.startsWith(root.path + java.io.File.separator) ||
                file.path.startsWith(android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                ).canonicalFile.path + java.io.File.separator)
            if (!allowed) throw SecurityException("DOWNLOAD_FILE_OUTSIDE_ALLOWED_ROOT")
            if (file.exists() && !file.delete()) {
                throw IllegalStateException("DOWNLOAD_FILE_REMOVE_FAILED")
            }
            repository.insertOrUpdateDownload(existing.copy(filePath = ""))
        }
    }

    override suspend fun eraseDownloadRecord(id: Long) {
        val existing = repository.getDownloadById(id) ?: return
        DownloadQueueManager.cancelTask(id, "CANCELLED")
        runCatching {
            androidx.work.WorkManager.getInstance(context).cancelUniqueWork("SwiftDownload_$id")
        }.onFailure { android.util.Log.w("DownloadManager", "Unable to cancel WorkManager entry for erased download $id", it) }
        // Chrome downloads.erase removes the download record, not the file on disk.
        // Keep the completed file intact and remove only the browser's record.
        repository.deleteDownload(id)
        triggerQueueCheck()
    }

    override suspend fun deleteDownload(id: Long) {
        DownloadQueueManager.cancelTask(id, "CANCELLED")
        val existing = repository.getDownloadById(id)
        if (existing != null) {
            try {
                if (existing.filePath.isNotEmpty()) {
                    val file = java.io.File(existing.filePath)
                    if (file.exists()) file.delete()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        try {
            val systemDm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
            systemDm?.remove(id)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        repository.deleteDownload(id)
        triggerQueueCheck()
    }

    override fun setConfig(config: DownloadConfig) {
        currentConfig = config
    }

    override fun getConfig(): DownloadConfig {
        return currentConfig
    }

    override suspend fun insertOrUpdateDownload(item: DownloadItem) {
        repository.insertOrUpdateDownload(item)
        triggerQueueCheck()
    }
}


