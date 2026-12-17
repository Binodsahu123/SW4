#ifndef SWIFT_EXTENSION_KIWI_PROXY_PAC_ENGINE_H
#define SWIFT_EXTENSION_KIWI_PROXY_PAC_ENGINE_H

#include <cstdint>
#include <string>
#include <vector>

namespace swift::extension {

struct KiwiProxyEndpoint {
    std::string scheme;   // "http", "https", "socks4", "socks5", "direct"
    std::string host;
    int32_t port = 0;
    std::string username;
    std::string password;
};

struct KiwiPacParseResult {
    std::vector<KiwiProxyEndpoint> proxies;
    std::vector<std::string> bypassRules;
    bool hasDirectFallback = false;
};

/**
 * Native C++17 Kiwi/Chromium-style PAC script parser & proxy rule matcher.
 * Handles:
 *  - Multi-hop PAC return chains (HTTPS, HTTP, PROXY, SOCKS5, SOCKS4, SOCKS, DIRECT)
 *  - JS string variable resolution inside VPN PAC scripts
 *  - Embedded credentials (user:pass@host:port)
 *  - PAC bypass rule extraction from shExpMatch / dnsDomainIs / localHostOrDomainIs
 *  - Standard PAC utility matchers (shExpMatch, dnsDomainIs, isPlainHostName, isInNet)
 */
class KiwiProxyPacEngine {
public:
    static KiwiPacParseResult ParsePacScript(const std::string& pacData);
    static std::string ParsePacScriptToJson(const std::string& pacData);

    static bool ShExpMatch(const std::string& str, const std::string& pattern);
    static bool DnsDomainIs(const std::string& host, const std::string& domain);
    static bool IsPlainHostName(const std::string& host);
    static bool IsInNet(const std::string& ipv4, const std::string& pattern, const std::string& mask);
    static bool MatchesBypassRule(const std::string& host, const std::string& rule);
};

} // namespace swift::extension

#endif // SWIFT_EXTENSION_KIWI_PROXY_PAC_ENGINE_H
