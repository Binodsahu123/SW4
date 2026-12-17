#include "kiwi_tabs_navigation_core.h"

#include <algorithm>
#include <cctype>
#include <sstream>

namespace swift::extension {

namespace {

std::string ToLower(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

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

bool EndsWith(const std::string& s, const std::string& suffix) {
    return s.size() >= suffix.size() &&
           s.compare(s.size() - suffix.size(), suffix.size(), suffix) == 0;
}

}  // namespace

bool KiwiWebNavigationFilter::MatchesUrl(const std::string& url) const {
    if (url.empty()) return false;
    const std::string lowUrl = ToLower(url);

    size_t schemeEnd = lowUrl.find("://");
    std::string scheme = (schemeEnd == std::string::npos) ? "" : lowUrl.substr(0, schemeEnd);
    size_t hostStart = (schemeEnd == std::string::npos) ? 0 : (schemeEnd + 3);
    size_t pathStart = lowUrl.find_first_of("/?#", hostStart);
    std::string authority = (pathStart == std::string::npos)
        ? lowUrl.substr(hostStart)
        : lowUrl.substr(hostStart, pathStart - hostStart);
    size_t colon = authority.find(':');
    std::string host = (colon == std::string::npos) ? authority : authority.substr(0, colon);
    std::string path = (pathStart == std::string::npos) ? "/" : lowUrl.substr(pathStart);

    if (!schemes.empty()) {
        bool ok = false;
        for (const auto& s : schemes) {
            if (ToLower(s) == scheme) { ok = true; break; }
        }
        if (!ok) return false;
    }
    if (!hostContains.empty() && host.find(ToLower(hostContains)) == std::string::npos) return false;
    if (!hostEquals.empty() && host != ToLower(hostEquals)) return false;
    if (!hostPrefix.empty() && host.rfind(ToLower(hostPrefix), 0) != 0) return false;
    if (!hostSuffix.empty() && !EndsWith(host, ToLower(hostSuffix))) return false;
    if (!pathContains.empty() && path.find(ToLower(pathContains)) == std::string::npos) return false;
    if (!pathEquals.empty() && path != ToLower(pathEquals)) return false;
    if (!pathPrefix.empty() && path.rfind(ToLower(pathPrefix), 0) != 0) return false;
    if (!pathSuffix.empty() && !EndsWith(path, ToLower(pathSuffix))) return false;
    if (!urlContains.empty() && lowUrl.find(ToLower(urlContains)) == std::string::npos) return false;
    if (!urlEquals.empty() && lowUrl != ToLower(urlEquals)) return false;
    return true;
}

KiwiTabsNavigationCore& KiwiTabsNavigationCore::GetInstance() {
    static KiwiTabsNavigationCore* instance = new KiwiTabsNavigationCore();
    return *instance;
}

void KiwiTabsNavigationCore::RecordClosedSession(const KiwiClosedSessionEntry& entry) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_closedSessions.push_front(entry);
    while (m_closedSessions.size() > 25) {
        m_closedSessions.pop_back();
    }
}

std::string KiwiTabsNavigationCore::GetRecentlyClosedJson(int32_t maxResults) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    const size_t limit = maxResults > 0 ? static_cast<size_t>(maxResults) : 25;
    std::ostringstream oss;
    oss << "[";
    size_t count = 0;
    for (const auto& s : m_closedSessions) {
        if (count >= limit) break;
        if (count > 0) oss << ",";
        oss << "{\"lastModified\":" << (s.lastModifiedMs / 1000)
            << ",\"tab\":{\"id\":" << s.tabId
            << ",\"windowId\":" << s.windowId
            << ",\"sessionId\":" << JsonEscape(s.sessionId)
            << ",\"url\":" << JsonEscape(s.url)
            << ",\"title\":" << JsonEscape(s.title) << "}}";
        ++count;
    }
    oss << "]";
    return oss.str();
}

bool KiwiTabsNavigationCore::RestoreMostRecentSession(KiwiClosedSessionEntry* outEntry) {
    std::lock_guard<std::mutex> lock(m_mutex);
    if (m_closedSessions.empty()) return false;
    if (outEntry) *outEntry = m_closedSessions.front();
    m_closedSessions.pop_front();
    return true;
}

void KiwiTabsNavigationCore::SetTabZoomFactor(int32_t tabId, double zoomFactor) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_tabZooms[tabId] = zoomFactor > 0.0 ? zoomFactor : 1.0;
}

double KiwiTabsNavigationCore::GetTabZoomFactor(int32_t tabId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_tabZooms.find(tabId);
    return it == m_tabZooms.end() ? 1.0 : it->second;
}

void KiwiTabsNavigationCore::RecordNavigationTransition(
    int32_t tabId,
    int32_t frameId,
    const std::string& url,
    const std::string&,
    int64_t) {
    std::lock_guard<std::mutex> lock(m_mutex);
    int64_t key = (static_cast<int64_t>(tabId) << 32) | static_cast<uint32_t>(frameId);
    m_frameUrls[key] = url;
}

std::string KiwiTabsNavigationCore::GetFrameInfoJson(int32_t tabId, int32_t frameId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    int64_t key = (static_cast<int64_t>(tabId) << 32) | static_cast<uint32_t>(frameId);
    auto it = m_frameUrls.find(key);
    if (it == m_frameUrls.end()) return "";
    std::ostringstream oss;
    oss << "{\"frameId\":" << frameId << ",\"url\":" << JsonEscape(it->second) << "}";
    return oss.str();
}

void KiwiTabsNavigationCore::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_closedSessions.clear();
    m_tabZooms.clear();
    m_frameUrls.clear();
}

}  // namespace swift::extension
