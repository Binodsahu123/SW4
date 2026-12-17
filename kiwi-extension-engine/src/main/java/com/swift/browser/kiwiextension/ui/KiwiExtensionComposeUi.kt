package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swift.browser.kiwiextension.KiwiExtensionEngine
import com.swift.browser.kiwiextension.KiwiExtensionManagerState
import com.swift.browser.kiwiextension.KiwiExtensionPageLoader
import com.swift.browser.kiwiextension.KiwiExtensionUiHost

data class KiwiExtensionEntry(
    val id: String,
    val name: String,
    val version: String = "1.0",
    val popupPath: String = "",
    val optionsPage: String = ""
)

data class KiwiUiState(
    val enabledExtensions: List<KiwiExtensionEntry> = emptyList(),
    val activeSidePanelExtension: KiwiExtensionEntry? = null,
    val activeSidePanelUrl: String? = null,
    val showPopupBottomSheet: Boolean = false,
    val showSidePanel: Boolean = false,
    val showExtensionPage: Boolean = false,
    val showActiveHubDialog: Boolean = false,
    val showManagerOverlay: Boolean = false,
    val showStoreScreen: Boolean = false
)

data class KiwiActionUiState(
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val title: String = "",
    val icon: String = "",
    val badgeText: String = "",
    val badgeBackgroundColor: String = "#1A73E8",
    val badgeTextColor: String = "#FFFFFF"
)

data class KiwiOmniboxSuggestion(
    val content: String,
    val description: String = "",
    val deletable: Boolean = false
)

data class KiwiDevToolsHost(
    val extensionId: String,
    val devtoolsUrl: String,
    val tabId: String = "",
    val isIncognito: Boolean = false,
    val isPrivate: Boolean = isIncognito
)

@Composable
fun KiwiGenericExtensionPageView(
    extensionId: String,
    pageUrl: String,
    modifier: Modifier = Modifier,
    api: KiwiExtensionEngine? = null,
    isPrivate: Boolean = false,
    tabId: String = "",
    uiHost: KiwiDevToolsHost? = null,
    devToolsHost: KiwiDevToolsHost? = uiHost
) {
    val context = LocalContext.current
    val engine = api ?: remember(context) {
        com.swift.browser.kiwiextension.KiwiExtensionEngineProvider.getInstance(context)
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).also { wv ->
                KiwiExtensionPageLoader.loadExtensionPage(wv, extensionId, pageUrl, engine)
            }
        },
        modifier = modifier.fillMaxSize()
    )
}

@Composable
fun KiwiExtensionBrandIcon(
    extension: KiwiExtensionEntry,
    api: KiwiExtensionEngine,
    modifier: Modifier = Modifier.size(20.dp),
    tabId: String? = ""
) {
    Icon(
        imageVector = Icons.Default.Build,
        contentDescription = extension.name,
        modifier = modifier,
        tint = MaterialTheme.colorScheme.primary
    )
}

@Composable
fun KiwiExtensionChromeStoreFloatingButton(
    currentUrl: String,
    api: KiwiExtensionEngine,
    modifier: Modifier = Modifier
) {
    if (!currentUrl.contains("chromewebstore.google.com") && !currentUrl.contains("chrome.google.com/webstore")) {
        return
    }
    FloatingActionButton(
        onClick = { KiwiExtensionManagerState.openManagerUi() },
        modifier = modifier
    ) {
        Icon(imageVector = Icons.Default.Build, contentDescription = "Kiwi Extensions")
    }
}

@Composable
fun KiwiExtensionSidePanelSurface(
    extension: KiwiExtensionEntry,
    panelUrl: String,
    api: KiwiExtensionEngine,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    tabId: String = "",
    isPrivate: Boolean = false,
    onSelectExtension: (String) -> Unit = {}
) {
    Surface(modifier = modifier, tonalElevation = 4.dp) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = extension.name,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Side Panel")
                }
            }
            KiwiGenericExtensionPageView(
                extensionId = extension.id,
                pageUrl = panelUrl,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun KiwiExtensionEngineUi(api: KiwiExtensionEngine) {
    val show by KiwiExtensionManagerState.showManager.collectAsState()
    KiwiExtensionsManagerSheet(
        show = show,
        onDismiss = { KiwiExtensionManagerState.closeManagerUi() }
    )
}
