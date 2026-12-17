#include "kiwi_app_window_runtime_api.h"
#include "../kiwi_app_platform_core.h"

namespace swift::extension::apis {

std::string KiwiAppWindowRuntimeApi::CreateWindow(const std::string& extensionId, const std::string& windowId, const std::string& url, int32_t width, int32_t height) {
    return KiwiAppPlatformCore::GetInstance().CreateAppWindow(extensionId, windowId, url, width, height);
}
bool KiwiAppWindowRuntimeApi::SetBounds(const std::string& extensionId, const std::string& windowId, int32_t left, int32_t top, int32_t width, int32_t height) {
    return KiwiAppPlatformCore::GetInstance().UpdateAppWindowBounds(extensionId, windowId, left, top, width, height);
}
bool KiwiAppWindowRuntimeApi::SetState(const std::string& extensionId, const std::string& windowId, const std::string& state) {
    return KiwiAppPlatformCore::GetInstance().SetAppWindowState(extensionId, windowId, state);
}
bool KiwiAppWindowRuntimeApi::CloseWindow(const std::string& extensionId, const std::string& windowId) {
    return KiwiAppPlatformCore::GetInstance().CloseAppWindow(extensionId, windowId);
}
std::string KiwiAppWindowRuntimeApi::GetAllWindowsJson(const std::string& extensionId) {
    return KiwiAppPlatformCore::GetInstance().GetAppWindowsJson(extensionId);
}

}  // namespace swift::extension::apis
