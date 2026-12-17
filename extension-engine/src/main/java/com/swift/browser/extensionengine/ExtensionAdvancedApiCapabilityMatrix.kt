package com.swift.browser.extensionengine

import org.json.JSONObject
import org.json.JSONArray

enum class ApiSupportLevel {
    FULL,
    PARTIAL,
    PRIVILEGED,
    UNSUPPORTED
}

data class ApiCapabilityEntry(
    val apiName: String,
    val permissionRequired: String?,
    val supportLevel: ApiSupportLevel,
    val documentation: String,
    val isPrivateSessionAware: Boolean = true
)

object ExtensionAdvancedApiCapabilityMatrix {
    private val matrix = listOf(
        ApiCapabilityEntry("alarms", "alarms", ApiSupportLevel.FULL, "Standard MV3 alarm execution via Handler and ServiceWorkerEventDispatcher."),
        ApiCapabilityEntry("management", "management", ApiSupportLevel.FULL, "Querying, state modification, and uninstallation of extensions via ExtensionRegistry."),
        ApiCapabilityEntry("idle", "idle", ApiSupportLevel.FULL, "Real system state detection using PowerManager and KeyguardManager."),
        ApiCapabilityEntry("i18n", null, ApiSupportLevel.FULL, "Complete locale resolution and localization support using manifest messages.json."),
        ApiCapabilityEntry("search", "search", ApiSupportLevel.FULL, "Formulate search URLs and route search queries via BrowserDelegate."),
        ApiCapabilityEntry("topSites", "topSites", ApiSupportLevel.PARTIAL, "Top-site candidates are derived from the canonical history engine; exact Chrome ranking parity is not guaranteed."),
        ApiCapabilityEntry("tts", "tts", ApiSupportLevel.FULL, "Synthesizes text-to-speech queries via Android TextToSpeech engine."),
        ApiCapabilityEntry("system.cpu", "system.cpu", ApiSupportLevel.FULL, "Provides real-time CPU characteristics from Android system stats."),
        ApiCapabilityEntry("system.memory", "system.memory", ApiSupportLevel.FULL, "Provides system memory stats (RAM capacity and availability) via ActivityManager."),
        ApiCapabilityEntry("system.storage", "system.storage", ApiSupportLevel.FULL, "Provides local filesystem capacity and availability stats via StatFs.")
    )

    private fun effectiveLevel(apiName: String, fallback: ApiSupportLevel): ApiSupportLevel {
        val directCapability = ExtensionCapabilityMatrix.getCapability(apiName)
        val namespaceCapability = directCapability ?: apiName.substringBeforeLast('.', "")
            .takeIf { it.isNotBlank() }
            ?.let { ExtensionCapabilityMatrix.getCapability(it) }

        // Unknown APIs must remain unsupported. The previous implementation
        // returned the declared fallback (often FULL), which advertised APIs
        // that had no routed host implementation.
        return when (namespaceCapability?.status ?: CapabilityStatus.UNSUPPORTED) {
            CapabilityStatus.FULL -> fallback
            CapabilityStatus.PARTIAL -> ApiSupportLevel.PARTIAL
            CapabilityStatus.UNSUPPORTED -> ApiSupportLevel.UNSUPPORTED
        }
    }

    fun getCapabilities(): List<ApiCapabilityEntry> = matrix.map { entry ->
        entry.copy(supportLevel = effectiveLevel(entry.apiName, entry.supportLevel))
    }

    fun getAsJson(): JSONObject {
        val root = JSONObject()
        val array = JSONArray()
        for (entry in getCapabilities()) {
            val item = JSONObject().apply {
                put("apiName", entry.apiName)
                put("permissionRequired", entry.permissionRequired ?: JSONObject.NULL)
                put("supportLevel", entry.supportLevel.name)
                put("documentation", entry.documentation)
                put("isPrivateSessionAware", entry.isPrivateSessionAware)
            }
            array.put(item)
        }
        root.put("apis", array)
        return root
    }

    fun isSupported(apiName: String): Boolean {
        val normalized = apiName.trim().removePrefix("chrome.").removePrefix("browser.")
        if (normalized.isEmpty()) return false
        val directNamespace = ExtensionCapabilityMatrix.getCapability(normalized)
        if (directNamespace != null) return directNamespace.status != CapabilityStatus.UNSUPPORTED
        val declaredEntry = matrix.firstOrNull { it.apiName.equals(normalized, ignoreCase = true) }
        if (declaredEntry != null) {
            return effectiveLevel(declaredEntry.apiName, declaredEntry.supportLevel) != ApiSupportLevel.UNSUPPORTED
        }
        // Never infer support for arbitrary methods from a PARTIAL namespace. Exact method
        // route registration is required to prevent chrome.cookies.nonexistent() being
        // advertised just because chrome.cookies has some implemented methods.
        return ExtensionApiMethodSupportCatalog.isRouted(normalized)
    }
}
