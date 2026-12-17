#include "kiwi_bookmarks_history_topsites_api.h"

#include <algorithm>
#include <cctype>

namespace swift::extension::apis {

namespace {
std::string ToLow(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}
}

bool KiwiBookmarksHistoryTopSitesApi::IsValidBookmarkUrl(const std::string& url) {
    if (url.empty()) return false;
    std::string low = ToLow(url);
    return low.rfind("http://", 0) == 0 ||
           low.rfind("https://", 0) == 0 ||
           low.rfind("ftp://", 0) == 0 ||
           low.rfind("chrome-extension://", 0) == 0 ||
           low.rfind("swift://", 0) == 0;
}

bool KiwiBookmarksHistoryTopSitesApi::MatchesHistoryQuery(
    const std::string& title,
    const std::string& url,
    const std::string& textQuery) {
    if (textQuery.empty()) return true;
    std::string q = ToLow(textQuery);
    return ToLow(title).find(q) != std::string::npos ||
           ToLow(url).find(q) != std::string::npos;
}

int32_t KiwiBookmarksHistoryTopSitesApi::ClampMaxResults(int32_t requested, int32_t defaultVal) {
    if (requested <= 0) return defaultVal;
    return std::min(requested, 5000);
}

}  // namespace swift::extension::apis
