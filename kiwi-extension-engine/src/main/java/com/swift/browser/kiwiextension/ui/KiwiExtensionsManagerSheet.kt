package com.swift.browser.kiwiextension.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.swift.browser.kiwiextension.KiwiExtensionEngineProvider
import com.swift.browser.kiwiextension.KiwiExtensionUiHost

/**
 * Material 3 Compose host for the untouched upstream Kiwi Extensions Manager WebUI
 * (`assets/kiwi_extensions_ui/extensions.html`) backed by `:kiwi-extension-engine`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KiwiExtensionsManagerSheet(
    show: Boolean,
    onDismiss: () -> Unit
) {
    if (!show) return
    val context = LocalContext.current
    val uiHost = remember(context) {
        val engine = KiwiExtensionEngineProvider.getInstance(context)
        engine.initialize()
        KiwiExtensionUiHost(context, engine)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp)
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close Kiwi Extensions")
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).also { webView ->
                        uiHost.openManagerInWebView(webView)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
