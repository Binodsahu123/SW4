#include "kiwi_cookies_api.h"
#include "../kiwi_cookies_browsing_core.h"

namespace swift::extension::apis {

bool KiwiCookiesApi::DomainMatches(const std::string& host, const std::string& domain) {
    return KiwiCookiesBrowsingCore::CookieDomainMatches(host, domain);
}

bool KiwiCookiesApi::IsSafeCookieField(const std::string& value) {
    return KiwiCookiesBrowsingCore::IsSafeCookieField(value);
}

}  // namespace swift::extension::apis
