package com.swift.browser.kiwiextension

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object KiwiChromeResourcesShim {

    private val corsHeaders = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "*"
    )

    fun handleResource(path: String): WebResourceResponse? {
        val clean = path.trimStart('/')
        return when {
            clean.endsWith(".css") -> cssResponse(buildCss(clean))
            clean == "resources/polymer/v3_0/polymer/polymer_bundled.min.js" -> jsResponse(POLYMER_SHIM)
            clean == "resources/polymer/v3_0/iron-a11y-announcer/iron-a11y-announcer.js" -> jsResponse(IRON_A11Y_SHIM)
            clean.startsWith("resources/polymer/v3_0/") -> jsResponse(GENERIC_POLYMER_COMPONENT)
            clean == "resources/js/cr.m.js" -> jsResponse(CR_SHIM)
            clean == "resources/js/assert_ts.js" -> jsResponse(ASSERT_SHIM)
            clean == "resources/js/load_time_data.m.js" -> jsResponse(LOAD_TIME_DATA_SHIM)
            clean == "resources/js/i18n_mixin.js" -> jsResponse(I18N_MIXIN_SHIM)
            clean == "resources/js/web_ui_listener_mixin.js" -> jsResponse(WEBUI_LISTENER_MIXIN_SHIM)
            clean == "resources/js/util.m.js" -> jsResponse(UTIL_SHIM)
            clean == "resources/js/icon.js" -> jsResponse(ICON_SHIM)
            clean == "resources/js/action_link.js" -> jsResponse("export {};")
            clean == "resources/js/event_tracker.m.js" -> jsResponse(EVENT_TRACKER_SHIM)
            clean == "resources/js/cr/ui/drag_wrapper.js" -> jsResponse(DRAG_WRAPPER_SHIM)
            clean == "resources/js/cr/ui/focus_outline_manager.m.js" -> jsResponse(FOCUS_OUTLINE_SHIM)
            clean == "resources/js/cr/ui/focus_without_ink.m.js" -> jsResponse("export function focusWithoutInk(el) { if (el && el.focus) el.focus(); }")
            clean == "resources/cr_elements/cr_container_shadow_mixin.js" -> jsResponse(CONTAINER_SHADOW_MIXIN_SHIM)
            clean == "resources/cr_elements/cr_toast/cr_toast_manager.js" -> jsResponse(TOAST_MANAGER_SHIM)
            clean == "resources/cr_elements/policy/cr_tooltip_icon.m.js" -> jsResponse(CR_TOOLTIP_ICON_SHIM)
            clean.startsWith("resources/cr_elements/") || clean.startsWith("resources/cr_components/") -> jsResponse(GENERIC_CR_ELEMENT_SHIM)
            clean.startsWith("resources/") -> jsResponse("export {};")
            else -> null
        }
    }

    private fun jsResponse(body: String): WebResourceResponse =
        WebResourceResponse("application/javascript", "utf-8", 200, "OK", corsHeaders, ByteArrayInputStream(body.toByteArray()))

    private fun cssResponse(body: String): WebResourceResponse =
        WebResourceResponse("text/css", "utf-8", 200, "OK", corsHeaders, ByteArrayInputStream(body.toByteArray()))

    private fun buildCss(path: String): String = when {
        path.endsWith("md_colors.css") -> ":root { --md-background-color: #ffffff; --md-toolbar-color: #ffffff; --md-toolbar-height: 56px; --cr-primary-text-color: #202124; --cr-secondary-text-color: #5f6368; --google-blue-600: #1a73e8; --cr-card-background-color: #ffffff; }"
        else -> "html, body { font-family: system-ui, -apple-system, Roboto, sans-serif; margin: 0; background: #f8f9fa; color: #202124; height: 100%; overflow: auto; } [hidden] { display: none !important; }"
    }

    private const val POLYMER_SHIM = """
export function html(strings, ...values) {
  let out = '';
  for (let i = 0; i < strings.length; i++) {
    out += strings[i] + (i < values.length ? String(values[i]) : '');
  }
  const tpl = document.createElement('template');
  tpl.innerHTML = out;
  return tpl;
}
export function dedupingMixin(fn) { return fn; }
export function mixinBehaviors(_behaviors, base) { return base; }
export function flush() {}
export function microTask(cb) { Promise.resolve().then(cb); }
export const afterNextRender = (_ctx, cb) => requestAnimationFrame(() => cb && cb());
export const Debouncer = {
  debounce(debouncer, _asyncModule, callback) {
    if (debouncer && debouncer.cancel) debouncer.cancel();
    const id = setTimeout(() => callback && callback(), 0);
    return { cancel() { clearTimeout(id); }, isActive() { return true; } };
  }
};
export const timeOut = {
  after(ms) { return { run(cb) { const id = setTimeout(cb, ms || 0); return () => clearTimeout(id); } }; }
};
export class DomRepeatEvent extends CustomEvent {}

function evalExpr(host, scope, expr) {
  let neg = false;
  let e = expr.trim();
  if (e.startsWith('!')) { neg = true; e = e.slice(1).trim(); }
  const callMatch = e.match(/^(\w+)\(([^)]*)\)$/);
  let val;
  if (callMatch) {
    const fnName = callMatch[1];
    const argList = callMatch[2].split(',').map(s => s.trim()).filter(Boolean).map(a => {
      if ((a.startsWith("'") && a.endsWith("'")) || (a.startsWith('"') && a.endsWith('"'))) return a.slice(1, -1);
      return evalExpr(host, scope, a);
    });
    val = typeof host[fnName] === 'function' ? host[fnName].apply(host, argList) : undefined;
  } else {
    const parts = e.split('.');
    val = scope && (parts[0] in scope) ? scope : host;
    for (const p of parts) {
      if (val == null) { val = undefined; break; }
      val = val[p];
    }
  }
  return neg ? !val : val;
}

function interpolate(host, scope, str) {
  return str.replace(/(\[\[|\{\{)([^\]\}]+)(\]\]|\}\})/g, (_, _o, expr) => {
    const v = evalExpr(host, scope, expr);
    return v === undefined || v === null ? '' : String(v);
  });
}

export class PolymerElement extends HTMLElement {
  static get properties() { return {}; }
  static get observers() { return []; }
  constructor() {
    super();
    this.__props = {};
    const props = this.constructor.properties || {};
    for (const [k, def] of Object.entries(props)) {
      const val = typeof def === 'object' && def !== null && 'value' in def
        ? (typeof def.value === 'function' ? def.value.call(this) : def.value)
        : undefined;
      this.__props[k] = val;
      if (!(k in this)) {
        Object.defineProperty(this, k, {
          get: () => this.__props[k],
          set: (v) => { this.__props[k] = v; this.__scheduleRender(); },
          configurable: true
        });
      }
    }
  }
  ready() {}
  connectedCallback() {
    if (!this.__initialized) {
      this.__initialized = true;
      const tpl = this.constructor.template;
      const root = this.attachShadow({ mode: 'open' });
      const hiddenStyle = document.createElement('style');
      hiddenStyle.textContent = '[hidden], :host([hidden]) { display: none !important; }';
      root.appendChild(hiddenStyle);
      if (tpl && tpl.content) {
        root.appendChild(tpl.content.cloneNode(true));
      } else {
        root.appendChild(document.createElement('slot'));
      }
      this.__bindTree(root, {});
      this.ready();
    }
    this.__renderBindings();
  }
  disconnectedCallback() {}
  set(path, val) {
    const parts = path.split('.');
    let cur = this;
    for (let i = 0; i < parts.length - 1; i++) {
      if (!cur[parts[i]]) cur[parts[i]] = {};
      cur = cur[parts[i]];
    }
    cur[parts[parts.length - 1]] = val;
    this.__scheduleRender();
  }
  notifyPath() { this.__scheduleRender(); }
  push(path, item) {
    const arr = this.get(path);
    if (Array.isArray(arr)) { arr.push(item); this.__scheduleRender(); }
  }
  splice(path, idx, del, ...items) {
    const arr = this.get(path);
    if (Array.isArray(arr)) { arr.splice(idx, del, ...items); this.__scheduleRender(); }
  }
  get(path) {
    return path.split('.').reduce((o, k) => (o ? o[k] : undefined), this);
  }
  fire(name, detail) {
    this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true }));
  }
  get $() {
    if (!this.shadowRoot) return {};
    const map = {};
    this.shadowRoot.querySelectorAll('[id]').forEach(el => { map[el.id] = el; });
    return map;
  }
  __scheduleRender() {
    if (this.__renderQueued || !this.__initialized) return;
    this.__renderQueued = true;
    queueMicrotask(() => {
      this.__renderQueued = false;
      this.__renderBindings();
    });
  }
  __bindTree(root, scope) {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
    const nodes = [];
    while (walker.nextNode()) nodes.push(walker.currentNode);
    for (const node of nodes) {
      if (node.nodeType === Node.TEXT_NODE) {
        if (node.nodeValue && (node.nodeValue.includes('[[') || node.nodeValue.includes('{{'))) {
          node.__tplText = node.nodeValue;
          node.__scope = scope;
        }
      } else if (node.nodeType === Node.ELEMENT_NODE) {
        if (node.tagName === 'TEMPLATE') {
          node.__scope = scope;
          continue;
        }
        const attrs = Array.from(node.attributes || []);
        for (const attr of attrs) {
          if (attr.name.startsWith('on-')) {
            const evName = attr.name.slice(3);
            const handlerName = attr.value;
            node.addEventListener(evName, (ev) => {
              if (scope && Object.keys(scope).length) ev.model = { item: scope.item, index: scope.index };
              if (typeof this[handlerName] === 'function') this[handlerName](ev);
            });
          } else if (attr.value.includes('[[') || attr.value.includes('{{')) {
            node.__tplAttrs = node.__tplAttrs || [];
            node.__tplAttrs.push({ name: attr.name, raw: attr.value, scope });
          }
        }
      }
    }
  }
  __renderBindings() {
    if (!this.shadowRoot) return;
    // Process dom-if and dom-repeat templates first
    this.shadowRoot.querySelectorAll('template').forEach(tpl => {
      const isAttr = tpl.getAttribute('is');
      const scope = tpl.__scope || {};
      if (isAttr === 'dom-if') {
        const condExpr = (tpl.getAttribute('if') || '').replace(/^\[\[|\]\]$|\{\{|\}\}$/g, '');
        const show = Boolean(evalExpr(this, scope, condExpr));
        if (!tpl.__container) {
          tpl.__container = document.createElement('div');
          tpl.__container.style.display = 'contents';
          tpl.parentNode.insertBefore(tpl.__container, tpl.nextSibling);
        }
        if (show && !tpl.__rendered) {
          tpl.__rendered = true;
          tpl.__container.innerHTML = '';
          const frag = tpl.content.cloneNode(true);
          this.__bindTree(frag, scope);
          tpl.__container.appendChild(frag);
        } else if (!show && tpl.__rendered) {
          tpl.__rendered = false;
          tpl.__container.innerHTML = '';
        }
      } else if (isAttr === 'dom-repeat') {
        const itemsExpr = (tpl.getAttribute('items') || '').replace(/^\[\[|\]\]$|\{\{|\}\}$/g, '');
        const items = evalExpr(this, scope, itemsExpr);
        if (!tpl.__container) {
          tpl.__container = document.createElement('div');
          tpl.__container.style.display = 'contents';
          tpl.parentNode.insertBefore(tpl.__container, tpl.nextSibling);
        }
        tpl.__container.innerHTML = '';
        if (Array.isArray(items)) {
          items.forEach((item, index) => {
            const frag = tpl.content.cloneNode(true);
            this.__bindTree(frag, { item, index });
            tpl.__container.appendChild(frag);
          });
        }
      }
    });
    // Update bound text & attributes
    const walker = document.createTreeWalker(this.shadowRoot, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
      const n = walker.currentNode;
      if (n.nodeType === Node.TEXT_NODE && n.__tplText) {
        n.nodeValue = interpolate(this, n.__scope || {}, n.__tplText);
      } else if (n.nodeType === Node.ELEMENT_NODE && n.__tplAttrs) {
        for (const a of n.__tplAttrs) {
          const single = a.raw.match(/^(\[\[|\{\{)([^\]\}]+)(\]\]|\}\})$/);
          const val = single ? evalExpr(this, a.scope || {}, single[2]) : interpolate(this, a.scope || {}, a.raw);
          const cleanName = a.name.endsWith('$') ? a.name.slice(0, -1) : a.name;
          if (cleanName === 'hidden' || cleanName === 'disabled' || cleanName === 'checked') {
            if (val) n.setAttribute(cleanName, ''); else n.removeAttribute(cleanName);
            n[cleanName] = Boolean(val);
          } else {
            const propName = cleanName.replace(/-([a-z])/g, (_, c) => c.toUpperCase());
            if (propName in n && typeof n[propName] !== 'function') n[propName] = val;
            if (val !== undefined && val !== null) n.setAttribute(cleanName, String(val));
          }
        }
      }
    }
  }
}
"""

    private const val IRON_A11Y_SHIM = """
export const IronA11yAnnouncer = {
  requestAvailability() { return { announce() {} }; }
};
"""

    private const val GENERIC_POLYMER_COMPONENT = """
import { PolymerElement } from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export class IronCollapseElement extends PolymerElement {}
export class IronIconElement extends PolymerElement {}
export class IronSelectorElement extends PolymerElement {}
export class PaperRippleElement extends PolymerElement {}
export class PaperSpinnerLiteElement extends PolymerElement {}
export class PaperTooltipElement extends PolymerElement {}
if (!customElements.get('iron-collapse')) customElements.define('iron-collapse', IronCollapseElement);
if (!customElements.get('iron-icon')) customElements.define('iron-icon', IronIconElement);
if (!customElements.get('iron-selector')) customElements.define('iron-selector', IronSelectorElement);
if (!customElements.get('paper-ripple')) customElements.define('paper-ripple', PaperRippleElement);
if (!customElements.get('paper-spinner-lite')) customElements.define('paper-spinner-lite', PaperSpinnerLiteElement);
if (!customElements.get('paper-tooltip')) customElements.define('paper-tooltip', PaperTooltipElement);
"""

    private const val CR_SHIM = """
export const isChromeOS = false;
export const isMac = false;
export function addWebUIListener(eventName, callback) {
  window.__kiwiWebUIListeners = window.__kiwiWebUIListeners || {};
  (window.__kiwiWebUIListeners[eventName] = window.__kiwiWebUIListeners[eventName] || []).push(callback);
  return { eventName, callback };
}
export function removeWebUIListener() {}
export function sendWithPromise() { return Promise.resolve({}); }
export function addSingletonGetter(ctor) {
  ctor.getInstance = function() { return ctor.instance_ || (ctor.instance_ = new ctor()); };
}
"""

    private const val ASSERT_SHIM = """
export function assert(cond, msg) { if (!cond) console.warn('assert:', msg); return cond; }
export function assertNotReached(msg) { console.warn('assertNotReached:', msg); }
"""

    private const val LOAD_TIME_DATA_SHIM = """
export const loadTimeData = {
  data_: {
    inDevMode: true,
    showActivityLog: true,
    enableEnhancedSiteControls: false,
    isManaged: false,
    loadTimeClasses: 'in-dev-mode',
  },
  getValue(id) { return this.data_[id]; },
  getString(id) { return String(this.data_[id] ?? id); },
  getStringF(id, ...args) { return String(this.data_[id] ?? id) + ' ' + args.join(' '); },
  getBoolean(id) { return Boolean(this.data_[id]); },
  valueExists(id) { return id in this.data_; },
  overrideValues(v) { Object.assign(this.data_, v); }
};
"""

    private const val I18N_MIXIN_SHIM = """
export const I18nMixin = (superClass) => class extends superClass {
  i18n(id, ...args) { return args.length ? id + ' ' + args.join(' ') : id; }
  i18nAdvanced(id) { return id; }
};
"""

    private const val WEBUI_LISTENER_MIXIN_SHIM = """
import { addWebUIListener, removeWebUIListener } from 'https://kiwi-extensions.local/resources/js/cr.m.js';
export const WebUIListenerMixin = (superClass) => class extends superClass {
  addWebUIListener(eventName, cb) { return addWebUIListener(eventName, cb); }
  removeWebUIListener(l) { removeWebUIListener(l); }
};
"""

    private const val UTIL_SHIM = """
export function $(id) { return document.getElementById(id); }
export function getDeepActiveElement() { return document.activeElement; }
export function isRTL() { return document.documentElement.dir === 'rtl'; }
export function hasKeyModifiers(e) { return !!(e.ctrlKey || e.altKey || e.metaKey || e.shiftKey); }
export function listenOnce(target, eventNames, callback) {
  const names = Array.isArray(eventNames) ? eventNames : [eventNames];
  const handler = (e) => {
    names.forEach(n => target.removeEventListener(n, handler));
    callback(e);
  };
  names.forEach(n => target.addEventListener(n, handler));
}
"""

    private const val ICON_SHIM = """
export function getImage(url) { return url ? `url("${'$'}{url}")` : ''; }
export function getFaviconForPageURL() { return ''; }
"""

    private const val EVENT_TRACKER_SHIM = """
export class EventTracker {
  constructor() { this.listeners_ = []; }
  add(target, type, listener, useCapture) {
    target.addEventListener(type, listener, useCapture);
    this.listeners_.push({ target, type, listener, useCapture });
  }
  removeAll() {
    for (const l of this.listeners_) l.target.removeEventListener(l.type, l.listener, l.useCapture);
    this.listeners_ = [];
  }
}
"""

    private const val DRAG_WRAPPER_SHIM = """
export class DragWrapperDelegate {}
export class DragWrapper {
  constructor(target, delegate) { this.target_ = target; this.delegate_ = delegate; }
}
"""

    private const val FOCUS_OUTLINE_SHIM = """
export class FocusOutlineManager {
  static forDocument() { return new FocusOutlineManager(); }
  updateVisibility() {}
}
"""

    private const val CONTAINER_SHADOW_MIXIN_SHIM = """
export const CrContainerShadowMixin = (superClass) => class extends superClass {
  enableShadowBehavior() {}
};
"""

    private const val TOAST_MANAGER_SHIM = """
const inst = { show() {}, hide() {}, showForStringPieces() {} };
export function getToastManager() { return inst; }
"""

    private const val CR_TOOLTIP_ICON_SHIM = """
import { PolymerElement } from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export class CrTooltipIconElement extends PolymerElement {}
if (!customElements.get('cr-tooltip-icon')) customElements.define('cr-tooltip-icon', CrTooltipIconElement);
"""

    private const val GENERIC_CR_ELEMENT_SHIM = """
import { PolymerElement, html } from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export class CrButtonElement extends PolymerElement {
  static get template() {
    return html`<style>:host{display:inline-flex;align-items:center;padding:6px 14px;border:1px solid #dadce0;border-radius:6px;background:#fff;color:#1a73e8;font-size:13px;font-weight:500;cursor:pointer;margin:4px;}</style><slot></slot>`;
  }
}
export class CrCheckboxElement extends PolymerElement {
  static get properties() { return { checked: { type: Boolean, value: false } }; }
  static get template() {
    return html`<label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;"><input type="checkbox" checked="{{checked}}"><slot></slot></label>`;
  }
}
export class CrDialogElement extends PolymerElement {
  static get template() {
    return html`<style>:host{display:none;position:fixed;inset:0;background:rgba(0,0,0,0.45);z-index:100;align-items:center;justify-content:center;padding:16px;}:host([open]){display:flex;}</style><div style="background:#fff;border-radius:12px;padding:16px;max-width:480px;width:100%;box-shadow:0 8px 24px rgba(0,0,0,0.2);"><slot name="title"></slot><slot name="body"></slot><slot name="button-container"></slot><slot></slot></div>`;
  }
  showModal() { this.setAttribute('open', ''); this.style.display = 'flex'; }
  close() { this.removeAttribute('open'); this.style.display = 'none'; }
  cancel() { this.close(); }
  get open() { return this.hasAttribute('open'); }
}
export class CrDrawerElement extends PolymerElement {
  static get template() {
    return html`<style>:host{display:none;position:fixed;top:0;left:0;bottom:0;width:260px;background:#fff;z-index:90;box-shadow:2px 0 12px rgba(0,0,0,0.2);padding:12px;}:host([open]){display:block;}</style><slot name="body"></slot><slot></slot>`;
  }
  openDrawer() { this.setAttribute('open', ''); this.style.display = 'block'; }
  close() { this.removeAttribute('open'); this.style.display = 'none'; }
  toggle() { if (this.open) this.close(); else this.openDrawer(); }
  get open() { return this.hasAttribute('open'); }
}
export class CrInputElement extends PolymerElement {
  static get properties() { return { value: { type: String, value: '' } }; }
  focusInput() {}
}
export class CrToggleElement extends PolymerElement {
  static get properties() { return { checked: { type: Boolean, value: false } }; }
  static get template() {
    return html`<input type="checkbox" checked="{{checked}}" style="width:36px;height:20px;cursor:pointer;">`;
  }
  connectedCallback() {
    super.connectedCallback();
    this.addEventListener('click', () => {
      this.checked = !this.checked;
      this.fire('change', this.checked);
    });
  }
}
export class CrToolbarElement extends PolymerElement {
  static get properties() { return { pageName: { type: String, value: 'Extensions' } }; }
  static get template() {
    return html`<style>:host{display:flex;align-items:center;justify-content:space-between;padding:12px 16px;background:#fff;border-bottom:1px solid #e0e0e0;}</style><strong style="font-size:18px;">[[pageName]]</strong><div style="display:flex;align-items:center;gap:8px;"><slot></slot></div>`;
  }
  getSearchField() { return { getValue: () => '', setValue: () => {} }; }
}
export class CrViewManagerElement extends PolymerElement {
  switchView(viewId) {
    Array.from(this.children).forEach(ch => {
      ch.style.display = (!viewId || ch.id === viewId) ? 'block' : 'none';
    });
  }
}
export class CrActionMenuElement extends PolymerElement { showAt() {} close() {} }
export class CrLazyRenderElement extends PolymerElement { get() { return document.createElement('div'); } }
export class CrIconButtonElement extends PolymerElement {}
export class CrLinkRowElement extends PolymerElement {}
export class CrExpandButtonElement extends PolymerElement {}
export class CrRadioButtonElement extends PolymerElement {}
export class CrRadioGroupElement extends PolymerElement {}
export class ManagedFootnoteElement extends PolymerElement {}

const defs = [
  ['cr-button', CrButtonElement],
  ['cr-checkbox', CrCheckboxElement],
  ['cr-dialog', CrDialogElement],
  ['cr-drawer', CrDrawerElement],
  ['cr-input', CrInputElement],
  ['cr-toggle', CrToggleElement],
  ['cr-toolbar', CrToolbarElement],
  ['cr-view-manager', CrViewManagerElement],
  ['cr-action-menu', CrActionMenuElement],
  ['cr-lazy-render', CrLazyRenderElement],
  ['cr-icon-button', CrIconButtonElement],
  ['cr-link-row', CrLinkRowElement],
  ['cr-expand-button', CrExpandButtonElement],
  ['cr-radio-button', CrRadioButtonElement],
  ['cr-radio-group', CrRadioGroupElement],
  ['managed-footnote', ManagedFootnoteElement],
];
for (const [tag, cls] of defs) {
  if (!customElements.get(tag)) customElements.define(tag, cls);
}
"""
}
