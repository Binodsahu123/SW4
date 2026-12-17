#ifndef SWIFT_EXTENSION_CORE_KIWI_COOKIES_BROWSING_CORE_H
#define SWIFT_EXTENSION_CORE_KIWI_COOKIES_BROWSING_CORE_H

#include <cstdint>
#include <string>

namespace swift::extension {

/**
 * Native C++17 validation & bitmask engine for Kiwi Browser's `cookies`,
 * `browsingData`, `downloads`, `downloadsInternal`, `bookmarks`, `history`,
 * and `topSites`.
 */
enum KiwiBrowsingDataMask : uint32_t {
    kBrowsingNone = 0,
    kBrowsingCache = 1u << 0,
    kBrowsingCookies = 1u << 1,
    kBrowsingDownloads = 1u << 2,
    kBrowsingHistory = 1u << 3,
    kBrowsingLocalStorage = 1u << 4,
    kBrowsingIndexedDB = 1u << 5,
    kBrowsingServiceWorkers = 1u << 6,
    kBrowsingFormData = 1u << 7,
    kBrowsingPasswords = 1u << 8
};

class KiwiCookiesBrowsingCore {
public:
    static bool CookieDomainMatches(const std::string& host, const std::string& domain);
    static bool IsSafeCookieField(const std::string& value);
    static std::string SanitizeDownloadFilename(const std::string& rawFilename, const std::string& fallbackUrl);
    static uint32_t ParseBrowsingDataMask(const std::string& dataToRemoveJson);
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_COOKIES_BROWSING_CORE_H
