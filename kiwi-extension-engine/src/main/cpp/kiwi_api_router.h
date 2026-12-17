#ifndef KIWI_EXTENSION_ENGINE_KIWI_API_ROUTER_H
#define KIWI_EXTENSION_ENGINE_KIWI_API_ROUTER_H

#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>

namespace kiwi::extension {

/**
 * Ported from `kiwi-src-next/extensions/browser/extension_function_dispatcher.cc`.
 * Maps `chrome.*` API namespaces to their Swift Browser modular backend target
 * (`v8_worker`, `adblock_rust`, `webview_blink`, `tab_engine`, `cookie_engine`, etc.)
 * and enforces per-extension granted permissions in C++17.
 */
enum class BackendTarget {
    CORE_NATIVE,
    V8_WORKER,
    ADBLOCK_RUST,
    WEBVIEW_SURFACE,
    TAB_ENGINE,
    COOKIE_ENGINE,
    BOOKMARK_ENGINE,
    HISTORY_ENGINE,
    DOWNLOAD_ENGINE,
    NOTIFICATION_ENGINE,
    VPN_ENGINE,
    DEVTOOLS_ENGINE,
    PERMISSION_ENGINE,
};

class KiwiApiRouter {
public:
    static KiwiApiRouter& GetInstance();

    void SetGrantedPermissions(const std::string& extensionId,
                               const std::unordered_set<std::string>& permissions);
    void ClearExtension(const std::string& extensionId);

    std::string ResolveApiRouteJson(const std::string& extensionId,
                                    const std::string& apiName) const;

private:
    KiwiApiRouter() = default;
    ~KiwiApiRouter() = default;

    static const char* TargetToString(BackendTarget target);
    static BackendTarget ClassifyNamespace(const std::string& ns);
    static std::string RequiredPermissionForNamespace(const std::string& ns);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::unordered_set<std::string>> m_permissions;
};

}  // namespace kiwi::extension

#endif  // KIWI_EXTENSION_ENGINE_KIWI_API_ROUTER_H
