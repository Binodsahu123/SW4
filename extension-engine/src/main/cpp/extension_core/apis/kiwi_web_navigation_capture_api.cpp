#include "kiwi_web_navigation_capture_api.h"
#include "../kiwi_tabs_navigation_core.h"

namespace swift::extension::apis {

void KiwiWebNavigationCaptureApi::RecordNavigation(int32_t tabId, int32_t frameId, const std::string& url, const std::string& transitionType, int64_t tsMs) {
    KiwiTabsNavigationCore::GetInstance().RecordNavigationTransition(tabId, frameId, url, transitionType, tsMs);
}
std::string KiwiWebNavigationCaptureApi::GetFrameJson(int32_t tabId, int32_t frameId) {
    return KiwiTabsNavigationCore::GetInstance().GetFrameInfoJson(tabId, frameId);
}

}  // namespace swift::extension::apis
