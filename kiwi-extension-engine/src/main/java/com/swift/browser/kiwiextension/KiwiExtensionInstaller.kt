package com.swift.browser.kiwiextension

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class KiwiExtensionInstaller(
    private val context: Context,
    private val storage: KiwiExtensionStorage
) {
    private val httpClient = OkHttpClient.Builder().followRedirects(true).build()

    fun inspectCrx(bytes: ByteArray, sourceLabel: String): Result<KiwiPendingInstall> {
        val hdr = KiwiNativeCoreBridge.parseCrxHeader(bytes)
        if (!hdr.valid) return Result.failure(IllegalArgumentException(hdr.error))
        if (hdr.zipOffset <= 0 || hdr.zipOffset >= bytes.size) {
            return Result.failure(IllegalArgumentException("Invalid CRX zip offset"))
        }
        val zipBytes = bytes.copyOfRange(hdr.zipOffset, bytes.size)
        return inspectZip(zipBytes, sourceLabel, forcedId = hdr.extensionId)
    }

    fun inspectZip(
        zipBytes: ByteArray,
        sourceLabel: String,
        forcedId: String? = null
    ): Result<KiwiPendingInstall> {
        var manifestJson: JSONObject? = null
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    if (!KiwiNativeCoreBridge.isSafeArchiveEntryPath(entry.name)) {
                        return Result.failure(SecurityException("Unsafe zip entry: ${entry.name}"))
                    }
                    if (entry.name == "manifest.json" || entry.name.endsWith("/manifest.json")) {
                        manifestJson = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                        break
                    }
                }
                entry = zis.nextEntry
            }
        }
        val manifest = manifestJson ?: return Result.failure(IllegalArgumentException("manifest.json not found"))
        val name = manifest.optString("name", "Extension")
        val version = manifest.optString("version", "1.0.0")
        val extId = forcedId?.takeIf { it.length == 32 } ?: deriveIdFromString("$name:$version:$sourceLabel")
        val perms = mutableListOf<String>()
        manifest.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) perms.add(arr.optString(i))
        }
        manifest.optJSONArray("host_permissions")?.let { arr ->
            for (i in 0 until arr.length()) perms.add(arr.optString(i))
        }
        return Result.success(
            KiwiPendingInstall(
                id = extId,
                name = name,
                version = version,
                sourceLabel = sourceLabel,
                permissions = perms.filter { it.isNotBlank() },
                payloadBytes = zipBytes,
                isZip = true
            )
        )
    }

    fun finalizeZipInstall(pending: KiwiPendingInstall): Result<KiwiExtensionInfo> {
        val zipBytes = pending.payloadBytes
            ?: return Result.failure(IllegalStateException("Missing extension archive bytes"))
        val targetDir = File(storage.getExtensionsDir(), pending.id)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        // Detect optional single top-level wrapper folder
        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory) entryNames.add(e.name)
                e = zis.nextEntry
            }
        }
        val hasRootManifest = entryNames.any { it == "manifest.json" }
        val stripPrefix = if (!hasRootManifest) {
            entryNames.firstOrNull { it.endsWith("/manifest.json") }?.substringBeforeLast("manifest.json") ?: ""
        } else ""

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val rawName = entry.name
                if (!KiwiNativeCoreBridge.isSafeArchiveEntryPath(rawName)) {
                    return Result.failure(SecurityException("Unsafe zip entry: $rawName"))
                }
                val relName = if (stripPrefix.isNotEmpty() && rawName.startsWith(stripPrefix)) {
                    rawName.removePrefix(stripPrefix)
                } else rawName
                if (relName.isNotEmpty() && !entry.isDirectory) {
                    val outFile = File(targetDir, relName)
                    if (!outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                        return Result.failure(SecurityException("Path traversal blocked: $relName"))
                    }
                    outFile.parentFile?.mkdirs()
                    outFile.writeBytes(zis.readBytes())
                }
                entry = zis.nextEntry
            }
        }
        return parseInstalledDirectory(pending.id, targetDir)
    }

    fun installUnpackedTree(treeUri: Uri): Result<KiwiExtensionInfo> {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val extId = deriveIdFromString(treeUri.toString())
        val targetDir = File(storage.getExtensionsDir(), extId)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        copyDocumentTree(treeUri, docId, targetDir)
        return parseInstalledDirectory(extId, targetDir)
    }

    fun downloadWebstoreCrx(extensionId: String): Result<ByteArray> {
        val crxUrl = KiwiNativeCoreBridge.buildWebstoreCrxUrl(extensionId)
        return downloadBytes(crxUrl)
    }

    fun downloadBytes(url: String): Result<ByteArray> {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.bytes() ?: error("Empty response body")
            }
        }
    }

    fun parseInstalledDirectory(extId: String, dir: File): Result<KiwiExtensionInfo> {
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.exists()) {
            return Result.failure(IllegalArgumentException("manifest.json missing in ${dir.name}"))
        }
        val m = JSONObject(manifestFile.readText())
        val mv = m.optInt("manifest_version", 2)
        val actionObj = m.optJSONObject("action") ?: m.optJSONObject("browser_action") ?: m.optJSONObject("page_action")
        val popupPath = actionObj?.optString("default_popup", "") ?: ""
        val optionsPath = m.optJSONObject("options_ui")?.optString("page", "")
            ?: m.optString("options_page", "")
        val sidePanelPath = m.optJSONObject("side_panel")?.optString("default_path", "") ?: ""
        val bgObj = m.optJSONObject("background")
        val bgPath = bgObj?.optString("service_worker", "")?.takeIf { it.isNotBlank() }
            ?: bgObj?.optJSONArray("scripts")?.optString(0, "") ?: ""

        val iconsObj = m.optJSONObject("icons")
        val iconPath = iconsObj?.let { icons ->
            listOf("128", "64", "48", "32", "16").firstNotNullOfOrNull { k ->
                icons.optString(k, "").takeIf { it.isNotBlank() }
            }
        } ?: ""

        val perms = mutableListOf<String>()
        m.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optString(i)
                if (p.isNotBlank() && !p.contains("://") && p != "<all_urls>") perms.add(p)
            }
        }
        val hosts = mutableListOf<String>()
        m.optJSONArray("host_permissions")?.let { arr ->
            for (i in 0 until arr.length()) hosts.add(arr.optString(i))
        }
        m.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optString(i)
                if (p.contains("://") || p == "<all_urls>") hosts.add(p)
            }
        }

        val csList = mutableListOf<KiwiContentScriptRule>()
        m.optJSONArray("content_scripts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val cs = arr.optJSONObject(i) ?: continue
                csList.add(
                    KiwiContentScriptRule(
                        matches = cs.optJSONArray("matches").toStringList(),
                        excludeMatches = cs.optJSONArray("exclude_matches").toStringList(),
                        jsFiles = cs.optJSONArray("js").toStringList(),
                        cssFiles = cs.optJSONArray("css").toStringList(),
                        runAt = cs.optString("run_at", "document_idle"),
                        world = cs.optString("world", "ISOLATED"),
                        allFrames = cs.optBoolean("all_frames", false)
                    )
                )
            }
        }

        return Result.success(
            KiwiExtensionInfo(
                id = extId,
                name = m.optString("name", extId),
                version = m.optString("version", "1.0.0"),
                description = m.optString("description", ""),
                enabled = true,
                manifestVersion = mv,
                installPath = dir.absolutePath,
                popupPath = popupPath,
                optionsPath = optionsPath,
                sidePanelPath = sidePanelPath,
                backgroundScriptPath = bgPath,
                iconPath = iconPath,
                permissions = perms,
                hostPermissions = hosts,
                contentScripts = csList,
                developerMode = storage.isDeveloperMode()
            )
        )
    }

    private fun copyDocumentTree(treeUri: Uri, parentDocId: String, targetDir: File) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val childId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2) ?: ""
                if (!KiwiNativeCoreBridge.isSafeArchiveEntryPath(name)) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val sub = File(targetDir, name).apply { mkdirs() }
                    copyDocumentTree(treeUri, childId, sub)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    val out = File(targetDir, name)
                    context.contentResolver.openInputStream(docUri)?.use { inp ->
                        out.outputStream().use { inp.copyTo(it) }
                    }
                }
            }
        }
    }

    private fun deriveIdFromString(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        val sb = StringBuilder(32)
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(('a'.code + ((b ushr 4) and 0x0F)).toChar())
            sb.append(('a'.code + (b and 0x0F)).toChar())
        }
        return sb.toString()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
    }
}
