package com.swift.browser.extensionengine.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swift.browser.extensionengine.ExtensionEngineApi

@Composable
private fun decisionBadgeColors(decision: String?): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (decision) {
        "ALLOW_ALWAYS" -> scheme.onSecondaryContainer to scheme.secondaryContainer
        "ALLOW_ONCE" -> scheme.onPrimaryContainer to scheme.primaryContainer
        "BLOCK" -> scheme.onErrorContainer to scheme.errorContainer
        else -> scheme.onSurfaceVariant to scheme.surfaceVariant
    }
}

@Composable
fun ExtensionSettingsDialog(
    show: Boolean,
    api: ExtensionEngineApi,
    extensionId: String? = null,
    onDismiss: () -> Unit
) {
    if (!show) return
    val context = LocalContext.current
    val uiState by api.uiState.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var customScriptText by remember(uiState.customScript) { mutableStateOf(uiState.customScript) }
    var customScriptEnabled by remember(uiState.isCustomScriptEnabled) { mutableStateOf(uiState.isCustomScriptEnabled) }

    val extension = remember(extensionId, uiState.installedExtensions) {
        if (extensionId != null) uiState.installedExtensions.find { it.id == extensionId }
        else uiState.installedExtensions.firstOrNull()
    }

    val extId = extension?.id ?: extensionId ?: ""

    var allowedInPrivate by remember(extId, uiState.installedExtensions) {
        mutableStateOf(if (extId.isNotBlank()) api.isAllowedInPrivate(extId) else false)
    }
    var allowedFileScheme by remember(extId, uiState.installedExtensions) {
        mutableStateOf(if (extId.isNotBlank()) api.isAllowedFileSchemeAccess(extId) else false)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.88f)
                .testTag("extension_settings_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Extension Settings",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = extension?.name?.let { "$it Settings" } ?: "Extension Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_extension_settings_button")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close extension settings",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            android.os.Handler(android.os.Looper.getMainLooper()).post { selectedTab = 0 }
                        },
                        modifier = Modifier.testTag("tab_permissions_policy"),
                        text = { Text("Permissions & Policy") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            android.os.Handler(android.os.Looper.getMainLooper()).post { selectedTab = 1 }
                        },
                        modifier = Modifier.testTag("tab_custom_script"),
                        text = { Text("Custom Script") }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (selectedTab) {
                    0 -> {
                        val perms = extension?.permissions ?: listOf("scripting", "activeTab", "storage", "webRequest")
                        val hosts = extension?.hostPermissions ?: listOf("*://*/*")

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Profile Card
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = extension?.name ?: "Unknown Extension",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = extId,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        val isEnabled = extension?.isEnabled == true
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isEnabled) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = if (isEnabled) "Active" else "Disabled",
                                                color = if (isEnabled) MaterialTheme.colorScheme.onSecondaryContainer
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Access Boundaries (Incognito & file:// toggles synced live to V8 C++ gate)
                            if (extId.isNotBlank()) {
                                item {
                                    Text(
                                        text = "ACCESS BOUNDARIES",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        ),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.VisibilityOff,
                                                        contentDescription = "Allow in Private tabs",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Column {
                                                        Text(
                                                            text = "Allow in Private / Incognito",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = "Permit this extension to run in private browsing tabs",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Switch(
                                                    checked = allowedInPrivate,
                                                    onCheckedChange = { checked ->
                                                        allowedInPrivate = checked
                                                        api.setAllowedInPrivate(extId, checked)
                                                    },
                                                    modifier = Modifier.testTag("toggle_allow_in_private")
                                                )
                                            }

                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant
                                            )

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.FolderOpen,
                                                        contentDescription = "Allow access to file URLs",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Column {
                                                        Text(
                                                            text = "Allow access to file URLs",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = "Grant access to local file:// pages when matched by host rules",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Switch(
                                                    checked = allowedFileScheme,
                                                    onCheckedChange = { checked ->
                                                        allowedFileScheme = checked
                                                        api.setAllowedFileSchemeAccess(extId, checked)
                                                    },
                                                    modifier = Modifier.testTag("toggle_allow_file_urls")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Deep Diagnostic Analyzer Card
                            item {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            if (extId.isNotBlank()) {
                                                api.openDeepAnalyzerDialog(extId)
                                            }
                                        }
                                        .testTag("open_deep_analyzer_card"),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                Icons.Default.Code,
                                                contentDescription = "Deep Diagnostic Analyzer",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        "Deep Diagnostic Analyzer",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.primary
                                                    ) {
                                                        Text(
                                                            "LIVE",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimary,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    "Inspect scripts, security traces & runtime metrics",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = "Open Analyzer",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            // API PERMISSIONS CONTROL Heading
                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "API PERMISSIONS CONTROL",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            items(perms) { perm ->
                                val currentDecision = api.getPermissionDecision(extId, perm)
                                val permInfo = api.getPermissionInfo(perm)
                                val hasHwPerm = permInfo?.requiredAndroidPermission?.let { api.hasAndroidPermission(it) }
                                val (badgeFg, badgeBg) = decisionBadgeColors(currentDecision)

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Default.Security,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    permInfo?.name ?: perm,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = badgeBg
                                            ) {
                                                Text(
                                                    text = when (currentDecision) {
                                                        "ALLOW_ALWAYS" -> "Allow Always"
                                                        "ALLOW_ONCE" -> "Allow Once"
                                                        "BLOCK" -> "Blocked"
                                                        else -> "Ask / Default"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = badgeFg,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        if (permInfo?.description != null) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = permInfo.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (hasHwPerm != null) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val hwTint = if (hasHwPerm) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.error
                                                Icon(
                                                    if (hasHwPerm) Icons.Default.CheckCircle else Icons.Default.Warning,
                                                    contentDescription = null,
                                                    tint = hwTint,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (hasHwPerm) "Hardware permission verified on Android"
                                                    else "Hardware permission missing on Android",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = hwTint,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val options = listOf(
                                                "ALLOW_ALWAYS" to "Always",
                                                "ALLOW_ONCE" to "Once",
                                                "BLOCK" to "Block"
                                            )
                                            options.forEach { (action, label) ->
                                                val selected = currentDecision == action
                                                if (selected) {
                                                    FilledTonalButton(
                                                        onClick = {
                                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                                api.setPermissionDecision(extId, perm, action)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("perm_${perm}_${action.lowercase()}"),
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                                api.setPermissionDecision(extId, perm, action)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("perm_${perm}_${action.lowercase()}"),
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // WEBSITE HOST ACCESS CONTROL Heading
                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "WEBSITE HOST ACCESS CONTROL",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            items(hosts) { host ->
                                val hostDecision = api.getHostDecision(extId, host)
                                val (badgeFg, badgeBg) = decisionBadgeColors(hostDecision)

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Default.Language,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    host,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = badgeBg
                                            ) {
                                                Text(
                                                    text = when (hostDecision) {
                                                        "ALLOW_ALWAYS" -> "Allow Always"
                                                        "ALLOW_ONCE" -> "Allow Once"
                                                        "BLOCK" -> "Blocked"
                                                        else -> "Ask / Default"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = badgeFg,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val options = listOf(
                                                "ALLOW_ALWAYS" to "Always",
                                                "ALLOW_ONCE" to "Once",
                                                "BLOCK" to "Block"
                                            )
                                            options.forEach { (action, label) ->
                                                val selected = hostDecision == action
                                                if (selected) {
                                                    FilledTonalButton(
                                                        onClick = {
                                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                                api.setHostDecision(extId, host, action)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("host_${host}_${action.lowercase()}"),
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                                api.setHostDecision(extId, host, action)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("host_${host}_${action.lowercase()}"),
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Code,
                                        contentDescription = "Custom user JavaScript",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Inject User JavaScript",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Switch(
                                    checked = customScriptEnabled,
                                    onCheckedChange = {
                                        customScriptEnabled = it
                                        api.setCustomExtensionScript(customScriptText, it)
                                    },
                                    modifier = Modifier.testTag("toggle_custom_script")
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = customScriptText,
                                onValueChange = { customScriptText = it },
                                label = { Text("Custom User Script") },
                                placeholder = { Text("// Write JavaScript code to evaluate on page load...") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("custom_script_input"),
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        api.setCustomExtensionScript(customScriptText, customScriptEnabled)
                                        android.widget.Toast.makeText(
                                            context,
                                            "Saved Custom Extension Script",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = 48.dp)
                                    .testTag("save_custom_script_button")
                            ) {
                                Text("Save Settings")
                            }
                        }
                    }
                }
            }
        }
    }
}
