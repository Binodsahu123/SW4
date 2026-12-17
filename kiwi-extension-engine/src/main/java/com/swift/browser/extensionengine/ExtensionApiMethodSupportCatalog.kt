package com.swift.browser.extensionengine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Exact method-level API route inventory. A namespace being PARTIAL does not make every
 * method under that namespace available: an API is advertised only when its exact route
 * is present here or in ChromeCoreApiCoverage.
 */
object ExtensionApiMethodSupportCatalog {
    private val exactRoutes: Set<String> = buildSet {
        fun route(namespace: String, vararg methods: String) {
            methods.forEach { method -> add("$namespace.$method") }
        }

        route("storage", "get", "set", "remove", "clear", "getBytesInUse", "getKeys", "setAccessLevel", "getAccessLevel")
        listOf("local", "sync", "session", "managed").forEach { area ->
            route("storage", "$area.get", "$area.set", "$area.remove", "$area.clear", "$area.getBytesInUse", "$area.getKeys", "$area.setAccessLevel", "$area.getAccessLevel")
        }
        route("runtime", "getURL", "getManifest", "getPlatformInfo", "openOptionsPage", "setUninstallURL", "reload", "getContexts")
        route("action", "setIcon", "setTitle", "getTitle", "setPopup", "getPopup", "setBadgeText", "getBadgeText", "setBadgeBackgroundColor", "getBadgeBackgroundColor", "setBadgeTextColor", "getBadgeTextColor", "isEnabled", "getUserSettings", "enable", "disable", "openPopup")
        route("browserAction", "setIcon", "setTitle", "getTitle", "setPopup", "getPopup", "setBadgeText", "getBadgeText", "setBadgeBackgroundColor", "getBadgeBackgroundColor", "setBadgeTextColor", "getBadgeTextColor", "enable", "disable", "openPopup")
        route("pageAction", "setIcon", "setTitle", "getTitle", "setPopup", "getPopup", "enable", "disable")
        route("windows", "get", "getCurrent", "getLastFocused", "getAll")
        route("tabGroups", "query", "get", "update", "move")
        route("sessions", "restore", "getDevices", "getRecentlyClosed")
        route("permissions", "contains", "getAll", "request", "remove")
        route("contextMenus", "create", "update", "remove", "removeAll")
        route("commands", "getAll")
        route("omnibox", "setDefaultSuggestion")
        route("sidePanel", "setOptions", "getOptions", "setPanelBehavior", "getPanelBehavior", "open")
        route("management", "get", "getSelf", "getAll", "setEnabled", "uninstall", "uninstallSelf", "getPermissionWarningsById", "getPermissionWarningsByManifest")
        route("topSites", "get")
        route("idle", "queryState")
        route("tts", "speak", "stop", "isSpeaking", "getVoices")
        route("search", "query")
        route("alarms", "create", "get", "getAll", "clear", "clearAll")
        route("system", "cpu.getInfo", "memory.getInfo", "storage.getInfo", "display.getInfo")
        route("notifications", "create", "update", "clear", "getAll", "getPermissionLevel")
        route("webNavigation", "getFrame", "getAllFrames")
        route("i18n", "getMessage", "getUILanguage", "getAcceptLanguages", "detectLanguage")
        route("offscreen", "createDocument", "closeDocument", "hasDocument")
        route("userScripts", "register", "unregister", "update", "getScripts", "execute", "configureWorld", "getWorldConfigurations", "resetWorldConfiguration")
        route("identity", "getRedirectURL", "getAuthToken", "launchWebAuthFlow", "getProfileUserInfo", "removeCachedAuthToken", "clearAllCachedAuthTokens")
        route("proxy", "get", "set", "clear", "settings.get", "settings.set", "settings.clear")
        route("webRequest", "resolveAuthRequired")
        route("desktopCapture", "chooseDesktopMedia", "cancelChooseDesktopMedia")
        route("devtools", "panels.create", "inspectedWindow.eval", "inspectedWindow.reload", "inspectedWindow.tabId")
        route("browsingData", "remove", "removeHistory", "removeDownloads", "removeCookies", "removeCache", "settings")
        route("power", "requestKeepAwake", "releaseKeepAwake")
        route("fontSettings", "getFont", "setFont", "clearFont", "getFontList", "getDefaultFontSize", "setDefaultFontSize", "clearDefaultFontSize", "getDefaultFixedFontSize", "setDefaultFixedFontSize", "clearDefaultFixedFontSize", "getMinimumFontSize", "setMinimumFontSize", "clearMinimumFontSize")
        route("extension", "isAllowedIncognitoAccess", "isAllowedFileSchemeAccess")
        route("privacy", "websites.thirdPartyCookiesAllowed.get", "websites.thirdPartyCookiesAllowed.set", "websites.thirdPartyCookiesAllowed.clear", "network.webRTCIPHandlingPolicy.get", "network.webRTCIPHandlingPolicy.set", "network.webRTCIPHandlingPolicy.clear")
        listOf("javascript", "images", "popups", "location", "microphone", "camera").forEach { type ->
            route("contentSettings", "$type.get", "$type.set", "$type.clear")
        }
        route("debugger", "attach", "detach", "sendCommand", "getTargets")
    }

    /** Methods whose JS names may exist for compatibility but whose WebView host operation is unavailable. */
    private val explicitlyUnsupportedRoutes = setOf(
        "windows.create", "windows.update", "windows.remove",
        "tabs.discard",
        "devtools.network.getHAR",
        "devtools.panels.elements.createSidebarPane",
        "downloads.show", "downloads.showDefaultFolder", "downloads.setShelfEnabled", "downloads.acceptDanger",
        "desktopCapture.chooseDesktopMedia", "desktopCapture.cancelChooseDesktopMedia",
        "tts.pause", "tts.resume", "idle.setDetectionInterval"
    )

    fun isRouted(apiName: String): Boolean {
        val normalized = apiName.trim().removePrefix("chrome.").removePrefix("browser.")
        if (normalized.isBlank() || normalized in explicitlyUnsupportedRoutes) return false
        if (normalized in exactRoutes) return true
        return ChromeCoreApiCoverage.supportsMethod(normalized)
    }

    fun getSupport(apiName: String): CapabilityStatus {
        val normalized = apiName.trim().removePrefix("chrome.").removePrefix("browser.")
        if (!isRouted(normalized)) return CapabilityStatus.UNSUPPORTED
        val namespace = normalized.substringBefore('.')
        return ExtensionCapabilityMatrix.getStatus(namespace).takeIf { it != CapabilityStatus.UNSUPPORTED }
            ?: CapabilityStatus.UNSUPPORTED
    }

    fun entries(): List<Pair<String, CapabilityStatus>> =
        (exactRoutes + ChromeCoreApiCoverage.entries.flatMap { entry -> entry.methods.map { "${entry.namespace}.$it" } } + explicitlyUnsupportedRoutes)
            .distinct()
            .sorted()
            .map { it to getSupport(it) }

    fun toJson(): JSONObject = JSONObject().put("methods", JSONArray().apply {
        entries().forEach { (api, status) ->
            put(JSONObject().put("api", api).put("status", status.name))
        }
    })
}
