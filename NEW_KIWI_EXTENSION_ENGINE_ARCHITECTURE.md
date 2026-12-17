# नया Kiwi Extension Engine (`:kiwi-extension-engine`) — पूरा आर्किटेक्चर और इम्प्लीमेंटेशन प्लान

> **लक्ष्य:** पुराने `:extension-engine` को पूरी तरह सुरक्षित/अछूता रखते हुए एक नया, मॉड्यूलर `:kiwi-extension-engine` बनाना, जो `kiwi-extensions/` और `kiwi-chrome-extensions/` के असली आर्किटेक्चर के अनुसार काम करे और आपके **V8 इंजन (`:extension-v8-runtime`)**, **AdBlock Rust इंजन (`:adblock-rust-engine`)**, **WebView इंजन (Blink की जगह)**, और सभी ब्राउज़र मॉड्यूल्स से प्रॉपर कनेक्ट हो।

---

## भाग 1: कीवी ब्राउज़र (Kiwi Browser) का पूरा ढांचा — वह कैसे रखता, रन करता और UI दिखाता है

### 1.1 एक्सटेंशन को कैसे रखता है (Storage & Manifest Structure)
`kiwi-extensions/` और `kiwi-chrome-extensions/` के अनुसार कीवी हर एक्सटेंशन को एक तय डायरेक्टरी और मेटाडेटा सिस्टम में रखता है:
1. **अनपैक्ड एक्सटेंशन डायरेक्टरी:** प्रत्येक एक्सटेंशन अपनी ID के नाम के फोल्डर में अनपैक होकर रहता है (`manifest.json`, `_locales/*/messages.json`, `background` / `service_worker`, `content_scripts`, `web_accessible_resources`, DNR `rulesets/`, और `icons/`)।
2. **मैनिफेस्ट हैंडलर्स (`kiwi-extensions/common/manifest_handlers/`):**
   - `CSPInfo` (`csp_info.h`): `extension_pages` और `sandbox` पेजों के लिए Content-Security-Policy।
   - `IncognitoInfo` (`incognito_info.h`): `spanning`, `split`, या `not_allowed` मोड।
   - `WebAccessibleResourcesInfo` (`web_accessible_resources_info.h`): कौन-से रिसोर्स किस वेबसाइट (`matches`) को दिखेंगे।
   - `OptionsPageInfo` (`options_page_info.h`), `ExtensionActionHandler` (`extension_action_handler.h`), `BackgroundInfo` (`background_info.h`)।
3. **रजिस्ट्री व लाइफसाइकिल (`chrome/browser/extensions/`):** `ExtensionService` और `ExtensionRegistry` एक्सटेंशन की स्थिति (`enabled`, `disabled`, `terminated`, `generationId`) व `ExtensionPrefs` को मैनेज करते हैं।

### 1.2 एक्सटेंशन को कैसे रन करता है (Execution & Process Isolation)
1. **Browser Process (मुख्य नियंत्रण):** `ExtensionService`, `WebRequest`, `DeclarativeNetRequest`, `Tabs`, `Cookies`, `Proxy`, `Bookmarks`, `History`, `Downloads` जैसे सभी ब्राउज़र APIs यहीं चलते हैं।
2. **Isolated Worker / Renderer Process (V8 आइसोलेशन):** एक्सटेंशन का JavaScript (MV3 Service Worker / Background) मुख्य ब्राउज़र प्रोसेस से अलग V8 आइसोलेट में चलता है और IPC/Mojo के ज़रिए ब्राउज़र प्रोसेस से बात करता है।
3. **Content Scripts (Blink / Web Page में):** वेब पेजों में `document_start`, `document_end`, `document_idle` पर **Isolated World** में स्क्रिप्ट्स इंजेक्ट होती हैं ताकि पेज की JS से टकराव न हो।

### 1.3 कीवी का UI कैसा होता है (`chrome/browser/ui/extensions/` व `resources/extensions/`)
1. **Toolbar Action & Badge:** हर एक्सटेंशन का आइकन, बैज टेक्स्ट/रंग, टूलटिप और क्लिक करने पर खुलने वाला `default_popup`।
2. **Popup / Options / SidePanel Pages:** ये असली HTML/JS वेब पेज होते हैं जिन्हें `chrome.*` APIs का पूरा एक्सेस मिलता है।
3. **Extensions Manager (`chrome://extensions`):** सभी इंस्टॉल्ड एक्सटेंशन की लिस्ट, Enable/Disable टॉगल, Details, Permissions, Incognito/File access टॉगल, CRX/ZIP लोडर और Developer Mode।

---

## भाग 2: नए `:kiwi-extension-engine` का मॉड्यूलर आर्किटेक्चर (आपके बैकएंड के लिए)

```mermaid
flowchart TB
    subgraph APP["Swift Browser App & Browser UI"]
        UI["KiwiExtensionUiHost<br/>(Popup WebView, Options WebView,<br/>Extensions Manager, Toolbar Action)"]
    end

    subgraph NEW_ENG[":kiwi-extension-engine (नया मॉड्यूलर इंजन — पुराना :extension-engine अछूता)"]
        CORE["KiwiExtensionEngine.kt<br/>(Lifecycle, Manifest, Storage, API Router)"]
        CPP["libkiwi_extension_core.so (C++17)<br/>(ManifestHandler, ServiceCore, UrlMatcher,<br/>ScriptEngine, UiPrefsCore, JNI)"]
        CORE <--> CPP
    end

    subgraph V8["1. अलग V8 इंजन (:extension-v8-runtime)"]
        V8SVC["Isolated :v8worker Process<br/>libNativeScript.so (V8 14.9.207.39)<br/>liborion_extension_v8.so"]
    end

    subgraph RUST["2. AdBlock Rust इंजन (:adblock-rust-engine)"]
        ABR["BraveAdBlockEngine<br/>(DNR, Network Filter, Privacy URL Cleaner, Scriptlets)"]
    end

    subgraph WEBVIEW["3. WebView इंजन (Blink की जगह AndroidX WebView)"]
        WV["Web Tabs + Content Scripts (ISOLATED/MAIN)<br/>Popup/Options/Offscreen WebViews<br/>ProxyController + shouldInterceptRequest"]
    end

    subgraph BACKEND["4. मॉड्यूलर ब्राउज़र बैकएंड"]
        MODS[":tab-engine | :cookie-engine | :bookmark-engine<br/>:history-engine | :download-engine | :notification-engine<br/>:permission-engine | :vpn-engine | :developer-tools-engine"]
    end

    UI <--> CORE
    CORE <-->|"Binder AIDL IPC"| V8SVC
    CORE <-->|"DNR & Request Filter"| ABR
    CORE <-->|"WebMessage / WorldBridge / Intercept"| WV
    CORE <-->|"Modular Adapters"| MODS
```

### जिम्मेदारियों का स्पष्ट बंटवारा (जैसा आपने तय किया है)
1. **V8 के लिए अलग V8 इंजन (`:extension-v8-runtime`):**
   - सभी MV3 Service Workers और बैकग्राउंड JS लॉजिक आइसोलेटेड `:v8worker` प्रोसेस में `RemoteV8WorkerClient` / `IV8WorkerService` AIDL के ज़रिए चलेंगे।
2. **C++ मुख्य फ़िल्टर/DNR के साथ AdBlock Rust इंजन (`:adblock-rust-engine`):**
   - नेटवर्क रिक्वेस्ट इंटरसेप्शन, `declarativeNetRequest` रूल्स, और एड/ट्रैकर ब्लॉकिंग के लिए `BraveAdBlockEngine` और C++17 `libkiwi_extension_core.so` मिलकर काम करेंगे।
3. **Blink की जगह WebView इंजन (`androidx.webkit`):**
   - वेब टैब्स, Content Scripts (`WebViewCompat.addDocumentStartJavaScript`), Popup/Options/Offscreen WebViews, और `ProxyController` के ज़रिए प्रॉक्सी ओवरराइड्स WebView पर चलेंगे।
4. **मॉड्यूलर बैकएंड कनेक्शन:**
   - हर ब्राउज़र फीचर अपने मॉड्यूल (`:tab-engine`, `:cookie-engine`, `:bookmark-engine`, `:history-engine`, `:download-engine`, `:notification-engine`, `:permission-engine`, `:vpn-engine`, `:developer-tools-engine`) से सीधे जुड़ा होगा।

---

## भाग 3: चरण-दर-चरण इम्प्लीमेंटेशन प्लान

| चरण | काम | मुख्य फाइलें / मॉड्यूल |
|---|---|---|
| **Phase 1: मॉड्यूल व C++17 कोर** | `:kiwi-extension-engine` Gradle मॉड्यूल (`build.gradle.kts` तैयार), `libkiwi_extension_core.so` में Kiwi Manifest Handlers, ServiceCore, UrlMatcher, UiPrefsCore व JNI | `kiwi-extension-engine/build.gradle.kts`, `src/main/cpp/kiwi_extension_core.*` |
| **Phase 2: V8 इंजन कनेक्शन** | `:kiwi-extension-engine` को `:extension-v8-runtime` (`RemoteV8WorkerClient`, `IV8WorkerService`) से जोड़ना ताकि MV3 Service Workers आइसोलेटेड `:v8worker` में चलें | `KiwiV8WorkerBridge.kt` |
| **Phase 3: AdBlock Rust + WebView कनेक्शन** | `BraveAdBlockEngine` (`:adblock-rust-engine`) से DNR/नेटवर्क फ़िल्टरिंग और WebView (`shouldInterceptRequest`, Content Scripts, ProxyController) कनेक्ट करना | `KiwiNetworkInterceptor.kt`, `KiwiWebViewBridge.kt` |
| **Phase 4: मॉड्यूलर ब्राउज़र APIs** | `:tab-engine`, `:cookie-engine`, `:bookmark-engine`, `:history-engine`, `:download-engine`, `:vpn-engine`, `:developer-tools-engine` के साथ अडैप्टर्स जोड़ना | `KiwiBrowserBackendAdapters.kt` |
| **Phase 5: Kiwi-स्टाइल UI व `settings.gradle.kts`** | Popup WebView, Options WebView, Toolbar Action Badge, और Extensions Manager UI तैयार करके `:kiwi-extension-engine` को `settings.gradle.kts` में जोड़ना | `KiwiExtensionUi.kt`, `settings.gradle.kts` |
