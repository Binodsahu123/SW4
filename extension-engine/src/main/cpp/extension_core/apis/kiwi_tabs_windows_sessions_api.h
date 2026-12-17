#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_TABS_WINDOWS_SESSIONS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_TABS_WINDOWS_SESSIONS_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `tabs`, `windows`, `tabGroups`, and `sessions` C++17 API.
 */
class KiwiTabsWindowsSessionsApi {
public:
    static void SetZoom(int32_t tabId, double zoomFactor);
    static double GetZoom(int32_t tabId);
    static void RecordClosedTab(const std::string& sessionId, int32_t tabId, int32_t windowId, const std::string& url, const std::string& title, int64_t nowMs);
    static std::string GetRecentlyClosedJson(int32_t maxResults);
};

}  // namespace swift::extension::apis

#endif
