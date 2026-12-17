# Swift Browser — Extension Runtime Fixes (15 Dec 2026)

## Scope

This is an in-place source patch over the supplied `SwiftBrowser-updated-20261215.zip` source tree. It preserves the existing architecture:

- Android WebView remains the browser/page rendering engine.
- `extension-engine` remains the Kotlin extension registry, API adapters, permissions, popup bridge, content-script and lifecycle owner.
- `extension-v8-runtime` remains the isolated `:v8worker` NativeScript/V8 execution runtime and JNI bridge.
- The V8 runtime is not moved into the WebView or main browser process.

No source outside the two extension modules was changed.

## Defects addressed

### 1. `scripting.executeScript({ func })` lost its function across the bridge

**Files:**
- `extension-v8-runtime/.../V8WorkerBootstrap.kt`
- `extension-engine/.../ExtensionScriptingAdapter.kt`

The old transport relied on JSON serialization of a function-valued `func`. JSON serialization omits functions, so the Kotlin adapter received neither `files` nor `func` and emitted `Must specify exactly one of 'files' or 'func'.`.

The bootstrap now explicitly converts the `func` field to source text with `Function.prototype.toString`, rejects native/non-serializable functions, and serializes the rest of the injection object normally. The host adapter now accepts the transported function-source forms and still enforces the exactly-one-of-files-or-func contract.

**Limit:** JavaScript closures cannot be transported. This matches the normal browser extension model: injected functions must be self-contained and receive serializable values through `args`.

### 2. Host API calls could remain pending indefinitely

**Files:**
- `extension-v8-runtime/.../V8WorkerBootstrap.kt`
- `extension-engine/.../V8ServiceWorkerBackend.kt`
- `extension-engine/.../RuntimeBridge.kt`

Every worker host call now has a JS-side timeout. The backend request registry's expiry callback now rejects the matching V8 promise instead of only removing its keepalive record. `runtime.sendMessage` fallback calls are held pending until a real MessageBus reply arrives; they no longer return an early `null` that can masquerade as success. Unanswered message requests are failed by the same request deadline.

Popup/WebView API requests now have an independent timeout, preserve their original reply proxy, and report the real API name and request ID. Late/duplicate responses after timeout or document teardown are ignored instead of being sent to a stale callback.

### 3. Popup/API response ownership

**File:** `extension-engine/.../RuntimeBridge.kt`

The response path no longer rejects a valid MessageBus response because the responding extension/context ID differs from the original sender ID. The original pending request determines the callback owner. This prevents a valid response from being discarded solely because the response came from another context.

The bridge also tracks active extension-page contexts (popup/options/side panel/devtools) for `runtime.getContexts` and worker `clients.matchAll/get` queries.

### 4. Worker and Binder failure paths were silently dropping callbacks

**Files:**
- `extension-v8-runtime/.../RemoteV8WorkerClient.kt`
- `extension-v8-runtime/.../V8WorkerProcessService.kt`

Bad IPC payloads now have explicit failure handling:

- Host request payload decode failure rejects that request.
- Worker bootstrap/script/module payload decode failure returns a startup failure callback.
- Event payload decode failure returns `false` and records a console diagnostic.
- Host response payload decode failure rejects the pending worker promise.
- Cached install-time policy payload decode failure is logged back through the worker console callback.

This avoids a set of cases where an IPC exception could terminate the dispatch path without notifying the waiting extension.

### 5. Native V8 initialization and `Intl`

**Files:**
- `extension-v8-runtime/src/main/cpp/v8_runtime.cpp`
- `extension-v8-runtime/src/main/cpp/v8_context.cpp`

V8 now attempts ICU initialization before platform/isolate setup and records a crash-boundary diagnostic if initialization fails. Every new context checks that the `Intl` global is exposed. If not, worker startup fails with `V8_INTL_GLOBAL_UNAVAILABLE` rather than allowing an extension to proceed until it later throws `ReferenceError: Intl is not defined`.

The APK inspection showed that its NativeScript/V8 binary exports ICU-related symbols; the remaining runtime question is whether the actual packaged ICU data and this build's i18n configuration are usable. This source change is not a substitute for rebuilding and testing the Android native library.

### 6. Isolated worker recovery

**Files:**
- `extension-v8-runtime/.../RemoteV8WorkerClient.kt`
- `extension-v8-runtime/.../V8WorkerProcessService.kt`

The existing separate `:v8worker` process is retained. When V8 initialization reaches a terminal `FAILED` state, that isolated process is retired so a fresh process can initialize V8; the main browser/WebView process is not killed. Binder death/disconnect clears stale worker records and completes pending startup/event callbacks as failures. The client makes one bounded fresh-process retry for an initialization failure rather than repeatedly invoking sticky V8 initialization in the same process.

### 7. Dynamic content script IDs

**Files:**
- `extension-engine/.../ContentScriptManager.kt`
- `extension-engine/src/test/.../ContentScriptExecutionTest.kt`

The validator now follows Chrome's key reserved-prefix rule: IDs must be non-empty and must not start with `_`. It no longer applies an undocumented ASCII-only pattern. Rejections include the offending ID and contract reason in the error text.

### 8. Developer Console diagnostics

**Files:**
- `extension-engine/.../V8ServiceWorkerBackend.kt`
- `extension-engine/.../RuntimeBridge.kt`
- `extension-engine/.../ExtensionDebuggerEngine.kt`
- `extension-engine/.../ui/DeveloperConsolePanel.kt`
- `extension-engine/.../ServiceWorkerLifecycleManager.kt`

API events and failures now retain structured fields for API name, context, request ID, latency, tab/frame/document where known, plus source file/line/column parsed from available stack text. Worker exceptions are recorded as runtime/exception events rather than only as a generic `v8worker.error`. Installation lifecycle exceptions that were previously only logged to Logcat now also enter the Extension Developer Console.

### 9. Runtime client context discovery

**Files:**
- `extension-engine/.../RuntimeBridge.kt`
- `extension-engine/.../ExtensionJsBridgeRouter.kt`
- `extension-v8-runtime/.../V8WorkerBootstrap.kt`

`runtime.getContexts` now includes live extension-page context snapshots. `clients.matchAll()` and `clients.get()` use this host-backed context list instead of always returning an empty array/undefined. `clients.openWindow()` now returns a client-shaped result after opening the extension URL/tab.

## Console errors from the supplied log: disposition

| Supplied error | Disposition |
|---|---|
| `Intl is not defined` | Addressed at ICU initialization and per-context capability check. Must validate on rebuilt APK/device. |
| `scripting.executeScript: Must specify exactly one of files or func` | Addressed by preserving `func` source across the JSON bridge. JS integration test passed. |
| `DYNAMIC_SCRIPT_INVALID_ID` | Validator updated to Chrome's reserved underscore rule and richer rejected-ID message. |
| `offscreen.createDocument: Missing required parameter: justification` | Not silently auto-filled. Chrome requires the caller's justification. The adapter correctly rejects an extension call that omits it; diagnostics now preserve the exact API and stack. This is an extension payload/contract violation unless a fresh trace proves the caller did send it and the bridge dropped it. |
| `management.get: Extension <id> not found` | Correct not-found behavior if that target ID is not installed. It must remain an error; fabricating an extension object would violate the API contract. |

## Files changed

### `extension-engine`

1. `src/main/java/com/swift/browser/extensionengine/ServiceWorkerLifecycleManager.kt`
2. `src/main/java/com/swift/browser/extensionengine/RuntimeBridge.kt`
3. `src/main/java/com/swift/browser/extensionengine/ContentScriptManager.kt`
4. `src/main/java/com/swift/browser/extensionengine/ExtensionScriptingAdapter.kt`
5. `src/main/java/com/swift/browser/extensionengine/ExtensionJsBridgeRouter.kt`
6. `src/main/java/com/swift/browser/extensionengine/V8ServiceWorkerBackend.kt`
7. `src/main/java/com/swift/browser/extensionengine/ExtensionDebuggerEngine.kt`
8. `src/main/java/com/swift/browser/extensionengine/ui/DeveloperConsolePanel.kt`
9. `src/test/java/com/swift/browser/extensionengine/ContentScriptExecutionTest.kt`

### `extension-v8-runtime`

10. `src/main/cpp/v8_context.cpp`
11. `src/main/cpp/v8_runtime.cpp`
12. `src/main/java/com/swift/browser/extensionv8/RemoteV8WorkerClient.kt`
13. `src/main/java/com/swift/browser/extensionv8/V8WorkerProcessService.kt`
14. `src/main/java/com/swift/browser/extensionv8/V8WorkerBootstrap.kt`
15. `src/test/java/com/swift/browser/extensionv8/V8ServiceWorkerFixesVerificationTest.kt`

## Validation actually completed

- Extracted the current generated JavaScript bootstrap from the Kotlin template and ran `node --check`: passed.
- Ran a Node VM integration harness that calls `chrome.scripting.executeScript({ func, args })`, inspects the host payload, checks the function source was preserved, resolves the host request, and verifies the result: passed.
  - Result: `EXECUTE_SCRIPT_BRIDGE_TEST_OK {"api":"scripting.executeScript","functionSourcePreserved":true,"args":[41],"result":42}`
- Ran a second Node VM test that leaves `storage.local.get()` unanswered, fires the scheduled native timer, and verifies the JS Promise rejects with `EXTENSION_API_REQUEST_TIMEOUT`: passed.
  - Result: `HOST_REQUEST_TIMEOUT_TEST_OK {"api":"storage.local.get","timeoutScheduled":true,"promiseRejected":true}`
- Added/updated Kotlin tests for dynamic content script ID validation and MV3 V8 bootstrap contract assertions. These tests were not run in this environment.
- Attempted Gradle unit tests, but the Gradle 9.3.1 distribution was not cached and this environment could not resolve `services.gradle.org` (`UnknownHostException`).
- Android NDK is not installed/configured here, so the changed C++ source was not compiled.
- No connected Android device/ADB runtime session was available, so Pie Adblock and Urban VPN were not reinstalled/retested on a device. No new APK was produced.

## Important remaining verification / compatibility limits

This patch repairs the concrete request/response, serialization, diagnostics, content-script ID, ICU initialization and isolated worker failure paths above. It does **not** make a WebView-backed browser equivalent to Chromium's full native extension runtime. The existing project still has partial API areas and environment constraints documented in `ExtensionCapabilityMatrix` and the architecture document. In particular, full Chrome semantics for every extension API, every Service Worker lifecycle behavior, frame/document injection, offscreen behavior, MV2/MV3 edge cases, and site-specific extension compatibility require real Android integration testing and further adapter implementations.

Some Service Worker lifecycle methods in the existing bootstrap (`registration.update/unregister`, `clients.claim`, `skipWaiting`) still have simplified behavior. They were not silently replaced with fabricated host operations because the current Kotlin backend has no correct browser-native registration/unregistration contract for these operations. They should be treated as a known compatibility limitation, not as fully Chromium-equivalent.

## Rebuild and device verification needed

On a build machine with the project's Gradle wrapper distribution, Android SDK and NDK available:

```bash
./gradlew :extension-engine:testDebugUnitTest :extension-v8-runtime:testDebugUnitTest
./gradlew :extension-v8-runtime:assembleDebug :extension-engine:assembleDebug
./gradlew assembleDebug
```

Then install the rebuilt APK and capture:

```bash
adb logcat -c
adb shell am force-stop <application.package>
# Launch Swift Browser, install the test extension, open its popup, exercise an API.
adb logcat -d -v threadtime | grep -E 'CRASH_BOUNDARY|RemoteV8WorkerClient|V8WorkerProcessService|V8WorkerManager|V8ServiceWorkerBackend|RuntimeBridge|ExtensionDebugger'
adb logcat -b crash -d
```

A clean pass requires: no main-process crash; V8 worker reaches READY; extension `onInstalled` completes; popup API calls complete or show precise errors instead of spinning; `scripting.executeScript` returns frame results; and the developer console shows the exact failed API/request/context/source location when a test is intentionally invalid.
