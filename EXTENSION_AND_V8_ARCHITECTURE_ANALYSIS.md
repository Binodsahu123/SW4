# Swift Browser — एक्सटेंशन इंजन व V8 रनटाइम आर्किटेक्चर एनालिसिस

> **विश्लेषण तिथि:** 2026-12-16  
> **स्कोप:** पूरा Swift Browser Gradle प्रोजेक्ट (`settings.gradle.kts`), `:extension-engine` (Kotlin + `libswift_extension_core.so`), `:extension-v8-runtime` (Kotlin + `liborion_extension_v8.so` + `libNativeScript.so`), और अपस्ट्रीम Kiwi रेफरेंस फोल्डर्स (`kiwi-extensions/` व `kiwi-chrome-extensions/`)।

---

## 1. पूरे प्रोजेक्ट की संरचना (`SwiftBrowser`)

`settings.gradle.kts` के अनुसार यह एक **40-मॉड्यूल Android Gradle प्रोजेक्ट** है (`compileSdk = 36`, `minSdk = 24`, Android NDK `28.2.13676358`):

- **ऐप व मुख्य ब्राउज़र लेयर:** `:app`, `:browser-engine`, `:tab-engine`, `:ui-core`, `:desktop-engine`, `:developer-tools-engine`
- **एक्सटेंशन व नेटिव रनटाइम लेयर:** `:extension-engine`, `:extension-v8-runtime`, `:adblock-rust-engine`
- **ब्राउज़र कोर सर्विसेज़ (जिनसे एक्सटेंशन APIs डेटा/एक्शन लेती हैं):** `:bookmark-engine`, `:history-engine`, `:download-engine`, `:download-ui-engine`, `:cookie-engine`, `:notification-engine`, `:permission-engine`, `:security-engine`, `:search-engine`, `:database-core`, `:network-core`, `:vpn-engine`, `:privacy-shield-engine`
- **अन्य फीचर मॉड्यूल:** `:ai-engine`, `:analytics-core`, `:antivirus-engine`, `:audio-engine`, `:backup-engine`, `:battery-saver-engine`, `:data-saver-engine`, `:image-engine`, `:network-stats-engine`, `:news-engine`, `:password-engine`, `:private-mode-engine`, `:private-storage-engine`, `:reader-engine`, `:settings-engine`, `:translate-engine`, `:video-engine`, `:weather-engine`, `:web-studio`
- **अपस्ट्रीम Kiwi रेफरेंस फोल्डर्स (Gradle में शामिल नहीं):** `kiwi-extensions/` (569 फाइलें) और `kiwi-chrome-extensions/` (707 फाइलें)

---

## 2. 3-टियर प्रोसेस और नेटिव आर्किटेक्चर

```mermaid
flowchart TB
    subgraph T1["TIER 1: Main Browser Process (com.swift.browser)"]
        EE["ExtensionEngineImpl.kt<br/>(214 Kotlin files)"]
        CORE["libswift_extension_core.so<br/>(C11 + C++17, 91 files)<br/>NativeExtensionCoreBridge.kt"]
        RUST["adblock-rust-engine<br/>(DNR Accelerator)"]
        ENG["Browser Engines<br/>(tab, bookmark, history, cookie,<br/>download, notification, permission, vpn)"]
        EE --> CORE
        EE --> RUST
        EE --> ENG
    end

    subgraph IPC["Binder AIDL IPC (IV8WorkerService / IV8WorkerHostCallback)"]
        CLIENT["RemoteV8WorkerClient.kt"]
        SVC["V8WorkerProcessService.kt"]
        CLIENT <--> SVC
    end

    subgraph T2["TIER 2: Isolated :v8worker Process"]
        V8K["V8Runtime / V8IsolateManager<br/>(20 Kotlin files)"]
        ORION["liborion_extension_v8.so<br/>(C11 + C++20, 30 files)<br/>V8NativeBridge.kt"]
        NS["libNativeScript.so<br/>(@nativescript/android@9.1.1, V8 14.9.207.39)"]
        SVC --> V8K --> ORION --> NS
    end

    subgraph T3["TIER 3: Web & Extension Surfaces (AndroidX WebView)"]
        TAB["Web Tabs + Content Scripts<br/>(ISOLATED / USER_SCRIPT / MAIN)"]
        POP["Extension Popups / Options / Offscreen<br/>(Synthetic origin + ProxyController)"]
    end

    EE <--> CLIENT
    EE <--> TAB
    EE <--> POP
```

---

## 3. `:extension-engine` मॉड्यूल का विश्लेषण

- **फाइल काउंट:** **214** Kotlin फाइलें + **91** C/C++/Header फाइलें (`extension-engine/src/main/cpp/`).
- **प्रमुख Kotlin एंट्रीपॉइंट्स:**
  - `ExtensionEngineImpl.kt`: एक्सटेंशन इंस्टॉल (`installMutex`), इनेबल/डिसेबल, क्वारंटाइन, डेलिगेट मैनेजमेंट और सभी APIs का मुख्य कोऑर्डिनेटर।
  - `V8ServiceWorkerBackend.kt`: MV3 Service Workers को आइसोलेटेड `:v8worker` प्रोसेस में `RemoteV8WorkerClient` के ज़रिए चलाता है (ताकि `libNativeScript.so` मुख्य UI/WebView प्रोसेस में न लोड हो), और OkHttp आधारित `fetch`/`WebSocket` बैकएंड देता है।
  - `NativeExtensionCoreBridge.kt`: `System.loadLibrary("swift_extension_core")` से C++ कोर को लोड करता है।
  - `RuntimeBridge.kt`, `ContentScriptManager.kt`, `ServiceWorkerLifecycleManager.kt`, और `Extension*Adapter.kt` (Tabs, Windows, TabGroups, Cookies, Bookmarks, History, Downloads, DNR, WebRequest, Proxy, Privacy, Scripting, Offscreen, DevTools आदि)।
- **नेटिव C/C++17 लाइब्रेरी (`libswift_extension_core.so`):**
  - `extension-engine/src/main/cpp/CMakeLists.txt` द्वारा बिल्ड होती है (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)।
  - **कोर इंजन फाइलें (`extension_core/`):**
    - `kiwi_crx_stream_parser.c` (CRX2/CRX3/ZIP पार्सर)
    - `kiwi_url_pattern_matcher.cpp` (Chrome MatchPattern इवेलुएटर)
    - `kiwi_script_injection_engine.cpp` (`run_at` / frame / world मैचिंग)
    - `kiwi_dnr_matcher.cpp` (MV3 Declarative Net Request इंजन)
    - `kiwi_proxy_pac_engine.cpp` (PAC JS/रूल पार्सर व बायपास मैचर)
    - `kiwi_alarm_manager.cpp`, `kiwi_web_request_router.cpp`, `kiwi_sockets_engine.cpp`, `kiwi_extension_service_core.cpp`, `isolated_world_manager.cpp`, `main_world_executor.cpp`
  - **मॉड्यूलर C++ API फाइलें (`extension_core/apis/`):** `kiwi_tabs_windows_sessions_api.cpp`, `kiwi_cookies_api.cpp`, `kiwi_browsing_data_api.cpp`, `kiwi_downloads_api.cpp`, `kiwi_bookmarks_history_topsites_api.cpp`, `kiwi_settings_privacy_devtools_api.cpp`, `kiwi_sockets_*_api.cpp`, `kiwi_usb_api.cpp`, `kiwi_hid_api.cpp`, `kiwi_bluetooth_api.cpp` आदि 25+ API फाइलें।
  - **JNI ब्रिज:** `extension_core/extension_core_jni.cpp`।

---

## 4. `:extension-v8-runtime` मॉड्यूल का विश्लेषण

- **फाइल काउंट:** **20** Kotlin फाइलें + **30** C/C++/Header फाइलें (`extension-v8-runtime/src/main/cpp/`) + **2** AIDL फाइलें।
- **आइसोलेटेड प्रोसेस:** `extension-v8-runtime/src/main/AndroidManifest.xml` में `V8WorkerProcessService` को `android:process=":v8worker"` के रूप में घोषित किया गया है।
- **V8 बाइनरी कॉन्ट्रैक्ट (`extension-v8-runtime/build.gradle.kts`):**
  - `@nativescript/android@9.1.1` से चारों ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) के लिए `libNativeScript.so` (V8 `14.9.207.39`) प्राप्त किया जाता है।
  - `V8NativeBridge.kt` लोडिंग क्रम: `c++_shared` → `NativeScript` → `orion_extension_v8`।
- **AIDL IPC कॉन्ट्रैक्ट:**
  - `IV8WorkerService.aidl`: `startWorker`, `evaluateEvent`, `resolveHostCall`, `scheduleNativeTimer`, `configureExtensionPolicy`, `updateExtensionPermissions`, `terminateWorker`, `getHeapUsage`।
  - `IV8WorkerHostCallback.aidl`: `onWorkerStartupResult`, `onEventResult`, `onHostApiCall`, `onWorkerCrash`, `onConsoleLog`।
- **नेटिव C++20/C11 लाइब्रेरी (`liborion_extension_v8.so`):**
  - **V8 होस्टिंग:** `v8_runtime.cpp`, `v8_isolate_manager.cpp`, `v8_context.cpp`, `v8_value_converter.cpp`, `v8_host_api.cpp`, `v8_jni.cpp`।
  - **Kiwi-स्टाइल नेटिव गार्ड व डिस्पैच:**
    - `kiwi_os_signal_guard.c` (नेटिव फॉल्ट गार्ड)
    - `kiwi_permission_gate.cpp` (IPC से पहले दो-स्तरीय API व Host परमिशन चेक)
    - `kiwi_extension_api_dispatcher.cpp` (`:v8worker` के अंदर ही तेज़ स्थानीय API डिस्पैच)
    - `kiwi_extension_registry.cpp`, `kiwi_message_router.cpp`, `kiwi_process_manager.cpp`, `kiwi_service_worker_task_queue.cpp`, `kiwi_url_loader_factory.cpp`।

---

## 5. अपस्ट्रीम Kiwi फोल्डर्स का रोल (`kiwi-extensions/` व `kiwi-chrome-extensions/`)

- **`kiwi-extensions/`** (`569` फाइलें, `4.9M` ऑन-डिस्क): `kiwibrowser/src.next` (`kiwi` ब्रांच) के `extensions/` का पूरा कोड (`browser/`, `common/`, `common/manifest_handlers/`)।
- **`kiwi-chrome-extensions/`** (`707` फाइलें, `7.7M` ऑन-डिस्क): `kiwibrowser/src.next` (`kiwi` ब्रांच) के `chrome/browser/extensions/`, `chrome/browser/resources/extensions/`, `chrome/browser/ui/extensions/`, व `chrome/android/` एक्सटेंशन ड्रॉएबल्स।
- **इस्तेमाल का तरीका:** दोनों फोल्डर Chromium/GN ट्री (`//base`, `//content`, `//mojo`) पर निर्भर हैं, इसलिए ये `settings.gradle.kts` में शामिल नहीं हैं। इन्हें रेफरेंस के तौर पर रखकर इनका व्यवहार `:extension-engine` (`extension_core/` व `extension_core/apis/`) और `:extension-v8-runtime` (`kiwi_permission_gate.cpp`, `kiwi_extension_api_dispatcher.cpp`) की स्टैंडअलोन C++17/C++20 फाइलों में 1-से-1 पोर्ट किया जाता है।
