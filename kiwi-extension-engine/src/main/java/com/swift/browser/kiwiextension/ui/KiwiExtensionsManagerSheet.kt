package com.swift.browser.kiwiextension.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swift.browser.kiwiextension.KiwiExtensionEngine
import com.swift.browser.kiwiextension.KiwiExtensionUiHost

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun KiwiExtensionsManagerSheet(
    engine: KiwiExtensionEngine,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val uiState by engine.uiState.collectAsState()

    val unpackedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) engine.installUnpackedFromUri(uri)
    }

    val archiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) engine.installZipFromUri(uri)
    }

    val webViewRef = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<WebView?>(null) }

    LaunchedEffect(uiState.extensions.size) {
        if (uiState.isManagerOpen) {
            webViewRef.value?.reload()
        }
    }

    LaunchedEffect(Unit) {
        engine.unpackedPickerRequests.collect {
            archiveLauncher.launch(arrayOf("application/zip", "application/x-chrome-extension", "application/octet-stream", "*/*"))
        }
    }

    if (uiState.isManagerOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef.value = this
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = true
                        settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                        clearCache(true)
                        addJavascriptInterface(engine.uiHost, "KiwiDevPrivateBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val req = request ?: return null
                                return engine.uiHost.shouldInterceptRequest(req)
                                    ?: super.shouldInterceptRequest(view, req)
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                if (cm != null) {
                                    Log.d("KiwiWebUI", "${cm.messageLevel()}: ${cm.message()} (${cm.sourceId()}:${cm.lineNumber()})")
                                }
                                return true
                            }
                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                filePathCallback?.onReceiveValue(null)
                                archiveLauncher.launch(arrayOf("application/zip", "application/x-chrome-extension", "*/*"))
                                return true
                            }
                        }
                        loadUrl(KiwiExtensionUiHost.MANAGER_URL)
                    }
                }
            )
        }
    }

    uiState.pendingInstall?.let { pending ->
        AlertDialog(
            onDismissRequest = { engine.cancelPendingInstall() },
            title = { Text("Add \"${pending.name}\"?") },
            text = {
                Column {
                    Text("Version: ${pending.version}")
                    Spacer(Modifier.height(6.dp))
                    if (pending.permissions.isNotEmpty()) {
                        Text("Permissions:", style = MaterialTheme.typography.labelMedium)
                        pending.permissions.take(6).forEach { p ->
                            Text("• $p", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Text("No special permissions requested.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { engine.confirmPendingInstall() }) {
                    Text("Add extension")
                }
            },
            dismissButton = {
                TextButton(onClick = { engine.cancelPendingInstall() }) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.activePopupExtension?.let { ext ->
        val popupUrl = remember(ext.id, ext.popupPath) {
            "https://${ext.id}.chromiumapp.local/${ext.popupPath.trimStart('/')}"
        }
        ModalBottomSheet(onDismissRequest = { engine.closeExtensionPopup() }) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef.value = this
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val req = request ?: return null
                                return engine.uiHost.shouldInterceptRequest(req)
                                    ?: super.shouldInterceptRequest(view, req)
                            }
                        }
                        loadUrl(popupUrl)
                    }
                }
            )
        }
    }
}
