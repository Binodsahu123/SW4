#include "kiwi_dns_api.h"

#include <arpa/inet.h>
#include <netdb.h>
#include <sstream>
#include <sys/socket.h>

namespace swift::extension::apis {

std::string DnsResolveResult::ToJson() const {
    std::ostringstream oss;
    oss << "{\"resultCode\":" << resultCode;
    if (resultCode == 0 && !address.empty()) {
        oss << ",\"address\":\"" << address << "\"";
    }
    oss << "}";
    return oss.str();
}

DnsResolveResult KiwiDnsApi::Resolve(const std::string& hostname) {
    DnsResolveResult out;
    if (hostname.empty() || hostname.size() > 255) {
        out.resultCode = -105;
        return out;
    }

    struct addrinfo hints{};
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    struct addrinfo* res = nullptr;
    int rc = getaddrinfo(hostname.c_str(), nullptr, &hints, &res);
    if (rc != 0 || !res) {
        if (res) freeaddrinfo(res);
        out.resultCode = -105;
        return out;
    }

    for (struct addrinfo* p = res; p != nullptr; p = p->ai_next) {
        char buf[INET6_ADDRSTRLEN] = {0};
        if (p->ai_addr->sa_family == AF_INET) {
            const auto* sin = reinterpret_cast<const struct sockaddr_in*>(p->ai_addr);
            if (inet_ntop(AF_INET, &sin->sin_addr, buf, sizeof(buf))) {
                out.allAddresses.emplace_back(buf);
            }
        } else if (p->ai_addr->sa_family == AF_INET6) {
            const auto* sin6 = reinterpret_cast<const struct sockaddr_in6*>(p->ai_addr);
            if (inet_ntop(AF_INET6, &sin6->sin6_addr, buf, sizeof(buf))) {
                out.allAddresses.emplace_back(buf);
            }
        }
    }
    freeaddrinfo(res);

    if (!out.allAddresses.empty()) {
        out.resultCode = 0;
        out.address = out.allAddresses.front();
    }
    return out;
}

}  // namespace swift::extension::apis
