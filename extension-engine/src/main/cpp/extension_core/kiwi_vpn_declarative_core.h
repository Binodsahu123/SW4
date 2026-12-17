#ifndef SWIFT_EXTENSION_CORE_KIWI_VPN_DECLARATIVE_CORE_H
#define SWIFT_EXTENSION_CORE_KIWI_VPN_DECLARATIVE_CORE_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 mirror of Kiwi Browser's:
 *  - `extensions/browser/api/vpn_provider/vpn_provider_api.cc` (CheckIPCIDRSanity, configs, tunnel params)
 *  - `extensions/browser/api/declarative/rules_registry_service.cc` (per-extension rule registry)
 */
struct KiwiVpnConfig {
    std::string configId;
    std::string extensionId;
    std::string name;
    std::string addressCidr;
    std::vector<std::string> exclusionList;
    std::vector<std::string> inclusionList;
    std::vector<std::string> dnsServers;
    int32_t mtu = 1400;
    std::string connectionState = "disconnected"; // "connected" | "failure" | "disconnected"
};

struct KiwiDeclarativeRuleEntry {
    std::string ruleId;
    std::string eventName;
    int32_t priority = 100;
    std::string rawJson;
};

class KiwiVpnDeclarativeCore {
public:
    static KiwiVpnDeclarativeCore& GetInstance();

    // vpnProvider
    static bool CheckIpCidrSanity(const std::string& value, bool requireCidr, bool ipv6);
    std::string CreateVpnConfig(const std::string& extensionId, const std::string& name);
    bool DestroyVpnConfig(const std::string& extensionId, const std::string& configId);
    std::string SetVpnParameters(
        const std::string& extensionId,
        const std::string& addressCidr,
        const std::vector<std::string>& exclusionList,
        const std::vector<std::string>& inclusionList,
        const std::vector<std::string>& dnsServers,
        int32_t mtu);
    bool NotifyVpnState(const std::string& extensionId, const std::string& state);
    std::string GetVpnConfigsJson(const std::string& extensionId) const;

    // declarative / declarativeContent / declarativeWebRequest
    void AddDeclarativeRules(const std::string& extensionId,
                             const std::string& eventName,
                             const std::vector<KiwiDeclarativeRuleEntry>& rules);
    void RemoveDeclarativeRules(const std::string& extensionId,
                                const std::string& eventName,
                                const std::vector<std::string>& ruleIds);
    std::string GetDeclarativeRulesJson(const std::string& extensionId,
                                        const std::string& eventName) const;

    void ClearExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiVpnDeclarativeCore() = default;
    ~KiwiVpnDeclarativeCore() = default;

    mutable std::mutex m_mutex;
    int32_t m_nextVpnSeq = 1;
    std::unordered_map<std::string, std::vector<KiwiVpnConfig>> m_vpnConfigs;
    std::unordered_map<std::string, std::vector<KiwiDeclarativeRuleEntry>> m_declarativeRules;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_VPN_DECLARATIVE_CORE_H
