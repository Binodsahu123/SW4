package com.swift.browser.extensionengine

import android.net.Uri
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Canonical Kiwi-style Desktop Chromium extension execution policy.
 *
 * Aligns Service Workers (:v8worker), extension WebViews (popup, options, side panel, offscreen),
 * Chrome Web Store flows, and protected browser/store host isolation with Chromium desktop parity.
 */
object KiwiDesktopPolicy {

    const val DESKTOP_CHROMIUM_VERSION = ExtensionInstallPolicy.CHROMIUM_MILESTONE_VERSION
    const val DESKTOP_CHROMIUM_MAJOR = ExtensionInstallPolicy.CHROMIUM_USER_AGENT_MILESTONE
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$DESKTOP_CHROMIUM_MAJOR.0.0.0 Safari/537.36"
    const val DESKTOP_NAVIGATOR_PLATFORM = "Linux x86_64"
    const val DESKTOP_SEC_CH_UA =
        "\"Chromium\";v=\"$DESKTOP_CHROMIUM_MAJOR\", \"Google Chrome\";v=\"$DESKTOP_CHROMIUM_MAJOR\", \"Not:A-Brand\";v=\"24\""
    const val DESKTOP_SEC_CH_UA_MOBILE = "?0"
    const val DESKTOP_SEC_CH_UA_PLATFORM = "\"Linux\""

    private val INTERNAL_PROTECTED_SCHEMES = setOf(
        "swift",
        "chrome",
        "chrome-extension",
        "swift-extension",
        "devtools",
        "about",
        "view-source",
        "chrome-search",
        "chrome-native"
    )

    private val PROTECTED_HOSTS = setOf(
        "chromewebstore.google.com",
        "microsoftedge.microsoft.com",
        "addons.mozilla.org",
        "clients2.google.com",
        "update.googleapis.com"
    )

    private val customProtectedHosts = ConcurrentHashMap.newKeySet<String>()

    fun addProtectedHost(host: String) {
        val clean = host.trim().lowercase(Locale.ROOT)
        if (clean.isNotBlank()) {
            customProtectedHosts.add(clean)
        }
    }

    fun clearCustomProtectedHosts() {
        customProtectedHosts.clear()
    }

    /**
     * Enforces Chromium / Kiwi `web_request_permissions.cc` + `extension_injection_host.cc`
     * protection so extensions cannot inject scripts into or intercept/block browser-internal
     * origins, other extension origins, Chrome/Edge extension stores, or update endpoints.
     */
    fun isProtectedFromExtensionAccess(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.ROOT)

        val colonIdx = lower.indexOf(':')
        if (colonIdx > 0) {
            val scheme = lower.substring(0, colonIdx)
            if (scheme in INTERNAL_PROTECTED_SCHEMES) {
                return true
            }
        }

        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
        val host = parsed?.host?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (host.isBlank()) return false

        if (host == "extension.orion.invalid" || host.endsWith(".extension.orion.invalid")) {
            return true
        }
        if (host in PROTECTED_HOSTS || host in customProtectedHosts) {
            if (host == "microsoftedge.microsoft.com") {
                val path = parsed?.encodedPath?.lowercase(Locale.ROOT).orEmpty()
                return path.startsWith("/addons")
            }
            return true
        }
        if (host == "chrome.google.com") {
            val path = parsed?.encodedPath?.lowercase(Locale.ROOT).orEmpty()
            return path.startsWith("/webstore")
        }
        return false
    }

    /**
     * Desktop Chromium navigator identity shim shared across extension UI WebViews,
     * offscreen documents, and Chrome Web Store sessions.
     */
    fun buildDesktopNavigatorShimJs(): String = """
        (function() {
            if (window.__swiftDesktopNavigatorApplied) return;
            window.__swiftDesktopNavigatorApplied = true;
            try {
                var desktopBrands = [
                    { brand: "Chromium", version: "$DESKTOP_CHROMIUM_MAJOR" },
                    { brand: "Google Chrome", version: "$DESKTOP_CHROMIUM_MAJOR" },
                    { brand: "Not:A-Brand", version: "24" }
                ];
                var fullVersions = [
                    { brand: "Chromium", version: "$DESKTOP_CHROMIUM_VERSION" },
                    { brand: "Google Chrome", version: "$DESKTOP_CHROMIUM_VERSION" },
                    { brand: "Not:A-Brand", version: "24.0.0.0" }
                ];
                Object.defineProperty(navigator, 'platform', {
                    get: function() { return "$DESKTOP_NAVIGATOR_PLATFORM"; },
                    configurable: true
                });
                Object.defineProperty(navigator, 'maxTouchPoints', {
                    get: function() { return 0; },
                    configurable: true
                });
                Object.defineProperty(navigator, 'userAgentData', {
                    get: function() {
                        return {
                            brands: desktopBrands,
                            mobile: false,
                            platform: "Linux",
                            getHighEntropyValues: function() {
                                return Promise.resolve({
                                    architecture: "x86",
                                    bitness: "64",
                                    brands: desktopBrands,
                                    fullVersionList: fullVersions,
                                    mobile: false,
                                    model: "",
                                    platform: "Linux",
                                    platformVersion: "6.5.0",
                                    uaFullVersion: "$DESKTOP_CHROMIUM_VERSION"
                                });
                            },
                            toJSON: function() {
                                return { brands: desktopBrands, mobile: false, platform: "Linux" };
                            }
                        };
                    },
                    configurable: true
                });
            } catch (_) {}
        })();
    """.trimIndent()
}
