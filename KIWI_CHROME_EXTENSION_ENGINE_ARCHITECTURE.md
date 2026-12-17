# Swift Browser: Kiwi-Style Isolated Chrome Extension Engine & Full Real API Architecture

> **Authoritative Blueprint & Implementation Reference** for Swift Browser's multi-module Android architecture (`com.swift.browser`), isolated native C++ V8 Service Worker runtime (`:v8worker`), C/C++17 extension core (`libswift_extension_core.so`), Rust DNR/AdBlock accelerator (`libadblock_rust_jni.so`), and real end-to-end **VPN, AdBlocker, and Chrome Extension MV2/MV3 API parity**.

---

## 1. Multi-Process Isolation Architecture (Kiwi / Chromium Parity)

Just like **Kiwi Browser (Chromium)** separates browser UI/OS concerns from extension execution, Swift Browser enforces strict **3-tier process & native library isolation**:

```text
┌──────────────────────────────────────────────────────────────────────────────┐
│  TIER 1: MAIN BROWSER PROCESS (`com.swift.browser`)                          │
│  ──────────────────────────────────────────────────────────────────────────  │
│  • UI & Navigation: `app`, `browser-engine`, `tab-engine`, `ui-core`         │
│  • Browser Core Services (Singletons wired via `BrowserCoreServices`):       │
│      - `bookmark-engine`     -> `chrome.bookmarks`                           │
│      - `history-engine`      -> `chrome.history`, `chrome.topSites`          │
│      - `download-engine`     -> `chrome.downloads`                           │
│      - `cookie-engine`       -> `chrome.cookies`, `chrome.browsingData`      │
│      - `notification-engine` -> `chrome.notifications`                       │
│      - `vpn-engine`          -> `chrome.proxy` coordination & WebRTC guard   │
│      - `privacy-shield-engine` + `adblock-rust-engine` (`libadblock_rust_jni.so`)
│      - `developer-tools-engine` -> `chrome.debugger` (CDP), `chrome.devtools`│
│      - `permission-engine`   -> `chrome.permissions`, `chrome.contentSettings`
│  • Native Extension Core (`libswift_extension_core.so`, C/C++17):            │
│      - `kiwi_crx_stream_parser.c`        (CRX2/CRX3/ZIP streaming unpacker)  │
│      - `kiwi_url_pattern_matcher.cpp`    (Chrome MatchPattern evaluator)     │
│      - `kiwi_script_injection_engine.cpp`(run_at / frame / world matcher)    │
│      - `kiwi_dnr_matcher.cpp`            (MV3 Declarative Net Request engine)│
│      - `kiwi_proxy_pac_engine.cpp`       (PAC JS/rule parser & bypass matcher)
│      - `kiwi_extension_service_core.cpp` (Atomic enable/disable/remove state)│
│      - `isolated_world_manager.cpp` + `main_world_executor.cpp`              │
└───────────────────────────────┬──────────────────────┬───────────────────────┘
                                │ Binder AIDL IPC      │ WebView + ProxyController
                                ▼                      ▼
┌─────────────────────────────────────────┐ ┌──────────────────────────────────┐
│ TIER 2: ISOLATED `:v8worker` PROCESS    │ │ TIER 3: EXTENSION & WEB SURFACES │
│ (`liborion_v8_runtime.so`, C++17 + V8)  │ │ (AndroidX WebView + ProxyCtrl)   │
│ ─────────────────────────────────────── │ │ ──────────────────────────────── │
│ • `v8_runtime.cpp` / `v8_isolate_mgr`   │ │ • Web Tabs:                      │
│   Real V8 14.9 isolate per extension    │ │   - `WebResourceInterception`    │
│ • `kiwi_os_signal_guard.c`              │ │   - `WebViewExtensionWorldBridge`│
│   Safe native fault guard (no SIGSEGV   │ │   - `onReceivedHttpAuthRequest`  │
│   hijack of ART GC/null barriers)       │ │     -> `webRequest.onAuthRequired`
│ • `kiwi_permission_gate.cpp`            │ │   - `ProxyController` overrides  │
│   Two-Gate C++ API & Host permission    │ │ • Extension Popups & Options:    │
│   check BEFORE crossing Binder IPC      │ │   - Synthetic HTTPS origin       │
│ • `kiwi_extension_api_dispatcher.cpp`   │ │   - Full `chrome.*` & `browser.*`
│   Native C++ fast-paths (`runtime.*`,   │ │     parity with Service Worker   │
│   `i18n.*`, `extension.*`, `system.*`)  │ │ • Offscreen Documents (MV3):     │
│ • `V8WorkerBootstrap.kt`                │ │   - Hidden synthetic-origin      │
│   Full Chrome MV3 + Web Platform APIs   │ │     WebView for DOM/Audio/Canvas │
└─────────────────────────────────────────┘ └──────────────────────────────────┘
```

---

## 2. Critical Root Causes Identified & Resolved

Our live codebase audit pinpointed **6 concrete backend bugs** that previously prevented VPN extensions (Urban VPN, Browsec, VeePN, TouchVPN, Proton VPN, Windscribe, SetupVPN) and AdBlockers from working end-to-end:

| # | Root Cause Discovered | Impact on Extensions | Fix Applied |
|---|---|---|---|
| **1** | **`V8ServiceWorkerBackend.kt:1083`** hard-blocked every Service Worker `fetch(url)` unless `host_permissions` matched the URL | VPN extensions (e.g. `permissions: ["proxy", "webRequest", "webRequestAuthProvider"]` without their API host in `host_permissions`) could **never fetch server lists, tokens, or PAC configs**! | Implemented real Chrome Service Worker `fetch()` semantics: enabled extensions can always `fetch` `http(s)` endpoints (standard CORS applies; `host_permissions` unlocks CORS bypass & credentialed cross-origin requests), plus optional proxy/auth-aware transport. |
| **2** | **`ExtensionEngineImpl.kt` Popup/Options bootstrap** completely omitted `chrome.proxy`, `chrome.contentSettings`, `chrome.system.display`, `chrome.fontSettings`, and had broken `chrome.privacy` paths (`privacy.network.get` instead of `privacy.network.networkPredictionEnabled.get`) | Opening ANY VPN extension popup crashed on `chrome.proxy.settings.get` (`TypeError: Cannot read properties of undefined`) and failed to set WebRTC leak protection (`privacy.network.webRTCIPHandlingPolicy`). | Exposed full identical `chrome.proxy`, `chrome.privacy` (all 17 ChromeSettings with `.get/.set/.clear/.onChange`), `chrome.contentSettings`, `chrome.fontSettings`, `chrome.system.display`, and `webRequest.onAuthRequired` async resolution in **both** Popup/Options pages AND `:v8worker` Service Workers. |
| **3** | **`ExtensionProxyAdapter.kt`** was instantiated per-router (5 unshared instances!), parsed PAC scripts with a single naive regex, ignored `pacScript.url`, ignored multi-hop proxy chains, ignored PAC `DIRECT` bypass rules, never emitted `proxy.settings.onChange`, and lost active proxy port/credentials | Real VPN PAC scripts using JS variables, `shExpMatch`, `dnsDomainIs`, `isInNet`, `isPlainHostName`, multi-hop fallback (`HTTPS a:443; PROXY b:8080; DIRECT`), and `pacScript.url` failed or deadlocked the VPN's own control-plane API. | Promoted `proxyAdapter` to a **single shared singleton** in `ExtensionEngineImpl` wired into `RuntimeBridge`, `ExtensionJsBridgeRouter`, `V8ServiceWorkerBackend`, and `BrowserWebViewController`; added native C++ `kiwi_proxy_pac_engine.cpp` + Kotlin PAC evaluator supporting dynamic JS `FindProxyForURL`, `pacScript.url` download, scheme-scoped `ProxyConfig` (`MATCH_HTTP`/`MATCH_HTTPS`), multi-hop fallback chains, PAC `DIRECT` bypass extraction, embedded credential fallback, and live `proxy.settings.onChange` events. |
| **4** | **`BrowserWebViewController.kt:427`** passed `port = 0` to `handleHttpAuthRequest`, and `ExtensionEngineImpl.handleHttpAuthRequest` didn't resolve the active proxy's real host/port or embedded credentials | Android's `WebViewClient.onReceivedHttpAuthRequest(view, handler, host, realm)` omits the port. VPN `onAuthRequired` handlers checking `details.isProxy && details.challenger.host === server && details.challenger.port === 443` rejected the challenge! | Added `ExtensionProxyAdapter.resolveProxyChallenge(host, port)` to parse `host:port`, match active proxy rules to inject the **exact active proxy port & `isProxy = true`**, support embedded proxy credentials as fallback, and dispatch `webRequest.onAuthRequired` to Service Workers AND MV2/Extension pages. |
| **5** | **`ExtensionJsBridgeRouter.kt:291-297`** (`tabs.sendMessage`) passed `callbackId = null` and returned `null` immediately | Popups & Service Workers calling `await chrome.tabs.sendMessage(tabId, msg)` never received the content script's `sendResponse(...)` reply! | Wired real request/response correlation via `MessageBus` (`suspendCancellableCoroutine` with timeout) so `tabs.sendMessage` returns the content script's actual response payload. |
| **6** | **Missing Web Platform `WebSocket` + C++ native fast-paths & `system.display` / `fontSettings`** | Modern VPN/AdBlock/Productivity extensions opening control WebSockets or querying display metrics / font settings hit missing globals or `UnsupportedOperationException`. | Added OkHttp-backed `WebSocket` bridge in `V8WorkerBootstrap.kt` + `V8ServiceWorkerBackend.kt`, real Android `DisplayMetrics` `chrome.system.display`, real WebView/Android `chrome.fontSettings`, and expanded C++ `KiwiExtensionApiDispatcher` & `KiwiPermissionGate`. |

---

## 3. End-to-End VPN Extension Flow (Kiwi Parity)

```text
[User clicks "Connect US" in VPN Popup or MV3 Service Worker]
       │
       ▼
1. Service Worker / Popup calls `fetch("https://api.vpn.com/v1/nodes")`
   └─► `V8ServiceWorkerBackend` executes via OkHttp (NOT blocked by missing host_permissions)
   └─► Returns server host, port (443/8443/8080), PAC script or fixed_servers, and auth token
       │
       ▼
2. Extension sets WebRTC Leak Protection:
   `chrome.privacy.network.webRTCIPHandlingPolicy.set({ value: "disable_non_proxied_udp" })`
   └─► `ExtensionPrivacyAdapter` persists policy, emits `onChange`, and notifies `WebRtcRuntimeManager`
       │
       ▼
3. Extension activates Proxy Tunnel:
   `chrome.proxy.settings.set({ value: { mode: "pac_script" | "fixed_servers", ... } })`
   └─► Shared `ExtensionProxyAdapter` singleton:
       • Downloads `pacScript.url` if provided (with timeout & size cap)
       • Evaluates `pacScript.data` via C++ `kiwi_proxy_pac_engine` + JS PAC evaluator
         (`FindProxyForURL`, `shExpMatch`, `dnsDomainIs`, `isInNet`, `isPlainHostName`, vars/arrays)
       • Extracts ALL proxy hops (`HTTPS`, `PROXY`, `SOCKS5`, `SOCKS4`, `DIRECT`)
       • Extracts PAC `DIRECT` bypass hosts + `bypassList` + local/extension origins
       • Extracts any embedded `username`/`password` from proxy URLs/rules
       • Applies `androidx.webkit.ProxyController.setProxyOverride(...)` (scheme-scoped + multi-hop)
       • Broadcasts `chrome.proxy.settings.onChange`
       • Updates `ExtensionProxyState` observable by browser UI & `vpn-engine`
       │
       ▼
4. User navigates in WebView -> Proxy returns `HTTP 407 Proxy Authentication Required`:
   └─► `BrowserWebViewController.onReceivedHttpAuthRequest(view, handler, host, realm)`
   └─► `ExtensionEngineImpl.handleHttpAuthRequest(...)`
       • `proxyAdapter.resolveProxyChallenge(host, port)` fills exact `host`, `port`, `isProxy = true`
       • Dispatches `chrome.webRequest.onAuthRequired` (waking MV3 `:v8worker` if idle)
       • Supports BOTH synchronous return `{ authCredentials }` AND `asyncBlocking` `callback({ authCredentials })`
       • Falls back to embedded proxy credentials if `onAuthRequired` returns unhandled
       • Calls `handler.proceed(username, password)` on WebView main thread -> Tunnel Connected!
       │
       ▼
5. User disconnects VPN or disables/uninstalls extension:
   └─► `chrome.proxy.settings.clear({})` OR `ExtensionEngineImpl.toggleExtension(false)` / `uninstallExtension`
   └─► `proxyAdapter.clearSettingsIfOwnedBy(extId)` clears `ProxyController`, clears active credentials,
       emits `proxy.settings.onChange`, and restores direct internet immediately.
```

---

## 4. End-to-End AdBlocker Architecture (Pie Adblock, uBlock Origin Lite, AdGuard MV3)

1. **Static + Dynamic + Session DNR Rulesets (`chrome.declarativeNetRequest`)**:
   - Parsed by `ExtensionDnrAdapter` + `ExtensionDnrRuleStore`, compiled into both C++ `kiwi_dnr_matcher.cpp` and Rust `adblock-rust-engine` (`ExtensionRustDnrAccelerator` guarded by `ReentrantReadWriteLock` so concurrent updates never crash native memory).
2. **Request Interception (`WebResourceInterceptionCoordinator` + `V8ServiceWorkerBackend`)**:
   - Every WebView `shouldInterceptRequest` and Service Worker `fetch` evaluates DNR rules (`block`, `redirect`, `upgradeScheme`, `modifyHeaders`, `allow`, `allowAllRequests`) and emits `declarativeNetRequest.onRuleMatchedDebug` + `webRequest.*` lifecycle events.
3. **Cosmetic Filtering & Scriptlets (`WebViewExtensionWorldBridge` + `chrome.scripting` + `chrome.userScripts`)**:
   - Content scripts and dynamic `scripting.registerContentScripts` / `executeScript` / `insertCSS` / `removeCSS` execute in real AndroidX WebView isolated worlds (`ISOLATED` / `USER_SCRIPT` / `MAIN`) matched by C++ `kiwi_script_injection_engine.cpp` and `kiwi_url_pattern_matcher.cpp`.
4. **Offscreen DOM / Audio / Filter Parsing (`chrome.offscreen`)**:
   - Backed by real hidden synthetic-origin WebView (`ExtensionOffscreenAdapter`) with full `RuntimeBridge` + `WebMessageListener` messaging back to `:v8worker`.

---

## 5. Complete Chrome Extension API Parity Matrix

| Chrome Namespace | `:v8worker` (SW) | Popup / Options | C++ Gate / Fast-Path | Kotlin / Browser Module Backend |
|---|---|---|---|---|
| `chrome.runtime` | Full | Full | `KiwiExtensionApiDispatcher` (`id`, `getURL`, `getManifest`, `getPlatformInfo`) | `ExtensionJsBridgeRouter`, `MessageBus`, `PortManager`, `ServiceWorkerRegistry` |
| `chrome.extension` | Full | Full | `KiwiExtensionApiDispatcher` (`isAllowedIncognitoAccess`, `isAllowedFileSchemeAccess`) | `ExtensionPermissionAdapter` |
| `chrome.proxy` | Full | Full | `KiwiPermissionGate` (`proxy`) + `kiwi_proxy_pac_engine.cpp` | Shared `ExtensionProxyAdapter` + `ProxyController` + `vpn-engine` coordination |
| `chrome.privacy` | Full | Full | `KiwiPermissionGate` (`privacy`) | `ExtensionPrivacyAdapter` + `WebRtcRuntimeManager` + `CookieManager` |
| `chrome.webRequest` | Full | Full | `KiwiPermissionGate` (`webRequest*`) | `ExtensionWebRequestAdapter` + `WebResourceInterceptionCoordinator` + `onAuthRequired` |
| `chrome.declarativeNetRequest` | Full | Full | `KiwiPermissionGate` + `kiwi_dnr_matcher.cpp` | `ExtensionDnrAdapter` + Rust `ExtensionRustDnrAccelerator` (`adblock-rust-engine`) |
| `chrome.storage` | Full (`local/sync/session/managed`) | Full | `KiwiPermissionGate` (`storage`) | `StorageManager` + `ExtensionStorageSyncJournal` + `StorageSyncTransport` |
| `chrome.tabs` | Full (incl. `sendMessage` reply!) | Full | `KiwiPermissionGate` | `ExtensionTabsAdapter` + `tab-engine` + `MessageBus` |
| `chrome.windows` | Full | Full | `KiwiPermissionGate` | `ExtensionWindowsAdapter` + `tab-engine` |
| `chrome.tabGroups` | Full | Full | `KiwiPermissionGate` (`tabGroups`) | `ExtensionTabGroupsAdapter` + `tab-engine` |
| `chrome.sessions` | Full | Full | `KiwiPermissionGate` (`sessions`) | `ExtensionSessionsAdapter` + `ExtensionSessionJournal` |
| `chrome.scripting` | Full | Full | `KiwiPermissionGate` (`scripting`) + `kiwi_script_injection_engine.cpp` | `ExtensionScriptingAdapter` + `WebViewExtensionWorldBridge` |
| `chrome.userScripts` | Full | Full | `KiwiPermissionGate` (`userScripts`) | `ExtensionUserScriptsAdapter` + `WebViewUserScriptWorldBridge` |
| `chrome.offscreen` | Full | Full | `KiwiPermissionGate` (`offscreen`) | `ExtensionOffscreenAdapter` (real hidden synthetic-origin WebView) |
| `chrome.cookies` | Full | Full | `KiwiPermissionGate` (`cookies`) | `ExtensionCookieAdapter` + `cookie-engine` |
| `chrome.contentSettings` | Full | Full | `KiwiPermissionGate` (`contentSettings`) | `ExtensionContentSettingsAdapter` (live WebView enforcement) |
| `chrome.browsingData` | Full | Full | `KiwiPermissionGate` (`browsingData`) | `ExtensionBrowsingDataAdapter` (`history`, `bookmarks`, `downloads`, `cookies`, `WebStorage`) |
| `chrome.bookmarks` | Full | Full | `KiwiPermissionGate` (`bookmarks`) | `ExtensionBookmarksAdapter` + `bookmark-engine` |
| `chrome.history` | Full | Full | `KiwiPermissionGate` (`history`) | `ExtensionHistoryAdapter` + `history-engine` |
| `chrome.downloads` | Full | Full | `KiwiPermissionGate` (`downloads`) | `ExtensionDownloadsAdapter` + `download-engine` |
| `chrome.alarms` | Full | Full | `KiwiPermissionGate` (`alarms`) | `ExtensionAlarmsAdapter` + `ServiceWorkerEventDispatcher` |
| `chrome.action` / `browserAction` / `pageAction` | Full | Full | Always allowed | `ExtensionActionAdapter` + `ExtensionEngineApi` |
| `chrome.contextMenus` | Full | Full | `KiwiPermissionGate` (`contextMenus`) | `ExtensionContextMenusAdapter` |
| `chrome.commands` | Full | Full | `KiwiPermissionGate` (`commands`) | `ExtensionCommandsAdapter` |
| `chrome.omnibox` | Full | Full | `KiwiPermissionGate` (`omnibox`) | `ExtensionOmniboxAdapter` |
| `chrome.sidePanel` | Full | Full | `KiwiPermissionGate` (`sidePanel`) | `ExtensionSidePanelAdapter` |
| `chrome.notifications` | Full | Full | `KiwiPermissionGate` (`notifications`) | `ExtensionNotificationsAdapter` + `notification-engine` |
| `chrome.identity` | Full | Full | `KiwiPermissionGate` (`identity`) | `ExtensionIdentityAdapter` (real OAuth2 + `.chromiumapp.org` redirect capture) |
| `chrome.permissions` | Full | Full | Always allowed (live sync to C++ gate) | `ExtensionPermissionAdapter` + interactive Material 3 approval dialog |
| `chrome.management` | Full | Full | `KiwiPermissionGate` (`management`) | `ExtensionManagementAdapter` + `ExtensionRegistry` |
| `chrome.i18n` | Full | Full | `KiwiExtensionApiDispatcher` (`getUILanguage`, `getMessage`) | `ExtensionI18nAdapter` + `ExtensionLocaleResolver` |
| `chrome.webNavigation` | Full | Full | `KiwiPermissionGate` (`webNavigation`) | `ExtensionWebNavigationAdapter` + `WebNavigationStateMachine` |
| `chrome.idle` | Full | Full | `KiwiPermissionGate` (`idle`) | `ExtensionIdleAdapter` |
| `chrome.power` | Full | Full | `KiwiPermissionGate` (`power`) | `ExtensionPowerAdapter` (Android `PowerManager.WakeLock`) |
| `chrome.tts` | Full | Full | `KiwiPermissionGate` (`tts`) | `ExtensionTtsAdapter` (Android `TextToSpeech`) |
| `chrome.search` | Full | Full | `KiwiPermissionGate` (`search`) | `ExtensionSearchAdapter` |
| `chrome.topSites` | Full | Full | `KiwiPermissionGate` (`topSites`) | `ExtensionTopSitesAdapter` + `history-engine` |
| `chrome.system.{cpu,memory,storage,display}` | Full | Full | `KiwiPermissionGate` (`system.*`) | `ExtensionSystemAdapter` (Android `ActivityManager`, `StatFs`, `DisplayMetrics`) |
| `chrome.fontSettings` | Full | Full | `KiwiPermissionGate` (`fontSettings`) | `ExtensionFontSettingsAdapter` (Android/WebView font family & size settings) |
| `chrome.debugger` | Full | Full | `KiwiPermissionGate` (`debugger`) | `ChromeDebuggerAdapter` (real Chromium CDP WebSocket transport) |
| `chrome.devtools` | Bridge | Full | `KiwiPermissionGate` | `ExtensionDevToolsAdapter` + `developer-tools-engine` |
| `chrome.desktopCapture` | Full | Full | `KiwiPermissionGate` (`desktopCapture`) | `ExtensionDesktopCaptureAdapter` |
| Web Platform (`fetch`, `WebSocket`, `crypto.subtle`, `IndexedDB`, `Cache`, `URL`, `Streams`, `Blob`, `FormData`, `AbortController`, `BroadcastChannel`, `structuredClone`) | Full | Native WebView | `V8WorkerBootstrap.kt` + OkHttp WebSocket/HTTP transport | `V8ServiceWorkerBackend` |
| `globalThis.browser` alias | Full | Full | Aliased to `chrome` | WebExtension Promise parity |

---

## 6. Android OS Boundaries & How Kiwi/Swift Handles Them

1. **System-wide Proxy vs WebView Proxy**: Android does not allow unprivileged apps to mutate OS-global Wi-Fi proxy settings without `VpnService`. Like Kiwi Browser, Swift Browser uses **AndroidX WebView `ProxyController.setProxyOverride`** for all browser WebView traffic (supporting `HTTP`, `HTTPS`, `SOCKS`, multi-hop fallback chains, scheme-scoped rules, and bypass lists) AND wires **`onReceivedHttpAuthRequest` -> `chrome.webRequest.onAuthRequired`** for authenticated VPN proxies, while coordinating with Swift Browser's built-in `vpn-engine` (`SwiftVpnService`).
2. **JavaScript PAC Evaluation**: AndroidX `ProxyController` accepts rule lists + bypass rules rather than raw PAC JS. Swift Browser evaluates the extension's PAC script via native C++ (`kiwi_proxy_pac_engine.cpp`) and Kotlin's JS PAC evaluator (resolving dynamic variables, `FindProxyForURL`, `shExpMatch`, `dnsDomainIs`, `isInNet`, `isPlainHostName`, multi-hop proxy chains, and `DIRECT` bypass hosts) and translates the resolved chain + bypass list directly into `ProxyConfig`.
3. **Extension Isolation**: MV3 Service Workers execute **strictly inside the isolated `:v8worker` native C++ V8 process** — never in the main browser process and never falling back to WebView — so a buggy extension script can never freeze or crash browser tabs.
