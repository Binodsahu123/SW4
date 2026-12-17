package com.swift.browser.extensionengine

import com.swift.browser.tabengine.api.TabEngineApi
import org.json.JSONArray
import org.json.JSONObject

class ExtensionWindowsAdapter(
    private val tabEngine: TabEngineApi,
    private val tabsAdapter: ExtensionTabsAdapter,
    private val registry: ExtensionRegistry,
    private val permissionManager: PermissionManager
) {

    fun getWindow(sender: ExtensionSender, windowId: Int, populate: Boolean): JSONObject {
        validateSender(sender)
        if (windowId != 1 && windowId != 2) {
            throw IllegalArgumentException("No browser window exists with id $windowId")
        }
        val isPrivateWindow = windowId == 2
        if (isPrivateWindow && !permissionManager.isAllowedInPrivate(sender.extensionId)) {
            throw SecurityException("Access to private window denied")
        }
        if (isPrivateWindow && sender.privateSessionId.isNullOrBlank()) {
            throw SecurityException("Private window access requires an owning private session")
        }
        if (isPrivateWindow && tabEngine.getPrivateTabs(sender.privateSessionId!!).isEmpty()) {
            throw IllegalArgumentException("No private browser window is currently available")
        }
        return formatWindowObject(windowId = windowId, sender = sender, populate = populate)
    }

    fun getCurrentWindow(sender: ExtensionSender, populate: Boolean): JSONObject {
        validateSender(sender)
        val activeTab = tabEngine.getActiveTab()
        val activeIsPrivate = activeTab?.isPrivate == true || activeTab?.isIncognito == true
        val windowId = if (activeIsPrivate && permissionManager.isAllowedInPrivate(sender.extensionId)) 2 else 1
        return formatWindowObject(windowId = windowId, sender = sender, populate = populate)
    }

    fun getLastFocusedWindow(sender: ExtensionSender, populate: Boolean): JSONObject =
        getCurrentWindow(sender, populate)

    fun getAllWindows(sender: ExtensionSender, populate: Boolean): JSONArray {
        validateSender(sender)
        val array = JSONArray()
        array.put(formatWindowObject(windowId = 1, sender = sender, populate = populate))
        if (permissionManager.isAllowedInPrivate(sender.extensionId) && !sender.privateSessionId.isNullOrBlank() && tabEngine.getPrivateTabs(sender.privateSessionId!!).isNotEmpty()) {
            array.put(formatWindowObject(windowId = 2, sender = sender, populate = populate))
        }
        return array
    }

    /**
     * Android WebView host exposes one Activity, not independent Chromium BrowserWindow
     * instances. Never report a successful update that only mutates a temporary JSON object.
     */
    fun updateWindow(sender: ExtensionSender, windowId: Int, updateProperties: JSONObject): JSONObject {
        validateSender(sender)
        val current = getWindow(sender, windowId, populate = false)
        if (updateProperties.length() == 0) return current
        throw UnsupportedOperationException(
            "windows.update cannot change native Android Activity bounds/state; this host has no multi-window controller"
        )
    }

    /** A logical profile window is not an independently closable OS/browser window. */
    fun removeWindow(sender: ExtensionSender, windowId: Int) {
        validateSender(sender)
        getWindow(sender, windowId, populate = false)
        throw UnsupportedOperationException(
            "windows.remove is unavailable: Swift Browser runs inside a single Android Activity; tabs were not closed"
        )
    }

    /** Creating tabs is not equivalent to creating a new native browser window. */
    fun createWindow(sender: ExtensionSender, createData: JSONObject): JSONObject {
        validateSender(sender)
        throw UnsupportedOperationException(
            "windows.create is unavailable: the Android WebView host cannot create a separate browser window"
        )
    }

    private fun validateSender(sender: ExtensionSender) {
        val result = ExtensionMessagingValidator.validateSender(sender, registry, permissionManager)
        if (result is ExtensionMessagingValidator.ValidationResult.Denied) {
            throw IllegalStateException(result.reason)
        }
    }

    private fun formatWindowObject(windowId: Int, sender: ExtensionSender, populate: Boolean): JSONObject {
        val isPrivateWindow = windowId == 2
        val activeTab = tabEngine.getActiveTab()
        val activeProfileWindowId = if (activeTab?.isPrivate == true || activeTab?.isIncognito == true) 2 else 1
        val windowObj = JSONObject().apply {
            put("id", windowId)
            // The Android host has a single Activity. `focused` here describes which
            // logical profile currently owns the active tab, not OS window focus.
            put("focused", windowId == activeProfileWindowId)
            put("incognito", isPrivateWindow)
            put("type", "normal")
            put("state", "normal")
            put("alwaysOnTop", false)
        }

        if (populate) {
            val tabs = if (isPrivateWindow) {
                sender.privateSessionId?.takeIf { it.isNotBlank() }?.let(tabEngine::getPrivateTabs) ?: emptyList()
            } else tabEngine.getNormalTabs()
            val tabsArray = JSONArray()
            tabs.forEach { tab ->
                val isActive = tab.id == activeTab?.id
                tabsArray.put(tabsAdapter.formatTabObject(tab, sender.extensionId, isActive))
            }
            windowObj.put("tabs", tabsArray)
        }
        return windowObj
    }
}
