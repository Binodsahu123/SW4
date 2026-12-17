package com.swift.browser.kiwiextension

data class KiwiContentScriptRule(
    val matches: List<String>,
    val excludeMatches: List<String> = emptyList(),
    val jsFiles: List<String> = emptyList(),
    val cssFiles: List<String> = emptyList(),
    val runAt: String = "document_idle",
    val world: String = "ISOLATED",
    val allFrames: Boolean = false
)

data class KiwiExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val enabled: Boolean = true,
    val manifestVersion: Int = 3,
    val installPath: String = "",
    val popupPath: String = "",
    val optionsPath: String = "",
    val sidePanelPath: String = "",
    val backgroundScriptPath: String = "",
    val iconPath: String = "",
    val permissions: List<String> = emptyList(),
    val hostPermissions: List<String> = emptyList(),
    val contentScripts: List<KiwiContentScriptRule> = emptyList(),
    val developerMode: Boolean = true
)

data class KiwiPendingInstall(
    val id: String,
    val name: String,
    val version: String,
    val sourceLabel: String,
    val permissions: List<String>,
    val payloadBytes: ByteArray? = null,
    val isZip: Boolean = false
)

data class KiwiExtensionUiState(
    val isManagerOpen: Boolean = false,
    val extensions: List<KiwiExtensionInfo> = emptyList(),
    val developerMode: Boolean = true,
    val pendingInstall: KiwiPendingInstall? = null,
    val activePopupExtension: KiwiExtensionInfo? = null,
    val lastError: String? = null
)
