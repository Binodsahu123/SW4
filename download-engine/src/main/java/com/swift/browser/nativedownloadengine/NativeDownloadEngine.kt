package com.swift.browser.nativedownloadengine

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

object NativeDownloadEngine {
    private const val TAG = "NativeDownloadEngine"
    private var isNativeLoaded = false

    init {
        try {
            System.loadLibrary("native_media_bridge")
            isNativeLoaded = true
            Log.i(TAG, "Native download optimization module loaded successfully via native_media_bridge.")
        } catch (e: Throwable) {
            Log.w(TAG, "Native library 'native_media_bridge' not loaded. Falling back to robust JVM implementation.")
            isNativeLoaded = false
        }
    }

    /**
     * Splits a single large download task into equal byte range offsets natively.
     */
    fun calculateDownloadChunks(fileSize: Long, numThreads: Int): String {
        require(fileSize > 0L) { "DOWNLOAD_CHUNK_FILE_SIZE_INVALID" }
        val threads = numThreads.coerceIn(1, minOf(32, fileSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
        if (isNativeLoaded) {
            val native = runCatching { nativeCalculateChunks(fileSize, threads) }.getOrNull()
            if (!native.isNullOrBlank() && isValidChunkPlan(native, fileSize, threads)) {
                return native
            }
            Log.w(TAG, "Native chunk calculation failed validation; using JVM fallback")
        }
        return fallbackCalculateChunks(fileSize, threads)
    }

    /**
     * Verifies file integrity by checking files directly via optimized direct byte-access.
     */
    fun verifyFileIntegrity(filePath: String, expectedSHA256: String): Boolean {
        if (expectedSHA256.isBlank()) return File(filePath).isFile
        if (!File(filePath).isFile) return false
        if (isNativeLoaded) {
            try {
                return nativeVerifyFileIntegrity(filePath, expectedSHA256)
            } catch (t: Throwable) {
                Log.w(TAG, "Native file verification failed; using JVM SHA-256 fallback", t)
            }
        }
        return fallbackVerifyFileIntegrity(filePath, expectedSHA256)
    }

    /**
     * Natively merges chunks to minimize file descriptor thrashing and garbage collection spikes.
     */
    fun assembleChunks(chunkPaths: List<String>, outputPath: String): Boolean {
        require(chunkPaths.isNotEmpty()) { "DOWNLOAD_CHUNK_LIST_EMPTY" }
        val chunkFiles = chunkPaths.map { File(it) }
        if (chunkFiles.any { !it.isFile }) {
            Log.e(TAG, "Chunk assembly rejected: one or more part files are missing")
            return false
        }
        val expectedLength = chunkFiles.sumOf { it.length() }
        val outputFile = File(outputPath)
        outputFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) return false
        }

        if (isNativeLoaded) {
            val nativeSuccess = runCatching { nativeAssembleChunks(chunkPaths.toTypedArray(), outputPath) }
                .onFailure { Log.w(TAG, "Native chunk assembly failed; using JVM fallback", it) }
                .getOrDefault(false)
            if (nativeSuccess && outputFile.isFile && outputFile.length() == expectedLength) return true
            Log.w(TAG, "Native assembler did not produce the expected output; using JVM fallback")
        }
        return fallbackAssembleChunks(chunkPaths, outputPath) &&
            outputFile.isFile && outputFile.length() == expectedLength
    }

    private external fun nativeCalculateChunks(fileSize: Long, numThreads: Int): String
    private external fun nativeVerifyFileIntegrity(filePath: String, expectedHash: String): Boolean
    private external fun nativeAssembleChunks(chunkPaths: Array<String>, outputPath: String): Boolean

    private fun fallbackCalculateChunks(fileSize: Long, numThreads: Int): String {
        val result = JSONObject()
        val chunksArray = JSONArray()
        try {
            require(fileSize > 0L) { "fileSize must be positive" }
            val threads = numThreads.coerceIn(1, minOf(32, fileSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            val chunkSize = fileSize / threads
            var startByte: Long = 0

            for (i in 0 until threads) {
                val endByte = if (i == threads - 1) fileSize - 1 else startByte + chunkSize - 1
                val chunk = JSONObject().apply {
                    put("chunkIndex", i)
                    put("startByte", startByte)
                    put("endByte", endByte)
                    put("status", "READY")
                }
                chunksArray.put(chunk)
                startByte = endByte + 1
            }

            result.put("status", "success")
            result.put("totalSize", fileSize)
            result.put("chunksCount", threads)
            result.put("chunks", chunksArray)
            result.put("mode", "fallback_jvm")
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating chunks fallback", e)
            result.put("status", "error")
            result.put("message", e.message)
        }
        return result.toString()
    }

    private fun isValidChunkPlan(raw: String, fileSize: Long, expectedThreads: Int): Boolean = runCatching {
        val json = JSONObject(raw)
        if (json.optString("status") != "success") return@runCatching false
        if (json.optLong("totalSize", -1L) != fileSize) return@runCatching false
        val chunks = json.optJSONArray("chunks") ?: return@runCatching false
        if (chunks.length() != expectedThreads) return@runCatching false
        var nextStart = 0L
        for (index in 0 until chunks.length()) {
            val chunk = chunks.getJSONObject(index)
            if (chunk.optInt("chunkIndex", -1) != index) return@runCatching false
            if (chunk.optLong("startByte", -1L) != nextStart) return@runCatching false
            val end = chunk.optLong("endByte", -1L)
            if (end < nextStart || end >= fileSize) return@runCatching false
            nextStart = end + 1L
        }
        nextStart == fileSize
    }.getOrDefault(false)

    private fun fallbackVerifyFileIntegrity(filePath: String, expectedSHA256: String): Boolean {
        if (expectedSHA256.isBlank()) return true
        val file = File(filePath)
        if (!file.exists()) return false

        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            FileInputStream(file).use { fis ->
                var bytesRead = fis.read(buffer)
                while (bytesRead != -1) {
                    digest.update(buffer, 0, bytesRead)
                    bytesRead = fis.read(buffer)
                }
            }

            val hashedBytes = digest.digest()
            val sb = StringBuilder()
            for (b in hashedBytes) {
                sb.append(String.format("%02x", b))
            }
            sb.toString().trim().equals(expectedSHA256.trim(), ignoreCase = true)
        } catch (e: Exception) {
            Log.e(TAG, "Checksum verification fallback failed", e)
            false
        }
    }

    private fun fallbackAssembleChunks(chunkPaths: List<String>, outputPath: String): Boolean {
        val outputFile = File(outputPath)
        try {
            FileOutputStream(outputFile).use { fos ->
                val buffer = ByteArray(65536) // 64KB chunks merge loop
                for (path in chunkPaths) {
                    val chunkFile = File(path)
                    if (chunkFile.exists()) {
                        FileInputStream(chunkFile).use { fis ->
                            var read = fis.read(buffer)
                            while (read != -1) {
                                fos.write(buffer, 0, read)
                                read = fis.read(buffer)
                            }
                        }
                    } else {
                        Log.e(TAG, "Chunk file missing: $path")
                        return false
                    }
                }
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Chunk merge process fallback failed", e)
            return false
        }
    }
}
