# Kiwi-Style Extension Architecture Plan for SwiftBrowser

> **Goal**: Mirror **Kiwi Browser's (`kiwibrowser/src`, `kiwibrowser/src.next`)** Chromium extension isolation & streaming architecture inside **SwiftBrowser** (`WebView` for rendering/JS compilation + `extension-engine` + `extension-v8-runtime`), without rewriting the browser onto a full Chromium fork.

---

## 1. Kiwi Browser vs. SwiftBrowser Architecture Mapping

| Kiwi Browser (Chromium C++) | Responsibility | SwiftBrowser Target Component |
| :--- | :--- | :--- |
| **`ExtensionService`** (`chrome/browser/extensions/extension_service.*`) | Install, uninstall, enable/disable, permissions, manifest registry | `ExtensionEngineImpl` + `ExtensionRegistryImpl` |
| **`ExtensionProcessManager`** (`extensions/browser/process_manager.*`) | Run extension background workers/pages in **separate OS process(es)** isolated from tab renderers & browser UI | New `ExtensionHostService` (`android:process=":ext_host"`) + AIDL IPC hosting `V8Runtime` / `orion_extension_v8` |
| **`ExtensionURLLoaderFactory`** (`chrome-extension://`) | Stream extension assets (JS, CSS, HTML, WASM) directly from disk; never pack multi-MB scripts into single IPC strings | `shouldInterceptRequest` (`FileInputStream`) for `swift-extension://` + C++ disk-backed `ResolveModuleCallback` |
| **`ServiceWorkerTaskQueue`** | Queue events while worker is dormant, wake worker process, dispatch events sequentially | `ServiceWorkerWakeController` + `ServiceWorkerRegistry` |
| **`ScriptInjection`** (`extensions/browser/script_injection.*`) | Timing (`document_start`, `document_end`, `document_idle`), frame matching, isolated-world execution | `ContentScriptManager` (using `<script src="swift-extension://...">` for scripts `> 64 KB`) |

---

## 2. Phased Implementation Plan

### Phase 1: Clean Lifecycle & Immediate Disable Teardown (Like `ExtensionService`)
**Target Files**:
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionEngineImpl.kt` (`toggleExtension`)
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ContentScriptManager.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionDnrAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/BackgroundScriptManager.kt`

**Changes**:
1. In `ExtensionEngineImpl.toggleExtension(id, enabled = false)`:
   - Immediately stop MV3 worker (`serviceWorkerLifecycleManager.shutdownController.suspendWorker(id, notifyOnSuspend = false)` + `v8Backend.stopWorker(id)`).
   - Immediately stop MV2 background `WebView` (`backgroundScriptManager.unregisterExtension(id)`).
   - Track active `ScriptHandler` objects returned by `WebViewCompat.addDocumentStartJavaScript` per `(webViewId, extensionId)` and call `handler.remove()` on disable.
   - Purge `dnrAdapter` in-memory `decisionCache`, `matchedRulesHistory`, and unload static rulesets for `id`.
2. **Verification**: Enable a heavy ad-blocker extension, disable it, and verify CPU/memory drop immediately with zero lingering network or script hooks.

---

### Phase 2: Out-of-Process Extension Host (`android:process=":ext_host"`, Like `ExtensionProcessManager`)
**Target Files**:
- `app/src/main/AndroidManifest.xml`
- New AIDL contract in `extension-engine`: `IExtensionHostService.aidl`, `IExtensionHostCallback.aidl`
- New service: `ExtensionHostService.kt` (runs in `:ext_host`)
- `extension-engine/src/main/java/com/swift/browser/extensionengine/V8ServiceWorkerBackend.kt`
- `extension-v8-runtime/src/main/cpp/v8_isolate_manager.cpp`, `v8_context.cpp`, `v8_jni.cpp`

**Changes**:
1. **Declare `:ext_host` Process**:
   - Register `ExtensionHostService` in `AndroidManifest.xml` with `android:exported="false"` and `android:process=":ext_host"`.
   - Move `V8Runtime` / `libNativeScript.so` initialization exclusively into `:ext_host` so the main browser UI process never loads V8 isolates.
2. **AIDL Bridge & Crash Quarantine**:
   - Main process (`V8ServiceWorkerBackend`) binds to `ExtensionHostService` (`BIND_AUTO_CREATE`).
   - Before calling `wakeAndExecute()` during `ServiceWorkerLifecycleManager.onExtensionInstalled()`, persist an `INSTALLING` flag for `extensionId`.
   - On `onServiceDisconnected` / `DeadObjectException` during `INSTALLING` or `STARTING`, mark that extension `INSTALLED_DISABLED` (quarantined) instead of crashing or looping.
3. **Harden C++ V8 Unwinding**:
   - Replace `.ToLocalChecked()` on `MaybeLocal` values after `TerminateExecution()` in `v8_context.cpp` / `v8_jni.cpp` with safe `.ToLocal(&val)` + `try_catch.HasTerminated()` checks.
   - Add JNI `terminateExecution(extensionId, generationId)` backed by `isolate->TerminateExecution()` and a per-event Kotlin watchdog (10s event / 30s install).
4. **Adaptive Heap Limits**:
   - Use `Process.is64Bit()` in `V8RuntimeConfig`: `64–128 MB` on 32-bit ABIs, `256–512 MB` on 64-bit ABIs; call `isolate->LowMemoryNotification()` on idle/suspend.
5. **Verification**: Trigger an intentional OOM / `while(true){}` in a test extension—verify `:ext_host` resets/quarantines the extension while the main browser UI and tabs remain alive.

---

### Phase 3: Disk-Backed Streaming (`shouldInterceptRequest` & C++ Module Loader, Like `ExtensionURLLoaderFactory`)
**Target Files**:
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ContentScriptManager.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/V8ServiceWorkerBackend.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/UpdateDownloader.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionPackageVerifier.kt`
- `extension-v8-runtime/src/main/cpp/v8_context.cpp`

**Changes**:
1. **WebView Content Script Streaming**:
   - For any JS/CSS content script `> 64 KB`, stop calling `readText()` + `evaluateJavascript(hugeString)` (which hits Android's **1 MB Binder IPC limit**).
   - Inject a tiny `< 1 KB` loader that loads `swift-extension://<extensionId>/<path>` via `<script src="...">` / `<link rel="stylesheet">`, and serve the file in `shouldInterceptRequest` via `WebResourceResponse(..., FileInputStream(file))`.
2. **C++ On-Demand ES Module Loading**:
   - Remove `buildModuleSourcesBlob()` string concatenation in `V8ServiceWorkerBackend.kt`.
   - Pass `extensionRootPath` + `entryScriptPath` to `orion_extension_v8`; implement V8's module resolve callback in C++ (`v8_context.cpp`) to read `.js`/`.mjs` files directly from disk with `realpath` containment checks.
3. **Streaming `.crx` / `.zip` Unpack**:
   - Replace `readBytes()` in `UpdateDownloader.kt` and `ByteArrayInputStream(zipBytes)` in `ExtensionPackageVerifier.kt` with `FileInputStream` / `BufferedInputStream` (`32 KB`–`64 KB` buffer).
4. **Verification**: Install and run a 25 MB+ extension and verify no `TransactionTooLargeException` or `OutOfMemoryError` occurs.

---

### Phase 4: Native High-Speed DNR Rule Matching (Zero Main-Thread Hang)
**Target Files**:
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionDnrAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionDnrRuleStore.kt`
- `adblock-rust-engine/` (or a dedicated C++ Trie/Aho-Corasick matcher in `swift_extension_core`)

**Changes**:
1. **Move DNR Rule Matching Out of Kotlin Loops**:
   - Compile static/dynamic DNR `block`/`allow`/`redirect` rules into a native Trie/Aho-Corasick structure (either in `adblock-rust-engine` or `swift_extension_core` C++) instead of iterating `CompiledDnrRule` lists in Kotlin on every `shouldInterceptRequest`.
2. **Non-Blocking Interception**:
   - Ensure `shouldInterceptRequest` performs only lock-free/fast native lookup and never waits on V8 worker locks or the Android main thread.
3. **Verification**: Install a large ad-blocker extension (50,000+ rules), browse heavy pages, and verify smooth scrolling and fast page loads.
