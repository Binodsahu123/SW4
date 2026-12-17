package com.swift.browser.tabengine.engine

import com.swift.browser.tabengine.model.TabGroupModel
import com.swift.browser.tabengine.model.TabModel

class TabGroupEngine {
    fun addTabToGroup(group: TabGroupModel, tab: TabModel): TabGroupModel {
        val updatedTabs = group.tabs.filter { it.id != tab.id } + tab.copy(groupId = group.id)
        return group.copy(
            tabs = updatedTabs,
            activeTabId = tab.id,
            lastActiveTime = System.currentTimeMillis()
        )
    }

    fun removeTabFromGroup(group: TabGroupModel, tabId: String): TabGroupModel {
        val updatedTabs = group.tabs.filter { it.id != tabId }
        val newActiveTabId = if (group.activeTabId == tabId) {
            updatedTabs.lastOrNull()?.id
        } else {
            group.activeTabId
        }
        return group.copy(
            tabs = updatedTabs,
            activeTabId = newActiveTabId,
            lastActiveTime = System.currentTimeMillis()
        )
    }
    
    fun updateTabInGroup(group: TabGroupModel, tabId: String, updater: (TabModel) -> TabModel): TabGroupModel {
        val updatedTabs = group.tabs.map { if (it.id == tabId) updater(it) else it }
        return group.copy(tabs = updatedTabs)
    }

    fun reorderTabInGroup(group: TabGroupModel, tabId: String, targetIndex: Int): TabGroupModel {
        val tab = group.tabs.firstOrNull { it.id == tabId } ?: return group
        val remaining = group.tabs.filter { it.id != tabId }.toMutableList()
        val index = targetIndex.coerceIn(0, remaining.size)
        remaining.add(index, tab)
        return group.copy(tabs = remaining)
    }
    fun reorderTabsInGroup(group: TabGroupModel, tabIds: List<String>, targetIndex: Int): TabGroupModel {
        if (tabIds.isEmpty()) return group
        require(tabIds.distinct().size == tabIds.size) { "Duplicate tab ids are not allowed" }
        val byId = group.tabs.associateBy { it.id }
        require(tabIds.all { it in byId }) { "All moved tabs must belong to the same group" }
        val moved = tabIds.map { byId.getValue(it) }
        val remaining = group.tabs.filterNot { it.id in tabIds }
        val insertion = targetIndex.coerceIn(0, remaining.size)
        val reordered = remaining.take(insertion) + moved + remaining.drop(insertion)
        return group.copy(tabs = reordered)
    }

}
