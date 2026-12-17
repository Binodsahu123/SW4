package com.swift.browser.downloadengine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

object DownloadQueueManager {
    private const val TAG = "DownloadQueueManager"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val cancellationStates = ConcurrentHashMap<Long, String>()
    
    // Status callbacks
    private var onProgressCallback: ((DownloadItem) -> Unit)? = null
    private var logListener: ((String, String, String, String) -> Unit)? = null

    fun setProgressCallback(callback: (DownloadItem) -> Unit) {
        onProgressCallback = callback
    }

    fun setLogListener(listener: (tag: String, message: String, level: String, component: String) -> Unit) {
        logListener = listener
    }

    private fun isNetworkAvailable(context: Context, wifiOnly: Boolean): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        
        return if (wifiOnly) {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } else {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    fun startDownloadTask(
        context: Context,
        item: DownloadItem,
        config: DownloadConfig,
        onUpdate: suspend (DownloadItem) -> Unit
    ): Job {
        logListener?.invoke(TAG, "Queue worker requested download task: ${item.title} (ID: ${item.id})", "INFO", "DOWNLOADER")

        val jobReference = AtomicReference<Job?>()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var lastAcknowledged = item
            val persistUpdate: suspend (DownloadItem) -> Unit = { updated ->
                lastAcknowledged = updated
                onUpdate(updated)
            }
            try {
                if (!isNetworkAvailable(context, config.wifiOnly)) {
                    logListener?.invoke(TAG, "Download failed: Network connection not available (wifiOnly = ${config.wifiOnly})", "ERROR", "DOWNLOADER")
                    val updated = item.copy(status = "FAILED", speed = "No internet / Wi-Fi needed", endTime = System.currentTimeMillis())
                    persistUpdate(updated)
                    onProgressCallback?.invoke(updated)
                    return@launch
                }

                // Transition to RUNNING
                var currentItem = item.copy(status = "RUNNING", speed = "Connecting...")
                persistUpdate(currentItem)
                onProgressCallback?.invoke(currentItem)

                logListener?.invoke(TAG, "Connecting to media source URL: ${currentItem.url}", "INFO", "DOWNLOADER")

                val urlSpec = URL(currentItem.url)
                val testConn = urlSpec.openConnection() as HttpURLConnection
                testConn.requestMethod = "HEAD"
                testConn.connectTimeout = 5000
                testConn.readTimeout = 5000
                testConn.useCaches = false
                
                val responseCode = testConn.responseCode
                val totalLength = if (responseCode in 200..299) testConn.contentLengthLong else 0L
                val acceptRanges = testConn.getHeaderField("Accept-Ranges") == "bytes"
                testConn.disconnect()

                logListener?.invoke(TAG, "Connection response: Code $responseCode, Size: $totalLength bytes, Range resume supported: $acceptRanges", "INFO", "DOWNLOADER")

                val category = DownloadScheduler.getCategoryForMimeType(currentItem.mimeType)
                val finalFile = if (currentItem.filePath.isEmpty()) {
                    DownloadScheduler.getOutputFile(context, category, currentItem.title)
                } else {
                    File(currentItem.filePath)
                }

                currentItem = currentItem.copy(
                    totalSize = if (totalLength > 0) totalLength else currentItem.totalSize,
                    filePath = finalFile.absolutePath,
                    category = category
                )
                onUpdate(currentItem)

                if (totalLength > 1024 * 1024 && acceptRanges && currentItem.threads > 1) {
                    logListener?.invoke(TAG, "Starting multi-threaded segment assembly (${currentItem.threads} channels)", "INFO", "DOWNLOADER")
                    // Multi-threaded chunk downloading
                    downloadInChunks(context, currentItem, finalFile, config, persistUpdate)
                } else {
                    logListener?.invoke(TAG, "Starting single-stream sequential chunk downloading", "INFO", "DOWNLOADER")
                    // Single thread standard stream downloader with progress tick
                    downloadSingleStream(context, currentItem, finalFile, persistUpdate)
                }
            } catch (e: CancellationException) {
                val terminalState = cancellationStates.remove(item.id) ?: "PAUSED"
                val label = if (terminalState == "CANCELLED") "Cancelled" else "Paused"
                logListener?.invoke(TAG, "Download job for ${item.title} stopped by user ($terminalState).", "WARNING", "DOWNLOADER")
                val updated = lastAcknowledged.copy(
                    status = terminalState,
                    speed = label,
                    endTime = if (terminalState == "CANCELLED") System.currentTimeMillis() else null
                )
                persistUpdate(updated)
                onProgressCallback?.invoke(updated)
            } catch (e: Exception) {
                logListener?.invoke(TAG, "Download failed with runtime error: ${e.localizedMessage}", "ERROR", "DOWNLOADER")
                Log.e(TAG, "Download error standard: ${e.message}", e)
                val updated = lastAcknowledged.copy(
                    status = "FAILED",
                    speed = "Error: ${e.localizedMessage}",
                    errorMessage = e.localizedMessage ?: e.javaClass.simpleName,
                    endTime = System.currentTimeMillis()
                )
                persistUpdate(updated)
                onProgressCallback?.invoke(updated)
            } finally {
                jobReference.get()?.let { activeJobs.remove(item.id, it) }
            }
        }
        jobReference.set(job)

        // Concurrent callers (DownloadManager queue + WorkManager) must share one owner job.
        while (true) {
            val existing = activeJobs[item.id]
            if (existing != null && existing.isActive) {
                job.cancel()
                logListener?.invoke(TAG, "Duplicate start ignored; download ${item.id} already has an active owner", "WARNING", "DOWNLOADER")
                return existing
            }
            val registered = if (existing == null) {
                activeJobs.putIfAbsent(item.id, job) == null
            } else {
                activeJobs.replace(item.id, existing, job)
            }
            if (registered) break
        }
        job.start()
        return job
    }

    private suspend fun downloadSingleStream(
        context: Context,
        item: DownloadItem,
        destFile: File,
        onUpdate: suspend (DownloadItem) -> Unit
    ) = withContext(Dispatchers.IO) {
        val conn = URL(item.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.useCaches = false

        val existingLen = if (destFile.isFile) destFile.length() else 0L
        if (existingLen > 0L) conn.setRequestProperty("Range", "bytes=$existingLen-")

        var input: BufferedInputStream? = null
        var output: RandomAccessFile? = null
        try {
            conn.connect()
            val responseCode = conn.responseCode
            if (responseCode !in 200..299 && responseCode != HttpURLConnection.HTTP_PARTIAL) {
                throw java.io.IOException("DOWNLOAD_HTTP_STATUS_$responseCode")
            }
            val resumed = responseCode == HttpURLConnection.HTTP_PARTIAL
            val initialBytes = if (resumed) existingLen else 0L
            val totalBytes = if (resumed && item.totalSize > 0L) item.totalSize else {
                conn.contentLengthLong.takeIf { it > 0L }?.let { it + initialBytes } ?: item.totalSize
            }

            output = RandomAccessFile(destFile, if (resumed) "rw" else "rwd").apply {
                if (resumed) seek(existingLen) else setLength(0L)
            }
            input = BufferedInputStream(conn.inputStream)
            val buffer = ByteArray(16 * 1024)
            var downloaded = initialBytes
            var lastTime = System.currentTimeMillis()
            var lastDownloaded = downloaded

            while (true) {
                ensureActive()
                val bytesRead = input.read(buffer)
                if (bytesRead < 0) break
                output.write(buffer, 0, bytesRead)
                downloaded += bytesRead

                val now = System.currentTimeMillis()
                if (now - lastTime >= 1_000L) {
                    val speedBytes = (downloaded - lastDownloaded) * 1_000L / (now - lastTime)
                    val progress = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99) else 0
                    val current = item.copy(
                        status = "RUNNING",
                        progress = progress,
                        downloadedSize = downloaded,
                        totalSize = totalBytes,
                        speed = formatSpeed(speedBytes)
                    )
                    onUpdate(current)
                    onProgressCallback?.invoke(current)
                    lastTime = now
                    lastDownloaded = downloaded
                }
            }

            if (totalBytes > 0L && downloaded < totalBytes) {
                throw java.io.IOException("DOWNLOAD_TRUNCATED: expected=$totalBytes received=$downloaded")
            }
            val finalTotal = if (totalBytes > 0L) maxOf(totalBytes, downloaded) else downloaded
            val completed = item.copy(
                status = "COMPLETED",
                progress = 100,
                downloadedSize = downloaded,
                totalSize = finalTotal,
                speed = "Completed",
                endTime = System.currentTimeMillis(),
                errorMessage = ""
            )
            onUpdate(completed)
            onProgressCallback?.invoke(completed)
            logListener?.invoke(TAG, "Download completed successfully: ${item.title} -> ${destFile.name}", "SUCCESS", "DOWNLOADER")
        } finally {
            runCatching { input?.close() }
            runCatching { output?.close() }
            conn.disconnect()
        }
    }

    private suspend fun downloadInChunks(
        context: Context,
        item: DownloadItem,
        destFile: File,
        config: DownloadConfig,
        onUpdate: suspend (DownloadItem) -> Unit
    ) = withContext(Dispatchers.IO) {
        val numChunks = item.threads.coerceIn(1, 32)
        val totalSize = item.totalSize
        require(totalSize > 0L && totalSize >= numChunks) { "DOWNLOAD_CHUNK_SIZE_INVALID" }
        val chunkSize = totalSize / numChunks
        val partFiles = Array(numChunks) { idx -> File(destFile.parentFile, "${destFile.name}.part$idx") }
        val progressMap = ConcurrentHashMap<Int, Long>()
        val progressMutex = Mutex()
        var lastTime = System.currentTimeMillis()
        var lastDownloaded = 0L

        val deferreds = (0 until numChunks).map { index ->
            async(Dispatchers.IO) {
                val startByte = index * chunkSize
                val endByte = if (index == numChunks - 1) totalSize - 1L else startByte + chunkSize - 1L
                val partFile = partFiles[index]
                var attemptsLeft = 3
                var completed = false

                while (attemptsLeft > 0 && !completed) {
                    ensureActive()
                    val resumeBytes = if (partFile.isFile) partFile.length() else 0L
                    val requestStart = startByte + resumeBytes
                    if (requestStart > endByte) {
                        progressMap[index] = endByte - startByte + 1L
                        completed = true
                        break
                    }

                    val conn = URL(item.url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8_000
                    conn.readTimeout = 15_000
                    conn.useCaches = false
                    try {
                        conn.setRequestProperty("Range", "bytes=$requestStart-$endByte")
                        conn.connect()
                        val responseCode = conn.responseCode
                        if (responseCode != HttpURLConnection.HTTP_PARTIAL) {
                            throw java.io.IOException("DOWNLOAD_RANGE_UNSUPPORTED: HTTP_$responseCode")
                        }
                        conn.inputStream.use { input ->
                            RandomAccessFile(partFile, "rw").use { output ->
                                output.seek(resumeBytes)
                                val buffer = ByteArray(32 * 1024)
                                while (true) {
                                    ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    progressMap[index] = output.length()

                                    progressMutex.withLock {
                                        val now = System.currentTimeMillis()
                                        if (now - lastTime >= 1_000L) {
                                            val downloaded = progressMap.values.sum()
                                            val speedBytes = (downloaded - lastDownloaded).coerceAtLeast(0L) * 1_000L / (now - lastTime)
                                            val progress = ((downloaded * 100L) / totalSize).toInt().coerceIn(0, 99)
                                            val current = item.copy(
                                                status = "RUNNING",
                                                progress = progress,
                                                downloadedSize = downloaded,
                                                totalSize = totalSize,
                                                speed = formatSpeed(speedBytes)
                                            )
                                            onUpdate(current)
                                            onProgressCallback?.invoke(current)
                                            lastTime = now
                                            lastDownloaded = downloaded
                                        }
                                    }
                                }
                            }
                        }
                        val completedLength = partFile.length()
                        if (completedLength != endByte - startByte + 1L) {
                            throw java.io.IOException("DOWNLOAD_RANGE_TRUNCATED: part=$index expected=${endByte - startByte + 1L} received=$completedLength")
                        }
                        completed = true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        attemptsLeft--
                        if (attemptsLeft <= 0) throw e
                        delay(1_000L)
                    } finally {
                        conn.disconnect()
                    }
                }
            }
        }

        deferreds.awaitAll()
        val expectedLength = partFiles.sumOf { it.length() }
        if (expectedLength != totalSize) {
            throw IllegalStateException("DOWNLOAD_CHUNK_TOTAL_MISMATCH: expected=$totalSize actual=$expectedLength")
        }
        val partPaths = partFiles.map { it.absolutePath }
        logListener?.invoke(TAG, "All segments downloaded. Assembling ${partPaths.size} verified parts", "INFO", "DOWNLOADER")
        val assembled = com.swift.browser.nativedownloadengine.NativeDownloadEngine.assembleChunks(partPaths, destFile.absolutePath)
        if (!assembled || !destFile.isFile || destFile.length() != totalSize) {
            throw IllegalStateException("DOWNLOAD_CHUNK_ASSEMBLY_FAILED")
        }
        partFiles.forEach { part ->
            if (part.exists() && !part.delete()) Log.w(TAG, "Unable to delete completed chunk file ${part.absolutePath}")
        }
        val completed = item.copy(
            status = "COMPLETED",
            progress = 100,
            downloadedSize = totalSize,
            totalSize = totalSize,
            speed = "Completed",
            endTime = System.currentTimeMillis(),
            errorMessage = ""
        )
        onUpdate(completed)
        onProgressCallback?.invoke(completed)
    }

    suspend fun cancelTask(id: Long, resultingStatus: String = "PAUSED") {
        require(resultingStatus == "PAUSED" || resultingStatus == "CANCELLED") {
            "DOWNLOAD_INVALID_CANCELLATION_STATE"
        }
        val job = activeJobs[id] ?: return
        if (job.isActive) {
            cancellationStates.putIfAbsent(id, resultingStatus)
            val effectiveState = cancellationStates[id] ?: resultingStatus
            job.cancel(CancellationException("Download $id $effectiveState"))
            // Wait until the coroutine has flushed its final status callback. Callers can then
            // safely persist PAUSED/CANCELLED or delete the row without a late callback reviving it.
            job.join()
        }
        activeJobs.remove(id, job)
        cancellationStates.remove(id)
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        return when {
            bytesPerSec >= 1024 * 1024 -> String.format("%.1f MB/s", bytesPerSec.toDouble() / (1024 * 1024))
            bytesPerSec >= 1024 -> String.format("%d KB/s", bytesPerSec / 1024)
            else -> "$bytesPerSec B/s"
        }
    }
}
