# Kiwi-style Extension API Upgrade — Work-in-Progress Package

**Package date:** 15 December 2026  
**Baseline source:** `SwiftBrowser-updated-20261215.zip`  
**Scope:** Existing Swift Browser architecture; Android WebView remains the browser engine, while the existing Kotlin extension host and isolated V8 worker remain the extension runtime.

## What this ZIP contains

This is the complete Android Studio project from the active workspace, with the API and runtime changes present at package time. It is not a newly built APK.

- Existing files changed: **42**
- New files added: **5**
- Total changed/added files: **47**

## Work areas represented in the source

### Tab/browser APIs (10 files)
- `browser-engine/src/main/java/com/swift/browser/browserengine/BrowserModels.kt`
- `browser-engine/src/main/java/com/swift/browser/browserengine/BrowserWebViewController.kt`
- `browser-engine/src/main/java/com/swift/browser/browserengine/BrowserWebViewSettings.kt`
- `tab-engine/src/main/java/com/swift/browser/tabengine/api/TabEngineApi.kt`
- `tab-engine/src/main/java/com/swift/browser/tabengine/engine/TabEngine.kt`
- `tab-engine/src/main/java/com/swift/browser/tabengine/engine/TabGroupEngine.kt`
- `tab-engine/src/main/java/com/swift/browser/tabengine/model/TabModel.kt`
- `tab-engine/src/main/java/com/swift/browser/tabengine/repository/TabRepository.kt`
- `tab-engine/src/test/java/com/swift/browser/tabengine/PrivateTabEngineTest.kt`
- `tab-engine/src/test/java/com/swift/browser/tabengine/TabEngineTest.kt`

### Extension API routing/adapters/capability (22 files)
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ChromeCoreApiCoverage.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ContentScriptManager.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionAdvancedApiCapabilityMatrix.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionBrowsingDataAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionCapabilityMatrix.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionContentSettingsAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionCookieAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionEngineApi.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionEngineImpl.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionPlatformApisAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionPrivacyAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionRealApiSurface.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionScriptingAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionTabGroupsAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionTabsAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionWindowsAdapter.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ui/DeveloperConsolePanel.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/ContentScriptExecutionTest.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ExtensionApiMethodSupportCatalog.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/TabGroupIdMapper.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/ExtensionApiMethodSupportCatalogTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/TabGroupIdMapperTest.kt`

### Worker/runtime bridge and V8 (9 files)
- `extension-engine/src/main/java/com/swift/browser/extensionengine/RuntimeBridge.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/ServiceWorkerLifecycleManager.kt`
- `extension-engine/src/main/java/com/swift/browser/extensionengine/V8ServiceWorkerBackend.kt`
- `extension-v8-runtime/src/main/cpp/v8_context.cpp`
- `extension-v8-runtime/src/main/cpp/v8_runtime.cpp`
- `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/RemoteV8WorkerClient.kt`
- `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8WorkerBootstrap.kt`
- `extension-v8-runtime/src/main/java/com/swift/browser/extensionv8/V8WorkerProcessService.kt`
- `extension-v8-runtime/src/test/java/com/swift/browser/extensionv8/V8ServiceWorkerFixesVerificationTest.kt`

### Tests (9 files)
- `extension-engine/src/test/java/com/swift/browser/extensionengine/ContentScriptExecutionTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/ExtensionServiceWorkerRuntimeTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/FreezeAndMv3FixesTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/KiwiPermissionsLiveSyncTest.kt`
- `extension-v8-runtime/src/test/java/com/swift/browser/extensionv8/V8ServiceWorkerFixesVerificationTest.kt`
- `tab-engine/src/test/java/com/swift/browser/tabengine/PrivateTabEngineTest.kt`
- `tab-engine/src/test/java/com/swift/browser/tabengine/TabEngineTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/ExtensionApiMethodSupportCatalogTest.kt`
- `extension-engine/src/test/java/com/swift/browser/extensionengine/TabGroupIdMapperTest.kt`

## Important verification status

- The source archive was assembled from the current workspace and compared with the uploaded baseline by SHA-256 content hashes.
- This packaging step does **not** establish that all Chrome/Kiwi APIs are fully implemented or production-compatible.
- No fresh APK was built as part of this packaging step.
- Android Gradle/NDK build and on-device integration tests must be run in the project build environment before installing or shipping an APK.
- Unsupported WebView/platform capabilities must remain explicitly unsupported; they must not return fake success.

## Architectural constraint retained

Kiwi is Chromium-based. Swift Browser continues to use Android WebView as requested. The extension APIs therefore need to dispatch to real Swift modules (tabs, bookmarks, history, cookies, downloads, permissions, scripting, networking, storage, etc.) and to the WebView host where applicable. API compatibility should be described method-by-method, not inferred from namespace names.

## File manifest

See `KIWI_API_UPGRADE_FILE_MANIFEST_2026-12-15.txt` for the exact file-by-file change list.
