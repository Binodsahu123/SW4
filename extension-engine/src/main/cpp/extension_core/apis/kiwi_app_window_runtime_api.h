#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_APP_WINDOW_RUNTIME_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_APP_WINDOW_RUNTIME_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `app_window`, `app_current_window_internal`, and `app_runtime` C++17 API.
 */
class KiwiAppWindowRuntimeApi {
public:
    static std::string CreateWindow(const std::string& extensionId, const std::string& windowId, const std::string& url, int32_t width, int32_t height);
    static bool SetBounds(const std::string& extensionId, const std::string& windowId, int32_t left, int32_t top, int32_t width, int32_t height);
    static bool SetState(const std::string& extensionId, const std::string& windowId, const std::string& state);
    static bool CloseWindow(const std::string& extensionId, const std::string& windowId);
    static std::string GetAllWindowsJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
