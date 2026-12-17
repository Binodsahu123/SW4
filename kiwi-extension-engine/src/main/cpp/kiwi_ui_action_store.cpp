#include "kiwi_ui_action_store.h"

#include <algorithm>
#include <sstream>

namespace kiwi::extension {

namespace {

std::string JsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    out.push_back('"');
    for (unsigned char c : raw) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default: out.push_back(static_cast<char>(c)); break;
        }
    }
    out.push_back('"');
    return out;
}

}  // namespace

KiwiUiActionStore& KiwiUiActionStore::GetInstance() {
    static KiwiUiActionStore* instance = new KiwiUiActionStore();
    return *instance;
}

void KiwiUiActionStore::SetActionDefaults(const std::string& extensionId,
                                          const std::string& title,
                                          const std::string& popupPath,
                                          const std::string& iconPath) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& st = m_actions[extensionId];
    if (!title.empty()) st.title = title;
    if (!popupPath.empty()) st.popupPath = popupPath;
    if (!iconPath.empty()) st.iconPath = iconPath;
}

void KiwiUiActionStore::SetBadgeText(const std::string& extensionId, const std::string& text) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions[extensionId].badgeText = text;
}

void KiwiUiActionStore::SetBadgeColors(const std::string& extensionId,
                                       const std::string& bgColor,
                                       const std::string& textColor) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& st = m_actions[extensionId];
    if (!bgColor.empty()) st.badgeBgColor = bgColor;
    if (!textColor.empty()) st.badgeTextColor = textColor;
}

void KiwiUiActionStore::SetTitle(const std::string& extensionId, const std::string& title) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions[extensionId].title = title;
}

void KiwiUiActionStore::SetPopup(const std::string& extensionId, const std::string& popupPath) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions[extensionId].popupPath = popupPath;
}

void KiwiUiActionStore::SetEnabled(const std::string& extensionId, bool enabled) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions[extensionId].enabled = enabled;
}

std::string KiwiUiActionStore::GetActionStateJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_actions.find(extensionId);
    const ToolbarActionState st = (it == m_actions.end()) ? ToolbarActionState{} : it->second;
    std::ostringstream oss;
    oss << "{\"title\":" << JsonEscape(st.title)
        << ",\"badgeText\":" << JsonEscape(st.badgeText)
        << ",\"badgeBackgroundColor\":" << JsonEscape(st.badgeBgColor)
        << ",\"badgeTextColor\":" << JsonEscape(st.badgeTextColor)
        << ",\"popup\":" << JsonEscape(st.popupPath)
        << ",\"icon\":" << JsonEscape(st.iconPath)
        << ",\"enabled\":" << (st.enabled ? "true" : "false") << "}";
    return oss.str();
}

void KiwiUiActionStore::UpsertContextMenu(const ContextMenuItem& item) {
    if (item.extensionId.empty() || item.id.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& list = m_menus[item.extensionId];
    for (auto& existing : list) {
        if (existing.id == item.id) {
            existing = item;
            return;
        }
    }
    list.push_back(item);
}

bool KiwiUiActionStore::RemoveContextMenu(const std::string& extensionId, const std::string& itemId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_menus.find(extensionId);
    if (it == m_menus.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const ContextMenuItem& e) { return e.id == itemId; }),
        list.end());
    return list.size() < before;
}

std::string KiwiUiActionStore::ListContextMenusJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_menus.find(extensionId);
    if (it == m_menus.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        const auto& m = it->second[i];
        oss << "{\"id\":" << JsonEscape(m.id)
            << ",\"title\":" << JsonEscape(m.title)
            << ",\"parentId\":" << JsonEscape(m.parentId)
            << ",\"visible\":" << (m.visible ? "true" : "false")
            << ",\"enabled\":" << (m.enabled ? "true" : "false") << "}";
    }
    oss << "]";
    return oss.str();
}

void KiwiUiActionStore::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions.erase(extensionId);
    m_menus.erase(extensionId);
}

void KiwiUiActionStore::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actions.clear();
    m_menus.clear();
}

}  // namespace kiwi::extension
