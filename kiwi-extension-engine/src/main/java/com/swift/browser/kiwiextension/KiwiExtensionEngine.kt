package com.swift.browser.kiwiextension

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class KiwiExtensionEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storage = KiwiExtensionStorage(context.applicationContext)
    private val installer = KiwiExtensionInstaller(context.applicationContext, storage)
    private val dnrBridge = KiwiAdBlockDnrBridge(context.applicationContext)
    private val v8Bridge = KiwiV8WorkerBridge(context.applicationContext, storage, dnrBridge)
    val uiHost = KiwiExtensionUiHost(context.applicationContext, this)

    private val _uiState = MutableStateFlow(
        KiwiExtensionUiState(
            extensions = storage.loadExtensions(),
            developerMode = storage.isDeveloperMode()
        )
    )
    val uiState: StateFlow<KiwiExtensionUiState> = _uiState.asStateFlow()

    private val _unpackedPickerRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val unpackedPickerRequests = _unpackedPickerRequests.asSharedFlow()

    @Volatile
    private var initialized = false

    fun initialize() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            val list = storage.loadExtensions()
            _uiState.value = _uiState.value.copy(
                extensions = list,
                developerMode = storage.isDeveloperMode()
            )
            list.filter { it.enabled }.forEach { v8Bridge.startServiceWorker(it) }
        }
    }

    fun openManagerUi() {
        _uiState.value = _uiState.value.copy(isManagerOpen = true)
    }

    fun closeManagerUi() {
        _uiState.value = _uiState.value.copy(isManagerOpen = false)
    }

    fun openExtensionPopup(ext: KiwiExtensionInfo) {
        _uiState.value = _uiState.value.copy(activePopupExtension = ext)
    }

    fun closeExtensionPopup() {
        _uiState.value = _uiState.value.copy(activePopupExtension = null)
    }

    fun isDeveloperMode(): Boolean = storage.isDeveloperMode()

    fun setDeveloperMode(enabled: Boolean) {
        storage.setDeveloperMode(enabled)
        _uiState.value = _uiState.value.copy(developerMode = enabled)
    }

    fun getExtensionById(id: String): KiwiExtensionInfo? =
        _uiState.value.extensions.firstOrNull { it.id == id }

    fun requestUnpackedPicker() {
        _unpackedPickerRequests.tryEmit(Unit)
    }

    fun promptWebstoreInstall(extensionId: String) {
        scope.launch {
            installer.downloadWebstoreCrx(extensionId).fold(
                onSuccess = { crxBytes ->
                    installer.inspectCrx(crxBytes, "Chrome Web Store").fold(
                        onSuccess = { pending ->
                            _uiState.value = _uiState.value.copy(pendingInstall = pending, lastError = null)
                        },
                        onFailure = { e ->
                            _uiState.value = _uiState.value.copy(lastError = e.message)
                        }
                    )
                },
                onFailure = { e ->
                    _uiState.value = _uiState.value.copy(lastError = e.message)
                }
            )
        }
    }

    fun promptCrxOrZipUrlInstall(url: String) {
        scope.launch {
            installer.downloadBytes(url).fold(
                onSuccess = { bytes ->
                    val res = if (url.substringBefore('?').lowercase().endsWith(".zip")) {
                        installer.inspectZip(bytes, url)
                    } else {
                        installer.inspectCrx(bytes, url)
                    }
                    res.fold(
                        onSuccess = { pending ->
                            _uiState.value = _uiState.value.copy(pendingInstall = pending, lastError = null)
                        },
                        onFailure = { e ->
                            _uiState.value = _uiState.value.copy(lastError = e.message)
                        }
                    )
                },
                onFailure = { e ->
                    _uiState.value = _uiState.value.copy(lastError = e.message)
                }
            )
        }
    }

    fun confirmPendingInstall() {
        val pending = _uiState.value.pendingInstall ?: return
        _uiState.value = _uiState.value.copy(pendingInstall = null)
        scope.launch {
            installer.finalizeZipInstall(pending).fold(
                onSuccess = { ext -> addOrReplaceExtension(ext) },
                onFailure = { e -> _uiState.value = _uiState.value.copy(lastError = e.message) }
            )
        }
    }

    fun cancelPendingInstall() {
        _uiState.value = _uiState.value.copy(pendingInstall = null)
    }

    fun installUnpackedFromUri(treeUri: Uri) {
        scope.launch {
            installer.installUnpackedTree(treeUri).fold(
                onSuccess = { ext -> addOrReplaceExtension(ext) },
                onFailure = { e -> _uiState.value = _uiState.value.copy(lastError = e.message) }
            )
        }
    }

    fun installZipFromUri(fileUri: Uri) {
        scope.launch {
            runCatching {
                context.contentResolver.openInputStream(fileUri)?.use { it.readBytes() }
                    ?: error("Cannot read selected archive")
            }.fold(
                onSuccess = { bytes ->
                    val name = fileUri.lastPathSegment ?: "archive"
                    val isCrxMagic = bytes.size >= 4 &&
                        bytes[0] == 'C'.code.toByte() &&
                        bytes[1] == 'r'.code.toByte() &&
                        bytes[2] == '2'.code.toByte() &&
                        bytes[3] == '4'.code.toByte()
                    val res = if (isCrxMagic || name.lowercase().endsWith(".crx")) {
                        installer.inspectCrx(bytes, name)
                    } else {
                        installer.inspectZip(bytes, name)
                    }
                    res.fold(
                        onSuccess = { pending ->
                            _uiState.value = _uiState.value.copy(pendingInstall = pending, lastError = null)
                        },
                        onFailure = { e -> _uiState.value = _uiState.value.copy(lastError = e.message) }
                    )
                },
                onFailure = { e -> _uiState.value = _uiState.value.copy(lastError = e.message) }
            )
        }
    }

    private fun addOrReplaceExtension(ext: KiwiExtensionInfo) {
        val updated = _uiState.value.extensions.filterNot { it.id == ext.id } + ext
        storage.saveExtensions(updated)
        _uiState.value = _uiState.value.copy(extensions = updated, lastError = null)
        if (ext.enabled) v8Bridge.startServiceWorker(ext)
    }

    fun setExtensionEnabled(id: String, enabled: Boolean) {
        val updated = _uiState.value.extensions.map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        storage.saveExtensions(updated)
        _uiState.value = _uiState.value.copy(extensions = updated)
        val ext = updated.firstOrNull { it.id == id } ?: return
        if (enabled) v8Bridge.startServiceWorker(ext) else v8Bridge.stopServiceWorker(id)
    }

    fun uninstallExtension(id: String) {
        v8Bridge.stopServiceWorker(id)
        val target = _uiState.value.extensions.firstOrNull { it.id == id }
        val updated = _uiState.value.extensions.filterNot { it.id == id }
        storage.saveExtensions(updated)
        _uiState.value = _uiState.value.copy(extensions = updated)
        if (target != null && target.installPath.isNotBlank()) {
            runCatching { File(target.installPath).deleteRecursively() }
        }
    }

    fun shouldInterceptRequest(request: WebResourceRequest, pageUrl: String = ""): WebResourceResponse? {
        uiHost.shouldInterceptRequest(request)?.let { return it }
        val url = request.url?.toString() ?: return null
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return dnrBridge.shouldBlockRequest(url, pageUrl, isThirdParty = true)
        }
        return null
    }

    fun onPageCommitVisible(webView: WebView?, url: String?) {
        injectMatchingScripts(webView, url, "document_start")
    }

    fun onPageFinished(webView: WebView?, url: String?) {
        injectMatchingScripts(webView, url, "document_end")
        injectMatchingScripts(webView, url, "document_idle")
    }

    private fun injectMatchingScripts(webView: WebView?, url: String?, runAt: String) {
        if (webView == null || url.isNullOrBlank()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return

        val enabledExts = _uiState.value.extensions.filter { it.enabled }
        for (ext in enabledExts) {
            for (rule in ext.contentScripts) {
                if (rule.runAt != runAt) continue
                val matches = rule.matches.any { KiwiNativeCoreBridge.matchUrlPattern(it, url) }
                if (!matches) continue
                val excluded = rule.excludeMatches.any { KiwiNativeCoreBridge.matchUrlPattern(it, url) }
                if (excluded) continue

                for (cssRel in rule.cssFiles) {
                    val cssFile = File(ext.installPath, cssRel)
                    if (cssFile.exists()) {
                        val cssText = cssFile.readText()
                            .replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
                        val js = "(function(){var s=document.createElement('style');s.textContent='$cssText';(document.head||document.documentElement).appendChild(s);})();"
                        webView.post { webView.evaluateJavascript(js, null) }
                    }
                }
                for (jsRel in rule.jsFiles) {
                    val jsFile = File(ext.installPath, jsRel)
                    if (jsFile.exists()) {
                        val raw = jsFile.readText()
                        val wrapped = if (rule.world == "MAIN") raw else "(function(){\n$raw\n})();"
                        webView.post { webView.evaluateJavascript(wrapped, null) }
                    }
                }
            }
        }
    }

    fun getExtensionsInfoJson(): String {
        val arr = JSONArray()
        for (ext in _uiState.value.extensions) {
            arr.put(toDeveloperPrivateInfo(ext))
        }
        return arr.toString()
    }

    fun getExtensionInfoJson(id: String): String {
        val ext = getExtensionById(id) ?: return "{}"
        return toDeveloperPrivateInfo(ext).toString()
    }

    private fun toDeveloperPrivateInfo(ext: KiwiExtensionInfo): JSONObject = JSONObject().apply {
        put("id", ext.id)
        put("name", ext.name)
        put("version", ext.version)
        put("description", ext.description)
        put("state", if (ext.enabled) "ENABLED" else "DISABLED")
        put("type", "EXTENSION")
        put("userMayModify", true)
        put("dependentExtensions", JSONArray())
        put("disableReasons", JSONObject().apply {
            put("suspiciousInstall", false)
            put("corruptInstall", false)
            put("updateRequired", false)
            put("blockedByPolicy", false)
        })
        put("errorCollection", JSONObject().apply {
            put("isEnabled", true)
            put("isActive", true)
        })
        put("fileAccess", JSONObject().apply { put("isEnabled", true); put("isActive", true) })
        put("incognitoAccess", JSONObject().apply { put("isEnabled", true); put("isActive", true) })
        put("permissions", JSONObject().apply {
            put("simplePermissions", JSONArray(ext.permissions.map { p -> JSONObject().put("message", p) }))
            put("canRetainData", false)
            put("isAllHosts", ext.hostPermissions.contains("<all_urls>"))
        })
        put("views", JSONArray())
        put("commands", JSONArray())
        put("manifestErrors", JSONArray())
        put("runtimeErrors", JSONArray())
        put("runtimeWarnings", JSONArray())
        put("installWarnings", JSONArray())
        put("location", "UNPACKED")
        put("mustRemainInstalled", false)
        put("webStoreUrl", "")
        put("homePage", JSONObject().put("url", "").put("specified", false))
        put("iconUrl", if (ext.iconPath.isNotBlank()) "${KiwiExtensionUiHost.VIRTUAL_ORIGIN}/ext_icon/${ext.id}/${ext.iconPath}" else "")
        put("optionsPage", if (ext.optionsPath.isNotBlank()) JSONObject().put("url", "https://${ext.id}.chromiumapp.local/${ext.optionsPath}").put("openInTab", true) else JSONObject.NULL)
    }
}
