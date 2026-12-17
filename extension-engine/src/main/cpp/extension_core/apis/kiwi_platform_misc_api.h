#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_PLATFORM_MISC_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_PLATFORM_MISC_API_H

#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `virtual_keyboard`, `virtual_keyboard_private`, `diagnostics`,
 * `display_source`, `feedback_private`, `cec_private`, `lock_screen_data`,
 * and `media_perception_private` C++17 core.
 */
class KiwiPlatformMiscApi {
public:
    static std::string DiagnosticsPingJson(const std::string& host);
    static std::string CreateLockScreenItem(const std::string& extensionId, const std::string& itemId);
    static bool SetLockScreenItemData(const std::string& extensionId, const std::string& itemId, const std::string& data);
    static std::string GetLockScreenItemData(const std::string& extensionId, const std::string& itemId);
    static std::string GetAllLockScreenItemsJson(const std::string& extensionId);
    static bool DeleteLockScreenItem(const std::string& extensionId, const std::string& itemId);
};

}  // namespace swift::extension::apis

#endif
