# Kiwi Extension Engine — Pure Kiwi Architecture & Rebuild Plan

**दिनांक:** 2026-12-17  
**लक्ष्य:** पुराने `:extension-engine` या किसी भी कस्टम UI से शून्य मिक्सिंग रखते हुए, **100% Kiwi Browser (`kiwibrowser/src.next`) के फ्रंटएंड, UI, इंस्टॉलिंग सिस्टम और API मॉडल** को Swift Browser के समर्पित बैकएंड इंजनों (**WebView + V8 + AdBlock Rust + Kotlin Modules**) से जोड़ना।

---

## 1. इंजन बैकएंड मैपिंग (जो यूज़र ने निर्धारित की है)

| Kiwi / Chromium हिस्सा | Swift Browser का बैकएंड इंजन | ज़िम्मेदारी |
|---|---|---|
| **Blink / Renderer** | **Android System WebView** (`:browser-engine`) | `chrome-extension://<id>/...` पेज, Popup, Options, SidePanel, और Content Scripts (`ISOLATED` व `MAIN` world) |
| **MV3 Service Worker / V8** | **`:extension-v8-runtime`** (`RemoteV8WorkerClient`) | आइसोलेटेड `:v8worker` प्रोसेस में बैकग्राउंड सर्विस वर्कर्स का निष्पादन और `chrome.*` इवेंट्स |
| **C++ नेटवर्क / DNR ब्लॉकिंग** | **`:adblock-rust-engine`** (`BraveAdBlockEngine`) | `declarativeNetRequest` व `webRequest` रूल्स का हाई-स्पीड Rust नेटवर्क ब्लॉकिंग |
| **Kiwi C++17 Extension Core** | **`libkiwi_extension_core.so`** (`:kiwi-extension-engine`) | `kiwibrowser/src.next` से पोर्ट किए गए Manifest Handlers, Registry, URLPattern, ContentScript Matcher, Permission Gate (`deny-by-default`) |
| **ब्राउज़र APIs** | **समर्पित Kotlin मॉड्यूल** | `tabs` (`:tab-engine`), `cookies` (`:cookie-engine`), `bookmarks` (`:bookmark-engine`), `history` (`:history-engine`), `downloads` (`:download-engine`), `proxy` (`:vpn-engine` / `ProxyController`) |

---

## 2. चार-चरणीय निष्पादन योजना

### चरण 1: सिंगल क्लीन अपस्ट्रीम रेफरेंस और मॉड्यूल स्ट्रक्चर
- रूट पर बिखरे डुप्लीकेट फोल्डर (`kiwi-extensions/`, `kiwi-chrome-extensions/`) की जगह `kiwibrowser/src.next` (`kiwi` ब्रांच) का एक **साफ़, अनटच्ड रेफरेंस स्नैपशॉट** एक जगह रखना।
- उसी की साफ़ कॉपी `:kiwi-extension-engine/src/main/cpp/upstream/` (या `upstream/kiwi-src-next/`) और `src/main/assets/kiwi_extensions_ui/` में रखना, ताकि कोई फाइल इधर-उधर न रहे।
- पुराने `:extension-engine` से शून्य फाइल/क्लास मिक्सिंग।

### चरण 2: Kiwi का असली UI (`kiwi_extensions_ui/`) और इंस्टॉलिंग सिस्टम
- `kiwi_extensions_ui/` की **39 TypeScript (`.ts`) और `.html` फाइलों** को बिल्ड-टाइम पर असली `.js` बंडल में कम्पाइल करना (बिना किसी नकली कस्टम HTML कार्ड के), और `chrome://resources/` व `$i18n` शिम के साथ सर्व करना।
- इससे Kiwi का असली `extensions-manager`, `detail-view`, `options-dialog`, `pack-dialog`, `error-page`, `keyboard-shortcuts`, और `toolbar` हूबहू वैसे ही चलेंगे जैसे Kiwi Browser में चलते हैं।
- इंस्टॉलिंग सिस्टम: Chrome Web Store से `.crx` डाउनलोड + `chrome://extensions` से Load `.zip`/`.crx`/Unpacked सीधे `KiwiExtensionEngine` से।

### चरण 3: Kiwi C++17 कोर, V8 Worker, AdBlock Rust और WebView वायरिंग
- `libkiwi_extension_core.so`: `deny-by-default` permission gate, `KiwiManifestHandler`, `KiwiExtensionRegistry`, `KiwiContentScripts`।
- `KiwiV8WorkerBridge`: हर enabled एक्सटेंशन के लिए MV3 Service Worker स्टार्ट करना और `chrome.*` कॉल्स को `:tab-engine`, `:adblock-rust-engine`, `:cookie-engine` आदि पर रूट करना (अन-इम्प्लीमेंटेड APIs पर साफ़ `NOT_IMPLEMENTED` एरर)।
- `KiwiExtensionUiHost`: `*.chromiumapp.local` से एक्सटेंशन पेजों की सर्विंग, और WebView पर `ISOLATED` बनाम `MAIN` world तथा अलग-अलग `document_start`, `document_end`, `document_idle` इंजेक्शन।

### चरण 4: टेस्टिंग व Release APK वेरिफिकेशन
- `:kiwi-extension-engine` के लिए ऑटोमेटेड यूनिट टेस्ट्स चलाना।
- GitHub Actions पर `./gradlew assembleRelease` पास करवाना और असली एक्सटेंशन (जैसे uBlock / Dark Reader) के साथ वेरिफाई करना।
