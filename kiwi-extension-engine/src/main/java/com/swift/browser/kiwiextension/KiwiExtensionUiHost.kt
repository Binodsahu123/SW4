package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

class KiwiExtensionUiHost(
    private val context: Context,
    private val engine: KiwiExtensionEngine
) {
    companion object {
        const val VIRTUAL_ORIGIN = "https://kiwi-extensions.local"
        const val MANAGER_URL = "$VIRTUAL_ORIGIN/ui/kiwi_extensions_ui/extensions.html"
    }

    private val corsHeaders = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "*"
    )

    fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url ?: return null
        val host = uri.host ?: return null
        val path = uri.path ?: ""

        if (host == "kiwi-extensions.local") {
            if (path.startsWith("/resources/")) {
                return KiwiChromeResourcesShim.handleResource(path)
            }
            if (path == "/tools/typescript/definitions/chrome_event.js") {
                return WebResourceResponse(
                    "application/javascript",
                    "utf-8",
                    200,
                    "OK",
                    corsHeaders,
                    ByteArrayInputStream("export class ChromeEvent {}\n".toByteArray())
                )
            }
            if (path.startsWith("/ui/kiwi_extensions_ui/")) {
                val assetRel = path.removePrefix("/ui/")
                return serveAsset(assetRel)
            }
            if (path.startsWith("/ext_icon/")) {
                val parts = path.removePrefix("/ext_icon/").split("/", limit = 2)
                if (parts.size == 2) return serveExtensionFile(parts[0], parts[1])
            }
            return null
        }

        if (host.endsWith(".chromiumapp.local")) {
            val extId = host.removeSuffix(".chromiumapp.local")
            val relPath = path.trimStart('/').ifEmpty { "index.html" }
            return serveExtensionFile(extId, relPath)
        }

        return null
    }

    private fun serveAsset(assetPath: String): WebResourceResponse? {
        return runCatching {
            if (assetPath == "kiwi_extensions_ui/extensions.html") {
                val raw = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                val patched = raw
                    .replace("\$i18n{textdirection}", "ltr")
                    .replace("\$i18n{language}", "en")
                    .replace("\$i18n{loadTimeClasses}", "in-dev-mode")
                    .replace("\$i18n{title}", "Extensions")
                    .replace("class=\"loading ", "class=\"")
                    .replace("<base href=\"chrome://extensions\">", "<base href=\"$VIRTUAL_ORIGIN/ui/kiwi_extensions_ui/\">")
                    .replace("chrome://resources/", "$VIRTUAL_ORIGIN/resources/")
                    .replace("<head>", "<head>\n<style>html, body { height: auto !important; min-height: 100vh !important; overflow: auto !important; display: block !important; background: #f8f9fa !important; } extensions-manager { display: flex !important; flex-direction: column !important; min-height: 100vh !important; height: auto !important; width: 100% !important; }</style>\n<script>${buildDeveloperPrivateBridgeScript()}</script>")
                return WebResourceResponse("text/html", "utf-8", 200, "OK", corsHeaders, ByteArrayInputStream(patched.toByteArray()))
            }
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            WebResourceResponse(guessMime(assetPath), "utf-8", 200, "OK", corsHeaders, ByteArrayInputStream(bytes))
        }.getOrNull()
    }

    private fun serveExtensionFile(extId: String, relPath: String): WebResourceResponse? {
        val ext = engine.getExtensionById(extId) ?: return null
        val baseDir = File(ext.installPath)
        val target = File(baseDir, relPath)
        if (!target.canonicalPath.startsWith(baseDir.canonicalPath) || !target.exists()) return null
        return WebResourceResponse(
            guessMime(relPath),
            "utf-8",
            200,
            "OK",
            corsHeaders,
            ByteArrayInputStream(target.readBytes())
        )
    }

    private fun guessMime(path: String): String = when {
        path.endsWith(".html") -> "text/html"
        path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
        path.endsWith(".css") -> "text/css"
        path.endsWith(".json") -> "application/json"
        path.endsWith(".svg") -> "image/svg+xml"
        path.endsWith(".png") -> "image/png"
        path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
        path.endsWith(".woff2") -> "font/woff2"
        else -> "application/octet-stream"
    }

    private fun buildDeveloperPrivateBridgeScript(): String = """
        (function() {
          window.chrome = window.chrome || {};
          window.chrome.metricsPrivate = window.chrome.metricsPrivate || {
            recordUserAction() {},
            recordTime() {},
            recordSmallCount() {},
            recordValue() {}
          };
          function showErr(msg) {
            var box = document.getElementById('__kiwi_err_box');
            if (!box) {
              box = document.createElement('pre');
              box.id = '__kiwi_err_box';
              box.style.cssText = 'position:fixed;bottom:0;left:0;right:0;max-height:40%;overflow:auto;background:#fff0f0;color:#b00020;font-size:11px;padding:8px;margin:0;z-index:99999;border-top:1px solid #b00020;';
              (document.body || document.documentElement).appendChild(box);
            }
            box.textContent += msg + '\n';
          }
          window.addEventListener('error', function(e) {
            showErr((e.message || e) + (e.filename ? ' @ ' + e.filename + ':' + e.lineno : ''));
          }, true);
          window.addEventListener('unhandledrejection', function(e) {
            showErr('Promise: ' + (e.reason && e.reason.message ? e.reason.message : e.reason));
          });
          var origErr = console.error;
          console.error = function() {
            try { showErr('console.error: ' + Array.from(arguments).join(' ')); } catch (_) {}
            return origErr.apply(console, arguments);
          };
          setTimeout(function() {
            var mgr = document.querySelector('extensions-manager');
            if (!mgr || !mgr.shadowRoot) {
              showErr('Diag: extensions-manager shadowRoot missing (defined=' + Boolean(customElements.get('extensions-manager')) + ')');
              return;
            }
            var tb = mgr.shadowRoot.querySelector('extensions-toolbar');
            var list = mgr.shadowRoot.querySelector('extensions-item-list');
            var h = mgr.getBoundingClientRect ? mgr.getBoundingClientRect().height : -1;
            if (h < 10 || !tb || !tb.shadowRoot || (list && list.hasAttribute('hidden'))) {
              showErr('Diag: h=' + h + ' tb=' + Boolean(tb && tb.shadowRoot) + ' listHidden=' + Boolean(list && list.hasAttribute('hidden')) + ' didInit=' + Boolean(mgr.didInitPage_));
            }
          }, 1500);
          function callNative(method, args) {
            if (!window.KiwiDevPrivateBridge) return Promise.resolve(null);
            const raw = window.KiwiDevPrivateBridge.invoke(method, JSON.stringify(args || []));
            try { return Promise.resolve(JSON.parse(raw)); } catch (_) { return Promise.resolve(raw); }
          }
          function makeEvent() {
            const ls = [];
            return {
              addListener(fn) { ls.push(fn); },
              removeListener(fn) { const i = ls.indexOf(fn); if (i >= 0) ls.splice(i, 1); },
              hasListener(fn) { return ls.includes(fn); },
              __emit(v) { ls.forEach(fn => { try { fn(v); } catch(e) {} }); }
            };
          }
          window.chrome.developerPrivate = {
            ExtensionState: { ENABLED: 'ENABLED', DISABLED: 'DISABLED', TERMINATED: 'TERMINATED', BLACKLISTED: 'BLACKLISTED' },
            ExtensionType: { EXTENSION: 'EXTENSION', HOSTED_APP: 'HOSTED_APP', PLATFORM_APP: 'PLATFORM_APP', LEGACY_PACKAGED_APP: 'LEGACY_PACKAGED_APP', THEME: 'THEME', SHARED_MODULE: 'SHARED_MODULE' },
            HostAccess: { ON_CLICK: 'ON_CLICK', ON_SPECIFIC_SITES: 'ON_SPECIFIC_SITES', ON_ALL_SITES: 'ON_ALL_SITES' },
            ErrorType: { MANIFEST: 'MANIFEST', RUNTIME: 'RUNTIME' },
            ErrorLevel: { LOG: 'LOG', WARN: 'WARN', ERROR: 'ERROR' },
            CommandScope: { GLOBAL: 'GLOBAL', CHROME: 'CHROME' },
            FileType: { LOAD: 'LOAD', PEM: 'PEM' },
            Location: { FROM_STORE: 'FROM_STORE', UNPACKED: 'UNPACKED', THIRD_PARTY: 'THIRD_PARTY', INSTALLED_BY_DEFAULT: 'INSTALLED_BY_DEFAULT', UNKNOWN: 'UNKNOWN' },
            PackStatus: { SUCCESS: 'SUCCESS', ERROR: 'ERROR', WARNING: 'WARNING' },
            SelectType: { FILE: 'FILE', FOLDER: 'FOLDER' },
            UserSiteSet: { PERMITTED: 'PERMITTED', RESTRICTED: 'RESTRICTED', EXTENSION_SPECIFIED: 'EXTENSION_SPECIFIED' },
            ViewType: { APP_WINDOW: 'APP_WINDOW', BACKGROUND_PAGE: 'BACKGROUND_PAGE', COMPONENT: 'COMPONENT', EXTENSION_DIALOG: 'EXTENSION_DIALOG', EXTENSION_GUEST: 'EXTENSION_GUEST', EXTENSION_POPUP: 'EXTENSION_POPUP', TAB_CONTENTS: 'TAB_CONTENTS', OFFSCREEN_DOCUMENT: 'OFFSCREEN_DOCUMENT', EXTENSION_SERVICE_WORKER_BACKGROUND: 'EXTENSION_SERVICE_WORKER_BACKGROUND' },
            EventType: { INSTALLED: 'INSTALLED', UNINSTALLED: 'UNINSTALLED', LOADED: 'LOADED', UNLOADED: 'UNLOADED', VIEW_REGISTERED: 'VIEW_REGISTERED', VIEW_UNREGISTERED: 'VIEW_UNREGISTERED', ERROR_ADDED: 'ERROR_ADDED', ERRORS_REMOVED: 'ERRORS_REMOVED', PREFS_CHANGED: 'PREFS_CHANGED', WARNINGS_CHANGED: 'WARNINGS_CHANGED', COMMAND_ADDED: 'COMMAND_ADDED', COMMAND_REMOVED: 'COMMAND_REMOVED', PERMISSIONS_CHANGED: 'PERMISSIONS_CHANGED', SERVICE_WORKER_STARTED: 'SERVICE_WORKER_STARTED', SERVICE_WORKER_STOPPED: 'SERVICE_WORKER_STOPPED', CONFIGURATION_CHANGED: 'CONFIGURATION_CHANGED' },
            onItemStateChanged: makeEvent(),
            onProfileStateChanged: makeEvent(),
            onUserSiteSettingsChanged: makeEvent(),
            getProfileConfiguration(cb) { callNative('getProfileConfiguration', []).then(r => cb && cb(r)); },
            updateProfileConfiguration(update, cb) { callNative('updateProfileConfiguration', [update]).then(r => cb && cb(r)); },
            getExtensionsInfo(opts, cb) {
              if (typeof opts === 'function') { cb = opts; opts = {}; }
              callNative('getExtensionsInfo', [opts || {}]).then(r => cb && cb(r || []));
            },
            getExtensionInfo(id, cb) { callNative('getExtensionInfo', [id]).then(r => cb && cb(r)); },
            getExtensionSize(id, cb) { cb && cb('1.0 MB'); },
            updateExtensionConfiguration(cfg, cb) { callNative('updateExtensionConfiguration', [cfg]).then(() => cb && cb()); },
            reload(id, _opts, cb) { if (typeof _opts === 'function') cb = _opts; callNative('reload', [id]).then(() => cb && cb()); },
            loadUnpacked(_opts, cb) { if (typeof _opts === 'function') cb = _opts; callNative('loadUnpacked', []).then(() => cb && cb()); },
            choosePath(_type, _fileType, cb) { callNative('choosePath', []).then(r => cb && cb(r || '')); },
            packDirectory(path, privKey, _flags, cb) { if (typeof _flags === 'function') cb = _flags; callNative('packDirectory', [path, privKey]).then(r => cb && cb(r || { status: 'SUCCESS', message: '' })); },
            openDevTools(opts, cb) { callNative('openDevTools', [opts]).then(() => cb && cb()); },
            repairExtension(id, cb) { callNative('repairExtension', [id]).then(() => cb && cb()); },
            autoUpdate(cb) { cb && cb(); },
            deleteExtensionErrors(_opts, cb) { cb && cb(); },
            getUserSiteSettings(cb) { cb && cb({ permittedSites: [], restrictedSites: [] }); },
            getUserAndExtensionSitesByEtld(cb) { cb && cb([]); },
            addHostPermission(_id, _host, cb) { cb && cb(); },
            removeHostPermission(_id, _host, cb) { cb && cb(); },
            addUserSpecifiedSites(_opts, cb) { cb && cb(); },
            removeUserSpecifiedSites(_opts, cb) { cb && cb(); },
            installDroppedFile(cb) { callNative('loadUnpacked', []).then(() => cb && cb()); },
            notifyDragInstallInProgress() {},
            requestFileSource(_opts, cb) { cb && cb({ highlight: '', beforeHighlight: '', afterHighlight: '', title: '', message: '' }); },
            setShortcutHandlingSuspended(_s, cb) { cb && cb(); },
            showOptions(_id, cb) { cb && cb(); },
            showPath(_id, cb) { cb && cb(); },
            updateExtensionCommand(_opts, cb) { cb && cb(); }
          };
          window.chrome.management = {
            uninstall(id, _opts, cb) { callNative('uninstall', [id]).then(() => cb && cb()); },
            setEnabled(id, enabled, cb) { callNative('setEnabled', [id, enabled]).then(() => cb && cb()); },
            getAll(cb) { callNative('getExtensionsInfo', [{}]).then(r => cb && cb(r || [])); }
          };
        })();
    """.trimIndent()

    @JavascriptInterface
    fun invoke(method: String, argsJson: String): String {
        val args = runCatching { JSONArray(argsJson) }.getOrDefault(JSONArray())
        return when (method) {
            "getProfileConfiguration" -> JSONObject().apply {
                put("inDeveloperMode", engine.isDeveloperMode())
                put("isDeveloperModeControlledByPolicy", false)
                put("isIncognitoAvailable", true)
                put("isChildAccount", false)
                put("canLoadUnpacked", true)
            }.toString()
            "updateProfileConfiguration" -> {
                val obj = args.optJSONObject(0)
                if (obj?.has("inDeveloperMode") == true) {
                    engine.setDeveloperMode(obj.optBoolean("inDeveloperMode", true))
                }
                "{}"
            }
            "getExtensionsInfo" -> engine.getExtensionsInfoJson()
            "getExtensionInfo" -> engine.getExtensionInfoJson(args.optString(0))
            "updateExtensionConfiguration" -> {
                val cfg = args.optJSONObject(0)
                val id = cfg?.optString("extensionId", "").orEmpty()
                if (id.isNotEmpty() && cfg?.has("enabled") == true) {
                    engine.setExtensionEnabled(id, cfg.optBoolean("enabled", true))
                }
                "{}"
            }
            "setEnabled" -> {
                engine.setExtensionEnabled(args.optString(0), args.optBoolean(1, true))
                "{}"
            }
            "uninstall" -> {
                engine.uninstallExtension(args.optString(0))
                "{}"
            }
            "loadUnpacked" -> {
                engine.requestUnpackedPicker()
                "{}"
            }
            else -> "{}"
        }
    }
}
