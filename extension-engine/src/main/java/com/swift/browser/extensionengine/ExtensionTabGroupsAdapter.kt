package com.swift.browser.extensionengine

import com.swift.browser.tabengine.api.TabEngineApi
import com.swift.browser.tabengine.model.TabGroupModel
import org.json.JSONArray
import org.json.JSONObject

class ExtensionTabGroupsAdapter(
    private val tabEngine: TabEngineApi,
    private val registry: ExtensionRegistry,
    private val permissionManager: PermissionManager
) {

    fun queryGroups(sender: ExtensionSender, queryInfo: JSONObject): JSONArray {
        val valResult = ExtensionMessagingValidator.validateSender(sender, registry, permissionManager)
        if (valResult is ExtensionMessagingValidator.ValidationResult.Denied) {
            throw IllegalStateException(valResult.reason)
        }

        val allGroups = tabEngine.groups.value
        val titleFilter = if (queryInfo.has("title")) queryInfo.getString("title") else null
        val colorFilter = if (queryInfo.has("color")) queryInfo.getString("color") else null

        val filtered = allGroups.filter { group ->
            // TabEngine uses TabGroupModel as a storage container too. Only report
            // a Chrome tab group when at least one contained tab carries this group id.
            if (group.tabs.none { it.groupId == group.id }) return@filter false
            if (group.isPrivate && !sender.isPrivate && !permissionManager.isAllowedInPrivate(sender.extensionId)) {
                return@filter false
            }
            if (titleFilter != null && !group.name.contains(titleFilter, ignoreCase = true)) {
                return@filter false
            }
            if (colorFilter != null && !colorToChromeString(group.color).equals(colorFilter, ignoreCase = true)) {
                return@filter false
            }
            true
        }

        val array = JSONArray()
        filtered.forEach { group ->
            array.put(formatGroupObject(group))
        }
        return array
    }

    fun getGroup(sender: ExtensionSender, groupIdInput: Any): JSONObject {
        val valResult = ExtensionMessagingValidator.validateSender(sender, registry, permissionManager)
        if (valResult is ExtensionMessagingValidator.ValidationResult.Denied) {
            throw IllegalStateException(valResult.reason)
        }

        val groupIdStr = TabGroupIdMapper.resolve(groupIdInput) ?: groupIdInput.toString()
        val group = tabEngine.groups.value.find { it.id == groupIdStr && it.tabs.any { tab -> tab.groupId == it.id } }
            ?: throw IllegalArgumentException("Tab group not found: $groupIdInput")

        if (group.isPrivate && !sender.isPrivate && !permissionManager.isAllowedInPrivate(sender.extensionId)) {
            throw SecurityException("Access to private tab group denied")
        }

        return formatGroupObject(group)
    }

    fun updateGroup(sender: ExtensionSender, groupIdInput: Any, updateProperties: JSONObject): JSONObject {
        val valResult = ExtensionMessagingValidator.validateSender(sender, registry, permissionManager)
        if (valResult is ExtensionMessagingValidator.ValidationResult.Denied) {
            throw IllegalStateException(valResult.reason)
        }

        val groupIdStr = TabGroupIdMapper.resolve(groupIdInput) ?: groupIdInput.toString()
        val group = tabEngine.groups.value.find { it.id == groupIdStr && it.tabs.any { tab -> tab.groupId == it.id } }
            ?: throw IllegalArgumentException("Tab group not found: $groupIdInput")

        val newTitle = updateProperties.optString("title", group.name)
        val newColor = if (updateProperties.has("color")) parseColor(updateProperties.getString("color")) else group.color
        val collapsed = if (updateProperties.has("collapsed")) updateProperties.getBoolean("collapsed") else group.isCollapsed

        tabEngine.updateGroup(group.id) { it.copy(name = newTitle, color = newColor, isCollapsed = collapsed) }
        val updatedGroup = tabEngine.groups.value.find { it.id == group.id }
            ?: group.copy(name = newTitle, color = newColor, isCollapsed = collapsed)
        return formatGroupObject(updatedGroup)
    }

    fun moveGroup(sender: ExtensionSender, groupIdInput: Any, moveProperties: JSONObject): JSONObject {
        val valResult = ExtensionMessagingValidator.validateSender(sender, registry, permissionManager)
        if (valResult is ExtensionMessagingValidator.ValidationResult.Denied) {
            throw IllegalStateException(valResult.reason)
        }

        val groupIdStr = TabGroupIdMapper.resolve(groupIdInput) ?: groupIdInput.toString()
        val group = tabEngine.groups.value.find { it.id == groupIdStr && it.tabs.any { tab -> tab.groupId == it.id } }
            ?: throw IllegalArgumentException("Tab group not found: $groupIdInput")
        if (group.isPrivate && !sender.isPrivate && !permissionManager.isAllowedInPrivate(sender.extensionId)) {
            throw SecurityException("Access to private tab group denied")
        }

        val targetWindowId = moveProperties.optInt("windowId", if (group.isPrivate || group.isIncognito) 2 else 1)
        val groupWindowId = if (group.isPrivate || group.isIncognito) 2 else 1
        if (targetWindowId != groupWindowId) {
            throw UnsupportedOperationException("Moving a tab group between browser profiles/windows is not supported by the single-Activity Android host")
        }
        val allGroups = tabEngine.groups.value
        val profileGroups = allGroups.filter {
            (it.isPrivate || it.isIncognito) == (group.isPrivate || group.isIncognito)
        }
        val remainingProfileGroups = profileGroups.filterNot { it.id == group.id }
        val requestedProfileIndex = moveProperties.optInt("index", remainingProfileGroups.size)
            .coerceIn(0, remainingProfileGroups.size)
        val insertionAnchor = remainingProfileGroups.getOrNull(requestedProfileIndex)
        val globalIndex = if (insertionAnchor != null) {
            allGroups.indexOfFirst { it.id == insertionAnchor.id }
        } else {
            val lastProfileIndex = allGroups.indexOfLast {
                (it.isPrivate || it.isIncognito) == (group.isPrivate || group.isIncognito)
            }
            if (lastProfileIndex < 0) allGroups.size else lastProfileIndex + 1
        }
        tabEngine.reorderGroup(group.id, globalIndex.coerceAtLeast(0))
        return formatGroupObject(tabEngine.groups.value.find { it.id == group.id } ?: group)
    }

    private fun formatGroupObject(group: TabGroupModel): JSONObject {
        return JSONObject().apply {
            put("id", TabGroupIdMapper.getIntId(group.id))
            put("collapsed", group.isCollapsed)
            put("color", colorToChromeString(group.color))
            put("title", group.name)
            put("windowId", if (group.isPrivate || group.isIncognito) 2 else 1)
        }
    }

    private fun colorToChromeString(color: Long): String {
        return when (color) {
            0xFF475569 -> "grey"
            0xFFEF4444 -> "red"
            0xFF3B82F6 -> "blue"
            0xFF10B981 -> "green"
            0xFFF59E0B -> "yellow"
            0xFF8B5CF6 -> "purple"
            0xFFEC4899 -> "pink"
            else -> "blue"
        }
    }

    private fun parseColor(colorStr: String): Long {
        return when (colorStr.lowercase()) {
            "grey" -> 0xFF475569
            "red" -> 0xFFEF4444
            "blue" -> 0xFF3B82F6
            "green" -> 0xFF10B981
            "yellow" -> 0xFFF59E0B
            "purple" -> 0xFF8B5CF6
            "pink" -> 0xFFEC4899
            else -> 0xFF3B82F6
        }
    }
}
