package com.swift.browser.extensionengine

import android.content.Context
import android.net.Uri
import com.swift.browser.downloadengine.DownloadEngine
import com.swift.browser.downloadengine.DownloadItem
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * ExtensionDownloadsAdapter bridges chrome.downloads.* calls to Orion's download-engine.
 */
class ExtensionDownloadsAdapter(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager,
    private val downloadEngine: DownloadEngine
) {
    private val observerScope = CoroutineScope(
        Dispatchers.Default + SupervisorJob() + CoroutineExceptionHandler { _, t ->
            android.util.Log.w("ExtensionDownloads", "Download observer error", t)
        }
    )
    private val lastObservedStates = ConcurrentHashMap<Long, String>()

    init {
        observerScope.launch {
            runCatching {
                downloadEngine.getDownloadsFlow().collect { items ->
                    for (item in items) {
                        val mappedState = mapStatusToChromeState(item.status)
                        val prevState = lastObservedStates.put(item.id, mappedState)
                        if (prevState != null && prevState != mappedState) {
                            val delta = JSONObject().apply {
                                put("id", item.id)
                                put("state", JSONObject().apply {
                                    put("previous", prevState)
                                    put("current", mappedState)
                                })
                            }
                            eventManager.triggerEvent("downloads.onChanged", JSONObject().put("downloadDelta", delta))
                        }
                    }
                }
            }
        }
    }

    private fun verifyDownloadsPermission(sender: ExtensionSender) {
        val ext = registry.getExtension(sender.extensionId)
            ?: throw SecurityException("SecurityError: Extension ${sender.extensionId} not found.")
        if (!permissionManager.hasApiPermission(sender.extensionId, ext.permissions, "downloads")) {
            throw SecurityException("SecurityError: Extension does not have 'downloads' permission in manifest.")
        }
    }

    private fun mapStatusToChromeState(status: String): String {
        return when (status.uppercase()) {
            "COMPLETED" -> "complete"
            "RUNNING", "PENDING", "SCHEDULED" -> "in_progress"
            "PAUSED" -> "in_progress"
            "CANCELLED", "FAILED" -> "interrupted"
            else -> "in_progress"
        }
    }

    private fun formatDownloadItem(item: DownloadItem): JSONObject {
        // Fail closed for diagnostics: an unavailable safety scanner must never be
        // presented to an extension as a verified-safe download.
        val dangerState = try {
            if (com.swift.browser.securityengine.SecurityEngineProvider.api
                    .analyzeDownloadSafety(item.url, null, item.mimeType)) "safe" else "uncommon"
        } catch (e: Exception) {
            android.util.Log.w("ExtensionDownloads", "Download safety verdict unavailable for ${item.id}", e)
            "uncommon"
        }

        return JSONObject().apply {
            put("id", item.id)
            put("url", item.url)
            put("filename", if (item.filePath.isNotBlank()) item.filePath else item.title)
            put("danger", dangerState)
            put("mime", item.mimeType)
            put("startTime", java.time.Instant.ofEpochMilli(item.timestamp).toString())
            item.endTime?.let { put("endTime", java.time.Instant.ofEpochMilli(it).toString()) }
            put("bytesReceived", item.downloadedSize)
            put("totalBytes", item.totalSize)
            put("state", mapStatusToChromeState(item.status))
            put("paused", item.status.equals("PAUSED", ignoreCase = true))
            put("error", if (item.status.equals("FAILED", ignoreCase = true)) "SERVER_FAILED" else JSONObject.NULL)
            put("isPrivate", item.isPrivate)
        }
    }

    suspend fun download(sender: ExtensionSender, options: JSONObject): Long {
        verifyDownloadsPermission(sender)

        val url = options.optString("url", "").trim()
        if (url.isBlank()) throw IllegalArgumentException("Download URL cannot be blank.")
        val parsedUrl = Uri.parse(url)
        if (parsedUrl.scheme?.lowercase() !in setOf("http", "https") || parsedUrl.host.isNullOrBlank()) {
            throw IllegalArgumentException("DOWNLOAD_URL_UNSUPPORTED: the Android download backend accepts only absolute HTTP(S) URLs")
        }
        val unsupportedOptions = listOf("method", "headers", "body", "saveAs").filter { options.has(it) }
        if (unsupportedOptions.isNotEmpty()) {
            throw UnsupportedOperationException("DOWNLOAD_OPTIONS_UNSUPPORTED: ${unsupportedOptions.joinToString()}; request was not started")
        }
        val conflictAction = options.optString("conflictAction", "uniquify")
        if (conflictAction != "uniquify") {
            throw UnsupportedOperationException("DOWNLOAD_CONFLICT_ACTION_UNSUPPORTED: only 'uniquify' is implemented by the Android download host")
        }

        val rawFilename = options.optString("filename", "").trim()
        val filename = if (rawFilename.isNotEmpty()) {
            rawFilename
        } else {
            val seg = runCatching { Uri.parse(url).lastPathSegment }.getOrNull()?.trim()
            if (!seg.isNullOrBlank()) seg else "download_${System.currentTimeMillis()}"
        }
        val mimeType = options.optString("mime", "application/octet-stream")
        val isPrivate = sender.isPrivate
        val privateSessionId = if (isPrivate) sender.privateSessionId ?: "default_private" else null

        val downloadId = downloadEngine.startDownload(
            url = url,
            fileName = filename,
            mimeType = mimeType,
            threads = 4,
            isPrivate = isPrivate,
            privateSessionId = privateSessionId
        )

        val itemObj = JSONObject().apply {
            put("id", downloadId)
            put("url", url)
            put("filename", filename)
            put("state", "in_progress")
            put("isPrivate", isPrivate)
        }

        eventManager.triggerEvent("downloads.onCreated", itemObj)

        return downloadId
    }

    suspend fun search(sender: ExtensionSender, query: JSONObject): JSONArray {
        verifyDownloadsPermission(sender)

        val allowPrivate = permissionManager.isAllowedInPrivate(sender.extensionId)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val filenameRegex = query.optString("filenameRegex", "").takeIf { it.isNotEmpty() }?.let {
            try { Regex(it) } catch (e: Exception) { throw IllegalArgumentException("DOWNLOAD_FILENAME_REGEX_INVALID", e) }
        }
        val urlRegex = query.optString("urlRegex", "").takeIf { it.isNotEmpty() }?.let {
            try { Regex(it) } catch (e: Exception) { throw IllegalArgumentException("DOWNLOAD_URL_REGEX_INVALID", e) }
        }

        var filtered = allDownloads.filter { item ->
            if (item.isPrivate && !allowPrivate) {
                false
            } else if (query.has("id") && query.getLong("id") != item.id) {
                false
            } else if (query.has("url") && !item.url.contains(query.getString("url"), ignoreCase = true)) {
                false
            } else if (query.has("filename") && !item.filePath.contains(query.getString("filename"), ignoreCase = true) && !item.title.contains(query.getString("filename"), ignoreCase = true)) {
                false
            } else if (query.has("query") && !item.title.contains(query.getString("query"), ignoreCase = true) && !item.url.contains(query.getString("query"), ignoreCase = true)) {
                false
            } else if (query.has("mime") && !item.mimeType.contains(query.getString("mime"), ignoreCase = true)) {
                false
            } else if (query.has("state") && mapStatusToChromeState(item.status) != query.getString("state")) {
                false
            } else if (query.has("paused") && item.status.equals("PAUSED", ignoreCase = true) != query.getBoolean("paused")) {
                false
            } else if (query.has("bytesReceived") && item.downloadedSize != query.getLong("bytesReceived")) {
                false
            } else if (query.has("totalBytes") && item.totalSize != query.getLong("totalBytes")) {
                false
            } else if (query.has("bytesReceivedGreater") && item.downloadedSize <= query.getLong("bytesReceivedGreater")) {
                false
            } else if (query.has("bytesReceivedLess") && item.downloadedSize >= query.getLong("bytesReceivedLess")) {
                false
            } else if (query.has("totalBytesGreater") && item.totalSize <= query.getLong("totalBytesGreater")) {
                false
            } else if (query.has("totalBytesLess") && item.totalSize >= query.getLong("totalBytesLess")) {
                false
            } else if (query.has("exists") && (java.io.File(item.filePath).exists() != query.getBoolean("exists"))) {
                false
            } else if (query.has("startedAfter") && item.timestamp < query.getLong("startedAfter")) {
                false
            } else if (query.has("startedBefore") && item.timestamp >= query.getLong("startedBefore")) {
                false
            } else if (query.has("endedAfter") && (item.endTime?.let { it <= query.getLong("endedAfter") } != false)) {
                false
            } else if (query.has("endedBefore") && (item.endTime?.let { it >= query.getLong("endedBefore") } != false)) {
                false
            } else if (filenameRegex != null && !filenameRegex.containsMatchIn(if (item.filePath.isNotBlank()) item.filePath else item.title)) {
                false
            } else if (urlRegex != null && !urlRegex.containsMatchIn(item.url)) {
                false
            } else if (query.has("danger") && query.getString("danger") != formatDownloadItem(item).optString("danger")) {
                false
            } else if (query.has("error") && query.getString("error") != formatDownloadItem(item).optString("error")) {
                false
            } else {
                true
            }
        }

        if (query.has("orderBy")) {
            val orderBy = query.getJSONArray("orderBy")
            val sortFields = (0 until orderBy.length()).map { orderBy.getString(it) }
            val allowedFields = setOf("id", "startTime", "endTime", "totalBytes", "bytesReceived", "filename", "state")
            if (sortFields.isEmpty()) throw IllegalArgumentException("DOWNLOAD_ORDER_BY_EMPTY")
            sortFields.forEach { raw ->
                val field = raw.removePrefix("-")
                if (field !in allowedFields || raw.count { it == '-' } > 1) {
                    throw IllegalArgumentException("DOWNLOAD_ORDER_BY_UNSUPPORTED: $raw")
                }
            }
            val comparator = Comparator<DownloadItem> { left, right ->
                for (raw in sortFields) {
                    val descending = raw.startsWith("-")
                    val field = raw.removePrefix("-")
                    val compared = when (field) {
                        "id" -> left.id.compareTo(right.id)
                        "startTime" -> left.timestamp.compareTo(right.timestamp)
                        "endTime" -> (left.endTime ?: Long.MIN_VALUE).compareTo(right.endTime ?: Long.MIN_VALUE)
                        "totalBytes" -> left.totalSize.compareTo(right.totalSize)
                        "bytesReceived" -> left.downloadedSize.compareTo(right.downloadedSize)
                        "filename" -> (if (left.filePath.isNotBlank()) left.filePath else left.title).compareTo(if (right.filePath.isNotBlank()) right.filePath else right.title, ignoreCase = true)
                        "state" -> mapStatusToChromeState(left.status).compareTo(mapStatusToChromeState(right.status))
                        else -> 0
                    }
                    if (compared != 0) return@Comparator if (descending) -compared else compared
                }
                0
            }
            filtered = filtered.sortedWith(comparator)
        } else {
            filtered = filtered.sortedByDescending { it.timestamp }
        }

        if (query.has("limit")) {
            val limit = query.getInt("limit")
            if (limit < 0) throw IllegalArgumentException("DOWNLOAD_INVALID_LIMIT")
            filtered = filtered.take(limit)
        }

        val array = JSONArray()
        for (item in filtered) {
            array.put(formatDownloadItem(item))
        }
        return array
    }

    suspend fun pause(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val item = allDownloads.find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        if (item.status.uppercase() == "COMPLETED" || item.status.uppercase() == "FAILED" || item.status.uppercase() == "CANCELLED") {
            throw IllegalArgumentException("DOWNLOAD_PAUSE_UNSUPPORTED")
        }

        downloadEngine.pauseDownload(downloadId)

        val updated = downloadEngine.getDownloadsFlow().first().find { it.id == downloadId }
        if (updated?.status?.equals("PAUSED", ignoreCase = true) != true) {
            throw IllegalStateException("DOWNLOAD_PAUSE_NOT_CONFIRMED")
        }
        return JSONObject().put("status", "success")
    }

    suspend fun resume(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val item = allDownloads.find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        if (item.status.equals("COMPLETED", ignoreCase = true) || item.status.equals("CANCELLED", ignoreCase = true) || item.status.equals("FAILED", ignoreCase = true)) {
            throw IllegalArgumentException("DOWNLOAD_RESUME_UNSUPPORTED")
        }

        downloadEngine.resumeDownload(downloadId)

        val updated = downloadEngine.getDownloadsFlow().first().find { it.id == downloadId }
        if (updated == null || updated.status.equals("PAUSED", ignoreCase = true) ||
            updated.status.equals("FAILED", ignoreCase = true) || updated.status.equals("CANCELLED", ignoreCase = true)) {
            throw IllegalStateException("DOWNLOAD_RESUME_NOT_CONFIRMED")
        }
        return JSONObject().put("status", "success")
    }

    suspend fun cancel(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val item = allDownloads.find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        downloadEngine.cancelDownload(downloadId)

        val updated = downloadEngine.getDownloadsFlow().first().find { it.id == downloadId }
        if (updated?.status?.equals("CANCELLED", ignoreCase = true) != true) {
            throw IllegalStateException("DOWNLOAD_CANCEL_NOT_CONFIRMED")
        }
        return JSONObject().put("status", "success")
    }

    suspend fun removeFile(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val item = allDownloads.find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        downloadEngine.removeDownloadedFile(downloadId)

        val updated = downloadEngine.getDownloadsFlow().first().find { it.id == downloadId }
        if (updated == null || updated.filePath.isNotBlank()) {
            throw IllegalStateException("DOWNLOAD_FILE_REMOVE_NOT_CONFIRMED")
        }
        eventManager.triggerEvent("downloads.onChanged", JSONObject().apply {
            put("id", downloadId)
            put("filename", JSONObject().put("currentValue", ""))
        })
        return JSONObject().put("status", "success")
    }

    suspend fun erase(sender: ExtensionSender, query: JSONObject): JSONArray {
        verifyDownloadsPermission(sender)
        val matches = search(sender, query)
        val erasedIds = JSONArray()

        for (i in 0 until matches.length()) {
            val item = matches.getJSONObject(i)
            val id = item.getLong("id")
            downloadEngine.eraseDownloadRecord(id)
            val stillPresent = downloadEngine.getDownloadsFlow().first().any { it.id == id }
            if (stillPresent) throw IllegalStateException("DOWNLOAD_ERASE_NOT_CONFIRMED: $id")
            erasedIds.put(id)

            eventManager.triggerEvent("downloads.onErased", JSONObject().apply {
                put("id", id)
            })
        }

        return erasedIds
    }

    suspend fun open(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        val allDownloads = downloadEngine.getDownloadsFlow().first()
        val item = allDownloads.find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        val filePath = item.filePath
        if (filePath.isBlank()) {
            throw IllegalArgumentException("DOWNLOAD_FILE_UNAVAILABLE")
        }
        val file = java.io.File(filePath)
        if (!file.exists()) {
            throw IllegalArgumentException("DOWNLOAD_FILE_UNAVAILABLE")
        }

        try {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                setDataAndType(uri, item.mimeType)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            throw IllegalArgumentException("DOWNLOAD_OPEN_UNSUPPORTED")
        }
        return JSONObject().apply { put("status", "success") }
    }

    suspend fun show(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        if (downloadEngine.getDownloadsFlow().first().none { it.id == downloadId }) {
            throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        }
        throw UnsupportedOperationException(
            "DOWNLOAD_REVEAL_UNSUPPORTED: Android WebView host has no file-manager reveal/highlight contract; use downloads.open to open the file"
        )
    }

    fun showDefaultFolder(sender: ExtensionSender): JSONObject {
        verifyDownloadsPermission(sender)
        throw UnsupportedOperationException(
            "DOWNLOAD_DEFAULT_FOLDER_UNSUPPORTED: Android SAF directory picker asks the user to choose a folder and is not equivalent to opening the browser's Downloads folder"
        )
    }

    fun setShelfEnabled(sender: ExtensionSender, enabled: Boolean): JSONObject {
        verifyDownloadsPermission(sender)
        throw UnsupportedOperationException(
            "DOWNLOAD_SHELF_UNSUPPORTED: Chrome's download shelf is a desktop browser UI and has no Android WebView equivalent"
        )
    }

    suspend fun acceptDanger(sender: ExtensionSender, downloadId: Long): JSONObject {
        verifyDownloadsPermission(sender)
        if (downloadEngine.getDownloadsFlow().first().none { it.id == downloadId }) {
            throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")
        }
        throw UnsupportedOperationException(
            "DOWNLOAD_DANGER_CONFIRMATION_UNSUPPORTED: this Android host does not expose Chrome's download-danger confirmation UI"
        )
    }

    suspend fun getFileIcon(sender: ExtensionSender, downloadId: Long, options: JSONObject? = null): String {
        verifyDownloadsPermission(sender)
        val item = downloadEngine.getDownloadsFlow().first().find { it.id == downloadId }
            ?: throw IllegalArgumentException("DOWNLOAD_NOT_FOUND")

        val size = (options?.optInt("size", 32) ?: 32).coerceIn(16, 128)
        val mimeType = item.mimeType.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val file = item.filePath.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
        val probeUri = if (file?.exists() == true) {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } else {
            android.net.Uri.fromFile(java.io.File(item.title.ifBlank { "download" }))
        }
        val probeIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(probeUri, mimeType)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val packageManager = context.packageManager
        val resolved = packageManager.resolveActivity(probeIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        val drawable = resolved?.loadIcon(packageManager) ?: packageManager.defaultActivityIcon
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: size
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: size
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val scale = minOf(size.toFloat() / width, size.toFloat() / height)
        val drawWidth = (width * scale).toInt().coerceAtLeast(1)
        val drawHeight = (height * scale).toInt().coerceAtLeast(1)
        val left = (size - drawWidth) / 2
        val top = (size - drawHeight) / 2
        drawable.setBounds(left, top, left + drawWidth, top + drawHeight)
        drawable.draw(canvas)
        val output = java.io.ByteArrayOutputStream()
        if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) {
            throw IllegalStateException("DOWNLOAD_ICON_ENCODING_FAILED")
        }
        bitmap.recycle()
        return "data:image/png;base64," + android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
    }

}
