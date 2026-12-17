#include "kiwi_extension_ui_prefs_core.h"

#include <algorithm>
#include <sstream>

namespace swift::extension {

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

KiwiExtensionUiPrefsCore& KiwiExtensionUiPrefsCore::GetInstance() {
    static KiwiExtensionUiPrefsCore* instance = new KiwiExtensionUiPrefsCore();
    return *instance;
}

void KiwiExtensionUiPrefsCore::SetActionBadgeText(const std::string& extensionId, const std::string& text) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates[extensionId].badgeText = text;
}

void KiwiExtensionUiPrefsCore::SetActionTitle(const std::string& extensionId, const std::string& title) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates[extensionId].title = title;
}

void KiwiExtensionUiPrefsCore::SetActionPopup(const std::string& extensionId, const std::string& popupPath) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates[extensionId].popupPath = popupPath;
}

void KiwiExtensionUiPrefsCore::SetActionEnabled(const std::string& extensionId, bool enabled) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates[extensionId].enabled = enabled;
}

std::string KiwiExtensionUiPrefsCore::GetActionStateJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_actionStates.find(extensionId);
    const KiwiActionState st = (it == m_actionStates.end()) ? KiwiActionState{} : it->second;
    std::ostringstream oss;
    oss << "{\"title\":" << JsonEscape(st.title)
        << ",\"badgeText\":" << JsonEscape(st.badgeText)
        << ",\"badgeBackgroundColor\":" << JsonEscape(st.badgeBgColor)
        << ",\"badgeTextColor\":" << JsonEscape(st.badgeTextColor)
        << ",\"popup\":" << JsonEscape(st.popupPath)
        << ",\"enabled\":" << (st.enabled ? "true" : "false") << "}";
    return oss.str();
}

void KiwiExtensionUiPrefsCore::UpsertContextMenuItem(const KiwiContextMenuEntry& item) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& list = m_contextMenus[item.extensionId];
    for (auto& existing : list) {
        if (existing.id == item.id) {
            existing = item;
            return;
        }
    }
    list.push_back(item);
}

bool KiwiExtensionUiPrefsCore::RemoveContextMenuItem(const std::string& extensionId, const std::string& itemId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_contextMenus.find(extensionId);
    if (it == m_contextMenus.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiContextMenuEntry& e) { return e.id == itemId; }),
        list.end());
    return list.size() < before;
}

void KiwiExtensionUiPrefsCore::RemoveAllContextMenus(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_contextMenus.erase(extensionId);
}

std::string KiwiExtensionUiPrefsCore::ListContextMenusJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_contextMenus.find(extensionId);
    if (it == m_contextMenus.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        const auto& m = it->second[i];
        oss << "{\"id\":" << JsonEscape(m.id)
            << ",\"title\":" << JsonEscape(m.title)
            << ",\"visible\":" << (m.visible ? "true" : "false")
            << ",\"enabled\":" << (m.enabled ? "true" : "false") << "}";
    }
    oss << "]";
    return oss.str();
}

void KiwiExtensionUiPrefsCore::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates.erase(extensionId);
    m_contextMenus.erase(extensionId);
}

void KiwiExtensionUiPrefsCore::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_actionStates.clear();
    m_contextMenus.clear();
}

}  // namespace swift::extension
