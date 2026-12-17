#include "kiwi_platform_misc_api.h"
#include "kiwi_dns_api.h"
#include "../kiwi_app_platform_core.h"

#include <sstream>

namespace swift::extension::apis {

std::string KiwiPlatformMiscApi::DiagnosticsPingJson(const std::string& host) {
    auto res = KiwiDnsApi::Resolve(host);
    std::ostringstream oss;
    oss << "{\"ip\":\"" << (res.resultCode == 0 ? res.address : host) << "\",\"latency\":1.0}";
    return oss.str();
}

std::string KiwiPlatformMiscApi::CreateLockScreenItem(const std::string& extensionId, const std::string& itemId) {
    return KiwiAppPlatformCore::GetInstance().CreateLockScreenItem(extensionId, itemId);
}
bool KiwiPlatformMiscApi::SetLockScreenItemData(const std::string& extensionId, const std::string& itemId, const std::string& data) {
    return KiwiAppPlatformCore::GetInstance().SetLockScreenItemData(extensionId, itemId, data);
}
std::string KiwiPlatformMiscApi::GetLockScreenItemData(const std::string& extensionId, const std::string& itemId) {
    return KiwiAppPlatformCore::GetInstance().GetLockScreenItemData(extensionId, itemId);
}
std::string KiwiPlatformMiscApi::GetAllLockScreenItemsJson(const std::string& extensionId) {
    return KiwiAppPlatformCore::GetInstance().GetAllLockScreenItemsJson(extensionId);
}
bool KiwiPlatformMiscApi::DeleteLockScreenItem(const std::string& extensionId, const std::string& itemId) {
    return KiwiAppPlatformCore::GetInstance().DeleteLockScreenItem(extensionId, itemId);
}

}  // namespace swift::extension::apis
