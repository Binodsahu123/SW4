package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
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
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionManagerState
import com.swift.browser.kiwiextension.KiwiExtensionPageLoader

data class KiwiExtensionEntry(
    val id: String,
    val name: String,
    val version: String = "1.0",
    val description: String = "",
    val enabled: Boolean = true,
    val allowedInPrivate: Boolean = false,
    val popupPath: String = "",
    val optionsPage: String = "",
    val sidePanelPath: String = "",
    val installPath: String = ""
)

data class KiwiUiState(
    val installedExtensions: List<KiwiExtensionEntry> = emptyList(),
    val enabledExtensions: List<KiwiExtensionEntry> = emptyList(),
    val activeSidePanelExtension: KiwiExtensionEntry? = null,
    val activeSidePanelUrl: String? = null,
    val showPopupBottomSheet: Boolean = false,
    val activePopupExtension: KiwiExtensionEntry? = null,
    val activePopupUrl: String? = null,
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
    tabId: String? = "",
    uiHost: KiwiDevToolsHost? = null,
    devToolsHost: KiwiDevToolsHost? = uiHost
) {
    val context = LocalContext.current
    val engine = api ?: remember(context) {
        KiwiExtensionEngineProvider.getInstance(context)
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
    val cwsExtId = remember(currentUrl) {
        Regex("""chromewebstore\.google\.com/detail/(?:[^/]+/)?([a-p]{32})|chrome\.google\.com/webstore/detail/(?:[^/]+/)?([a-p]{32})""")
            .find(currentUrl)
            ?.let { m -> m.groupValues[1].ifBlank { m.groupValues[2] } }
    }
    if (cwsExtId.isNullOrBlank()) return

    FloatingActionButton(
        onClick = {
            val crxUrl = com.swift.browser.kiwiextension.KiwiNativeCoreBridge.buildWebstoreCrxUrl(cwsExtId)
                ?: "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=124.0.0.0&acceptformat=crx2,crx3&x=id%3D${cwsExtId}%26uc"
            api.promptCrxUrlInstall(crxUrl, cwsExtId)
        },
        modifier = modifier
    ) {
        Icon(imageVector = Icons.Default.Build, contentDescription = "Install Kiwi Extension")
    }
}

@Composable
fun KiwiExtensionSidePanelSurface(
    extension: KiwiExtensionEntry,
    panelUrl: String,
    api: KiwiExtensionEngine,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    tabId: String? = "",
    isPrivate: Boolean = false,
    onSelectExtension: ((String) -> Unit)? = null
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
                api = api,
                isPrivate = isPrivate,
                tabId = tabId,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun KiwiExtensionEngineUi(api: KiwiExtensionEngine) {
    val show by KiwiExtensionManagerState.showManager.collectAsState()
    val uiState by api.uiState.collectAsState()
    KiwiExtensionsManagerSheet(
        show = show || uiState.showManagerOverlay,
        onDismiss = { api.closeManagerUi() }
    )
}
