#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_DNS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_DNS_API_H

#include <string>
#include <vector>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/dns/dns_api.cc` C++17 implementation.
 * Resolves hostnames via POSIX `getaddrinfo` (IPv4 + IPv6) with Chromium net::Error codes.
 */
struct DnsResolveResult {
    int resultCode = -105; // net::ERR_NAME_NOT_RESOLVED
    std::string address;
    std::vector<std::string> allAddresses;
    std::string ToJson() const;
};

class KiwiDnsApi {
public:
    static DnsResolveResult Resolve(const std::string& hostname);
};

}  // namespace swift::extension::apis

#endif  // SWIFT_EXTENSION_CORE_APIS_KIWI_DNS_API_H
