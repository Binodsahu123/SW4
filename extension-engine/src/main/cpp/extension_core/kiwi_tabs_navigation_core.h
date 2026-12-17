#ifndef SWIFT_EXTENSION_CORE_KIWI_TABS_NAVIGATION_CORE_H
#define SWIFT_EXTENSION_CORE_KIWI_TABS_NAVIGATION_CORE_H

#include <cstdint>
#include <deque>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 engine for Kiwi Browser's `tabs`, `windows`, `tabGroups`,
 * `sessions`, `webNavigation`, `pageCapture`, `tabCapture`, and `processes`.
 */
struct KiwiWebNavigationFilter {
    std::string hostContains;
    std::string hostEquals;
    std::string hostPrefix;
    std::string hostSuffix;
    std::string pathContains;
    std::string pathEquals;
    std::string pathPrefix;
    std::string pathSuffix;
    std::vector<std::string> schemes;
    std::string urlContains;
    std::string urlEquals;

    bool MatchesUrl(const std::string& url) const;
};

struct KiwiClosedSessionEntry {
    std::string sessionId;
    bool isWindow = false;
    int32_t tabId = -1;
    int32_t windowId = 1;
    std::string url;
    std::string title;
    int64_t lastModifiedMs = 0;
};

class KiwiTabsNavigationCore {
public:
    static KiwiTabsNavigationCore& GetInstance();

    void RecordClosedSession(const KiwiClosedSessionEntry& entry);
    std::string GetRecentlyClosedJson(int32_t maxResults) const;
    bool RestoreMostRecentSession(KiwiClosedSessionEntry* outEntry);

    void SetTabZoomFactor(int32_t tabId, double zoomFactor);
    double GetTabZoomFactor(int32_t tabId) const;

    void RecordNavigationTransition(int32_t tabId,
                                    int32_t frameId,
                                    const std::string& url,
                                    const std::string& transitionType,
                                    int64_t timestampMs);
    std::string GetFrameInfoJson(int32_t tabId, int32_t frameId) const;

    void ClearAll();

private:
    KiwiTabsNavigationCore() = default;
    ~KiwiTabsNavigationCore() = default;

    mutable std::mutex m_mutex;
    std::deque<KiwiClosedSessionEntry> m_closedSessions;
    std::unordered_map<int32_t, double> m_tabZooms;
    std::unordered_map<int64_t, std::string> m_frameUrls; // (tabId << 32) | frameId
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_TABS_NAVIGATION_CORE_H
