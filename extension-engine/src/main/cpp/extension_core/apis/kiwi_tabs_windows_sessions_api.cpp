#include "kiwi_tabs_windows_sessions_api.h"
#include "../kiwi_tabs_navigation_core.h"

namespace swift::extension::apis {

void KiwiTabsWindowsSessionsApi::SetZoom(int32_t tabId, double zoomFactor) {
    KiwiTabsNavigationCore::GetInstance().SetTabZoomFactor(tabId, zoomFactor);
}
double KiwiTabsWindowsSessionsApi::GetZoom(int32_t tabId) {
    return KiwiTabsNavigationCore::GetInstance().GetTabZoomFactor(tabId);
}
void KiwiTabsWindowsSessionsApi::RecordClosedTab(const std::string& sessionId, int32_t tabId, int32_t windowId, const std::string& url, const std::string& title, int64_t nowMs) {
    KiwiClosedSessionEntry entry;
    entry.sessionId = sessionId;
    entry.tabId = tabId;
    entry.windowId = windowId;
    entry.url = url;
    entry.title = title;
    entry.lastModifiedMs = nowMs;
    KiwiTabsNavigationCore::GetInstance().RecordClosedSession(entry);
}
std::string KiwiTabsWindowsSessionsApi::GetRecentlyClosedJson(int32_t maxResults) {
    return KiwiTabsNavigationCore::GetInstance().GetRecentlyClosedJson(maxResults);
}

}  // namespace swift::extension::apis
