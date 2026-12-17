package com.swift.browser.extensionengine

import android.content.Context
import com.swift.browser.databasecore.PreferenceManager
import com.swift.browser.searchengine.SearchEngine
import com.swift.browser.searchengine.SearchEngineProvider
import org.json.JSONObject

/** Routes chrome.search.query through Swift Browser's selected SearchEngine and real tab host. */
class ExtensionSearchAdapter(
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    context: Context? = null,
    private val searchEngine: SearchEngine = SearchEngineProvider.getEngine()
) {
    private val appContext = context?.applicationContext

    private fun validate(sender: ExtensionSender): ParsedExtension =
        ExtensionSenderAccessValidator.validate(
            sender = sender,
            registry = registry,
            permissionManager = permissionManager,
            apiPermission = "search",
            useSecurityException = true
        )

    private fun selectedSearchEngine(): String {
        val context = appContext ?: return "Google"
        return PreferenceManager.getInstance(context).getString("default_search_engine", "Google")
    }

    fun query(sender: ExtensionSender, options: JSONObject, delegate: BrowserDelegate?): JSONObject {
        validate(sender)
        val text = options.optString("text", "").trim()
        val disposition = options.optString("disposition", "CURRENT_TAB").uppercase()
        val tabId = options.optString("tabId", sender.tabId.orEmpty()).takeIf { it.isNotBlank() }
        if (text.isBlank()) throw IllegalArgumentException("search.query text cannot be blank")

        val browser = delegate ?: throw IllegalStateException("BROWSER_DELEGATE_UNAVAILABLE: search.query cannot navigate without the browser tab host")
        val engineName = selectedSearchEngine()
        val searchUrl = searchEngine.buildSearchUrl(text, engineName)

        when (disposition) {
            "NEW_TAB" -> browser.createTab(searchUrl, true)
            "CURRENT_TAB" -> {
                val targetTabId = tabId ?: browser.getActiveTabId()
                if (targetTabId.isNullOrBlank()) {
                    browser.createTab(searchUrl, true)
                } else {
                    browser.updateTab(targetTabId, searchUrl)
                }
            }
            "NEW_WINDOW" -> throw UnsupportedOperationException(
                "search.query disposition NEW_WINDOW is unavailable: Android WebView host has no independent browser-window controller"
            )
            else -> throw IllegalArgumentException("Unsupported search.query disposition: $disposition")
        }

        return JSONObject().apply {
            put("status", "success")
            put("query", text)
            put("url", searchUrl)
            put("searchEngine", engineName)
            put("disposition", disposition)
            put("tabId", tabId ?: JSONObject.NULL)
        }
    }
}
