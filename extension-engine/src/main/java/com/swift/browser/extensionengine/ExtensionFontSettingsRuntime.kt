package com.swift.browser.extensionengine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.swift.browser.tabengine.api.TabEngineApi
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Shared, real WebView font-settings authority. Extension API setters persist through
 * ExtensionFontSettingsAdapter and apply to every live TabEngine WebView. BrowserWebViewController
 * calls applyToWebView for newly-created tabs, so the preference is not just dead SharedPreferences.
 */
object ExtensionFontSettingsRuntime {
    const val PREFERENCES = "swift_extension_font_settings"
    private const val DEFAULT_FONT_SIZE = 16
    private const val DEFAULT_FIXED_FONT_SIZE = 13
    private const val DEFAULT_MINIMUM_FONT_SIZE = 8

    private val mainHandler = Handler(Looper.getMainLooper())

    fun applyToWebView(context: Context, webView: WebView) {
        val prefs = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val settings = webView.settings
        settings.standardFontFamily = prefs.getString(fontKey("standard"), "sans-serif") ?: "sans-serif"
        settings.serifFontFamily = prefs.getString(fontKey("serif"), "serif") ?: "serif"
        settings.sansSerifFontFamily = prefs.getString(fontKey("sansserif"), "sans-serif") ?: "sans-serif"
        settings.fixedFontFamily = prefs.getString(fontKey("fixed"), "monospace") ?: "monospace"
        settings.cursiveFontFamily = prefs.getString(fontKey("cursive"), "cursive") ?: "cursive"
        settings.fantasyFontFamily = prefs.getString(fontKey("fantasy"), "fantasy") ?: "fantasy"
        settings.defaultFontSize = prefs.getInt("default_font_size", DEFAULT_FONT_SIZE).coerceIn(1, 72)
        settings.defaultFixedFontSize = prefs.getInt("default_fixed_font_size", DEFAULT_FIXED_FONT_SIZE).coerceIn(1, 72)
        settings.minimumFontSize = prefs.getInt("minimum_font_size", DEFAULT_MINIMUM_FONT_SIZE).coerceIn(0, 72)
    }

    fun applyToExistingWebViews(context: Context, tabEngine: TabEngineApi?) {
        val views = tabEngine?.getAllWebViews()?.values?.distinct().orEmpty()
        if (views.isEmpty()) return
        runOnMainThreadAndWait {
            views.forEach { webView ->
                val destroyed = runCatching {
                    (webView.javaClass.getMethod("isDestroyed").invoke(webView) as? Boolean) == true
                }.getOrDefault(false)
                if (!destroyed) applyToWebView(context, webView)
            }
        }
    }

    fun availableFontFamilies(): List<String> {
        val roots = listOf(File("/system/fonts"), File("/product/fonts"))
        val result = linkedMapOf<String, String>()
        roots.forEach { root ->
            root.listFiles()?.forEach { file ->
                if (!file.isFile || !file.extension.lowercase(Locale.ROOT).matches(Regex("ttf|otf|ttc"))) return@forEach
                val base = file.nameWithoutExtension.substringBefore('-').substringBefore('_')
                val family = splitFontName(base)
                if (family.isNotBlank()) result.putIfAbsent(normalize(family), family)
            }
        }
        return result.values.sortedBy { it.lowercase(Locale.ROOT) }
    }

    fun isFontFamilyInstalled(fontId: String): Boolean {
        val key = normalize(fontId)
        return key.isNotBlank() && availableFontFamilies().any { normalize(it) == key }
    }

    fun fontKey(genericFamily: String): String = "font_${genericFamily}_Zyyy"

    fun normalize(value: String): String = value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun splitFontName(raw: String): String = raw
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace(Regex("([A-Z])([A-Z][a-z])"), "$1 $2")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun runOnMainThreadAndWait(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        mainHandler.post {
            try {
                block()
            } catch (t: Throwable) {
                failure.set(t)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw IllegalStateException("FONT_SETTINGS_WEBVIEW_APPLY_TIMEOUT")
        }
        failure.get()?.let { throw IllegalStateException("FONT_SETTINGS_WEBVIEW_APPLY_FAILED", it) }
    }
}
