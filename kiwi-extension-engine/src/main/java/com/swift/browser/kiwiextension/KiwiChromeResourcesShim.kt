package com.swift.browser.kiwiextension

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Provides Chromium `chrome://resources/` Polymer / cr_elements / js ES module shims
 * and `chrome.developerPrivate` / `chrome.management` WebUI runtime bindings so the
 * compiled upstream Kiwi `extensions.html` + `extensions.js` runs directly in Android WebView.
 */
object KiwiChromeResourcesShim {

    fun serveChromeResource(urlStr: String): WebResourceResponse {
        if (urlStr.endsWith(".css")) {
            val css = """
                :root {
                  --md-background-color: #ffffff;
                  --md-toolbar-color: #f1f3f4;
                  --md-toolbar-height: 56px;
                  --cr-primary-text-color: #202124;
                  --cr-secondary-text-color: #5f6368;
                  --cr-card-background-color: #ffffff;
                  --cr-separator-color: rgba(0, 0, 0, 0.12);
                  --google-blue-600: #1a73e8;
                }
                @media (prefers-color-scheme: dark) {
                  :root {
                    --md-background-color: #202124;
                    --md-toolbar-color: #292a2d;
                    --cr-primary-text-color: #e8eaed;
                    --cr-secondary-text-color: #9aa0a6;
                    --cr-card-background-color: #292a2d;
                    --cr-separator-color: rgba(255, 255, 255, 0.12);
                    --google-blue-600: #8ab4f8;
                  }
                }
            """.trimIndent()
            return jsOrCss("text/css", css)
        }

        val js = when {
            urlStr.endsWith("polymer_bundled.min.js") -> POLYMER_SHIM_JS
            urlStr.endsWith("load_time_data.m.js") -> LOAD_TIME_DATA_JS
            urlStr.endsWith("assert_ts.js") -> ASSERT_TS_JS
            urlStr.endsWith("i18n_mixin.js") -> I18N_MIXIN_JS
            urlStr.endsWith("web_ui_listener_mixin.js") -> WEB_UI_LISTENER_MIXIN_JS
            urlStr.endsWith("cr.m.js") -> CR_M_JS
            urlStr.endsWith("util.m.js") -> UTIL_M_JS
            urlStr.endsWith("icon.js") -> ICON_JS
            urlStr.endsWith("event_tracker.m.js") -> EVENT_TRACKER_JS
            urlStr.endsWith("cr_toast_manager.js") -> CR_TOAST_MANAGER_JS
            urlStr.endsWith("cr_container_shadow_mixin.js") -> CR_CONTAINER_SHADOW_MIXIN_JS
            urlStr.endsWith("focus_outline_manager.m.js") -> FOCUS_OUTLINE_JS
            urlStr.endsWith("focus_without_ink.m.js") -> "export function focusWithoutInk(el) { if (el && el.focus) el.focus(); }\n"
            urlStr.endsWith("drag_wrapper.js") -> "export class DragWrapper { constructor(t, d) {} }\nexport class DragWrapperDelegate {}\n"
            urlStr.endsWith("iron-a11y-announcer.js") -> "export const IronA11yAnnouncer = { requestAvailability() { return { announce() {} }; } };\n"
            urlStr.endsWith("action_link.js") -> "export {};\n"
            urlStr.contains("cr_elements/") || urlStr.contains("cr_components/") || urlStr.contains("polymer/v3_0/") ->
                GENERIC_ELEMENT_SHIM_JS
            else -> "export {};\n"
        }.replace("chrome://resources/", "https://kiwi-extensions.local/resources/")
        return jsOrCss("application/javascript", js)
    }

    fun buildChromeApiBridgeJs(): String = """
        (function() {
          if (window.__kiwiChromeApiReady) return;
          window.__kiwiChromeApiReady = true;
          if (document.documentElement) document.documentElement.classList.remove('loading');
          document.addEventListener('DOMContentLoaded', function() {
            document.documentElement && document.documentElement.classList.remove('loading');
          });

          var bridge = window.KiwiExtensionsBridge;
          function makeEvent() {
            var listeners = [];
            return {
              addListener: function(fn) { if (typeof fn === 'function') listeners.push(fn); },
              removeListener: function(fn) { listeners = listeners.filter(function(l) { return l !== fn; }); },
              hasListener: function(fn) { return listeners.indexOf(fn) !== -1; },
              _emit: function() {
                var args = arguments;
                listeners.forEach(function(fn) { try { fn.apply(null, args); } catch (e) {} });
              }
            };
          }

          function toDevInfo(e) {
            return {
              id: e.id,
              name: e.name || e.id,
              version: e.version || '1.0',
              description: e.description || '',
              state: e.enabled ? 'ENABLED' : 'DISABLED',
              type: 'EXTENSION',
              location: 'THIRD_PARTY',
              userMayModify: true,
              dependentExtensions: [],
              disableReasons: { suspiciousInstall: false, corruptInstall: false, updateRequired: false, blockedByPolicy: false, custodianApprovalRequired: false, parentalBlocked: false },
              errorCollection: { isEnabled: false, isActive: false },
              fileAccess: { isEnabled: false, isActive: true },
              homePage: { url: '', specified: false },
              iconUrl: 'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><rect width="24" height="24" rx="6" fill="%231a73e8"/><text x="12" y="16" font-size="13" text-anchor="middle" fill="white" font-family="sans-serif">' + encodeURIComponent((e.name || 'E').charAt(0).toUpperCase()) + '</text></svg>',
              incognitoAccess: { isEnabled: !!e.allowedInPrivate, isActive: true },
              installWarnings: [],
              launchUrl: '',
              manifestErrors: [],
              mustRemainInstalled: false,
              offlineEnabled: true,
              optionsPage: e.optionsPage ? { openInTab: true, url: 'chrome-extension://' + e.id + '/' + e.optionsPage } : undefined,
              path: e.installPath || '',
              permissions: { simplePermissions: (e.permissions || []).map(function(p) { return { message: p, submessages: [] }; }), canRetainData: false },
              prettifiedPath: e.installPath || '',
              runtimeErrors: [],
              runtimeWarnings: [],
              views: e.hasServiceWorker ? [{ url: 'chrome-extension://' + e.id + '/service_worker.js', renderProcessId: 1, renderViewId: 1, incognito: false, isIframe: false, type: 'EXTENSION_SERVICE_WORKER_BACKGROUND' }] : [],
              webStoreUrl: '',
              commands: [],
              controlledInfo: undefined
            };
          }

          var onItemStateChanged = makeEvent();
          var onProfileStateChanged = makeEvent();

          function getProfileConfig() {
            var dev = bridge ? bridge.getDeveloperMode() : false;
            return {
              canLoadUnpacked: true,
              inDeveloperMode: !!dev,
              isDeveloperModeControlledByPolicy: false,
              isIncognitoAvailable: true,
              isChildAccount: false
            };
          }

          window.chrome = window.chrome || {};
          window.chrome.developerPrivate = {
            ExtensionState: { ENABLED: 'ENABLED', DISABLED: 'DISABLED', TERMINATED: 'TERMINATED', BLACKLISTED: 'BLACKLISTED' },
            ExtensionType: { EXTENSION: 'EXTENSION', HOSTED_APP: 'HOSTED_APP', PLATFORM_APP: 'PLATFORM_APP', LEGACY_PACKAGED_APP: 'LEGACY_PACKAGED_APP', THEME: 'THEME', SHARED_MODULE: 'SHARED_MODULE' },
            Location: { FROM_STORE: 'FROM_STORE', UNPACKED: 'UNPACKED', THIRD_PARTY: 'THIRD_PARTY', UNKNOWN: 'UNKNOWN' },
            ErrorType: { MANIFEST: 'MANIFEST', RUNTIME: 'RUNTIME' },
            ErrorLevel: { LOG: 'LOG', WARN: 'WARN', ERROR: 'ERROR' },
            HostAccess: { ON_CLICK: 'ON_CLICK', ON_SPECIFIC_SITES: 'ON_SPECIFIC_SITES', ON_ALL_SITES: 'ON_ALL_SITES' },
            EventType: { INSTALLED: 'INSTALLED', UNINSTALLED: 'UNINSTALLED', LOADED: 'LOADED', UNLOADED: 'UNLOADED', VIEW_REGISTERED: 'VIEW_REGISTERED', VIEW_UNREGISTERED: 'VIEW_UNREGISTERED', ERROR_ADDED: 'ERROR_ADDED', ERRORS_REMOVED: 'ERRORS_REMOVED', PREFS_CHANGED: 'PREFS_CHANGED', WARNINGS_CHANGED: 'WARNINGS_CHANGED', COMMAND_ADDED: 'COMMAND_ADDED', COMMAND_REMOVED: 'COMMAND_REMOVED', PINNED_ACTIONS_CHANGED: 'PINNED_ACTIONS_CHANGED' },
            CommandScope: { CHROME: 'CHROME', GLOBAL: 'GLOBAL' },
            onItemStateChanged: onItemStateChanged,
            onProfileStateChanged: onProfileStateChanged,
            getExtensionsInfo: function(opts, cb) {
              if (typeof opts === 'function') { cb = opts; }
              var raw = JSON.parse((bridge && bridge.getExtensionsJson()) || '[]');
              var list = raw.map(toDevInfo);
              if (cb) cb(list);
              return Promise.resolve(list);
            },
            getExtensionInfo: function(id, cb) {
              var raw = JSON.parse((bridge && bridge.getExtensionsJson()) || '[]');
              var found = raw.filter(function(e) { return e.id === id; }).map(toDevInfo)[0] || null;
              if (cb) cb(found);
              return Promise.resolve(found);
            },
            getProfileConfiguration: function(cb) {
              var cfg = getProfileConfig();
              if (cb) cb(cfg);
              return Promise.resolve(cfg);
            },
            updateProfileConfiguration: function(opts, cb) {
              if (opts && typeof opts.inDeveloperMode === 'boolean' && bridge) {
                bridge.setDeveloperMode(opts.inDeveloperMode);
              }
              onProfileStateChanged._emit(getProfileConfig());
              if (cb) cb();
              return Promise.resolve();
            },
            updateExtensionConfiguration: function(opts, cb) {
              if (opts && bridge) {
                if (typeof opts.enabled === 'boolean') bridge.toggleExtension(opts.extensionId, opts.enabled);
                if (typeof opts.incognitoAccess === 'boolean') bridge.setAllowedInPrivate(opts.extensionId, opts.incognitoAccess);
              }
              if (cb) cb();
              return Promise.resolve();
            },
            loadUnpacked: function(opts, cb) {
              if (bridge) bridge.openZipInstaller();
              if (cb) cb();
              return Promise.resolve();
            },
            reload: function(id, opts, cb) {
              if (bridge) { bridge.toggleExtension(id, false); bridge.toggleExtension(id, true); }
              if (cb) cb();
              return Promise.resolve();
            },
            autoUpdate: function(cb) { if (cb) cb(); return Promise.resolve(); },
            getExtensionsSize: function(id, cb) { if (cb) cb('0 B'); return Promise.resolve('0 B'); },
            showOptions: function(id, cb) { if (bridge) bridge.launchExtension(id); if (cb) cb(); return Promise.resolve(); },
            inspectItemView: function() { return Promise.resolve(); },
            deleteExtensionErrors: function(opts, cb) { if (cb) cb(); return Promise.resolve(); }
          };

          window.chrome.management = {
            getAll: function(cb) {
              var raw = JSON.parse((bridge && bridge.getExtensionsJson()) || '[]');
              if (cb) cb(raw);
              return Promise.resolve(raw);
            },
            setEnabled: function(id, en, cb) {
              if (bridge) bridge.toggleExtension(id, !!en);
              if (cb) cb();
              return Promise.resolve();
            },
            uninstall: function(id, opts, cb) {
              if (bridge) bridge.removeExtension(id);
              if (cb) cb();
              return Promise.resolve();
            }
          };

          window.chrome.metricsPrivate = {
            recordUserAction: function() {},
            recordBoolean: function() {},
            recordSparseValueWithPersistentHash: function() {}
          };

          window.__kiwiNotifyUpdated = function() {
            var raw = JSON.parse((bridge && bridge.getExtensionsJson()) || '[]');
            raw.forEach(function(e) {
              onItemStateChanged._emit({ event_type: 'PREFS_CHANGED', item_id: e.id, extensionInfo: toDevInfo(e) });
            });
          };
        })();
    """.trimIndent()

    private fun jsOrCss(mime: String, body: String): WebResourceResponse =
        WebResourceResponse(
            mime,
            "UTF-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        )

    private const val POLYMER_SHIM_JS = """
export function html(strings, ...values) {
  let out = '';
  for (let i = 0; i < strings.length; i++) {
    out += strings[i] + (i < values.length ? String(values[i]) : '');
  }
  const t = document.createElement('template');
  t.innerHTML = out;
  return t;
}
export function mixinBehaviors(behaviors, klass) { return klass; }
export function dedupingMixin(mixin) { return mixin; }
export function afterNextRender(el, fn) { requestAnimationFrame(() => setTimeout(fn, 0)); }
export function flush() {}
export class DomRepeatEvent extends CustomEvent {}
export const microTask = { run(fn) { Promise.resolve().then(fn); } };
export const timeOut = { after(ms) { return { run(fn) { return setTimeout(fn, ms); } }; } };
export class Debouncer {
  static debounce(debouncer, asyncModule, fn) {
    if (debouncer && debouncer._t) clearTimeout(debouncer._t);
    const d = debouncer || new Debouncer();
    d._t = setTimeout(fn, 16);
    return d;
  }
}

function resolvePath(ctx, expr) {
  const clean = String(expr || '').trim();
  const neg = clean.startsWith('!');
  const key = neg ? clean.slice(1).trim() : clean;
  const callMatch = key.match(/^([a-zA-Z0-9_$.]+)\((.*)\)$/);
  let val;
  if (callMatch) {
    const fn = ctx[callMatch[1]];
    const args = callMatch[2].trim()
      ? callMatch[2].split(',').map(a => resolvePath(ctx, a.trim()))
      : [];
    val = typeof fn === 'function' ? fn.apply(ctx, args) : undefined;
  } else {
    val = key.split('.').reduce((o, k) => (o != null ? o[k] : undefined), ctx);
  }
  return neg ? !val : val;
}

function evalBindingText(ctx, raw) {
  return String(raw).replace(/(\[\[|\{\{)([\s\S]*?)(\]\]|\}\})/g, (_, _o, expr) => {
    const v = resolvePath(ctx, expr);
    return v == null ? '' : String(v);
  });
}

function extractSingleExpr(raw) {
  const m = String(raw || '').trim().match(/^(?:\[\[|\{\{)([\s\S]*?)(?:\]\]|\}\})$/);
  return m ? m[1].trim() : null;
}

function bindSubtree(host, root) {
  if (!root) return;
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
  const textNodes = [];
  const elems = [];
  let n;
  while ((n = walker.nextNode())) {
    if (n.nodeType === Node.TEXT_NODE) {
      if (n.nodeValue && (n.nodeValue.includes('[[') || n.nodeValue.includes('{{'))) {
        n.__tpl = n.nodeValue;
        textNodes.push(n);
      }
    } else if (n.nodeType === Node.ELEMENT_NODE) {
      elems.push(n);
    }
  }
  textNodes.forEach(tn => { tn.nodeValue = evalBindingText(host, tn.__tpl); });
  elems.forEach(el => {
    if (el.tagName === 'TEMPLATE') {
      const isType = el.getAttribute('is');
      if (isType === 'dom-if') {
        const expr = extractSingleExpr(el.getAttribute('if'));
        const show = expr ? !!resolvePath(host, expr) : false;
        if (!el.__anchor) {
          el.__anchor = document.createComment('dom-if');
          el.parentNode && el.parentNode.insertBefore(el.__anchor, el.nextSibling);
          el.__nodes = [];
        }
        if (show && el.__nodes.length === 0) {
          const frag = el.content.cloneNode(true);
          el.__nodes = Array.from(frag.childNodes);
          el.__anchor.parentNode && el.__anchor.parentNode.insertBefore(frag, el.__anchor);
          el.__nodes.forEach(cn => cn.nodeType === 1 && bindSubtree(host, cn));
        } else if (!show && el.__nodes.length > 0) {
          el.__nodes.forEach(cn => cn.remove());
          el.__nodes = [];
        }
      } else if (isType === 'dom-repeat') {
        const expr = extractSingleExpr(el.getAttribute('items'));
        const items = (expr && resolvePath(host, expr)) || [];
        const asName = el.getAttribute('as') || 'item';
        if (!el.__anchor) {
          el.__anchor = document.createComment('dom-repeat');
          el.parentNode && el.parentNode.insertBefore(el.__anchor, el.nextSibling);
          el.__nodes = [];
        }
        el.__nodes.forEach(cn => cn.remove());
        el.__nodes = [];
        if (Array.isArray(items) && el.__anchor.parentNode) {
          items.forEach((item, index) => {
            const frag = el.content.cloneNode(true);
            const scope = Object.create(host);
            scope[asName] = item;
            scope.index = index;
            const added = Array.from(frag.childNodes);
            el.__anchor.parentNode.insertBefore(frag, el.__anchor);
            added.forEach(cn => {
              if (cn.nodeType === 1) {
                cn.__modelScope = scope;
                bindSubtree(scope, cn);
              }
              el.__nodes.push(cn);
            });
          });
        }
      }
      return;
    }

    if (!el.__boundAttrs) {
      el.__boundAttrs = Array.from(el.attributes).map(a => ({ name: a.name, value: a.value }));
      el.__boundAttrs.forEach(a => {
        if (a.name.startsWith('on-')) {
          const ev = a.name.slice(3);
          const fnName = a.value.trim();
          el.addEventListener(ev, (e) => {
            const targetCtx = host.__rawHost || host;
            if (typeof targetCtx[fnName] === 'function') {
              if (el.__modelScope) e.model = el.__modelScope;
              targetCtx[fnName](e);
            }
          });
        }
      });
    }

    el.__boundAttrs.forEach(a => {
      if (a.name.startsWith('on-')) return;
      const single = extractSingleExpr(a.value);
      if (a.name.endsWith('$')) {
        const attrName = a.name.slice(0, -1);
        const val = single ? resolvePath(host, single) : evalBindingText(host, a.value);
        if (val === false || val == null) el.removeAttribute(attrName);
        else el.setAttribute(attrName, val === true ? '' : String(val));
      } else if (single) {
        const val = resolvePath(host, single);
        const prop = a.name.replace(/-([a-z])/g, (_, c) => c.toUpperCase());
        el[prop] = val;
      } else if (a.value.includes('[[') || a.value.includes('{{')) {
        const val = evalBindingText(host, a.value);
        const prop = a.name.replace(/-([a-z])/g, (_, c) => c.toUpperCase());
        el[prop] = val;
      }
    });
  });
}

export class PolymerElement extends HTMLElement {
  constructor() {
    super();
    this.$ = {};
    this.__data = {};
    const props = this.constructor.properties || {};
    for (const k of Object.keys(props)) {
      const def = props[k];
      if (!(k in this) || this[k] === undefined) {
        this.__data[k] = def && def.value !== undefined
          ? (typeof def.value === 'function' ? def.value.call(this) : def.value)
          : undefined;
      } else {
        this.__data[k] = this[k];
      }
      Object.defineProperty(this, k, {
        configurable: true,
        enumerable: true,
        get: () => this.__data[k],
        set: (v) => {
          const old = this.__data[k];
          if (old === v) return;
          this.__data[k] = v;
          if (def && typeof def.observer === 'string' && typeof this[def.observer] === 'function') {
            try { this[def.observer](v, old); } catch (_) {}
          }
          this._renderBindings();
        }
      });
    }
  }
  ready() {}
  disconnectedCallback() {}
  connectedCallback() {
    if (!this.shadowRoot && this.constructor.template) {
      const root = this.attachShadow({ mode: 'open' });
      const tpl = this.constructor.template;
      const frag = tpl instanceof DocumentFragment ? tpl.cloneNode(true) : (tpl.content ? tpl.content.cloneNode(true) : null);
      if (frag) {
        root.appendChild(frag);
        root.querySelectorAll('[id]').forEach((el) => { this.$[el.id] = el; });
      }
    }
    if (typeof this.ready === 'function' && !this.__readyCalled) {
      this.__readyCalled = true;
      try { this.ready(); } catch (e) { console.warn('[KiwiPolymer ready]', e); }
    }
    this._renderBindings();
  }
  _renderBindings() {
    if (this.shadowRoot && !this.__rendering) {
      this.__rendering = true;
      try { bindSubtree(this, this.shadowRoot); } catch (e) { console.warn('[KiwiPolymer bind]', e); }
      this.__rendering = false;
    }
  }
  set(path, val) {
    const parts = String(path).split('.');
    if (parts.length === 1) {
      this[parts[0]] = val;
      return;
    }
    let obj = this;
    for (let i = 0; i < parts.length - 1; i++) {
      if (!obj[parts[i]]) obj[parts[i]] = {};
      obj = obj[parts[i]];
    }
    obj[parts[parts.length - 1]] = val;
    this._renderBindings();
  }
  notifyPath() { this._renderBindings(); }
  fire(name, detail) {
    this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true }));
  }
  $$(sel) { return this.shadowRoot ? this.shadowRoot.querySelector(sel) : null; }
}
"""

    private const val LOAD_TIME_DATA_JS = """
const DATA = {
  title: 'Extensions',
  toolbarTitle: 'Extensions',
  search: 'Search extensions',
  clearSearch: 'Clear search',
  developerMode: 'Developer mode',
  loadUnpacked: 'Load unpacked',
  packExtension: 'Pack extension',
  updateAll: 'Update',
  noExtensions: 'Installed extensions will appear here.',
  inDevMode: false,
  isGuest: false,
  canLoadUnpacked: true,
  enableIncognitoInfo: 'Allow in Incognito',
  itemRemove: 'Remove',
  itemDetails: 'Details',
  itemErrors: 'Errors',
  itemOptions: 'Extension options'
};
export const loadTimeData = {
  getString(k) { return DATA[k] !== undefined ? String(DATA[k]) : k; },
  getStringF(k, ...args) {
    let s = this.getString(k);
    args.forEach((a, i) => { s = s.replace('$' + (i + 1), String(a)); });
    return s;
  },
  getBoolean(k) { return !!DATA[k]; },
  valueExists(k) { return k in DATA; }
};
"""

    private const val ASSERT_TS_JS = """
export function assert(cond, msg) { if (!cond) throw new Error(msg || 'Assertion failed'); }
export function assertNotReached(msg) { throw new Error(msg || 'Unreachable'); }
export function assertInstanceof(v, ctor) { return v; }
"""

    private const val I18N_MIXIN_JS = """
import { loadTimeData } from 'chrome://resources/js/load_time_data.m.js';
export const I18nMixin = (superClass) => class extends superClass {
  i18n(id, ...args) { return loadTimeData.getStringF(id, ...args); }
  i18nExists(id) { return loadTimeData.valueExists(id); }
};
"""

    private const val WEB_UI_LISTENER_MIXIN_JS = """
export const WebUIListenerMixin = (superClass) => class extends superClass {
  addWebUIListener() {}
};
"""

    private const val CR_M_JS = """
export function addWebUIListener() {}
export function sendWithPromise() { return Promise.resolve(); }
export const isChromeOS = false;
export const isWindows = false;
export const isMac = false;
"""

    private const val UTIL_M_JS = """
export function getDeepActiveElement() { return document.activeElement; }
export function isUndoRedoKeyEvent() { return false; }
export function listenOnce(el, type, fn) { el.addEventListener(type, fn, { once: true }); }
"""

    private const val ICON_JS = """
export function getFaviconForPageURL() { return ''; }
"""

    private const val EVENT_TRACKER_JS = """
export class EventTracker {
  constructor() { this._l = []; }
  add(target, type, fn) { if (target) target.addEventListener(type, fn); this._l.push([target, type, fn]); }
  removeAll() { this._l.forEach(([t, ty, fn]) => t && t.removeEventListener(ty, fn)); this._l = []; }
}
"""

    private const val CR_TOAST_MANAGER_JS = """
const toast = { show(msg) { console.log('[KiwiToast]', msg); }, hide() {} };
export function getToastManager() { return toast; }
"""

    private const val CR_CONTAINER_SHADOW_MIXIN_JS = """
export const CrContainerShadowMixin = (superClass) => class extends superClass {};
"""

    private const val FOCUS_OUTLINE_JS = """
export class FocusOutlineManager {
  static forDocument() { return { visible: false }; }
}
"""

    private const val GENERIC_ELEMENT_SHIM_JS = """
import { PolymerElement } from 'chrome://resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export class CrViewManagerElement extends PolymerElement {
  switchView(viewId) {
    this.querySelectorAll('[slot="view"], [id]').forEach(v => {
      if (v.getAttribute('slot') === 'view' || v.id === 'items-list' || v.id === 'details-view' || v.id === 'error-page') {
        v.style.display = v.id === viewId ? '' : 'none';
      }
    });
    return Promise.resolve();
  }
}
export class CrCheckboxElement extends PolymerElement {
  ready() {}
  disconnectedCallback() {}
  connectedCallback() {
    if (!this.shadowRoot) {
      const r = this.attachShadow({ mode: 'open' });
      r.innerHTML = '<label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer"><input type="checkbox"><slot></slot></label>';
      const inp = r.querySelector('input');
      inp.checked = !!this.checked;
      inp.addEventListener('change', () => {
        this.checked = inp.checked;
        this.dispatchEvent(new CustomEvent('change', { detail: inp.checked, bubbles: true, composed: true }));
      });
      this._inp = inp;
    }
  }
  set checked(v) { this._c = !!v; if (this._inp) this._inp.checked = this._c; }
  get checked() { return !!this._c; }
}
export class CrToggleElement extends PolymerElement {
  ready() {}
  disconnectedCallback() {}
  connectedCallback() {
    if (!this.shadowRoot) {
      const r = this.attachShadow({ mode: 'open' });
      r.innerHTML = '<input type="checkbox" style="width:38px;height:20px;accent-color:var(--google-blue-600,#1a73e8);cursor:pointer">';
      const inp = r.querySelector('input');
      inp.checked = !!this.checked;
      inp.addEventListener('change', () => {
        this.checked = inp.checked;
        this.dispatchEvent(new CustomEvent('change', { detail: inp.checked, bubbles: true, composed: true }));
      });
      this._inp = inp;
    }
  }
  set checked(v) { this._c = !!v; if (this._inp) this._inp.checked = this._c; }
  get checked() { return !!this._c; }
}
export class CrToolbarElement extends PolymerElement {
  ready() {}
  disconnectedCallback() {}
  connectedCallback() {
    if (!this.shadowRoot) {
      const r = this.attachShadow({ mode: 'open' });
      r.innerHTML = '<div style="display:flex;align-items:center;gap:8px;padding:10px 12px;background:var(--md-toolbar-color,#292a2d);border-bottom:1px solid var(--cr-separator-color,#3c4043)">' +
        '<button id="menuBtn" style="background:none;border:none;color:inherit;font-size:20px;cursor:pointer">&#9776;</button>' +
        '<span style="font-size:18px;font-weight:600">' + (this.getAttribute('page-name') || 'Extensions') + '</span>' +
        '<input id="search" placeholder="' + (this.getAttribute('search-prompt') || 'Search extensions') + '" style="flex:1;margin-left:8px;padding:6px 12px;border-radius:18px;border:1px solid var(--cr-separator-color,#5f6368);background:transparent;color:inherit">' +
        '</div><div style="padding:4px 12px"><slot></slot></div>';
      r.getElementById('menuBtn').addEventListener('click', () => this.fire('cr-toolbar-menu-tap'));
      r.getElementById('search').addEventListener('input', (e) => this.fire('search-changed', e.target.value));
    }
  }
}
export class CrButtonElement extends PolymerElement {
  ready() {}
  disconnectedCallback() {}
  connectedCallback() {
    if (!this.shadowRoot) {
      const r = this.attachShadow({ mode: 'open' });
      r.innerHTML = '<button style="padding:6px 12px;border-radius:6px;border:1px solid var(--cr-separator-color,#5f6368);background:transparent;color:var(--google-blue-600,#8ab4f8);font-size:13px;cursor:pointer"><slot></slot></button>';
    }
  }
}
export class CrLazyRenderElement extends PolymerElement {
  get() {
    if (!this._inst) {
      const tpl = this.querySelector('template');
      if (tpl) {
        const frag = tpl.content.cloneNode(true);
        this._inst = frag.firstElementChild;
        this.parentNode && this.parentNode.insertBefore(frag, this.nextSibling);
      }
    }
    return this._inst;
  }
}
if (!customElements.get('cr-view-manager')) customElements.define('cr-view-manager', CrViewManagerElement);
if (!customElements.get('cr-checkbox')) customElements.define('cr-checkbox', CrCheckboxElement);
if (!customElements.get('cr-toggle')) customElements.define('cr-toggle', CrToggleElement);
if (!customElements.get('cr-toolbar')) customElements.define('cr-toolbar', CrToolbarElement);
if (!customElements.get('cr-button')) customElements.define('cr-button', CrButtonElement);
if (!customElements.get('cr-lazy-render')) customElements.define('cr-lazy-render', CrLazyRenderElement);

export const CrActionMenuElement = PolymerElement;
export const CrDialogElement = PolymerElement;
export const CrDrawerElement = PolymerElement;
export const CrInputElement = PolymerElement;
export const CrIconButtonElement = CrButtonElement;
export const CrTooltipIconElement = PolymerElement;
export const CrRadioGroupElement = PolymerElement;
export const CrRadioButtonElement = PolymerElement;
export const CrLinkRowElement = PolymerElement;
export const CrExpandButtonElement = PolymerElement;
export const IronIconElement = PolymerElement;
export const IronCollapseElement = PolymerElement;
export const IronSelectorElement = PolymerElement;
export const PaperTooltipElement = PolymerElement;
export const AnchorAlignment = { BEFORE_START: 1, AFTER_START: 2, CENTER: 3, BEFORE_END: 4, AFTER_END: 5 };
"""
}
