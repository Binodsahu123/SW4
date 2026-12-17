package com.swift.browser.kiwiextension

import android.content.Context
import com.swift.browser.extensionv8.RemoteV8WorkerClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * Connects `:kiwi-extension-engine` to the isolated `:v8worker` process
 * (`:extension-v8-runtime`) and routes `chrome.*` host API calls through
 * C++17 [KiwiApiRouter] to the appropriate Swift Browser backend module.
 */
class KiwiV8WorkerBridge(
    context: Context,
    private val v8Client: RemoteV8WorkerClient,
    private val backendAdapters: KiwiBrowserBackendAdapters = KiwiBrowserBackendAdapters(context)
) {
    fun attach() {
        v8Client.onHostApiCall = { extensionId, generationId, apiName, requestId, payloadJson ->
            handleHostApiCall(extensionId, generationId, apiName, requestId, payloadJson)
        }
    }

    /**
     * Starts an extension's MV3 Service Worker in the isolated `:v8worker` process
     * powered by `@nativescript/android` (`libNativeScript.so` V8 14.9.207.39).
     */
    fun startServiceWorker(
        extensionId: String,
        scriptPath: String,
        generationId: Int,
        scriptContent: String,
        isModule: Boolean,
        isPrivate: Boolean,
        extensionRootPath: String,
        bootstrapScript: String = "",
        moduleSourcesBlob: String = "",
        onStartupResult: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        attach()
        v8Client.startWorker(
            extensionId = extensionId,
            scriptPath = scriptPath,
            generationId = generationId,
            bootstrapScript = bootstrapScript,
            scriptContent = scriptContent,
            isModule = isModule,
            isPrivate = isPrivate,
            moduleSourcesBlob = moduleSourcesBlob,
            extensionRootPath = extensionRootPath,
            onStartupResult = onStartupResult
        )
    }

    private fun handleHostApiCall(
        extensionId: String,
        generationId: Int,
        apiName: String,
        requestId: String,
        payloadJson: String
    ) {
        val route = KiwiNativeCoreBridge.resolveApiRoute(extensionId, apiName)
        if (route != null && !route.optBoolean("allowed", true)) {
            val missingPerm = route.optString("requiredPermission", apiName)
            v8Client.resolveHostCall(
                extensionId = extensionId,
                generationId = generationId,
                requestId = requestId,
                resultJson = "",
                errorMsg = "Permission '$missingPerm' not granted for $apiName"
            )
            return
        }

        val target = route?.optString("target", "core_native") ?: "core_native"
        val args = runCatching { JSONObject(payloadJson) }.getOrDefault(JSONObject())

        when (apiName) {
            "tabs.query" -> {
                val tabs = backendAdapters.queryTabsJson()
                v8Client.resolveHostCall(extensionId, generationId, requestId, tabs.toString(), "")
            }
            "cookies.getAll" -> {
                val url = args.optString("url", "")
                val cookies = backendAdapters.getCookiesListJson(url)
                v8Client.resolveHostCall(extensionId, generationId, requestId, cookies.toString(), "")
            }
            "action.setBadgeText", "browserAction.setBadgeText" -> {
                KiwiNativeCoreBridge.setActionBadgeText(extensionId, args.optString("text", ""))
                v8Client.resolveHostCall(extensionId, generationId, requestId, "{}", "")
            }
            "action.getBadgeText", "browserAction.getBadgeText" -> {
                val st = KiwiNativeCoreBridge.getActionStateJson(extensionId) ?: JSONObject()
                val res = JSONObject().put("text", st.optString("badgeText", ""))
                v8Client.resolveHostCall(extensionId, generationId, requestId, res.toString(), "")
            }
            "management.getAll" -> {
                val list = KiwiNativeCoreBridge.getRegistryJson()
                v8Client.resolveHostCall(extensionId, generationId, requestId, list.toString(), "")
            }
            "proxy.settings.set" -> {
                val value = args.optJSONObject("value") ?: args
                val rules = value.optJSONObject("rules")
                val single = rules?.optJSONObject("singleProxy") ?: rules?.optJSONObject("proxyForHttps")
                val host = single?.optString("host", "").orEmpty()
                val port = single?.optInt("port", 0) ?: 0
                val scheme = single?.optString("scheme", "http").orEmpty().ifBlank { "http" }
                val ok = if (host.isNotBlank() && port > 0) {
                    backendAdapters.applyWebViewProxy(host, port, scheme)
                } else {
                    false
                }
                v8Client.resolveHostCall(
                    extensionId,
                    generationId,
                    requestId,
                    JSONObject().put("applied", ok).toString(),
                    if (ok || host.isBlank()) "" else "Invalid proxy host/port"
                )
            }
            "proxy.settings.clear" -> {
                val ok = backendAdapters.clearWebViewProxy()
                v8Client.resolveHostCall(
                    extensionId,
                    generationId,
                    requestId,
                    JSONObject().put("cleared", ok).toString(),
                    ""
                )
            }
            "bookmarks.search" -> {
                val query = args.optString("query", "")
                val items = backendAdapters.searchBookmarksJson(query)
                v8Client.resolveHostCall(extensionId, generationId, requestId, items.toString(), "")
            }
            "bookmarks.create" -> {
                val url = args.optString("url", "")
                val title = args.optString("title", url)
                val created = backendAdapters.addBookmarkJson(url, title)
                v8Client.resolveHostCall(extensionId, generationId, requestId, created.toString(), "")
            }
            "history.search" -> {
                val text = args.optString("text", "")
                val startTime = args.optLong("startTime", 0L)
                val endTime = args.optLong("endTime", System.currentTimeMillis())
                val maxResults = args.optInt("maxResults", 100)
                val items = backendAdapters.searchHistoryJson(text, startTime, endTime, maxResults)
                v8Client.resolveHostCall(extensionId, generationId, requestId, items.toString(), "")
            }
            "downloads.download" -> {
                val url = args.optString("url", "")
                val filename = args.optString("filename", "")
                val id = backendAdapters.startDownload(url, filename)
                v8Client.resolveHostCall(
                    extensionId,
                    generationId,
                    requestId,
                    JSONObject().put("id", id).toString(),
                    if (id >= 0) "" else "Failed to start download"
                )
            }
            "downloads.search" -> {
                val items = backendAdapters.listDownloadsJson()
                v8Client.resolveHostCall(extensionId, generationId, requestId, items.toString(), "")
            }
            "declarativeNetRequest.updateDynamicRules" -> {
                val addRules = args.optJSONArray("addRules")
                val synced = backendAdapters.syncDnrDynamicRules(extensionId, addRules)
                v8Client.resolveHostCall(
                    extensionId,
                    generationId,
                    requestId,
                    JSONObject().put("syncedRules", synced).toString(),
                    ""
                )
            }
            "storage.local.get", "storage.session.get" -> {
                val area = if (apiName.startsWith("storage.session")) "session" else "local"
                val res = backendAdapters.storageGet(extensionId, area, args.optJSONArray("keys"))
                v8Client.resolveHostCall(extensionId, generationId, requestId, res.toString(), "")
            }
            "storage.local.set", "storage.session.set" -> {
                val area = if (apiName.startsWith("storage.session")) "session" else "local"
                backendAdapters.storageSet(extensionId, area, args.optJSONObject("items") ?: args)
                v8Client.resolveHostCall(extensionId, generationId, requestId, "{}", "")
            }
            "storage.local.clear", "storage.session.clear" -> {
                val area = if (apiName.startsWith("storage.session")) "session" else "local"
                backendAdapters.storageClear(extensionId, area)
                v8Client.resolveHostCall(extensionId, generationId, requestId, "{}", "")
            }
            "permissions.getAll" -> {
                val perms = JSONArray(backendAdapters.getPermissions(extensionId))
                v8Client.resolveHostCall(
                    extensionId, generationId, requestId,
                    JSONObject().put("permissions", perms).toString(), ""
                )
            }
            "permissions.request" -> {
                val reqArr = args.optJSONArray("permissions")
                val list = mutableListOf<String>()
                if (reqArr != null) {
                    for (i in 0 until reqArr.length()) reqArr.optString(i).takeIf { it.isNotBlank() }?.let(list::add)
                }
                if (!backendAdapters.areOptionalPermissionsDeclared(extensionId, list)) {
                    v8Client.resolveHostCall(
                        extensionId,
                        generationId,
                        requestId,
                        JSONObject().put("granted", false).toString(),
                        "Requested permission(s) not declared in manifest optional_permissions"
                    )
                } else {
                    backendAdapters.grantPermissions(extensionId, list)
                    v8Client.resolveHostCall(
                        extensionId,
                        generationId,
                        requestId,
                        JSONObject().put("granted", true).toString(),
                        ""
                    )
                }
            }
            "alarms.create" -> {
                val name = args.optString("name", "")
                backendAdapters.createAlarm(extensionId, name, args)
                v8Client.resolveHostCall(extensionId, generationId, requestId, "{}", "")
            }
            "alarms.getAll" -> {
                val all = backendAdapters.getAllAlarms(extensionId)
                v8Client.resolveHostCall(extensionId, generationId, requestId, all.toString(), "")
            }
            "alarms.clear" -> {
                val cleared = backendAdapters.clearAlarm(extensionId, args.optString("name", ""))
                v8Client.resolveHostCall(
                    extensionId, generationId, requestId,
                    JSONObject().put("wasCleared", cleared).toString(), ""
                )
            }
            else -> {
                v8Client.resolveHostCall(
                    extensionId,
                    generationId,
                    requestId,
                    "",
                    "NOT_IMPLEMENTED: $apiName (target=$target)"
                )
            }
        }
    }
}
