package com.swift.browser.kiwiextension.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swift.browser.extensionengine.ParsedExtension
import com.swift.browser.extensionengine.ui.ExtensionBrandIcon
import com.swift.browser.extensionengine.ui.ExtensionChromeStoreFloatingButton
import com.swift.browser.extensionengine.ui.ExtensionEngineUi
import com.swift.browser.extensionengine.ui.ExtensionSidePanelSurface
import com.swift.browser.extensionengine.ui.ExtensionUiHost
import com.swift.browser.extensionengine.ui.GenericExtensionPageView
import com.swift.browser.kiwiextension.KiwiExtensionEngine

typealias KiwiDevToolsHost = ExtensionUiHost.DevToolsHost

@Composable
fun KiwiGenericExtensionPageView(
    extensionId: String,
    pageUrl: String,
    modifier: Modifier = Modifier,
    api: KiwiExtensionEngine,
    isPrivate: Boolean = false,
    tabId: String? = null,
    uiHost: ExtensionUiHost? = null
) {
    GenericExtensionPageView(
        extensionId = extensionId,
        pageUrl = pageUrl,
        api = api.coreApi,
        isPrivate = isPrivate,
        tabId = tabId,
        uiHost = uiHost,
        modifier = modifier
    )
}

@Composable
fun KiwiExtensionBrandIcon(
    extension: ParsedExtension,
    api: KiwiExtensionEngine,
    modifier: Modifier = Modifier.size(20.dp),
    tabId: String? = null
) {
    ExtensionBrandIcon(
        extension = extension,
        api = api.coreApi,
        tabId = tabId,
        modifier = modifier
    )
}

@Composable
fun KiwiExtensionChromeStoreFloatingButton(
    currentUrl: String,
    api: KiwiExtensionEngine,
    modifier: Modifier = Modifier
) {
    ExtensionChromeStoreFloatingButton(
        currentUrl = currentUrl,
        api = api.coreApi,
        modifier = modifier
    )
}

@Composable
fun KiwiExtensionSidePanelSurface(
    extension: ParsedExtension,
    panelUrl: String,
    api: KiwiExtensionEngine,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    tabId: String? = null,
    isPrivate: Boolean = false,
    onSelectExtension: ((String) -> Unit)? = null
) {
    ExtensionSidePanelSurface(
        extension = extension,
        panelUrl = panelUrl,
        api = api.coreApi,
        tabId = tabId,
        isPrivate = isPrivate,
        onSelectExtension = onSelectExtension,
        onClose = onClose,
        modifier = modifier
    )
}

@Composable
fun KiwiExtensionEngineUi(api: KiwiExtensionEngine) {
    ExtensionEngineUi(api = api.coreApi)
}
