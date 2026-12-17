#include "kiwi_app_platform_core.h"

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

KiwiAppPlatformCore& KiwiAppPlatformCore::GetInstance() {
    static KiwiAppPlatformCore* instance = new KiwiAppPlatformCore();
    return *instance;
}

std::string KiwiAppPlatformCore::WindowToJson(const KiwiAppWindowState& w) {
    std::ostringstream oss;
    oss << "{\"id\":" << JsonEscape(w.windowId)
        << ",\"url\":" << JsonEscape(w.url)
        << ",\"state\":" << JsonEscape(w.state)
        << ",\"focused\":" << (w.focused ? "true" : "false")
        << ",\"alwaysOnTop\":" << (w.alwaysOnTop ? "true" : "false")
        << ",\"visible\":" << (w.visible ? "true" : "false")
        << ",\"bounds\":{\"left\":" << w.left
        << ",\"top\":" << w.top
        << ",\"width\":" << w.width
        << ",\"height\":" << w.height << "}}";
    return oss.str();
}

std::string KiwiAppPlatformCore::CreateAppWindow(
    const std::string& extensionId,
    const std::string& windowId,
    const std::string& url,
    int32_t width,
    int32_t height) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& list = m_windows[extensionId];
    std::string effId = windowId.empty() ? ("win_" + std::to_string(m_nextEntrySeq++)) : windowId;
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiAppWindowState& w) { return w.windowId == effId; }),
        list.end());
    KiwiAppWindowState w;
    w.windowId = effId;
    w.extensionId = extensionId;
    w.url = url;
    w.width = width > 0 ? width : 800;
    w.height = height > 0 ? height : 600;
    list.push_back(w);
    return WindowToJson(w);
}

bool KiwiAppPlatformCore::UpdateAppWindowBounds(
    const std::string& extensionId,
    const std::string& windowId,
    int32_t left,
    int32_t top,
    int32_t width,
    int32_t height) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_windows.find(extensionId);
    if (it == m_windows.end()) return false;
    for (auto& w : it->second) {
        if (w.windowId == windowId) {
            w.left = left;
            w.top = top;
            if (width > 0) w.width = width;
            if (height > 0) w.height = height;
            return true;
        }
    }
    return false;
}

bool KiwiAppPlatformCore::SetAppWindowState(
    const std::string& extensionId,
    const std::string& windowId,
    const std::string& state) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_windows.find(extensionId);
    if (it == m_windows.end()) return false;
    for (auto& w : it->second) {
        if (w.windowId == windowId) {
            w.state = state;
            w.visible = (state != "minimized");
            return true;
        }
    }
    return false;
}

bool KiwiAppPlatformCore::CloseAppWindow(const std::string& extensionId, const std::string& windowId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_windows.find(extensionId);
    if (it == m_windows.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiAppWindowState& w) { return w.windowId == windowId; }),
        list.end());
    return list.size() < before;
}

std::string KiwiAppPlatformCore::GetAppWindowsJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_windows.find(extensionId);
    if (it == m_windows.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        oss << WindowToJson(it->second[i]);
    }
    oss << "]";
    return oss.str();
}

std::string KiwiAppPlatformCore::RetainFileEntry(const std::string& extensionId, const std::string& path) {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::string id = "fs_" + std::to_string(m_nextEntrySeq++);
    m_retainedFiles[extensionId][id] = path;
    return id;
}

std::string KiwiAppPlatformCore::RestoreFileEntry(const std::string& extensionId, const std::string& entryId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_retainedFiles.find(extensionId);
    if (it == m_retainedFiles.end()) return "";
    auto fIt = it->second.find(entryId);
    return fIt == it->second.end() ? "" : fIt->second;
}

bool KiwiAppPlatformCore::IsEntryRestorable(const std::string& extensionId, const std::string& entryId) const {
    return !RestoreFileEntry(extensionId, entryId).empty();
}

std::string KiwiAppPlatformCore::CreateLockScreenItem(const std::string& extensionId, const std::string& itemId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::string id = itemId.empty() ? ("ls_" + std::to_string(m_nextEntrySeq++)) : itemId;
    m_lockScreenData[extensionId][id] = "";
    return id;
}

bool KiwiAppPlatformCore::SetLockScreenItemData(
    const std::string& extensionId,
    const std::string& itemId,
    const std::string& data) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_lockScreenData.find(extensionId);
    if (it == m_lockScreenData.end() || it->second.find(itemId) == it->second.end()) return false;
    it->second[itemId] = data;
    return true;
}

std::string KiwiAppPlatformCore::GetLockScreenItemData(const std::string& extensionId, const std::string& itemId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_lockScreenData.find(extensionId);
    if (it == m_lockScreenData.end()) return "";
    auto dIt = it->second.find(itemId);
    return dIt == it->second.end() ? "" : dIt->second;
}

std::string KiwiAppPlatformCore::GetAllLockScreenItemsJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_lockScreenData.find(extensionId);
    if (it == m_lockScreenData.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& [k, _] : it->second) {
        if (!first) oss << ",";
        first = false;
        oss << "{\"id\":" << JsonEscape(k) << "}";
    }
    oss << "]";
    return oss.str();
}

bool KiwiAppPlatformCore::DeleteLockScreenItem(const std::string& extensionId, const std::string& itemId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_lockScreenData.find(extensionId);
    if (it == m_lockScreenData.end()) return false;
    return it->second.erase(itemId) > 0;
}

void KiwiAppPlatformCore::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_windows.erase(extensionId);
    m_retainedFiles.erase(extensionId);
    m_lockScreenData.erase(extensionId);
}

void KiwiAppPlatformCore::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_windows.clear();
    m_retainedFiles.clear();
    m_lockScreenData.clear();
}

}  // namespace swift::extension
