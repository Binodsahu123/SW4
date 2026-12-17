# SwiftBrowser Extension Engine & V8 Runtime — Complete Fix & Architecture Guide (For Google AI Studio)

> **Purpose of this Document**: This guide is structured so you can paste it (or upload it) directly into **Google AI Studio** along with the relevant source files from `SwiftBrowser`. It documents the **4 critical production problems** in `extension-engine` and `extension-v8-runtime`, explains **which files to inspect first**, **why each failure happens at the code level**, and provides **exact architectural & code-level conversion blueprints** within Android `WebView` + Native V8 constraints.

---

## Step 0: Analysis Order for AI Studio (Read These Files First)

Before generating any patch, instruct AI Studio to inspect these exact files in order:

1. **Build & Runtime Config**:
   - `app/build.gradle.kts` (`compileSdk = 36`, `targetSdk = 35`, `minSdk = 24`, `ndkVersion = "28.2.13676358"`)
   - `app/src/main/AndroidManifest.xml` (`android:largeHeap="true"`, service declarations)
   - `extension-v8-runtime/build.gradle.kts` (`ensureV8NativeLibraries` acquiring `@nativescript/android@9.1.1` / `libNativeScript.so` V8 `14.9.207.39`)
   - `extension-v8-runtime/src/main/cpp/CMakeLists.txt` (`orion_extension_v8` C++20 library)
2. **V8 Runtime & Worker Lifecycle**:
   - `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8RuntimeConfig.kt`
   - `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8Worker.kt`
   - `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8NativeBridge.kt`
   - `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8IsolateManager.kt`
3. **MV3 / MV2 Execution & Bundling**:
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ServiceWorkerBackendSelector.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/V8ServiceWorkerBackend.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionModuleBundler.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ServiceWorkerLifecycleManager.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ServiceWorkerWakeController.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/BackgroundScriptManager.kt`
4. **Content Scripts, Packaging, Storage & DNR (Ad-Blocker)**:
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ContentScriptManager.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionEngineImpl.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionPackageVerifier.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/UpdateDownloader.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/StorageManager.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionDnrAdapter.kt`
   - `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionDnrRuleStore.kt`
   - `adblock-rust-engine/` (custom Brave Rust ad-block engine that already runs smoothly without hangs)

---

## Problem 1: Large Extensions (25 MB+) Extract & Install, But Fail With Unexpected Errors at Runtime

### Root Causes in Current Code
1. **Whole-Script String/Blob Materialization in JVM + JNI**:
   - In `V8ServiceWorkerBackend.kt`, `buildModuleSourcesBlob(parsedExtension, scriptPath, rawScriptContent)` reads and concatenates module files into a single huge Kotlin `String` (`moduleSourcesBlob`) and passes it across JNI to `V8NativeBridge.createWorker(...)`.
   - In `ContentScriptManager.kt` (`readExtensionFile(...)` -> `readText()`), large JS/CSS files are loaded completely into JVM `String` objects and injected via `WebView.evaluateJavascript(...)` or `WebViewCompat.addDocumentStartJavaScript(...)`.
   - On Android, passing multi-megabyte strings over `evaluateJavascript` / Chromium Binder IPC or allocating huge contiguous UTF-16 `String` / JNI `jstring` buffers causes silent truncation, IPC transaction failures, `OutOfMemoryError`, or unexpected runtime syntax/execution errors.
2. **Regex-Based Static Bundler Fragility (`ExtensionModuleBundler.kt`)**:
   - `ExtensionModuleBundler.build(...)` rewrites ES `import`/`export` statements using regexes (`importFrom`, `sideEffectImport`, `exportFrom`, `exportList`, `exportDecl`).
   - Large modern extensions (25 MB+) frequently use dynamic `import()`, `importScripts()`, WebAssembly (`WebAssembly.instantiate`), or complex minified syntax where regex rewriting breaks scope or drops exports.
3. **V8 Heap & Storage Quotas**:
   - `V8Worker.kt` defaults to `maxHeapMemoryMb = 128`, `V8NativeBridge.kt` defaults to `64`, and `V8RuntimeConfig.kt` defaults to `256` (clamped `32..1024`). Large extensions with big filter lists, WASM heaps, or AI/translation dictionaries exhaust the V8 isolate heap.
   - `StorageManager.kt` enforces `LOCAL_QUOTA_BYTES = 10L * 1024L * 1024L` (10 MB) unless `unlimitedStorage` is handled, causing `chrome.storage.local.set` failures for large extensions.

### Solution & Code Conversion Blueprint
1. **Replace `moduleSourcesBlob` String Passing with Native Disk-Backed Module Resolution**:
   - **Where**: `V8ServiceWorkerBackend.kt`, `V8NativeBridge.kt`, and `extension-v8-runtime/src/main/cpp/` (`v8_runtime.cpp`, `v8_context.cpp`).
   - **How**:
     - Stop concatenating all files into `moduleSourcesBlob` in Kotlin. Pass only `extensionRootPath` and `entryScriptPath`.
     - Implement a V8 `HostImportModuleDynamicallyCallback` / `ResolveModuleCallback` in C++ (`orion_extension_v8`) that reads each imported `.js`/`.mjs` file directly from `extensionRootPath` on disk using `std::ifstream` / POSIX `open`+`mmap`, with path-traversal canonicalization (`realpath` must stay inside `extensionRootPath`).
     - Compile modules natively via `v8::ScriptCompiler::CompileModule(...)` instead of regex-rewriting ES modules in `ExtensionModuleBundler.kt`.
2. **Stream Content Scripts via `shouldInterceptRequest` Instead of `evaluateJavascript` Strings**:
   - **Where**: `ContentScriptManager.kt`, `ScriptInjector.kt`, `CssInjector.kt`, and `ExtensionWebViewClient` / `shouldInterceptRequest`.
   - **How**:
     - For scripts/CSS larger than a small threshold (e.g., `> 64 KB`), do **not** read the file into a Kotlin `String` and call `evaluateJavascript(hugeString)`.
     - Instead, inject a tiny bootstrap stub (`< 1 KB`) that appends `<script src="swift-extension://<extId>/<path>">` or uses `fetch()`/`import()`, and serve the actual file bytes as a streaming `WebResourceResponse("application/javascript", "UTF-8", FileInputStream(file))` inside `shouldInterceptRequest`.
     - Keep `WebViewCompat.addDocumentStartJavaScript` only for the tiny isolated-world `chrome.*` API shim and small `document_start` scripts.
3. **Chunked / Streaming Package Verification & Storage**:
   - **Where**: `UpdateDownloader.kt` (remove `.readBytes()`), `ExtensionPackageVerifier.kt` (remove `ByteArrayInputStream(zipBytes)`).
   - **How**: Stream `.crx`/`.zip` directly from `FileInputStream` / `BufferedInputStream` with bounded buffers (e.g., `8 KB`–`64 KB`) so a 50 MB `.crx` never allocates a 50 MB `ByteArray` on the JVM heap.
   - In `StorageManager.kt`, back `storage.local` large values with per-extension files/SQLite blobs and honor `unlimitedStorage` cleanly without holding the entire storage map in RAM.

---

## Problem 2: Installing Certain Extensions Crashes the Entire App Immediately

### Root Causes in Current Code
1. **Immediate Worker Wake During Install (`ServiceWorkerLifecycleManager.kt`)**:
   - `ServiceWorkerLifecycleManager.onExtensionInstalled()` registers the MV3 service worker, enqueues `install`, `runtime.onInstalled`, and `activate`, and immediately calls `wakeController.wakeAndExecute(extension.id, event = null)`.
   - Thus, the extension's background JS executes **during installation**.
2. **In-Process Native V8 Execution (`orion_extension_v8` + `libNativeScript.so`)**:
   - Because `V8ServiceWorkerBackend` runs inside the **main browser OS process**, any C++/JNI fault (`SIGSEGV`, `SIGABRT`, V8 `FatalProcessOutOfMemory`, unhandled V8 `v8::TryCatch` fatal error, or unsupported WASM/typed-array edge case) **cannot be caught by Kotlin `try/catch`** — Android immediately terminates the entire browser process.
3. **Large-Allocation OOM During Unpack/Verify**:
   - Loading entire `.crx` payloads into `ByteArray` in `UpdateDownloader.kt` / `ExtensionPackageVerifier.kt` can trigger fatal `OutOfMemoryError` in the main process.

### Solution & Code Conversion Blueprint
1. **Move Extension V8 Execution Out-of-Process (`android:process=":ext_host"`)**:
   - **Where**: `app/src/main/AndroidManifest.xml`, `V8ServiceWorkerBackend.kt`, new `ExtensionHostService.kt` (bound AIDL/Messenger `Service`).
   - **How**:
     - Declare a dedicated service in `AndroidManifest.xml`:
       ```xml
       <service
           android:name="com.swift.browser.extensionengine.host.ExtensionHostService"
           android:exported="false"
           android:process=":ext_host" />
       ```
     - Run `V8Runtime` / `orion_extension_v8` / `libNativeScript.so` **only** inside `:ext_host`.
     - Communicate between the main browser process (`ExtensionEngineImpl`) and `:ext_host` via an asynchronous AIDL/Binder interface (`IExtensionHostService` + `IExtensionHostCallback`).
     - **Result**: If a broken or malicious extension triggers a native `SIGSEGV` or V8 OOM crash during `onInstalled` or runtime, **only `:ext_host` dies**. The main browser UI and open tabs stay 100% alive!
2. **Safe-Mode / Quarantine on Install Crash**:
   - Track `installAttemptTimestamp` and `CRASH_BOUNDARY` state in `ExtensionRegistryImpl` / `SharedPreferences` *before* calling `wakeAndExecute()`.
   - If `:ext_host` disconnects (`onServiceDisconnected` / `DeadObjectException`) while an extension is in `INSTALLING` or `STARTING` state, automatically mark that extension as `INSTALLED_DISABLED` with a `crashReason` ("Extension crashed during startup") instead of restarting it in a crash loop.
3. **Harden C++ JNI Boundary (`v8_jni.cpp`, `v8_isolate_manager.cpp`)**:
   - Always wrap script compilation/execution in `v8::TryCatch`, set `isolate->SetFatalErrorHandler(...)` and `isolate->SetOOMErrorHandler(...)` to cleanly abort/dispose the isolate instead of calling `abort()`, and check `Local`/`MaybeLocal` empties before `.ToLocalChecked()`.

---

## Problem 3: Running Multiple Extensions Concurrently With Fault Isolation

### Root Causes in Current Code
1. **Shared Process & Shared Contention**:
   - All V8 workers, WebView background pages (`BackgroundScriptManager`), and UI threads share the same OS process and memory ceiling.
   - One runaway extension (infinite loop, timer storm, memory leak, or heavy `chrome.tabs`/`chrome.webRequest` traffic) starves CPU/RAM for all other extensions and the browser UI.
2. **Missing Per-Extension Watchdog & Circuit Breaker**:
   - While `ServiceWorkerShutdownController.kt` and `ServiceWorkerRegistry.kt` track worker generations and states, there is no hard execution-time watchdog (`v8::Isolate::TerminateExecution()`) or automatic quarantine for misbehaving extensions.

### Solution & Code Conversion Blueprint
1. **Strict Per-Extension V8 Isolate + Heap Budget**:
   - **Where**: `V8IsolateManager.kt`, `v8_isolate_manager.cpp`, `V8WorkerManager.kt`.
   - **How**:
     - Enforce **1 V8 Isolate = 1 Extension** with explicit `v8::ResourceConstraints::set_max_old_generation_size_in_bytes(...)` (e.g., `64–128 MB` default, `256–512 MB` only for allowlisted heavy extensions).
     - Never share global objects or JS contexts across extension IDs.
2. **CPU Watchdog (`TerminateExecution`) & Circuit Breaker**:
   - **Where**: `V8WorkerManager.kt` + `v8_runtime.cpp` + `ServiceWorkerLifecycleManager.kt`.
   - **How**:
     - Add a JNI method `terminateExecution(extensionId, generationId)` calling `isolate->TerminateExecution()`.
     - When dispatching an event or running a worker script, start a watchdog timer (e.g., 10s for event dispatch, 30s for install). If it does not complete, invoke `terminateExecution`, mark the worker `FAILED`, increment `crashCount`, and apply exponential backoff (e.g., 5s -> 30s -> auto-disable after 3 consecutive failures).
3. **Optional Multi-Slot / Process-Pool Isolation**:
   - If you run many extensions simultaneously, you can either run all workers in `:ext_host` (isolating the browser UI) or configure 2–3 worker service slots (`:ext_host_0`, `:ext_host_1`) hashed by `extensionId` so one crashing extension doesn't even interrupt unrelated extensions.

---

## Problem 4: Ad-Blocker Extensions Hang the Browser (Even After Disabling!), While Custom `adblock-rust-engine` Runs Smoothly

### Why `adblock-rust-engine` Works Smoothly vs. Why Ad-Blocker Extensions Hang
- Your built-in **`adblock-rust-engine`** runs pre-compiled native Rust filter structures on background threads with minimal JVM/GC overhead.
- In contrast, third-party **Ad-Blocker Extensions** (e.g., uBlock Origin, AdGuard) cause severe hangs for **4 specific reasons** in the current code:
  1. **Kotlin DNR Evaluation Bottleneck (`ExtensionDnrAdapter.kt` & `ExtensionDnrRuleStore.kt`)**:
     - Ad-blocker extensions register 30,000–100,000+ static/dynamic `DnrRule` objects.
     - Evaluating `CompiledDnrRule` candidates in Kotlin (`evaluateCandidate(...)`) on every single network request (`shouldInterceptRequest`) burns CPU, allocates objects, and triggers heavy JVM GC pauses.
  2. **Massive Cosmetic Content Script Injection (`ContentScriptManager.kt`)**:
     - Ad-blockers inject large cosmetic CSS/JS payloads with `allFrames = true` into every page and every `<iframe>`, flooding `WebView` main-thread `evaluateJavascript` calls.
  3. **Why It STILL Hangs Even After Disabling (`ExtensionEngineImpl.kt` lines 1019–1058)**:
     - Look at `ExtensionEngineImpl.toggleExtension(id, enabled = false)`:
       - It calls `dnrAdapter.deactivateExtension(id)` and `contentScriptManager.registry.unregisterAllForExtension(id)`.
       - **Gap 1**: It does **not** immediately terminate/suspend the running MV3 V8 worker (`V8ServiceWorkerBackend` / `ServiceWorkerShutdownController.suspendWorker(id)`) or MV2 `BackgroundScriptManager` WebView! Pending timers, `MessageBus` loops, or queued events keep running in the background.
       - **Gap 2**: `WebViewCompat.addDocumentStartJavaScript` `ScriptHandler`s already attached to open `WebView` tabs remain active until removed (`handler.remove()`), and `ExtensionDnrAdapter.decisionCache` / `matchedRulesHistory` / `ruleStore` may still retain huge rule structures in memory, causing ongoing GC pressure.
       - **Gap 3**: `WebViewServiceWorkerBackend` / `ServiceWorkerWakeController` may still have pending delayed runnables on `Handler` / `CoroutineScope` that wake or touch the extension after disable.

### Solution & Code Conversion Blueprint
1. **Offload Extension DNR Rules to Native Rust (`adblock-rust-engine`)**:
   - **Where**: `ExtensionDnrAdapter.kt`, `ExtensionDnrRuleStore.kt`, and `adblock-rust-engine`.
   - **How**:
     - Instead of evaluating tens of thousands of `CompiledDnrRule`s in Kotlin, compile extension DNR `block` / `allow` / `redirect` rules into a native Rust/C++ Aho-Corasick / Trie matcher (reusing `adblock-rust-engine`'s native matching architecture).
     - Keep `shouldInterceptRequest` **100% non-blocking**: never acquire a V8 lock or wait on the main thread during network interception.
2. **Fix Complete Cleanup on `toggleExtension(id, enabled = false)`**:
   - **Where**: `ExtensionEngineImpl.kt` (around lines 1047–1058), `BackgroundScriptManager.kt`, `ServiceWorkerShutdownController.kt`, `ContentScriptManager.kt`, `ExtensionDnrAdapter.kt`.
   - **How** — ensure disabling an extension **immediately** performs all of the following:
     1. Stop MV3 V8 worker: `serviceWorkerLifecycleManager.shutdownController.suspendWorker(id, notifyOnSuspend = false)` + `v8Backend.stopWorker(id)` (canceling all pending timers & draining/clearing queued events).
     2. Stop MV2 background WebView: `backgroundScriptManager.unregisterExtension(id)` (destroys the WebView and unregisters `messageBus` listeners).
     3. Remove all active `ScriptHandler` instances on bound WebViews (`handler.remove()`) for that `extensionId`, not just clearing the registry map.
     4. Purge `dnrAdapter` caches (`decisionCache.clear()`, `matchedRulesHistory.remove(id)`) and unload static rulesets from RAM when disabled so GC pressure drops to zero immediately.
3. **Throttle & Defer Cosmetic Scripts**:
   - In `ContentScriptManager.kt`, avoid synchronous `evaluateJavascript` bursts across dozens of iframes at `document_start`; prefer native CSS injection (`<style>` via `shouldInterceptRequest` or single batched injection at `document_end`/`document_idle`) and skip `about:blank` / tracking pixel iframes when not needed.

---

## Summary Prompt to Paste into Google AI Studio

> "Analyze `SwiftBrowser` (`extension-engine`, `extension-v8-runtime`, and `adblock-rust-engine`) using the architecture and file map in `EXTENSION_ENGINE_FIX_GUIDE.md`. Generate production-ready, incremental patches in this exact order:
> 1. **Fix `toggleExtension(id, false)` cleanup** so disabled extensions immediately stop V8 workers, MV2 WebViews, timers, `ScriptHandler`s, and purge DNR caches.
> 2. **Move `V8Runtime` / `orion_extension_v8` into an isolated `:ext_host` Android Service process** with AIDL IPC and crash quarantine so extension crashes never kill the browser.
> 3. **Replace `moduleSourcesBlob` and large `evaluateJavascript` strings** with C++ disk-backed ES module loading and `shouldInterceptRequest` `InputStream` serving, plus streaming `.crx`/`.zip` verification.
> 4. **Add per-extension V8 Isolate CPU watchdogs (`TerminateExecution`)** and **offload `ExtensionDnrAdapter` rule matching to native Rust (`adblock-rust-engine`)** so ad-blocker extensions never hang the browser."


---

## Deep Research: Kiwi Browser, GeckoView & Android WebView Constraints (API 24–35+)

### 1. How Open-Source Android Browsers Actually Run Extensions

| Project / Architecture | Engine Base | How Extensions Run | Process & Memory Model | Key Lesson for SwiftBrowser |
| :--- | :--- | :--- | :--- | :--- |
| **Kiwi Browser** (`kiwibrowser/src.next`) | Full Chromium fork (`enable_extensions = true` patched on Android) | Native C++ `extensions/` layer + Blink + V8; `chrome-extension://` handled natively in C++ | Multi-process Chromium (Browser + isolated Renderer + Extension processes) | Chromium's native C++ extension layer avoids JVM/Binder IPC; SwiftBrowser uses Android `WebView` + embedded V8, so it **must** avoid Binder string limits and isolate V8 in `:ext_host`. |
| **Firefox / Fenix / IceRaven / Mull / Midori** | **GeckoView** (Mozilla) | First-class native `WebExtensionController` API (`install`, `list`, `enable`, `disable`) | Managed natively by `GeckoRuntime` with isolated execution contexts | Clean lifecycle state machine (`install` -> `enable` -> `disable` -> `uninstall`) where disabling immediately tears down active scripts/listeners. |
| **Microsoft Edge (Android Canary/Dev)** / **Mises / Lemur / Quetta** | Chromium forks (Kiwi-inspired) | Patched Chromium extension subsystem | Multi-process Chromium | Same Chromium native extension model; not applicable to `WebView` without replacing `WebView` itself. |
| **SwiftBrowser (Current)** | **Android `WebView`** + **Native V8 (`libNativeScript.so`)** + **`adblock-rust-engine`** | `WebView` renders tabs; `extension-v8-runtime` runs MV3 workers; `ContentScriptManager` injects into `WebView`; `ExtensionDnrAdapter` evaluates DNR in Kotlin | **Single OS process** for UI + V8 + DNR + WebView bridges | Must respect Android `WebView` Binder/IPC limits, offload DNR to `adblock-rust-engine`, stream files via `shouldInterceptRequest`, and isolate V8 in `:ext_host`. |

---

### 2. Android `WebView` Limits Across Android Versions (API 24 to API 35+)

Because `SwiftBrowser` targets `minSdk = 24` (Android 7.0) through `targetSdk = 35` / `compileSdk = 36` (Android 15/16), AI Studio must account for these exact platform behaviors:

1. **The 1 MB Binder Transaction Limit (`TransactionTooLargeException`)**:
   - Android Binder IPC has a **shared 1 MB transaction buffer per process**.
   - Every `webView.evaluateJavascript(script, callback)` and `WebViewCompat.addDocumentStartJavaScript(...)` crosses the IPC boundary between the app process and the WebView renderer process.
   - **Failure mode**: Passing multi-megabyte content scripts or returning huge JSON/HTML payloads in `evaluateJavascript` callbacks silently fails, drops callbacks, or throws `TransactionTooLargeException`.
   - **Fix**: Never pass scripts `> 64 KB` as inline strings to `evaluateJavascript` or `addDocumentStartJavaScript`. Use `shouldInterceptRequest` / `WebViewAssetLoader` (`InputStream` streaming) or `TYPE_ARRAY_BUFFER` / chunked `@JavascriptInterface` pulls.

2. **Multi-Process WebView Renderer (API 26+ / Android 8.0+)**:
   - Starting in Android 8.0 (API 26+), `WebView` runs its renderer in a **separate sandboxed renderer process** (`WebViewRenderProcess`).
   - On API 24–25 (Android 7.x), WebView can run single-process or multi-process depending on developer/system WebView settings.
   - Because `WebView` is unbundled (updated via Play Store / System WebView), always guard modern `androidx.webkit` calls with `WebViewFeature.isFeatureSupported(...)`:
     - `WebViewFeature.DOCUMENT_START_SCRIPT` (`addDocumentStartJavaScript` — returns a `ScriptHandler` whose `.remove()` **must** be called when disabling an extension!)
     - `WebViewFeature.WEB_MESSAGE_LISTENER` (`addWebMessageListener` + `WebMessageCompat` `byte[]` / `TYPE_ARRAY_BUFFER` for low-overhead binary IPC instead of huge strings)
     - `WebViewFeature.WEB_VIEW_RENDERER_CLIENT_BASIC_USAGE` (handle `onRenderProcessUnresponsive` / `onRenderProcessResponsive` cleanly if a heavy content script freezes a tab's renderer)

3. **Android 14 / 15 (API 34–35) Background & Foreground Service Rules**:
   - API 34+ enforces strict foreground service types (`FOREGROUND_SERVICE_DATA_SYNC`, etc. — already declared in `app/src/main/AndroidManifest.xml`) and aggressive background process/memory throttling.
   - **Implication for `:ext_host`**: Use a **bound `Service`** (`BIND_AUTO_CREATE` while browser is in foreground) rather than an unbounded background service, and suspend idle MV3 V8 workers (`ServiceWorkerShutdownController`) so Android does not kill `:ext_host` unexpectedly or flag ANRs.

4. **32-bit (`armeabi-v7a`, `x86`) vs 64-bit (`arm64-v8a`, `x86_64`) Address Space**:
   - On 32-bit devices, total virtual address space is ~3–4 GB (often capped ~1.5–2 GB usable), so `V8RuntimeConfig.maxHeapMemoryMb = 256` + `WebView` + `libNativeScript.so` can easily hit virtual memory OOM if multiple isolates are open in the same process.
   - **Fix**: Keep `maxHeapMemoryMb` conservative on 32-bit (`64–128 MB`) via `Process.is64Bit()` check, and isolate V8 in `:ext_host` so it gets its own address space and heap budget.

5. **Scoped Storage & File Access (API 29–35)**:
   - Unpacked extensions should always live in app-internal storage (`context.filesDir` / `ExtensionDirectoryResolver`), never on `/sdcard` / external storage, so `shouldInterceptRequest` (`FileInputStream`) and C++ `orion_extension_v8` (`std::ifstream` / `open`) have fast, reliable POSIX access without scoped-storage permission overhead.


---

## Detailed Crash & Heap Failure Matrix (Exact Locations & Fixes)

### A. Where Crashes Happen (And Why `try/catch` Cannot Stop Them)

| Crash Location | Exact Code / Symbol | Why the Entire App Crashes | Exact Solution |
| :--- | :--- | :--- | :--- |
| **1. V8 OOM / Fatal Error Handler** | `v8_isolate_manager.cpp`: `SetFatalErrorHandler` (L82), `SetOOMErrorHandler` (L87) | In V8, `SetFatalErrorHandler` and `SetOOMErrorHandler` **only notify** before V8 calls `abort()` (`SIGABRT`). Simply logging and returning still kills the OS process. | Run all V8 isolates inside a separate `:ext_host` Android Service process (`android:process=":ext_host"`). When `:ext_host` dies on `SIGABRT`, the main browser UI stays alive and quarantines the offending extension. |
| **2. Unwinding `TerminateExecution()` with `.ToLocalChecked()`** | `v8_jni.cpp` (L569), `v8_context.cpp` | When `AddNearHeapLimitCallback` (L93) calls `iso->TerminateExecution()`, subsequent V8 API calls return empty `MaybeLocal`. Calling `.ToLocalChecked()` on an empty `MaybeLocal` triggers a fatal `SIGABRT`. | Replace `.ToLocalChecked()` with `if (!maybeVal.ToLocal(&val))` checks + `if (try_catch.HasTerminated()) return false;` across `v8_context.cpp`, `v8_host_api.cpp`, and `v8_jni.cpp`. |
| **3. Immediate Worker Wake on Install** | `ServiceWorkerLifecycleManager.kt`: `onExtensionInstalled()` (L76 `wakeController.wakeAndExecute`) | An extension's `install` / `runtime.onInstalled` / `activate` JS runs **during installation** in the main process, so any native V8 crash crashes the browser immediately on install. | Move V8 execution to `:ext_host` **and** persist an `INSTALLING` marker before `wakeAndExecute()`. If `:ext_host` disconnects (`onServiceDisconnected`) during install, auto-disable/quarantine the extension (`INSTALLED_DISABLED`). |
| **4. WebView Binder IPC Overflow** | `ContentScriptManager.kt` (`evaluateJavascript` / `addDocumentStartJavaScript`) | Passing multi-MB strings across the app <-> WebView renderer Binder IPC exceeds the **1 MB Binder transaction limit**, causing `TransactionTooLargeException` or silent script/callback drops. | Stream scripts `> 64 KB` via `shouldInterceptRequest` (`WebResourceResponse` + `FileInputStream`) and `<script src="swift-extension://...">`. |

---

### B. Where Heap / OOM Exhaustion Happens (JVM + Native V8)

| Heap / Memory Bottleneck | Exact Code / Symbol | Why Heap Exhausts | Exact Solution |
| :--- | :--- | :--- | :--- |
| **1. JVM `ByteArray` Package Buffering** | `UpdateDownloader.kt` (L72 `readBytes()`), `ExtensionPackageVerifier.kt` (L909 `ByteArrayInputStream(zipBytes)`) | A 25–50 MB `.crx`/`.zip` is loaded into a single contiguous `ByteArray` on the Android JVM heap, causing `OutOfMemoryError` or severe GC stalls. | Stream downloads and ZIP/CRX3 verification directly from `FileInputStream` / `BufferedInputStream` with a fixed `32 KB`–`64 KB` buffer. |
| **2. `moduleSourcesBlob` String Concatenation** | `V8ServiceWorkerBackend.kt` (L207 `buildModuleSourcesBlob`) | All ES module `.js` files are read into Kotlin `String`s, concatenated into one giant `String`, and copied across JNI (`GetStringUTFChars`) into C++ V8. | Pass only `extensionRootPath` + `entryScriptPath` to C++; resolve and read `import`ed files on-demand from disk in C++ (`orion_extension_v8`). |
| **3. V8 Isolate Heap Ceiling (`maxHeapMemoryMb`)** | `V8RuntimeConfig.kt` (L7 `256`), `V8Worker.kt` (L43 `128`), `V8NativeBridge.kt` (L335 `64`) | On 32-bit (`armeabi-v7a`) or with heavy extensions (filter lists, WASM, large JSON), a single V8 isolate hits `max_old_generation_size_in_bytes` or exhausts 32-bit virtual address space. | Use `Process.is64Bit()` to scale `maxHeapMemoryMb` (`64–128 MB` on 32-bit; `256–512 MB` on 64-bit), isolate V8 in `:ext_host`, and call `iso->LowMemoryNotification()` when a worker goes idle/dormant. |
| **4. Kotlin DNR Rule Store + Cache Retention** | `ExtensionDnrAdapter.kt` (`decisionCache`, `matchedRulesHistory`), `ExtensionDnrRuleStore.kt` | Ad-blocker extensions allocate tens of thousands of `CompiledDnrRule` objects in JVM heap; disabling the extension in `ExtensionEngineImpl.toggleExtension(id, false)` does not purge all caches or stop the worker. | Offload DNR matching to native Rust (`adblock-rust-engine`), and on `toggleExtension(id, false)`, immediately stop the V8/WebView worker, call `ScriptHandler.remove()`, and clear `decisionCache` + `matchedRulesHistory` + unloaded static rulesets. |
