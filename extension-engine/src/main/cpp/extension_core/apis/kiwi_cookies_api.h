#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_COOKIES_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_COOKIES_API_H

#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `chrome/browser/extensions/api/cookies/cookies_api.cc` C++17 API.
 */
class KiwiCookiesApi {
public:
    static bool DomainMatches(const std::string& host, const std::string& domain);
    static bool IsSafeCookieField(const std::string& value);
};

}  // namespace swift::extension::apis

#endif
