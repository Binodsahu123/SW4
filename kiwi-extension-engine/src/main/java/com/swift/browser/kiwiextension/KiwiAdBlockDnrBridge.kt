package com.swift.browser.kiwiextension

import android.content.Context
import android.webkit.WebResourceResponse
import com.swift.browser.adblockrustengine.BraveAdBlockEngine
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

class KiwiAdBlockDnrBridge(private val context: Context) {

    private val adBlockEngine by lazy { BraveAdBlockEngine.getInstance(context) }
    private val blockedSubstringsByExt = ConcurrentHashMap<String, List<String>>()

    fun syncDynamicRules(extensionId: String, payload: JSONObject?) {
        if (payload == null) return
        val addRules = payload.optJSONArray("addRules") ?: return
        val patterns = mutableListOf<String>()
        for (i in 0 until addRules.length()) {
            val rule = addRules.optJSONObject(i) ?: continue
            val action = rule.optJSONObject("action")?.optString("type", "")
            val cond = rule.optJSONObject("condition")?.optString("urlFilter", "")
            if (action == "block" && !cond.isNullOrBlank()) {
                patterns.add(cond)
            }
        }
        blockedSubstringsByExt[extensionId] = patterns
    }

    fun shouldBlockRequest(url: String, pageUrl: String, isThirdParty: Boolean): WebResourceResponse? {
        for ((_, patterns) in blockedSubstringsByExt) {
            if (patterns.any { url.contains(it, ignoreCase = true) }) {
                return WebResourceResponse("text/plain", "utf-8", 204, "Blocked by Extension DNR", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
        }
        // Delegate general adblock check to existing BraveAdBlockEngine without modifying it
        val blocked = runCatching {
            adBlockEngine.checkNetworkRequest(
                requestUrl = url,
                sourceDocumentUrl = pageUrl,
                resourceType = "other",
                method = "get"
            )?.shouldBlock == true
        }.getOrDefault(false)
        return if (blocked) {
            WebResourceResponse("text/plain", "utf-8", 204, "Blocked by AdBlock Rust", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        } else null
    }
}
