#include "kiwi_vpn_declarative_core.h"

#include <algorithm>
#include <cctype>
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

KiwiVpnDeclarativeCore& KiwiVpnDeclarativeCore::GetInstance() {
    static KiwiVpnDeclarativeCore* instance = new KiwiVpnDeclarativeCore();
    return *instance;
}

bool KiwiVpnDeclarativeCore::CheckIpCidrSanity(const std::string& value, bool requireCidr, bool ipv6) {
    if (value.empty()) return false;
    int dots = ipv6 ? 0 : 3;
    int sep = requireCidr ? 1 : 0;
    int colon = ipv6 ? 7 : 0;
    bool hexAllowed = ipv6;
    int counter = 0;

    for (unsigned char elem : value) {
        if (std::isdigit(elem)) {
            counter++;
            continue;
        }
        if (elem == '.') {
            if (!dots) return false;
            dots--;
        } else if (elem == '/') {
            if (!sep || dots || colon == 7 || !counter) return false;
            sep--;
            counter = 0;
            colon = 0;
            hexAllowed = false;
        } else if (elem == ':') {
            if (!colon) return false;
            colon--;
        } else if (!hexAllowed || !std::isxdigit(elem)) {
            return false;
        } else {
            counter++;
        }
    }
    return !sep && !dots && (colon < 7) && counter > 0;
}

std::string KiwiVpnDeclarativeCore::CreateVpnConfig(const std::string& extensionId, const std::string& name) {
    if (extensionId.empty() || name.empty()) return "";
    std::lock_guard<std::mutex> lock(m_mutex);
    KiwiVpnConfig cfg;
    cfg.configId = "vpn_" + std::to_string(m_nextVpnSeq++);
    cfg.extensionId = extensionId;
    cfg.name = name;
    m_vpnConfigs[extensionId].push_back(cfg);
    return cfg.configId;
}

bool KiwiVpnDeclarativeCore::DestroyVpnConfig(const std::string& extensionId, const std::string& configId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_vpnConfigs.find(extensionId);
    if (it == m_vpnConfigs.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiVpnConfig& c) { return c.configId == configId; }),
        list.end());
    return list.size() < before;
}

std::string KiwiVpnDeclarativeCore::SetVpnParameters(
    const std::string& extensionId,
    const std::string& addressCidr,
    const std::vector<std::string>& exclusionList,
    const std::vector<std::string>& inclusionList,
    const std::vector<std::string>& dnsServers,
    int32_t mtu) {
    if (!CheckIpCidrSanity(addressCidr, true, false)) {
        return "{\"ok\":false,\"error\":\"Address CIDR sanity check failed.\"}";
    }
    for (const auto& ex : exclusionList) {
        if (!CheckIpCidrSanity(ex, true, false)) {
            return "{\"ok\":false,\"error\":\"Exclusion list CIDR sanity check failed.\"}";
        }
    }
    for (const auto& inc : inclusionList) {
        if (!CheckIpCidrSanity(inc, true, false)) {
            return "{\"ok\":false,\"error\":\"Inclusion list CIDR sanity check failed.\"}";
        }
    }
    for (const auto& dns : dnsServers) {
        if (!CheckIpCidrSanity(dns, false, false)) {
            return "{\"ok\":false,\"error\":\"DNS server IP sanity check failed.\"}";
        }
    }

    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_vpnConfigs.find(extensionId);
    if (it != m_vpnConfigs.end() && !it->second.empty()) {
        auto& cfg = it->second.back();
        cfg.addressCidr = addressCidr;
        cfg.exclusionList = exclusionList;
        cfg.inclusionList = inclusionList;
        cfg.dnsServers = dnsServers;
        cfg.mtu = mtu > 0 ? mtu : 1400;
    }
    return "{\"ok\":true}";
}

bool KiwiVpnDeclarativeCore::NotifyVpnState(const std::string& extensionId, const std::string& state) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_vpnConfigs.find(extensionId);
    if (it == m_vpnConfigs.end() || it->second.empty()) return false;
    it->second.back().connectionState = state;
    return true;
}

std::string KiwiVpnDeclarativeCore::GetVpnConfigsJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_vpnConfigs.find(extensionId);
    if (it == m_vpnConfigs.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        const auto& c = it->second[i];
        oss << "{\"id\":" << JsonEscape(c.configId)
            << ",\"name\":" << JsonEscape(c.name)
            << ",\"address\":" << JsonEscape(c.addressCidr)
            << ",\"mtu\":" << c.mtu
            << ",\"state\":" << JsonEscape(c.connectionState) << "}";
    }
    oss << "]";
    return oss.str();
}

void KiwiVpnDeclarativeCore::AddDeclarativeRules(
    const std::string& extensionId,
    const std::string& eventName,
    const std::vector<KiwiDeclarativeRuleEntry>& rules) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& list = m_declarativeRules[extensionId + "|" + eventName];
    for (const auto& r : rules) {
        list.erase(
            std::remove_if(list.begin(), list.end(), [&](const KiwiDeclarativeRuleEntry& e) { return e.ruleId == r.ruleId; }),
            list.end());
        list.push_back(r);
    }
}

void KiwiVpnDeclarativeCore::RemoveDeclarativeRules(
    const std::string& extensionId,
    const std::string& eventName,
    const std::vector<std::string>& ruleIds) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_declarativeRules.find(extensionId + "|" + eventName);
    if (it == m_declarativeRules.end()) return;
    if (ruleIds.empty()) {
        it->second.clear();
        return;
    }
    auto& list = it->second;
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiDeclarativeRuleEntry& e) {
            return std::find(ruleIds.begin(), ruleIds.end(), e.ruleId) != ruleIds.end();
        }),
        list.end());
}

std::string KiwiVpnDeclarativeCore::GetDeclarativeRulesJson(
    const std::string& extensionId,
    const std::string& eventName) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_declarativeRules.find(extensionId + "|" + eventName);
    if (it == m_declarativeRules.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        oss << it->second[i].rawJson;
    }
    oss << "]";
    return oss.str();
}

void KiwiVpnDeclarativeCore::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_vpnConfigs.erase(extensionId);
    const std::string prefix = extensionId + "|";
    for (auto it = m_declarativeRules.begin(); it != m_declarativeRules.end();) {
        if (it->first.rfind(prefix, 0) == 0) it = m_declarativeRules.erase(it);
        else ++it;
    }
}

void KiwiVpnDeclarativeCore::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_vpnConfigs.clear();
    m_declarativeRules.clear();
}

}  // namespace swift::extension
