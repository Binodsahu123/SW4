#include "kiwi_networking_api.h"

namespace swift::extension::apis {

KiwiNetworkingApi& KiwiNetworkingApi::GetInstance() {
    static KiwiNetworkingApi* instance = new KiwiNetworkingApi();
    return *instance;
}

void KiwiNetworkingApi::SetNetworkFilter(const std::string& extensionId, const std::string& filterJson) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_filters[extensionId] = filterJson;
}

std::string KiwiNetworkingApi::GetNetworkFilterJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_filters.find(extensionId);
    return it == m_filters.end() ? "[]" : it->second;
}

void KiwiNetworkingApi::FinishAuthentication(const std::string& extensionId, const std::string& guid, const std::string& result) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_authResults[extensionId + "|" + guid] = result;
}

void KiwiNetworkingApi::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_filters.erase(extensionId);
}

}  // namespace swift::extension::apis
