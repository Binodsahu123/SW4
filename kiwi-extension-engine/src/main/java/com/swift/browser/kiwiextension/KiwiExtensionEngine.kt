package com.swift.browser.kiwiextension

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.swift.browser.adblockrustengine.BraveAdBlockEngine
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import com.swift.browser.extensionv8.V8RuntimeConfig
import com.swift.browser.kiwiextension.ui.KiwiExtensionEntry
import com.swift.browser.kiwiextension.ui.KiwiOmniboxSuggestion
import com.swift.browser.kiwiextension.ui.KiwiUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Pure standalone Kiwi Extension Engine (`:kiwi-extension-engine`), completely independent
 * from the legacy `:extension-engine`.
 *
 * Connects:
 * 1. Native Kiwi Browser C++17 core (`libkiwi_extension_core.so` via [KiwiNativeCoreBridge])
 * 2. Isolated V8 Worker engine (`:extension-v8-runtime` via [RemoteV8WorkerClient])
 * 3. AdBlock Rust engine (`:adblock-rust-engine` via [BraveAdBlockEngine])
 * 4. WebView surfaces & Kiwi WebUI (`assets/kiwi_extensions_ui/`) via [KiwiExtensionUiHost]
 */
class KiwiExtensionEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
    private val prefs by lazy {
        appContext.getSharedPreferences("kiwi_extensions_meta", Context.MODE_PRIVATE)
    }

    val backendAdapters: KiwiBrowserBackendAdapters by lazy {
        KiwiBrowserBackendAdapters(appContext)
    }

    val v8WorkerClient: RemoteV8WorkerClient by lazy {
        RemoteV8WorkerClient(appContext, V8RuntimeConfig())
    }

    val v8WorkerBridge: KiwiV8WorkerBridge by lazy {
        KiwiV8WorkerBridge(appContext, v8WorkerClient, backendAdapters)
    }

    val adBlockEngine: BraveAdBlockEngine by lazy {
        BraveAdBlockEngine.getInstance(appContext)
    }

    @Volatile
    private var initialized = false

    fun initialize(): Boolean {
        val loaded = KiwiNativeCoreBridge.ensureLoaded()
        v8WorkerBridge.attach()
        if (!initialized) {
            initialized = true
            reloadInstalledExtensions()
        }
        return loaded
    }

    fun getExtensionsRootDir(): File =
        File(appContext.filesDir, "kiwi_extensions").apply { mkdirs() }

    fun reloadInstalledExtensions() {
        val root = getExtensionsRootDir()
        val entries = mutableListOf<KiwiExtensionEntry>()
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: emptyList()
        for (dir in dirs) {
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.isFile) continue
            val manifestJson = runCatching { manifestFile.readText() }.getOrNull() ?: continue
            val manifest = runCatching { JSONObject(manifestJson) }.getOrNull() ?: continue
            val extId = dir.name
            val version = manifest.optString("version", "1.0")
            val name = manifest.optString("name", extId)
            val description = manifest.optString("description", "")
            val enabled = prefs.getBoolean("enabled_$extId", true)
            val allowedInPrivate = prefs.getBoolean("incognito_$extId", false)

            val actionObj = manifest.optJSONObject("action")
                ?: manifest.optJSONObject("browser_action")
                ?: manifest.optJSONObject("page_action")
            val popupPath = actionObj?.optString("default_popup", "").orEmpty()
            val optionsPage = manifest.optJSONObject("options_ui")?.optString("page")
                ?.takeIf { it.isNotBlank() }
                ?: manifest.optString("options_page", "")
            val sidePanelPath = manifest.optJSONObject("side_panel")?.optString("default_path", "").orEmpty()

            if (enabled) {
                registerExtension(extId, version, dir.absolutePath, manifestJson)
            } else {
                KiwiNativeCoreBridge.disableExtension(extId)
            }

            entries.add(
                KiwiExtensionEntry(
                    id = extId,
                    name = name,
                    version = version,
                    description = description,
                    enabled = enabled,
                    allowedInPrivate = allowedInPrivate,
                    popupPath = popupPath,
                    optionsPage = optionsPage,
                    sidePanelPath = sidePanelPath,
                    installPath = dir.absolutePath
                )
            )
        }
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
            installedExtensions = entries,
            enabledExtensions = entries.filter { it.enabled }
        )
    }

    fun installFromUri(uri: Uri, suggestedId: String? = null): Result<KiwiExtensionEntry> = runCatching {
        initialize()
        val rawBytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to open selected extension package")
        installFromBytes(rawBytes, suggestedId)
    }

    fun installFromCrxUrl(crxUrl: String, suggestedId: String? = null): Result<KiwiExtensionEntry> = runCatching {
        initialize()
        val req = Request.Builder()
            .url(crxUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
            .build()
        val bytes = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} while downloading extension")
            resp.body?.bytes() ?: error("Empty response body")
        }
        installFromBytes(bytes, suggestedId)
    }

    private fun installFromBytes(rawBytes: ByteArray, suggestedId: String?): KiwiExtensionEntry {
        val headerInfo = KiwiNativeCoreBridge.inspectCrxHeader(rawBytes)
        val zipBytes = if (headerInfo != null && headerInfo.optBoolean("valid", false)) {
            val offset = headerInfo.optInt("zipOffset", 0)
            if (offset > 0 && offset < rawBytes.size) rawBytes.copyOfRange(offset, rawBytes.size) else rawBytes
        } else {
            stripCrxHeaderIfNeeded(rawBytes)
        }
        val nativeCrxId = headerInfo?.optString("extensionId", "").orEmpty()

        val tempDir = File(appContext.cacheDir, "kiwi_ext_tmp_${System.nanoTime()}").apply { mkdirs() }
        try {
            unzipBytes(ByteArrayInputStream(zipBytes), tempDir)
            val unpackedRoot = findManifestRoot(tempDir)
                ?: error("manifest.json not found in extension package")
            val manifestJson = File(unpackedRoot, "manifest.json").readText()
            val manifest = JSONObject(manifestJson)
            val extId = suggestedId?.takeIf { it.isNotBlank() }
                ?: nativeCrxId.takeIf { it.isNotBlank() }
                ?: deriveExtensionId(manifest, zipBytes)

            val targetDir = File(getExtensionsRootDir(), extId)
            if (targetDir.exists()) targetDir.deleteRecursively()
            unpackedRoot.copyRecursively(targetDir, overwrite = true)

            prefs.edit().putBoolean("enabled_$extId", true).apply()
            val gen = registerExtension(extId, manifest.optString("version", "1.0"), targetDir.absolutePath, manifestJson)

            val bgObj = manifest.optJSONObject("background")
            val bgSw = bgObj?.optString("service_worker", "").orEmpty()
            val bgIsModule = bgObj?.optString("type", "") == "module"
            if (bgSw.isNotBlank()) {
                val swFile = File(targetDir, bgSw)
                if (swFile.isFile) {
                    runCatching {
                        v8WorkerBridge.startServiceWorker(
                            extensionId = extId,
                            scriptPath = bgSw,
                            generationId = gen,
                            scriptContent = swFile.readText(),
                            isModule = bgIsModule,
                            isPrivate = false,
                            extensionRootPath = targetDir.absolutePath
                        )
                    }
                }
            }

            reloadInstalledExtensions()
            return uiState.value.installedExtensions.first { it.id == extId }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun stripCrxHeaderIfNeeded(bytes: ByteArray): ByteArray {
        // CRX magic "Cr24" -> locate the PK\x03\x04 ZIP signature cleanly
        if (bytes.size >= 4 &&
            bytes[0] == 'C'.code.toByte() &&
            bytes[1] == 'r'.code.toByte() &&
            bytes[2] == '2'.code.toByte() &&
            bytes[3] == '4'.code.toByte()
        ) {
            for (i in 4 until bytes.size - 4) {
                if (bytes[i] == 0x50.toByte() &&
                    bytes[i + 1] == 0x4B.toByte() &&
                    bytes[i + 2] == 0x03.toByte() &&
                    bytes[i + 3] == 0x04.toByte()
                ) {
                    return bytes.copyOfRange(i, bytes.size)
                }
            }
        }
        return bytes
    }

    private fun unzipBytes(input: InputStream, destDir: File) {
        val destCanonical = destDir.canonicalPath
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (KiwiNativeCoreBridge.isSafeArchiveEntryPath(entry.name)) {
                    val outFile = File(destDir, entry.name)
                    if (outFile.canonicalPath.startsWith(destCanonical + File.separator)) {
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out ->
                                val buf = ByteArray(8192)
                                var len: Int
                                while (zis.read(buf).also { len = it } > 0) {
                                    out.write(buf, 0, len)
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun findManifestRoot(dir: File): File? {
        if (File(dir, "manifest.json").isFile) return dir
        val children = dir.listFiles()?.filter { it.isDirectory } ?: return null
        for (child in children) {
            if (File(child, "manifest.json").isFile) return child
        }
        return null
    }

    private fun deriveExtensionId(manifest: JSONObject, seed: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(
            (manifest.optString("name") + ":" + seed.size).toByteArray()
        )
        val sb = StringBuilder(32)
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(('a'.code + (b shr 4)).toChar())
            sb.append(('a'.code + (b and 0x0F)).toChar())
        }
        return sb.toString()
    }

    fun registerExtension(
        extensionId: String,
        version: String,
        installPath: String,
        manifestJson: String
    ): Int {
        val root = runCatching { JSONObject(manifestJson) }.getOrDefault(JSONObject())
        val manifestVersion = root.optInt("manifest_version", 3)
        val name = root.optString("name", extensionId)
        val defaultLocale = root.optString("default_locale", "")
        val incognitoStr = root.optString("incognito", "spanning")
        val incognitoMode = when (incognitoStr) {
            "split" -> 1
            "not_allowed" -> 2
            else -> 0
        }

        val cspObj = root.opt("content_security_policy")
        val extensionPagesCsp = when (cspObj) {
            is JSONObject -> cspObj.optString("extension_pages", "")
            is String -> cspObj
            else -> ""
        }
        val sandboxCsp = (cspObj as? JSONObject)?.optString("sandbox", "").orEmpty()
        val sandboxPages = mutableListOf<String>()
        root.optJSONObject("sandbox")?.optJSONArray("pages")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let(sandboxPages::add)
            }
        }

        val optionsUi = root.optJSONObject("options_ui")
        val optionsPage = optionsUi?.optString("page")?.takeIf { it.isNotBlank() }
            ?: root.optString("options_page", "")
        val optionsOpenInTab = optionsUi?.optBoolean("open_in_tab", false) ?: false

        val actionObj = root.optJSONObject("action")
            ?: root.optJSONObject("browser_action")
            ?: root.optJSONObject("page_action")
        val defaultPopup = actionObj?.optString("default_popup", "").orEmpty()
        val defaultTitle = actionObj?.optString("default_title", name).orEmpty()

        val bgObj = root.optJSONObject("background")
        val bgSw = bgObj?.optString("service_worker", "").orEmpty()
        val bgIsModule = bgObj?.optString("type", "") == "module"
        val bgPage = bgObj?.optString("page", "").orEmpty()
        val bgPersistent = bgObj?.optBoolean("persistent", false) ?: false

        val warEncoded = encodeWebAccessibleResources(root.optJSONArray("web_accessible_resources"))

        val grantedPerms = mutableListOf<String>()
        root.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(grantedPerms::add)
        }
        backendAdapters.grantPermissions(extensionId, grantedPerms)

        val optionalPerms = mutableListOf<String>()
        root.optJSONArray("optional_permissions")?.let { arr ->
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(optionalPerms::add)
        }
        backendAdapters.setDeclaredOptionalPermissions(extensionId, optionalPerms)

        val csEncoded = encodeContentScripts(root.optJSONArray("content_scripts"))
        if (csEncoded.isNotBlank()) {
            KiwiNativeCoreBridge.registerContentScripts(extensionId, csEncoded)
        }

        val gen = KiwiNativeCoreBridge.registerEnabled(extensionId, version, installPath, manifestVersion)
        KiwiNativeCoreBridge.registerManifest(
            extId = extensionId,
            manifestVersion = manifestVersion,
            name = name,
            version = version,
            defaultLocale = defaultLocale,
            incognitoMode = incognitoMode,
            extensionPagesCsp = extensionPagesCsp,
            sandboxCsp = sandboxCsp,
            sandboxPages = sandboxPages,
            optionsPage = optionsPage,
            optionsOpenInTab = optionsOpenInTab,
            defaultPopup = defaultPopup,
            defaultTitle = defaultTitle,
            iconPath = "",
            backgroundServiceWorker = bgSw,
            backgroundIsModule = bgIsModule,
            backgroundPage = bgPage,
            backgroundPersistent = bgPersistent,
            warEntriesEncoded = warEncoded
        )
        return gen
    }

    fun setExtensionEnabled(extensionId: String, enabled: Boolean): Boolean {
        prefs.edit().putBoolean("enabled_$extensionId", enabled).apply()
        val ok = if (enabled) {
            reloadInstalledExtensions()
            true
        } else {
            disableExtension(extensionId).also { reloadInstalledExtensions() }
        }
        return ok
    }

    fun setAllowedInPrivate(extensionId: String, allowed: Boolean) {
        prefs.edit().putBoolean("incognito_$extensionId", allowed).apply()
        reloadInstalledExtensions()
    }

    fun disableExtension(extensionId: String): Boolean {
        v8WorkerClient.stopWorker(extensionId)
        return KiwiNativeCoreBridge.disableExtension(extensionId)
    }

    fun removeExtension(extensionId: String): Boolean {
        v8WorkerClient.stopWorker(extensionId)
        val dir = File(getExtensionsRootDir(), extensionId)
        if (dir.exists()) dir.deleteRecursively()
        prefs.edit().remove("enabled_$extensionId").remove("incognito_$extensionId").apply()
        return KiwiNativeCoreBridge.removeExtension(extensionId).also {
            reloadInstalledExtensions()
        }
    }

    fun getRegistrySnapshot(): JSONArray = KiwiNativeCoreBridge.getRegistryJson()

    fun getActionState(extensionId: String): JSONObject? =
        KiwiNativeCoreBridge.getActionStateJson(extensionId)

    /**
     * WebView `shouldInterceptRequest` entry point:
     * - For `chrome-extension://` subresources, enforces Kiwi C++ `web_accessible_resources` + CSP.
     * - For `http(s)://` network requests, delegates to `:adblock-rust-engine` (`BraveAdBlockEngine`).
     */
    fun interceptWebViewRequest(
        url: String,
        initiatorUrl: String,
        resourceType: String = "other"
    ): WebResourceResponse? {
        if (url.startsWith("chrome-extension://")) {
            val rest = url.removePrefix("chrome-extension://")
            val slash = rest.indexOf('/')
            if (slash <= 0) return blockedResponse()
            val extId = rest.substring(0, slash)
            val relPath = rest.substring(slash + 1)
            val allowed = KiwiNativeCoreBridge.isResourceWebAccessible(extId, relPath, initiatorUrl)
                ?: true
            if (!allowed) return blockedResponse()
            val csp = KiwiNativeCoreBridge.getResourceCsp(extId, relPath)
            return resolveLocalExtensionAsset(extId, relPath, csp)
        }

        val decision = adBlockEngine.checkNetworkRequest(url, initiatorUrl, resourceType)
        if (decision?.shouldBlock == true) {
            return blockedResponse()
        }
        return null
    }

    private fun resolveLocalExtensionAsset(
        extensionId: String,
        relativePath: String,
        csp: String?
    ): WebResourceResponse? {
        val registry = KiwiNativeCoreBridge.getRegistryJson()
        var installPath = ""
        for (i in 0 until registry.length()) {
            val obj = registry.optJSONObject(i) ?: continue
            if (obj.optString("extensionId") == extensionId) {
                installPath = obj.optString("installPath")
                break
            }
        }
        if (installPath.isBlank()) {
            installPath = File(getExtensionsRootDir(), extensionId).absolutePath
        }
        val rootDir = File(installPath).canonicalFile
        val target = File(rootDir, relativePath.substringBefore('?').substringBefore('#')).canonicalFile
        if (!target.path.startsWith(rootDir.path + File.separator) || !target.isFile) return null
        val mime = guessMimeType(target.name)
        val response = WebResourceResponse(mime, "UTF-8", target.inputStream())
        if (!csp.isNullOrBlank()) {
            response.responseHeaders = mapOf("Content-Security-Policy" to csp)
        }
        return response
    }

    private fun blockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))

    private fun guessMimeType(name: String): String = when {
        name.endsWith(".html", true) || name.endsWith(".htm", true) -> "text/html"
        name.endsWith(".js", true) || name.endsWith(".mjs", true) -> "application/javascript"
        name.endsWith(".css", true) -> "text/css"
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".svg", true) -> "image/svg+xml"
        else -> "application/octet-stream"
    }

    private fun encodeWebAccessibleResources(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        val lines = mutableListOf<String>()
        val mv2Resources = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> mv2Resources.add(item)
                is JSONObject -> {
                    val res = joinJsonStringArray(item.optJSONArray("resources"))
                    val matches = joinJsonStringArray(item.optJSONArray("matches"))
                    val extIdsArr = item.optJSONArray("extension_ids")
                    var allowAll = "0"
                    val extIds = mutableListOf<String>()
                    if (extIdsArr != null) {
                        for (j in 0 until extIdsArr.length()) {
                            val v = extIdsArr.optString(j)
                            if (v == "*") allowAll = "1" else if (v.isNotBlank()) extIds.add(v)
                        }
                    }
                    val useDyn = if (item.optBoolean("use_dynamic_url", false)) "1" else "0"
                    if (res.isNotBlank()) {
                        lines.add("$res\t$matches\t${extIds.joinToString("|")}\t$allowAll\t$useDyn")
                    }
                }
            }
        }
        if (mv2Resources.isNotEmpty()) {
            lines.add("${mv2Resources.joinToString("|")}\t\t\t0\t0")
        }
        return lines.joinToString("\n")
    }

    private fun encodeContentScripts(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        val lines = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val runAt = obj.optString("run_at", "document_idle").ifBlank { "document_idle" }
            val world = obj.optString("world", "ISOLATED").ifBlank { "ISOLATED" }
            val matches = joinJsonStringArray(obj.optJSONArray("matches"))
            val excludes = joinJsonStringArray(obj.optJSONArray("exclude_matches"))
            val js = joinJsonStringArray(obj.optJSONArray("js"))
            val css = joinJsonStringArray(obj.optJSONArray("css"))
            if (matches.isNotBlank() && (js.isNotBlank() || css.isNotBlank())) {
                lines.add("cs_$i\t$runAt\t$world\t$matches\t$excludes\t$js\t$css")
            }
        }
        return lines.joinToString("\n")
    }

    private fun joinJsonStringArray(arr: JSONArray?): String {
        if (arr == null) return ""
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let(list::add)
        }
        return list.joinToString("|")
    }

    // --- Pure Kiwi Browser / UI Compat Surface ---

    val uiState: StateFlow<KiwiUiState>
        get() = KiwiCompatFlows.uiState

    val actionStateVersion: StateFlow<Int>
        get() = KiwiCompatFlows.actionStateVersion

    val omniboxSuggestionsVersion: StateFlow<Int>
        get() = KiwiCompatFlows.omniboxSuggestionsVersion

    fun openManagerUi() {
        KiwiExtensionManagerState.openManagerUi()
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(showManagerOverlay = true)
    }

    fun closeManagerUi() {
        KiwiExtensionManagerState.closeManagerUi()
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(showManagerOverlay = false)
    }

    fun resolveActiveUrlOverride(overrideType: String, isPrivate: Boolean = false): KiwiUrlOverride? = null

    fun onCreatedNavigationTarget(
        sourceTabId: String,
        newTabId: String,
        url: String,
        isPrivate: Boolean
    ) {
        val payload = JSONObject()
            .put("sourceTabId", KiwiTabIdMapper.getIntId(sourceTabId))
            .put("tabId", KiwiTabIdMapper.getIntId(newTabId))
            .put("url", url)
            .put("isPrivate", isPrivate)
            .toString()
        val reg = getRegistrySnapshot()
        for (i in 0 until reg.length()) {
            val extId = reg.optJSONObject(i)?.optString("extensionId").orEmpty()
            if (extId.isNotBlank()) {
                val gen = v8WorkerClient.getWorkerGeneration(extId)
                if (gen > 0) {
                    v8WorkerClient.evaluateEvent(extId, gen, "webNavigation.onCreatedNavigationTarget", payload)
                }
            }
        }
    }

    fun triggerContextMenuClick(
        extensionId: String,
        menuItemId: String,
        pageUrl: String,
        tabId: String,
        selectionText: String? = null,
        linkUrl: String? = null,
        srcUrl: String? = null,
        frameUrl: String? = null,
        isEditable: Boolean = false,
        mediaType: String? = null,
        frameId: Int = 0,
        documentId: String? = null,
        isPrivate: Boolean = false
    ) {
        val payload = JSONObject()
            .put("menuItemId", menuItemId)
            .put("pageUrl", pageUrl)
            .put("editable", isEditable)
            .put("frameId", frameId)
            .apply {
                selectionText?.let { put("selectionText", it) }
                linkUrl?.let { put("linkUrl", it) }
                srcUrl?.let { put("srcUrl", it) }
                frameUrl?.let { put("frameUrl", it) }
                mediaType?.let { put("mediaType", it) }
                documentId?.let { put("documentId", it) }
            }
            .toString()
        val gen = v8WorkerClient.getWorkerGeneration(extensionId)
        if (gen > 0) {
            v8WorkerClient.evaluateEvent(extensionId, gen, "contextMenus.onClicked", payload)
        }
    }

    fun onPageStarted(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            injectContentScripts(view, url, "document_start", isPrivate, tabId)
        }
    }

    fun onPageCommitVisible(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            injectContentScripts(view, url, "document_end", isPrivate, tabId)
        }
    }

    fun onPageFinished(view: WebView?, url: String?, tabId: String, isPrivate: Boolean) {
        if (view != null && !url.isNullOrBlank()) {
            injectContentScripts(view, url, "document_idle", isPrivate, tabId)
        }
    }

    fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean, tabId: String, isPrivate: Boolean) {}
    fun onReceivedError(view: WebView?, url: String, errorCode: Int, description: String, tabId: String, isPrivate: Boolean) {}
    fun onReceivedHttpError(webView: WebView?, url: String, statusCode: Int, reasonPhrase: String, tabId: String, isPrivate: Boolean) {}
    fun getExplicitContentSetting(settingType: String, url: String): String? = null

    fun promptCrxUrlInstall(url: String, suggestedName: String? = null) {
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        mainHandler.post {
            android.widget.Toast.makeText(appContext, "Downloading extension...", android.widget.Toast.LENGTH_SHORT).show()
        }
        engineScope.launch {
            val res = installFromCrxUrl(url, suggestedName)
            mainHandler.post {
                res.onSuccess { entry ->
                    android.widget.Toast.makeText(appContext, "Installed: ${entry.name}", android.widget.Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(appContext, "Install failed: ${err.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun handleHttpAuthRequest(
        host: String,
        port: Int,
        realm: String?,
        url: String,
        isProxy: Boolean?,
        tabId: String,
        isPrivate: Boolean,
        callback: (String?, String?, Boolean, Boolean) -> Unit
    ) {
        callback(null, null, false, false)
    }

    fun notifyTabUpdated(tabId: String, url: String) {}
    fun notifyTabCreated(tabId: String, url: String) {}
    fun notifyTabActivated(tabId: String) {}
    fun notifyTabWillRemove(tabId: String) {}
    fun notifyTabRemoved(tabId: String) {}

    fun setupWebView(webView: WebView, tabId: String? = null) {
        KiwiExtensionUiHost(webView.context, this).attachToWebView(webView)
    }

    fun injectContentScripts(
        webView: WebView,
        url: String,
        runAt: String,
        isPrivate: Boolean,
        tabId: String?
    ) {
        KiwiExtensionUiHost(webView.context, this).injectMatchedScriptsOnWebView(webView, url, runAt)
    }

    fun closePopup() {
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
            showPopupBottomSheet = false,
            activePopupExtension = null,
            activePopupUrl = null
        )
    }

    fun closeSidePanel() {
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
            showSidePanel = false,
            activeSidePanelExtension = null,
            activeSidePanelUrl = null
        )
    }

    fun openSidePanel(extensionId: String, tabId: String? = null) {
        val ext = uiState.value.installedExtensions.find { it.id == extensionId } ?: return
        val path = ext.sidePanelPath.ifBlank { ext.popupPath }
        if (path.isBlank()) return
        KiwiCompatFlows.uiState.value = KiwiCompatFlows.uiState.value.copy(
            showSidePanel = true,
            activeSidePanelExtension = ext,
            activeSidePanelUrl = KiwiExtensionUrl.toWebViewUrl(extensionId, path)
        )
    }

    fun syncActiveSidePanelForTab(tabId: String) {}
    fun closeExtensionPage() {}
    fun closeActiveHub() {}
    fun closeStoreScreen() {}

    fun getOmniboxSuggestions(keyword: String, query: String): List<KiwiOmniboxSuggestion> = emptyList()
    fun findOmniboxKeywordOwner(keyword: String): String? = null
    fun triggerOmniboxInputEntered(extensionId: String, text: String, disposition: String = "currentTab") {}
    fun deleteOmniboxSuggestion(extensionId: String, content: String) {}
    fun triggerOmniboxInputStarted(extensionId: String) {}
    fun triggerOmniboxInputChanged(extensionId: String, text: String) {}
    fun triggerOmniboxInputCancelled(extensionId: String) {}

    fun getActionState(extensionId: String, tabId: String? = null): com.swift.browser.kiwiextension.ui.KiwiActionUiState {
        val st = getActionState(extensionId)
        return com.swift.browser.kiwiextension.ui.KiwiActionUiState(
            enabled = st?.optBoolean("enabled", true) ?: true,
            title = st?.optString("title", "").orEmpty(),
            badgeText = st?.optString("badgeText", "").orEmpty()
        )
    }

    fun getExtensionIconFile(extension: KiwiExtensionEntry, tabId: String? = null): File? = null

    fun launchExtension(extensionId: String, tabId: String? = null) {
        val ext = uiState.value.installedExtensions.find { it.id == extensionId }
        if (ext != null && ext.sidePanelPath.isNotBlank()) {
            openSidePanel(extensionId, tabId)
        } else {
            openManagerUi()
        }
    }
}

object KiwiExtensionEngineProvider {
    @Volatile
    private var instance: KiwiExtensionEngine? = null

    fun getInstance(context: Context): KiwiExtensionEngine {
        return instance ?: synchronized(this) {
            instance ?: KiwiExtensionEngine(context.applicationContext).also { instance = it }
        }
    }
}
