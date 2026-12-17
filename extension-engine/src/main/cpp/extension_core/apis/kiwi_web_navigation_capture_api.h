#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_WEB_NAVIGATION_CAPTURE_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_WEB_NAVIGATION_CAPTURE_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `web_navigation`, `page_capture`, `tab_capture`, and `processes` C++17 API.
 */
class KiwiWebNavigationCaptureApi {
public:
    static void RecordNavigation(int32_t tabId, int32_t frameId, const std::string& url, const std::string& transitionType, int64_t tsMs);
    static std::string GetFrameJson(int32_t tabId, int32_t frameId);
};

}  // namespace swift::extension::apis

#endif
