package com.swift.browser.downloadengine

import android.content.Context
import android.os.Environment
import java.io.File

data class DownloadConfig(
    val maxConcurrentDownloads: Int = 3,
    val maxThreadsPerDownload: Int = 4, // configurable: 1, 2, 4, 8
    val wifiOnly: Boolean = false,
    val batterySaverMode: Boolean = false,
    val autoResume: Boolean = true
)

object DownloadScheduler {
    
    fun getCategoryForMimeType(mimeType: String): String {
        return when {
            mimeType.startsWith("video/") -> "Videos"
            mimeType.startsWith("audio/") -> "Audio"
            mimeType.startsWith("image/") -> "Images"
            mimeType.contains("pdf") || mimeType.contains("document") || mimeType.contains("msword") || mimeType.contains("sheet") -> "Documents"
            mimeType.contains("zip") || mimeType.contains("rar") || mimeType.contains("tar") || mimeType.contains("compress") -> "Archives"
            else -> "Documents"
        }
    }

    fun getDownloadDirectory(context: Context, category: String): File {
        val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val swiftDir = File(root, "SwiftBrowserDownload")
        val categoryDir = File(swiftDir, category)
        if (!categoryDir.exists() && !categoryDir.mkdirs()) {
            throw IllegalStateException("DOWNLOAD_DIRECTORY_CREATE_FAILED: ${categoryDir.absolutePath}")
        }
        return categoryDir
    }

    fun getOutputFile(context: Context, category: String, fileName: String): File {
        val baseDir = getDownloadDirectory(context, category).canonicalFile
        val raw = fileName.trim().replace('\\', '/')
        require(raw.isNotBlank()) { "DOWNLOAD_FILENAME_EMPTY" }
        require(!raw.startsWith('/') && !Regex("^[A-Za-z]:").containsMatchIn(raw)) {
            "DOWNLOAD_FILENAME_MUST_BE_RELATIVE"
        }
        val segments = raw.split('/')
        require(segments.none { it.isBlank() || it == "." || it == ".." }) {
            "DOWNLOAD_FILENAME_PATH_TRAVERSAL"
        }
        val safeSegments = segments.map { segment ->
            segment.filterNot { it.code < 32 || it in "\\:*?\"<>|" }.trim().trimEnd('.', ' ')
                .ifBlank { "download" }
        }
        val requested = File(baseDir, safeSegments.joinToString(File.separator)).canonicalFile
        require(requested.path.startsWith(baseDir.path + File.separator)) {
            "DOWNLOAD_FILENAME_PATH_TRAVERSAL"
        }
        val parent = requested.parentFile ?: baseDir
        if (!parent.exists() && !parent.mkdirs()) throw IllegalStateException("DOWNLOAD_DIRECTORY_CREATE_FAILED")
        if (!parent.canonicalFile.path.startsWith(baseDir.path)) throw SecurityException("DOWNLOAD_DIRECTORY_OUTSIDE_ROOT")

        if (!requested.exists()) return requested

        val name = requested.name
        val dot = name.lastIndexOf('.')
        val nameWithoutExt = if (dot > 0) name.substring(0, dot) else name
        val suffix = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        var candidate: File
        do {
            candidate = File(parent, "${nameWithoutExt}_$counter$suffix")
            counter++
        } while (candidate.exists())
        return candidate.canonicalFile
    }
}
