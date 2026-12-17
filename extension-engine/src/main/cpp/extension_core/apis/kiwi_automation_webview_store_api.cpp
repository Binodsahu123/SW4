#include "kiwi_automation_webview_store_api.h"

namespace swift::extension::apis {

KiwiAutomationWebviewStoreApi& KiwiAutomationWebviewStoreApi::GetInstance() {
    static KiwiAutomationWebviewStoreApi* instance = new KiwiAutomationWebviewStoreApi();
    return *instance;
}

void KiwiAutomationWebviewStoreApi::SetAutomationEnabled(const std::string& extensionId, bool enabled) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_automation[extensionId] = enabled;
}

bool KiwiAutomationWebviewStoreApi::IsAutomationEnabled(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_automation.find(extensionId);
    return it != m_automation.end() && it->second;
}

void KiwiAutomationWebviewStoreApi::SetWebstoreInstallStatus(const std::string& itemId, const std::string& status) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_storeStatus[itemId] = status;
}

std::string KiwiAutomationWebviewStoreApi::GetWebstoreInstallStatus(const std::string& itemId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_storeStatus.find(itemId);
    return it == m_storeStatus.end() ? "not_installed" : it->second;
}

}  // namespace swift::extension::apis
