#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_BOOKMARKS_HISTORY_TOPSITES_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_BOOKMARKS_HISTORY_TOPSITES_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `bookmarks`, `history`, and `top_sites` C++17 validation & query helpers.
 */
class KiwiBookmarksHistoryTopSitesApi {
public:
    static bool IsValidBookmarkUrl(const std::string& url);
    static bool MatchesHistoryQuery(const std::string& title, const std::string& url, const std::string& textQuery);
    static int32_t ClampMaxResults(int32_t requested, int32_t defaultVal = 100);
};

}  // namespace swift::extension::apis

#endif
