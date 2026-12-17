package com.swift.browser.kiwiextension

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Hosts the upstream Kiwi WebUI (`assets/kiwi_extensions_ui/`) without modifying
 * upstream asset files on disk, injecting `$i18n`, `chrome://resources/`,
 * `chrome.developerPrivate`, `chrome.management`, and `KiwiExtensionsBridge`
 * backed by [KiwiExtensionEngine] (`coreApi` + `KiwiNativeCoreBridge`).
 */
class KiwiExtensionUiHost(
    private val context: Context,
    private val engine: KiwiExtensionEngine
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val uiPrefs by lazy {
        context.applicationContext.getSharedPreferences("kiwi_webui_prefs", Context.MODE_PRIVATE)
    }

    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain("kiwi-extensions.local")
        .addPathHandler("/ui/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun attachToWebView(webView: WebView) {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.addJavascriptInterface(KiwiWebUiJsBridge(webView), "KiwiExtensionsBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return null
                val urlStr = uri.toString()

                if (urlStr.startsWith("chrome://resources/")) {
                    return serveChromeResourceShim(urlStr)
                }

                if (uri.host == "kiwi-extensions.local") {
                    val path = uri.path.orEmpty()
                    if (path.endsWith("/kiwi_extensions_ui/extensions.html")) {
                        return servePatchedKiwiExtensionsHtml()
                    }
                    if (path.endsWith("/kiwi_extensions_ui/kiwi_bridge.js")) {
                        return WebResourceResponse(
                            "application/javascript",
                            "UTF-8",
                            ByteArrayInputStream(buildKiwiWebUiRuntimeJs().toByteArray(Charsets.UTF_8))
                        )
                    }
                    return assetLoader.shouldInterceptRequest(uri)
                }

                val initiator = request.requestHeaders["Origin"]
                    ?: request.requestHeaders["Referer"]
                    ?: ""
                return engine.interceptWebViewRequest(urlStr, initiator)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (view != null && !url.isNullOrBlank()) {
                    injectMatchedContentScripts(view, url, "document_start")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (view != null && !url.isNullOrBlank()) {
                    injectMatchedContentScripts(view, url, "document_end")
                    injectMatchedContentScripts(view, url, "document_idle")
                }
            }
        }
    }

    fun getManagerPageUrl(): String =
        "https://kiwi-extensions.local/ui/kiwi_extensions_ui/extensions.html"

    fun openManagerInWebView(webView: WebView) {
        attachToWebView(webView)
        webView.loadUrl(getManagerPageUrl())
    }

    private fun serveChromeResourceShim(urlStr: String): WebResourceResponse {
        if (urlStr.endsWith(".css")) {
            val css = """
                :root {
                  --md-background-color: #ffffff;
                  --md-toolbar-color: #f1f3f4;
                  --md-toolbar-height: 56px;
                  --kiwi-card-bg: #ffffff;
                  --kiwi-text: #202124;
                  --kiwi-subtext: #5f6368;
                  --kiwi-border: #dadce0;
                  --kiwi-accent: #1a73e8;
                }
                @media (prefers-color-scheme: dark) {
                  :root {
                    --md-background-color: #202124;
                    --md-toolbar-color: #292a2d;
                    --kiwi-card-bg: #292a2d;
                    --kiwi-text: #e8eaed;
                    --kiwi-subtext: #9aa0a6;
                    --kiwi-border: #3c4043;
                    --kiwi-accent: #8ab4f8;
                  }
                }
            """.trimIndent()
            return WebResourceResponse("text/css", "UTF-8", ByteArrayInputStream(css.toByteArray(Charsets.UTF_8)))
        }
        return WebResourceResponse("application/javascript", "UTF-8", ByteArrayInputStream("export {};".toByteArray(Charsets.UTF_8)))
    }

    private fun servePatchedKiwiExtensionsHtml(): WebResourceResponse {
        val rawHtml = runCatching {
            context.assets.open("kiwi_extensions_ui/extensions.html").bufferedReader().use { it.readText() }
        }.getOrDefault("<!doctype html><html><head><meta charset='utf8'></head><body><extensions-manager></extensions-manager></body></html>")

        val patched = rawHtml
            .replace("\$i18n{textdirection}", "ltr")
            .replace("\$i18n{language}", "en")
            .replace("\$i18n{loadTimeClasses}", "")
            .replace("\$i18n{title}", "Extensions")
            .replace("<base href=\"chrome://extensions\">", "<base href=\"https://kiwi-extensions.local/ui/kiwi_extensions_ui/\">")
            .replace("chrome://resources/css/md_colors.css", "https://kiwi-extensions.local/ui/kiwi_extensions_ui/md_colors.css")
            .replace("<script type=\"module\" src=\"extensions.js\"></script>", "<script src=\"kiwi_bridge.js\"></script>")
            .replace("</body>", "<script src=\"kiwi_bridge.js\"></script></body>")

        return WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(patched.toByteArray(Charsets.UTF_8)))
    }

    fun buildExtensionsUiStateJson(): JSONArray {
        val installed = engine.coreApi.uiState.value.installedExtensions
        val result = JSONArray()
        for (ext in installed) {
            result.put(JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("description", ext.description)
                put("enabled", ext.isEnabled)
                put("state", if (ext.isEnabled) "ENABLED" else "DISABLED")
                put("manifestVersion", ext.manifestVersion)
                put("allowedInPrivate", ext.allowedInPrivate)
                put("optionsPage", ext.optionsPage)
                put("popupPath", ext.actionPopup.ifBlank { ext.popupPath })
                put("hasServiceWorker", ext.isServiceWorker)
                put("installPath", ext.installPath)
                put("permissions", JSONArray(ext.permissions))
            })
        }
        return result
    }

    private fun buildKiwiWebUiRuntimeJs(): String = """
        (function() {
          if (window.__kiwiBridgeInitialized) return;
          window.__kiwiBridgeInitialized = true;

          var bridge = window.KiwiExtensionsBridge;
          window.chrome = window.chrome || {};
          window.chrome.developerPrivate = {
            getExtensionsInfo: function(cb) {
              var list = JSON.parse(bridge.getExtensionsJson() || '[]');
              if (cb) cb(list);
              return Promise.resolve(list);
            },
            updateExtensionConfiguration: function(opts, cb) {
              if (opts && typeof opts.enabled === 'boolean') {
                bridge.toggleExtension(opts.extensionId, opts.enabled);
              }
              if (opts && typeof opts.incognitoAccess === 'boolean') {
                bridge.setAllowedInPrivate(opts.extensionId, opts.incognitoAccess);
              }
              if (cb) cb();
              return Promise.resolve();
            },
            reload: function(id, opts, cb) {
              bridge.toggleExtension(id, false);
              bridge.toggleExtension(id, true);
              if (cb) cb();
              return Promise.resolve();
            }
          };
          window.chrome.management = {
            getAll: function(cb) {
              var list = JSON.parse(bridge.getExtensionsJson() || '[]');
              if (cb) cb(list);
              return Promise.resolve(list);
            },
            setEnabled: function(id, enabled, cb) {
              bridge.toggleExtension(id, !!enabled);
              if (cb) cb();
              return Promise.resolve();
            },
            uninstall: function(id, opts, cb) {
              bridge.removeExtension(id);
              if (cb) cb();
              return Promise.resolve();
            }
          };

          function esc(s) {
            return String(s || '').replace(/[&<>"']/g, function(c) {
              return ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c];
            });
          }

          function render() {
            document.documentElement.classList.remove('loading');
            var root = document.querySelector('extensions-manager');
            if (!root) {
              root = document.createElement('extensions-manager');
              document.body.appendChild(root);
            }
            var exts = JSON.parse(bridge.getExtensionsJson() || '[]');
            var devMode = bridge.getDeveloperMode();
            var qEl = document.getElementById('kiwi-search');
            var query = qEl ? qEl.value.trim().toLowerCase() : '';
            var filtered = exts.filter(function(e) {
              if (!query) return true;
              return (e.name || '').toLowerCase().indexOf(query) !== -1 ||
                     (e.id || '').toLowerCase().indexOf(query) !== -1 ||
                     (e.description || '').toLowerCase().indexOf(query) !== -1;
            });

            var cardsHtml = filtered.length === 0
              ? '<div class="empty">No extensions installed. Tap <b>+ Load (.zip / .crx)</b> or visit Chrome Web Store to install extensions.</div>'
              : filtered.map(function(e) {
                  var checked = e.enabled ? 'checked' : '';
                  var incogChecked = e.allowedInPrivate ? 'checked' : '';
                  return '' +
                    '<div class="card">' +
                      '<div class="card-top">' +
                        '<div class="ext-icon">' + esc((e.name || 'E').charAt(0).toUpperCase()) + '</div>' +
                        '<div class="ext-meta">' +
                          '<div class="ext-title">' + esc(e.name) + ' <span class="ver">' + esc(e.version) + '</span></div>' +
                          '<div class="ext-desc">' + esc(e.description || 'Chrome Extension (MV' + e.manifestVersion + ')') + '</div>' +
                          (devMode ? '<div class="ext-id">ID: ' + esc(e.id) + (e.hasServiceWorker ? ' • Service Worker (V8)' : '') + '</div>' : '') +
                        '</div>' +
                        '<label class="switch">' +
                          '<input type="checkbox" ' + checked + ' onchange="window.__kiwiToggle(\'' + esc(e.id) + '\', this.checked)">' +
                          '<span class="slider"></span>' +
                        '</label>' +
                      '</div>' +
                      '<div class="card-actions">' +
                        (e.popupPath ? '<button class="btn" onclick="window.__kiwiLaunch(\'' + esc(e.id) + '\')">Open</button>' : '') +
                        (e.optionsPage ? '<button class="btn" onclick="window.__kiwiOptions(\'' + esc(e.id) + '\')">Options</button>' : '') +
                        '<label class="incog"><input type="checkbox" ' + incogChecked + ' onchange="window.__kiwiIncog(\'' + esc(e.id) + '\', this.checked)"> Incognito</label>' +
                        '<button class="btn danger" onclick="window.__kiwiRemove(\'' + esc(e.id) + '\')">Remove</button>' +
                      '</div>' +
                    '</div>';
                }).join('');

            if (!document.getElementById('kiwi-style')) {
              var st = document.createElement('style');
              st.id = 'kiwi-style';
              st.textContent = '' +
                'body { margin:0; font-family: Roboto, system-ui, sans-serif; background: var(--md-background-color, #202124); color: var(--kiwi-text, #e8eaed); }' +
                '.topbar { position: sticky; top:0; z-index:10; background: var(--md-toolbar-color, #292a2d); padding: 10px 12px; border-bottom: 1px solid var(--kiwi-border, #3c4043); display:flex; flex-wrap:wrap; gap:8px; align-items:center; justify-content:space-between; }' +
                '.brand { font-size:18px; font-weight:600; }' +
                '.search { flex:1; min-width:160px; padding:8px 12px; border-radius:20px; border:1px solid var(--kiwi-border, #3c4043); background:transparent; color:inherit; font-size:14px; }' +
                '.subbar { display:flex; gap:8px; align-items:center; flex-wrap:wrap; padding: 10px 12px; border-bottom: 1px solid var(--kiwi-border, #3c4043); }' +
                '.btn { padding:6px 12px; border-radius:6px; border:1px solid var(--kiwi-border, #5f6368); background:transparent; color: var(--kiwi-accent, #8ab4f8); font-size:13px; font-weight:500; cursor:pointer; }' +
                '.btn.primary { background: var(--kiwi-accent, #1a73e8); color:#fff; border-color:transparent; }' +
                '.btn.danger { color:#f28b82; margin-left:auto; }' +
                '.grid { padding:12px; display:grid; grid-template-columns: repeat(auto-fill, minmax(290px, 1fr)); gap:12px; }' +
                '.card { background: var(--kiwi-card-bg, #292a2d); border:1px solid var(--kiwi-border, #3c4043); border-radius:10px; padding:12px; display:flex; flex-direction:column; gap:10px; }' +
                '.card-top { display:flex; gap:10px; align-items:flex-start; }' +
                '.ext-icon { width:36px; height:36px; border-radius:8px; background: var(--kiwi-accent, #1a73e8); color:#fff; display:flex; align-items:center; justify-content:center; font-weight:700; flex-shrink:0; }' +
                '.ext-meta { flex:1; min-width:0; }' +
                '.ext-title { font-size:15px; font-weight:600; word-break:break-word; }' +
                '.ver { font-size:12px; color: var(--kiwi-subtext, #9aa0a6); font-weight:400; }' +
                '.ext-desc { font-size:13px; color: var(--kiwi-subtext, #9aa0a6); margin-top:4px; }' +
                '.ext-id { font-size:11px; color: var(--kiwi-subtext, #9aa0a6); margin-top:4px; font-family:monospace; word-break:break-all; }' +
                '.card-actions { display:flex; align-items:center; gap:8px; flex-wrap:wrap; border-top:1px solid var(--kiwi-border, #3c4043); padding-top:8px; }' +
                '.incog { font-size:12px; color: var(--kiwi-subtext, #9aa0a6); display:flex; align-items:center; gap:4px; }' +
                '.empty { padding:32px 16px; text-align:center; color: var(--kiwi-subtext, #9aa0a6); font-size:14px; }' +
                '.switch { position:relative; display:inline-block; width:40px; height:22px; flex-shrink:0; }' +
                '.switch input { opacity:0; width:0; height:0; }' +
                '.slider { position:absolute; cursor:pointer; top:0; left:0; right:0; bottom:0; background:#5f6368; border-radius:22px; transition:.2s; }' +
                '.slider:before { position:absolute; content:""; height:16px; width:16px; left:3px; bottom:3px; background:white; border-radius:50%; transition:.2s; }' +
                'input:checked + .slider { background: var(--kiwi-accent, #1a73e8); }' +
                'input:checked + .slider:before { transform:translateX(18px); }';
              document.head.appendChild(st);
            }

            if (!document.getElementById('kiwi-shell')) {
              root.innerHTML = '' +
                '<div id="kiwi-shell">' +
                  '<div class="topbar">' +
                    '<div class="brand">Extensions</div>' +
                    '<input id="kiwi-search" class="search" placeholder="Search extensions" oninput="window.__kiwiRefreshExtensions()">' +
                  '</div>' +
                  '<div class="subbar">' +
                    '<button class="btn primary" onclick="window.__kiwiLoadZip()">+ Load (.zip / .crx)</button>' +
                    '<label class="incog" style="margin-left:auto"><input id="kiwi-dev" type="checkbox" ' + (devMode ? 'checked' : '') + ' onchange="window.__kiwiDevMode(this.checked)"> Developer mode</label>' +
                  '</div>' +
                  '<div id="kiwi-cards" class="grid"></div>' +
                '</div>';
            }
            var cards = document.getElementById('kiwi-cards');
            if (cards) cards.innerHTML = cardsHtml;
          }

          window.__kiwiRefreshExtensions = render;
          window.__kiwiToggle = function(id, en) { bridge.toggleExtension(id, en); setTimeout(render, 120); };
          window.__kiwiRemove = function(id) { bridge.removeExtension(id); setTimeout(render, 150); };
          window.__kiwiIncog = function(id, al) { bridge.setAllowedInPrivate(id, al); setTimeout(render, 100); };
          window.__kiwiLoadZip = function() { bridge.openZipInstaller(); };
          window.__kiwiOptions = function(id) { bridge.openOptionsPage(id); };
          window.__kiwiLaunch = function(id) { bridge.launchExtension(id); };
          window.__kiwiDevMode = function(en) { bridge.setDeveloperMode(en); render(); };

          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', render);
          } else {
            render();
          }
        })();
    """.trimIndent()

    private fun injectMatchedContentScripts(webView: WebView, url: String, runAt: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val matched = KiwiNativeCoreBridge.matchContentScripts(url, runAt)
        if (matched.length() == 0) return

        val installPaths = mutableMapOf<String, String>()
        val reg = engine.getRegistrySnapshot()
        for (i in 0 until reg.length()) {
            val o = reg.optJSONObject(i) ?: continue
            installPaths[o.optString("extensionId")] = o.optString("installPath")
        }

        for (i in 0 until matched.length()) {
            val entry = matched.optJSONObject(i) ?: continue
            val extId = entry.optString("extensionId")
            val rootPath = installPaths[extId].orEmpty()
            if (rootPath.isBlank()) continue
            val rootDir = File(rootPath).canonicalFile

            val cssArr = entry.optJSONArray("css")
            if (cssArr != null) {
                for (j in 0 until cssArr.length()) {
                    val cssText = readSafeExtensionText(rootDir, cssArr.optString(j)) ?: continue
                    val js = "(function(){var s=document.createElement('style');s.textContent=" +
                        JSONObject.quote(cssText) + ";(document.head||document.documentElement).appendChild(s);})();"
                    webView.evaluateJavascript(js, null)
                }
            }

            val jsArr = entry.optJSONArray("js")
            if (jsArr != null) {
                for (j in 0 until jsArr.length()) {
                    val code = readSafeExtensionText(rootDir, jsArr.optString(j)) ?: continue
                    val wrapped = "(function(){try{$code}catch(e){console.error('[KiwiContentScript]',e);}})();"
                    webView.evaluateJavascript(wrapped, null)
                }
            }
        }
    }

    private fun readSafeExtensionText(rootDir: File, relativePath: String): String? {
        if (relativePath.isBlank()) return null
        return runCatching {
            val f = File(rootDir, relativePath).canonicalFile
            if (f.path.startsWith(rootDir.path + File.separator) && f.isFile) f.readText() else null
        }.getOrNull()
    }

    inner class KiwiWebUiJsBridge(private val webView: WebView) {
        @JavascriptInterface
        fun getExtensionsJson(): String = buildExtensionsUiStateJson().toString()

        @JavascriptInterface
        fun toggleExtension(extensionId: String, enabled: Boolean): Boolean {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    engine.coreApi.toggleExtension(extensionId, enabled)
                }
            }
            if (!enabled) engine.disableExtension(extensionId)
            return true
        }

        @JavascriptInterface
        fun removeExtension(extensionId: String): Boolean {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    engine.coreApi.uninstallExtension(extensionId)
                }
            }
            engine.removeExtension(extensionId)
            return true
        }

        @JavascriptInterface
        fun disableExtension(extensionId: String): Boolean = toggleExtension(extensionId, false)

        @JavascriptInterface
        fun setAllowedInPrivate(extensionId: String, allowed: Boolean) {
            runCatching { engine.coreApi.setAllowedInPrivate(extensionId, allowed) }
        }

        @JavascriptInterface
        fun setAllowedFileAccess(extensionId: String, allowed: Boolean) {
            runCatching { engine.coreApi.setAllowedFileSchemeAccess(extensionId, allowed) }
        }

        @JavascriptInterface
        fun openZipInstaller() {
            mainHandler.post { engine.coreApi.openZipInstaller() }
        }

        @JavascriptInterface
        fun openOptionsPage(extensionId: String) {
            mainHandler.post { engine.coreApi.openOptionsPage(extensionId) }
        }

        @JavascriptInterface
        fun launchExtension(extensionId: String) {
            mainHandler.post { engine.coreApi.launchExtension(extensionId, null) }
        }

        @JavascriptInterface
        fun getDeveloperMode(): Boolean = uiPrefs.getBoolean("developer_mode", false)

        @JavascriptInterface
        fun setDeveloperMode(enabled: Boolean) {
            uiPrefs.edit().putBoolean("developer_mode", enabled).apply()
        }
    }
}
