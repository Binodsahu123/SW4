# Kiwi Extension Engine — Master Plan (मास्टर प्लान)

**दिनांक:** 2026-12-18  
**स्थिति:** स्वीकृत मास्टर प्लान (कोड एडिट से पहले के सभी नियम लॉक)

---

## 1. सख्त नियम (Non-Negotiable Rules)

1. **Kiwi के मूल बैकअप की सुरक्षा:** `kiwi-upstream-extensions/` एक अलग रेफरेंस/बैकअप फोल्डर के रूप में सुरक्षित रहेगा।
2. **कोई नया फालतू कस्टम कोड नहीं — एक-एक अपस्ट्रीम फाइल का रूपांतरण:**
   - अलग स्वतंत्र मॉड्यूल (`:kiwi-extension-engine`) के अंदर Kiwi की असली C/C++ और JS/TS/HTML फाइलों को ही रखा जाएगा।
   - हर एक फाइल को एक-एक करके एनालाइज़ किया जाएगा और **उन्हीं फाइलों के अंदर** (उन्हीं की भाषा — C++17 / JS में) Chromium डेस्कटॉप/Blink डिपेंडेंसीज़ हटाकर उन्हें Android बैकएंड से प्रॉपर कनेक्ट किया जाएगा। नया नकली/कस्टम UI या समानांतर फाइल नहीं बनाई जाएगी।
3. **अन्य मॉड्यूल्स को छूना तक नहीं है (Strict Module Boundary):**
   - `:desktop-engine`, `:extension-engine` (पुराना डिफ़ॉल्ट), `:tab-engine`, `:cookie-engine`, `:bookmark-engine`, `:history-engine`, `:download-engine`, `:vpn-engine`, `:adblock-rust-engine`, `:extension-v8-runtime`, `:notification-engine`, `:search-engine` — **इनमें से किसी भी मॉड्यूल में एक भी लाइन का बदलाव नहीं किया जाएगा।**
   - सारा एकीकरण व कनेक्शन सिर्फ़ **`:kiwi-extension-engine`**, **`:browser-engine`** (WebView/UI होस्टिंग), और **`app`** (केवल आवश्यकता अनुसार वायरिंग) के अंदर ही होगा, और बाकी मॉड्यूल्स से सिर्फ़ उनके मौजूदा पब्लिक APIs को कॉल करके जुड़ा जाएगा।
4. **Kiwi का UI और डाउनलोडिंग सिस्टम बिल्कुल वही रहेगा:**
   - `chrome/browser/resources/extensions/` का पूरा WebUI (`extensions-manager`, `detail-view`, `options-dialog`, `pack-dialog`, `error-page`, `toolbar`) और डाउनलोड/इंस्टॉलिंग सिस्टम (WebStore 1-क्लिक, `.crx`, `.zip`, `Load Unpacked`) हूबहू वही रहेगा।

---

## 2. इंजन आर्किटेक्चर और बैकएंड मैपिंग

| Kiwi / Chromium लेयर | Swift Browser बैकएंड इंजन | कनेक्शन का तरीका (बिना मॉड्यूल बदले) |
|---|---|---|
| **Blink / Renderer** | **Android System WebView** (`:browser-engine`) | `chrome-extension://<id>/...` पेज, Popup, Options, SidePanel और Content Scripts (`ISOLATED` व `MAIN` world, `document_start`/`end`/`idle`) |
| **V8 / Service Worker** | **`:extension-v8-runtime`** (`RemoteV8WorkerClient`) | `:v8worker` प्रोसेस में MV3 Service Workers / Background Scripts का पूरा लाइफसाइकिल और `chrome.*` इवेंट्स |
| **C++ नेटवर्क / DNR ब्लॉकिंग** | **`:adblock-rust-engine`** (`BraveAdBlockEngine`) | `declarativeNetRequest` और `webRequest` रूल्स को Rust एडब्लॉक इंजन की मौजूदा API पर रूट करना |
| **Kiwi C++17 Extension Core** | **`:kiwi-extension-engine`** (`libkiwi_extension_core.so`) | `kiwi-upstream-extensions/` से ली गई असली C++ फाइलों को एक-एक करके C++17 Android/JNI के अनुकूल ढालना |

---

## 3. एक-एक फाइल को एनालाइज़ और कनेक्ट करने की चरणबद्ध प्रक्रिया

### चरण 1: स्वतंत्र `:kiwi-extension-engine` मॉड्यूल और फाइल-बाय-फाइल C++ पोर्टिंग
- `:kiwi-extension-engine` मॉड्यूल में `kiwi-upstream-extensions/` से वास्तविक अपस्ट्रीम C/C++ फाइलें लाना (`extensions/common/`, `extensions/browser/`, `chrome/browser/extensions/`)।
- हर फाइल को एक-एक करके एनालाइज़ करना और सीधे उसी फाइल में बदलाव करके:
  1. `constants`, `extension_id`, `url_pattern`, `url_pattern_set`, `csp_validator`, `error_utils`
  2. `manifest_handlers/` (`background_info`, `content_scripts_handler`, `incognito_info`, `options_page_info`, `web_accessible_resources_info`, `permissions_parser`)
  3. `extension_registry`, `crx_file` (CRX2/CRX3 वेरिफायर), `crx_installer`, `zipfile_installer`, `webstore_installer`
  4. `CMakeLists.txt` और `JNI` ब्रिज से `libkiwi_extension_core.so` बिल्ड करना।

### चरण 2: Kiwi WebUI और डाउनलोडिंग/इंस्टॉलिंग सिस्टम को जोड़ना
- `kiwi-upstream-extensions/chrome/browser/resources/extensions/` की सभी `.ts`/`.html` फाइलों को ES-मॉड्यूल `.js` में कम्पाइल करके `:kiwi-extension-engine/src/main/assets/kiwi_extensions_ui/` में रखना।
- WebView में same-origin `https://kiwi-extensions.local/` से सर्व करना (CORS मुक्त)।
- WebUI की `chrome.developerPrivate` व `chrome.management` कॉल्स को सीधे `libkiwi_extension_core.so` से जोड़ना।
- Chrome Web Store `.crx` डाउनलोड, `.zip` इम्पोर्ट और `Load Unpacked` को आपके मौजूदा पॉपअप डायलॉग्स (`WebStoreInstallDialog`, `ExtensionPermissionDialog`, `ExtensionZipImportDialog`, `ExtensionPopupBottomSheet`) से जोड़ना।

### चरण 3: `:browser-engine` के भीतर V8, AdBlock Rust और WebView वायरिंग
*(अन्य किसी भी मॉड्यूल को बदले बिना, सिर्फ़ `:browser-engine` और `:kiwi-extension-engine` के अंदर)*
- **V8 कनेक्शन:** हर enabled एक्सटेंशन के लिए `:extension-v8-runtime` की मौजूदा `RemoteV8WorkerClient` / `IV8WorkerService` API के ज़रिए सर्विस वर्कर स्टार्ट करना और `chrome.*` मैसेजिंग रूट करना।
- **AdBlock Rust कनेक्शन:** `declarativeNetRequest` / `webRequest` कॉल्स को `:adblock-rust-engine` की मौजूदा API से जोड़ना।
- **WebView कनेक्शन:** `BrowserWebViewController` / `WebViewCoreCallbackEngine` से कंटेंट स्क्रिप्ट्स, WebStore डाउनलोड इंटरसेप्शन, और एक्सटेंशन पॉपअप/साइड-पैनल चलाना (`desktop-engine` के हुक्स को बिना तोड़े)।

### चरण 4: सभी `chrome.*` APIs की मैपिंग (बिना मॉड्यूल बदले सिर्फ़ पब्लिक API कॉल)
| API ग्रुप | `chrome.*` APIs | कहाँ रूट होगा |
|---|---|---|
| **UI / मैनेजमेंट** | `developerPrivate`, `management`, `webstorePrivate` | `libkiwi_extension_core.so` + इंस्टॉल पॉपअप डायलॉग्स |
| **MV3 / बैकग्राउंड** | `runtime`, `storage`, `alarms`, `i18n`, `permissions`, `offscreen` | `:extension-v8-runtime` + एक्सटेंशन स्टोरेज |
| **नेटवर्क / ब्लॉकिंग** | `declarativeNetRequest`, `webRequest`, `webNavigation` | `:adblock-rust-engine` + WebView नेविगेशन कॉलबैक्स |
| **टैब व स्क्रिप्टिंग** | `tabs`, `windows`, `scripting`, `activeTab`, `sidePanel`, `action` | `:tab-engine` (कॉल-ओनली) + `:browser-engine` WebView |
| **ब्राउज़र डेटा** | `cookies`, `bookmarks`, `history`, `downloads`, `browsingData`, `notifications`, `contextMenus`, `commands`, `search` | `:cookie-engine`, `:bookmark-engine`, `:history-engine`, `:download-engine`, `:notification-engine`, `:search-engine` (कॉल-ओनली) |
| **प्रॉक्सी / प्राइवेसी** | `proxy`, `privacy`, `contentSettings` | `:vpn-engine` (कॉल-ओनली) + WebView Settings |
| **डेस्कटॉप/हार्डवेयर** | `usb`, `hid`, `serial`, `enterprise.*`, `system.*` | `deny-by-default` गेट → साफ़ `NOT_IMPLEMENTED` |

### चरण 5: Blink बनाम Android System WebView रिसर्च (कहाँ ब्लॉक होता है और कैसे हल होगा)

Android System WebView और डेस्कटॉप Blink के बीच के 6 मुख्य तकनीकी अंतर और उनके समाधान नीचे तय किए गए हैं:

| # | हिस्सा | Blink (Kiwi Desktop) में कैसे चलता है | Android WebView में कहाँ ब्लॉक होता है | हमारे मास्टर प्लान में समाधान (बिना अन्य मॉड्यूल बदले) |
|---|---|---|---|---|
| **1** | **Custom Schemes & CORS** (`chrome://`, `chrome-extension://`) | `URLDataSource` / `ExtensionURLLoaderFactory` नेटिव रूप से सर्व करता है; CORS ब्लॉक नहीं होता। | WebView में कस्टम स्कीम पर ES Module `import` और `fetch()` CORS से ब्लॉक हो जाते हैं। | `shouldInterceptRequest` में same-origin HTTPS वर्चुअल होस्ट (`https://kiwi-extensions.local/`, `https://<id>.chromiumapp.local/`) पर `Access-Control-Allow-Origin: *` और सही MIME टाइप के साथ सर्व करना। |
| **2** | **Content Scripts** (`ISOLATED` vs `MAIN` world, `document_start`) | Blink अलग V8 `ISOLATED` world बनाता है और DOM बनने से पहले `document_start` चलाता है। | WebView `evaluateJavascript` हमेशा `MAIN` world में चलता है और `onPageStarted` पर DOM तैयार नहीं होता। | `MAIN` के लिए सीधा इंजेक्शन; `ISOLATED` के लिए क्लोज़र + आइसोलेटेड `chrome.*` शैडो प्रॉक्सी; `document_start` के लिए `WebViewCompat.addDocumentStartJavaScript` + `onPageCommitVisible` फ़ॉलबैक। |
| **3** | **Site CSP Bypass** (`fetch`/`XHR` from extensions) | एक्सटेंशन कंटेंट स्क्रिप्ट होस्ट पेज के `connect-src` CSP से बाईपास रहती है। | WebView में पेज का सख्त CSP एक्सटेंशन के क्रॉस-ओरिजिन `fetch()` को ब्लॉक कर देता है। | एक्सटेंशन की क्रॉस-ओरिजिन नेटवर्क कॉल्स को WebView से नहीं, बल्कि `JavascriptInterface` → V8/Native HTTP ब्रिज से प्रॉक्सी करना। |
| **4** | **DNR / `webRequest`** (`block`, `redirect`, `modifyHeaders`) | Chromium `NetworkService` लाइव 3xx रीडायरेक्ट और हेडर एडिट कर सकता है। | WebView `shouldInterceptRequest` से HTTP 3xx रीडायरेक्ट सिंथेसाइज़ नहीं हो सकता। | `block` रूल्स सीधे `:adblock-rust-engine` (`BraveAdBlockEngine`) में ब्लॉक होंगे; `redirect`/`modifyHeaders` वाले मैच्ड URLs को नेटिव HTTP से फ़ेच करके `WebResourceResponse` लौटाना। |
| **5** | **MV3 Service Workers** | टैब बंद होने पर भी Chromium Service Worker चलता रहता है। | WebView में बैकग्राउंड वर्कर टैब पर निर्भर रहता है और `chrome.*` API नहीं मिलती। | सारे MV3 Service Workers WebView से बाहर आपके आइसोलेटेड `:extension-v8-runtime` (`V8WorkerProcessService` / `RemoteV8WorkerClient`) में चलेंगे। |
| **6** | **File Picker & Popups** (`Load Unpacked`, `action.openPopup`) | डेस्कटॉप फ़ाइल डायलॉग और पॉपअप विंडो अपने-आप खुलती हैं। | WebView में फोल्डर पिकर (`webkitdirectory`) व एक्सटेंशन पॉपअप खुद नहीं खुलते। | `WebChromeClient.onShowFileChooser` + Android SAF (`OPEN_DOCUMENT_TREE`) और `ExtensionPopupBottomSheet` से जोड़ना। |

---

### चरण 6: वेरिफिकेशन और Release APK बिल्ड
- `:kiwi-extension-engine` यूनिट टेस्ट्स + GitHub Actions पर `assembleRelease` + `apksigner verify`।
- असली एक्सटेंशन (**uBlock Origin**, **Dark Reader**, **Tampermonkey**) इंस्टॉल करके एंड-टू-एंड टेस्टिंग (Install → Enable → V8 Background → Content Script → Popup → Disable/Remove), साथ ही `Desktop site` टॉगल भी सुरक्षित रहे।
