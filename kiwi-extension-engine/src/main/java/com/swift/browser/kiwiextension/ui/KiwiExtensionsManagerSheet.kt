package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionUiHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure standalone Kiwi Extensions Manager Sheet hosting `assets/kiwi_extensions_ui/extensions.html`
 * with a native ZIP/CRX package picker and live WebUI refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KiwiExtensionsManagerSheet(
    show: Boolean,
    onDismiss: () -> Unit
) {
    if (!show) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember(context) {
        KiwiExtensionEngineProvider.getInstance(context).also { it.initialize() }
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val packagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val res = engine.installFromUri(uri)
                withContext(Dispatchers.Main) {
                    res.onSuccess { entry ->
                        Toast.makeText(context, "Installed: ${entry.name}", Toast.LENGTH_SHORT).show()
                        webViewRef?.evaluateJavascript("window.__kiwiRefreshExtensions && window.__kiwiRefreshExtensions();", null)
                    }.onFailure { err ->
                        Toast.makeText(context, "Install failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val uiHost = remember(context, engine) {
        KiwiExtensionUiHost(
            context = context,
            engine = engine,
            onPickPackageRequested = {
                packagePicker.launch(arrayOf("application/zip", "application/x-chrome-extension", "application/octet-stream", "*/*"))
            }
        )
    }
    val state by engine.uiState.collectAsState()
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
                TextButton(onClick = {
                    packagePicker.launch(arrayOf("application/zip", "application/x-chrome-extension", "application/octet-stream", "*/*"))
                }) {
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
