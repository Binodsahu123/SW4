package com.swift.browser.kiwiextension

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class KiwiExtensionStorage(private val context: Context) {

    private val rootDir: File by lazy {
        File(context.filesDir, "kiwi_extensions").apply { mkdirs() }
    }
    private val registryFile: File by lazy { File(rootDir, "registry.json") }
    private val prefs by lazy {
        context.getSharedPreferences("kiwi_extension_prefs", Context.MODE_PRIVATE)
    }

    fun getExtensionsDir(): File = File(rootDir, "installed").apply { mkdirs() }

    fun isDeveloperMode(): Boolean = prefs.getBoolean("developer_mode", true)

    fun setDeveloperMode(enabled: Boolean) {
        prefs.edit().putBoolean("developer_mode", enabled).apply()
    }

    fun loadExtensions(): List<KiwiExtensionInfo> {
        if (!registryFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(registryFile.readText())
            (0 until arr.length()).map { idx ->
                val obj = arr.getJSONObject(idx)
                val perms = obj.optJSONArray("permissions")?.let { a ->
                    (0 until a.length()).map { a.getString(it) }
                } ?: emptyList()
                val hosts = obj.optJSONArray("hostPermissions")?.let { a ->
                    (0 until a.length()).map { a.getString(it) }
                } ?: emptyList()
                val csArr = obj.optJSONArray("contentScripts")?.let { a ->
                    (0 until a.length()).map { i ->
                        val c = a.getJSONObject(i)
                        KiwiContentScriptRule(
                            matches = c.optJSONArray("matches")?.let { m -> (0 until m.length()).map { m.getString(it) } } ?: emptyList(),
                            excludeMatches = c.optJSONArray("excludeMatches")?.let { m -> (0 until m.length()).map { m.getString(it) } } ?: emptyList(),
                            jsFiles = c.optJSONArray("jsFiles")?.let { m -> (0 until m.length()).map { m.getString(it) } } ?: emptyList(),
                            cssFiles = c.optJSONArray("cssFiles")?.let { m -> (0 until m.length()).map { m.getString(it) } } ?: emptyList(),
                            runAt = c.optString("runAt", "document_idle"),
                            world = c.optString("world", "ISOLATED"),
                            allFrames = c.optBoolean("allFrames", false)
                        )
                    }
                } ?: emptyList()
                KiwiExtensionInfo(
                    id = obj.getString("id"),
                    name = obj.optString("name", obj.getString("id")),
                    version = obj.optString("version", "1.0.0"),
                    description = obj.optString("description", ""),
                    enabled = obj.optBoolean("enabled", true),
                    manifestVersion = obj.optInt("manifestVersion", 3),
                    installPath = obj.optString("installPath", ""),
                    popupPath = obj.optString("popupPath", ""),
                    optionsPath = obj.optString("optionsPath", ""),
                    sidePanelPath = obj.optString("sidePanelPath", ""),
                    backgroundScriptPath = obj.optString("backgroundScriptPath", ""),
                    iconPath = obj.optString("iconPath", ""),
                    permissions = perms,
                    hostPermissions = hosts,
                    contentScripts = csArr
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveExtensions(list: List<KiwiExtensionInfo>) {
        val arr = JSONArray()
        for (ext in list) {
            val obj = JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("description", ext.description)
                put("enabled", ext.enabled)
                put("manifestVersion", ext.manifestVersion)
                put("installPath", ext.installPath)
                put("popupPath", ext.popupPath)
                put("optionsPath", ext.optionsPath)
                put("sidePanelPath", ext.sidePanelPath)
                put("backgroundScriptPath", ext.backgroundScriptPath)
                put("iconPath", ext.iconPath)
                put("permissions", JSONArray(ext.permissions))
                put("hostPermissions", JSONArray(ext.hostPermissions))
                val csArr = JSONArray()
                for (cs in ext.contentScripts) {
                    csArr.put(JSONObject().apply {
                        put("matches", JSONArray(cs.matches))
                        put("excludeMatches", JSONArray(cs.excludeMatches))
                        put("jsFiles", JSONArray(cs.jsFiles))
                        put("cssFiles", JSONArray(cs.cssFiles))
                        put("runAt", cs.runAt)
                        put("world", cs.world)
                        put("allFrames", cs.allFrames)
                    })
                }
                put("contentScripts", csArr)
            }
            arr.put(obj)
        }
        registryFile.writeText(arr.toString(2))
    }

    fun getStorageValues(extensionId: String, area: String, keys: List<String>?): JSONObject {
        val file = File(rootDir, "storage_${extensionId}_${area}.json")
        val all = if (file.exists()) runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        if (keys == null || keys.isEmpty()) return all
        val out = JSONObject()
        for (k in keys) {
            if (all.has(k)) out.put(k, all.get(k))
        }
        return out
    }

    fun setStorageValues(extensionId: String, area: String, items: JSONObject) {
        val file = File(rootDir, "storage_${extensionId}_${area}.json")
        val all = if (file.exists()) runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        val keys = items.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            all.put(k, items.get(k))
        }
        file.writeText(all.toString())
    }

    fun removeStorageValues(extensionId: String, area: String, keys: List<String>) {
        val file = File(rootDir, "storage_${extensionId}_${area}.json")
        if (!file.exists()) return
        val all = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
        for (k in keys) all.remove(k)
        file.writeText(all.toString())
    }

    fun clearStorageValues(extensionId: String, area: String) {
        val file = File(rootDir, "storage_${extensionId}_${area}.json")
        if (file.exists()) file.delete()
    }
}
