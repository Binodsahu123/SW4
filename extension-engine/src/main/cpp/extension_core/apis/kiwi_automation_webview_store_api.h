#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_AUTOMATION_WEBVIEW_STORE_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_AUTOMATION_WEBVIEW_STORE_API_H

#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `automation`, `automation_internal`, `dashboard_private`,
 * `streams_private`, `web_view`, `webstore_private`, and `webstore_widget_private` C++17 core.
 */
class KiwiAutomationWebviewStoreApi {
public:
    static KiwiAutomationWebviewStoreApi& GetInstance();
    void SetAutomationEnabled(const std::string& extensionId, bool enabled);
    bool IsAutomationEnabled(const std::string& extensionId) const;
    void SetWebstoreInstallStatus(const std::string& itemId, const std::string& status);
    std::string GetWebstoreInstallStatus(const std::string& itemId) const;

private:
    KiwiAutomationWebviewStoreApi() = default;
    mutable std::mutex m_mutex;
    std::unordered_map<std::string, bool> m_automation;
    std::unordered_map<std::string, std::string> m_storeStatus;
};

}  // namespace swift::extension::apis

#endif
