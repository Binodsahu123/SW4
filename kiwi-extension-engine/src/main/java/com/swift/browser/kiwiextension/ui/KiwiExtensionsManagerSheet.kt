package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionUiHost

/**
 * Full-height ModalBottomSheet hosting the upstream Kiwi Extensions WebUI
 * (`assets/kiwi_extensions_ui/extensions.html`) wired directly to [KiwiExtensionEngine]
 * (`coreApi` + `KiwiNativeCoreBridge`) and the ZIP/CRX installer popup.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KiwiExtensionsManagerSheet(
    show: Boolean,
    onDismiss: () -> Unit
) {
    if (!show) return
    val context = LocalContext.current
    val engine = remember(context) {
        KiwiExtensionEngineProvider.getInstance(context).also { it.initialize() }
    }
    val uiHost = remember(context, engine) { KiwiExtensionUiHost(context, engine) }
    val state by engine.uiState.collectAsState()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(state.installedExtensions.size, state.enabledExtensions.size) {
        webViewRef?.evaluateJavascript("window.__kiwiRefreshExtensions && window.__kiwiRefreshExtensions();", null)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { engine.coreApi.openZipInstaller() }) {
                    Text("+ Load (.zip / .crx)")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).also { webView ->
                        webViewRef = webView
                        uiHost.openManagerInWebView(webView)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
