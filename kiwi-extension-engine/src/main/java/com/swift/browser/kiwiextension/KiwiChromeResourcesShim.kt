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
        path.endsWith("md_colors.css") -> ":root { --md-background-color: #ffffff; --cr-primary-text-color: #202124; --cr-secondary-text-color: #5f6368; --google-blue-600: #1a73e8; }"
        else -> "body { font-family: system-ui, -apple-system, Roboto, sans-serif; margin: 0; background: #fff; color: #202124; }"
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
export class DomRepeatEvent extends CustomEvent {}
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
          set: (v) => { this.__props[k] = v; this.__renderBindings(); },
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
      if (tpl && tpl.content) {
        this.attachShadow({ mode: 'open' }).appendChild(tpl.content.cloneNode(true));
      }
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
    this.__renderBindings();
  }
  notifyPath() { this.__renderBindings(); }
  push(path, item) {
    const arr = this.get(path);
    if (Array.isArray(arr)) { arr.push(item); this.__renderBindings(); }
  }
  splice(path, idx, del, ...items) {
    const arr = this.get(path);
    if (Array.isArray(arr)) { arr.splice(idx, del, ...items); this.__renderBindings(); }
  }
  get(path) {
    return path.split('.').reduce((o, k) => (o ? o[k] : undefined), this);
  }
  fire(name, detail) {
    this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true }));
  }
  get $( ) {
    if (!this.shadowRoot) return {};
    const map = {};
    this.shadowRoot.querySelectorAll('[id]').forEach(el => { map[el.id] = el; });
    return map;
  }
  __renderBindings() {}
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
"""

    private const val CR_SHIM = """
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
    loadTimeClasses: '',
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
customElements.define('cr-tooltip-icon', CrTooltipIconElement);
"""

    private const val GENERIC_CR_ELEMENT_SHIM = """
import { PolymerElement } from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export class CrButtonElement extends PolymerElement {}
export class CrCheckboxElement extends PolymerElement {}
export class CrDialogElement extends PolymerElement { showModal() {} close() {} cancel() {} get open() { return false; } }
export class CrDrawerElement extends PolymerElement { openDrawer() {} close() {} toggle() {} }
export class CrInputElement extends PolymerElement { focusInput() {} }
export class CrToggleElement extends PolymerElement {}
export class CrToolbarElement extends PolymerElement { getSearchField() { return { getValue: () => '', setValue: () => {} }; } }
export class CrViewManagerElement extends PolymerElement { switchView() {} }
export class CrActionMenuElement extends PolymerElement { showAt() {} close() {} }
export class CrLazyRenderElement extends PolymerElement { get() { return document.createElement('div'); } }
export class ManagedFootnoteElement extends PolymerElement {}
"""
}
