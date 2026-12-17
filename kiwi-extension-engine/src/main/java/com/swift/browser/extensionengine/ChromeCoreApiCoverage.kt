package com.swift.browser.extensionengine

/**
 * Core WebExtension API contract implemented against real Orion browser engines.
 *
 * This registry describes the method-level subset routed to canonical browser engines.
 * PARTIAL APIs are documented in ExtensionCapabilityMatrix; this catalog never means
 * that every method in the corresponding Chrome namespace is available.
 */
object ChromeCoreApiCoverage {
    data class Entry(val namespace: String, val engine: String, val methods: Set<String>)

    val entries: List<Entry> = listOf(
        Entry(
            "history",
            "history-engine",
            setOf("search", "getVisits", "addUrl", "deleteUrl", "deleteRange", "deleteAll")
        ),
        Entry(
            "bookmarks",
            "bookmark-engine",
            setOf("get", "getChildren", "getRecent", "getTree", "getSubTree", "search", "create", "update", "move", "remove", "removeTree")
        ),
        Entry(
            "downloads",
            "download-engine",
            setOf("download", "search", "pause", "resume", "cancel", "removeFile", "erase", "open", "showDefaultFolder", "getFileIcon")
        ),
        Entry(
            "tabs",
            "tab-engine",
            setOf("get", "query", "create", "update", "remove", "reload", "duplicate", "move", "highlight", "group", "ungroup", "sendMessage", "connect", "captureVisibleTab", "goBack", "goForward", "getZoom", "setZoom", "getZoomSettings", "setZoomSettings", "detectLanguage", "insertCSS", "removeCSS", "executeScript")
        ),
        Entry(
            "browsingData",
            "HistoryEngine + DownloadEngine + CookieEngine + WebView cache",
            setOf("remove", "removeHistory", "removeDownloads", "removeCookies", "removeCache", "settings")
        ),
        Entry(
            "cookies",
            "CookieEngineApi + WebView profile stores",
            setOf("get", "getAll", "set", "remove", "getAllCookieStores")
        ),
        Entry(
            "scripting",
            "WebViewCanonicalFrameBridge + WebViewExtensionWorldBridge",
            setOf("executeScript", "insertCSS", "removeCSS", "registerContentScripts", "unregisterContentScripts", "updateContentScripts", "getRegisteredContentScripts")
        ),
        Entry(
            "contentSettings",
            "ExtensionContentSettingsAdapter + Android WebView settings/permission callbacks",
            setOf("javascript.get", "javascript.set", "javascript.clear", "images.get", "images.set", "images.clear", "popups.get", "popups.set", "popups.clear", "location.get", "location.set", "location.clear", "microphone.get", "microphone.set", "microphone.clear", "camera.get", "camera.set", "camera.clear")
        ),
        Entry(
            "privacy",
            "ExtensionPrivacyAdapter + CookieManager + WebRtcRuntimeManager",
            setOf("websites.thirdPartyCookiesAllowed.get", "websites.thirdPartyCookiesAllowed.set", "websites.thirdPartyCookiesAllowed.clear", "network.webRTCIPHandlingPolicy.get", "network.webRTCIPHandlingPolicy.set", "network.webRTCIPHandlingPolicy.clear")
        )
    )

    fun supportsMethod(apiName: String): Boolean {
        val normalized = apiName.trim().removePrefix("chrome.").removePrefix("browser.")
        val namespace = normalized.substringBefore('.')
        val method = normalized.removePrefix("$namespace.")
        return entries.any { it.namespace == namespace && method in it.methods }
    }

    fun entry(namespace: String): Entry? =
        entries.firstOrNull { it.namespace.equals(namespace, ignoreCase = true) }
}
