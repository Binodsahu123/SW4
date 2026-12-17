#include "kiwi_cookies_browsing_core.h"

#include <cctype>

namespace swift::extension {

namespace {

std::string ToLower(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

}  // namespace

bool KiwiCookiesBrowsingCore::CookieDomainMatches(const std::string& host, const std::string& domain) {
    std::string h = ToLower(host);
    std::string d = ToLower(domain);
    while (!h.empty() && h.front() == '.') h.erase(0, 1);
    while (!d.empty() && d.front() == '.') d.erase(0, 1);
    if (h.empty() || d.empty()) return false;
    if (h == d) return true;
    return h.size() > d.size() + 1 &&
           h.compare(h.size() - d.size(), d.size(), d) == 0 &&
           h[h.size() - d.size() - 1] == '.';
}

bool KiwiCookiesBrowsingCore::IsSafeCookieField(const std::string& value) {
    return value.find('\r') == std::string::npos && value.find('\n') == std::string::npos;
}

std::string KiwiCookiesBrowsingCore::SanitizeDownloadFilename(
    const std::string& rawFilename,
    const std::string& fallbackUrl) {
    std::string candidate = rawFilename;
    if (candidate.empty() && !fallbackUrl.empty()) {
        size_t q = fallbackUrl.find_first_of("?#");
        std::string cleanUrl = (q == std::string::npos) ? fallbackUrl : fallbackUrl.substr(0, q);
        size_t slash = cleanUrl.rfind('/');
        if (slash != std::string::npos && slash + 1 < cleanUrl.size()) {
            candidate = cleanUrl.substr(slash + 1);
        }
    }
    if (candidate.empty()) return "download.bin";

    std::string safe;
    safe.reserve(candidate.size());
    for (unsigned char c : candidate) {
        if (c < 0x20 || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
            safe.push_back('_');
        } else {
            safe.push_back(static_cast<char>(c));
        }
    }
    // Strip traversal components `..`
    while (safe.find("..") != std::string::npos) {
        size_t p = safe.find("..");
        safe.replace(p, 2, "_");
    }
    while (!safe.empty() && (safe.front() == '/' || safe.front() == '\\')) {
        safe.erase(0, 1);
    }
    return safe.empty() ? "download.bin" : safe;
}

uint32_t KiwiCookiesBrowsingCore::ParseBrowsingDataMask(const std::string& json) {
    uint32_t mask = kBrowsingNone;
    auto hasTrue = [&](const char* key) {
        std::string needle = std::string("\"") + key + "\":true";
        return json.find(needle) != std::string::npos;
    };
    if (hasTrue("cache")) mask |= kBrowsingCache;
    if (hasTrue("cookies")) mask |= kBrowsingCookies;
    if (hasTrue("downloads")) mask |= kBrowsingDownloads;
    if (hasTrue("history")) mask |= kBrowsingHistory;
    if (hasTrue("localStorage")) mask |= kBrowsingLocalStorage;
    if (hasTrue("indexedDB")) mask |= kBrowsingIndexedDB;
    if (hasTrue("serviceWorkers")) mask |= kBrowsingServiceWorkers;
    if (hasTrue("formData")) mask |= kBrowsingFormData;
    if (hasTrue("passwords")) mask |= kBrowsingPasswords;
    return mask;
}

}  // namespace swift::extension
