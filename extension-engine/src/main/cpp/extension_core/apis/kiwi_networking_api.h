#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_NETWORKING_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_NETWORKING_API_H

#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/networking_config/` and `networking_private/` C++17 state core.
 */
class KiwiNetworkingApi {
public:
    static KiwiNetworkingApi& GetInstance();
    void SetNetworkFilter(const std::string& extensionId, const std::string& filterJson);
    std::string GetNetworkFilterJson(const std::string& extensionId) const;
    void FinishAuthentication(const std::string& extensionId, const std::string& guid, const std::string& result);
    void ClearExtension(const std::string& extensionId);

private:
    KiwiNetworkingApi() = default;
    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::string> m_filters;
    std::unordered_map<std::string, std::string> m_authResults;
};

}  // namespace swift::extension::apis

#endif
