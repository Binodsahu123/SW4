package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionUiHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure Kiwi Extensions Manager Sheet hosting the compiled upstream Kiwi WebUI
 * (`assets/kiwi_extensions_ui/extensions.html` + `extensions.js`) without any custom Compose toolbar.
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
                        webViewRef?.evaluateJavascript("window.__kiwiNotifyUpdated && window.__kiwiNotifyUpdated();", null)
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
        webViewRef?.evaluateJavascript("window.__kiwiNotifyUpdated && window.__kiwiNotifyUpdated();", null)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).also { webView ->
                    webView.webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            Log.d("KiwiWebUI", "${msg.messageLevel()}: ${msg.message()} (${msg.sourceId()}:${msg.lineNumber()})")
                            return true
                        }
                    }
                    webViewRef = webView
                    uiHost.openManagerInWebView(webView)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
        )
    }
}
