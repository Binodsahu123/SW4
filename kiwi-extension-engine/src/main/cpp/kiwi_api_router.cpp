#include "kiwi_api_router.h"

#include <sstream>

namespace kiwi::extension {

KiwiApiRouter& KiwiApiRouter::GetInstance() {
    static KiwiApiRouter* instance = new KiwiApiRouter();
    return *instance;
}

void KiwiApiRouter::SetGrantedPermissions(const std::string& extensionId,
                                          const std::unordered_set<std::string>& permissions) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_permissions[extensionId] = permissions;
}

void KiwiApiRouter::ClearExtension(const std::string& extensionId) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_permissions.erase(extensionId);
}

const char* KiwiApiRouter::TargetToString(BackendTarget target) {
    switch (target) {
        case BackendTarget::V8_WORKER: return "v8_worker";
        case BackendTarget::ADBLOCK_RUST: return "adblock_rust";
        case BackendTarget::WEBVIEW_SURFACE: return "webview_surface";
        case BackendTarget::TAB_ENGINE: return "tab_engine";
        case BackendTarget::COOKIE_ENGINE: return "cookie_engine";
        case BackendTarget::BOOKMARK_ENGINE: return "bookmark_engine";
        case BackendTarget::HISTORY_ENGINE: return "history_engine";
        case BackendTarget::DOWNLOAD_ENGINE: return "download_engine";
        case BackendTarget::NOTIFICATION_ENGINE: return "notification_engine";
        case BackendTarget::VPN_ENGINE: return "vpn_engine";
        case BackendTarget::DEVTOOLS_ENGINE: return "devtools_engine";
        case BackendTarget::PERMISSION_ENGINE: return "permission_engine";
        case BackendTarget::CORE_NATIVE:
        default: return "core_native";
    }
}

BackendTarget KiwiApiRouter::ClassifyNamespace(const std::string& ns) {
    if (ns == "declarativeNetRequest" || ns == "webRequest") return BackendTarget::ADBLOCK_RUST;
    if (ns == "tabs" || ns == "windows" || ns == "tabGroups" || ns == "sessions") return BackendTarget::TAB_ENGINE;
    if (ns == "cookies" || ns == "browsingData") return BackendTarget::COOKIE_ENGINE;
    if (ns == "bookmarks") return BackendTarget::BOOKMARK_ENGINE;
    if (ns == "history" || ns == "topSites") return BackendTarget::HISTORY_ENGINE;
    if (ns == "downloads") return BackendTarget::DOWNLOAD_ENGINE;
    if (ns == "notifications") return BackendTarget::NOTIFICATION_ENGINE;
    if (ns == "proxy" || ns == "privacy") return BackendTarget::VPN_ENGINE;
    if (ns == "debugger" || ns == "devtools") return BackendTarget::DEVTOOLS_ENGINE;
    if (ns == "permissions" || ns == "contentSettings") return BackendTarget::PERMISSION_ENGINE;
    if (ns == "scripting" || ns == "userScripts" || ns == "offscreen") return BackendTarget::WEBVIEW_SURFACE;
    if (ns == "alarms" || ns == "storage" || ns == "runtime") return BackendTarget::V8_WORKER;
    return BackendTarget::CORE_NATIVE;
}

std::string KiwiApiRouter::RequiredPermissionForNamespace(const std::string& ns) {
    if (ns == "runtime" || ns == "extension" || ns == "i18n" ||
        ns == "action" || ns == "browserAction" || ns == "pageAction") {
        return "";
    }
    return ns;
}

std::string KiwiApiRouter::ResolveApiRouteJson(const std::string& extensionId,
                                               const std::string& apiName) const {
    const size_t dot = apiName.find('.');
    const std::string ns = (dot == std::string::npos) ? apiName : apiName.substr(0, dot);
    const std::string reqPerm = RequiredPermissionForNamespace(ns);
    const BackendTarget target = ClassifyNamespace(ns);

    bool allowed = reqPerm.empty();
    if (!allowed) {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_permissions.find(extensionId);
        if (it == m_permissions.end()) {
            // Deny by default when no permission policy is registered for the extension.
            allowed = false;
        } else {
            allowed = it->second.find(reqPerm) != it->second.end();
        }
    }

    std::ostringstream oss;
    oss << "{\"allowed\":" << (allowed ? "true" : "false")
        << ",\"namespace\":\"" << ns << "\""
        << ",\"target\":\"" << TargetToString(target) << "\""
        << ",\"requiredPermission\":\"" << reqPerm << "\""
        << "}";
    return oss.str();
}

}  // namespace kiwi::extension
