#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_USB_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_USB_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/usb/usb_api.cc` C++17 session & interface manager.
 */
class KiwiUsbApi {
public:
    static int32_t OpenDevice(const std::string& extensionId, const std::string& deviceKey);
    static bool CloseDevice(const std::string& extensionId, int32_t handleId);
    static bool ClaimInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber);
    static bool ReleaseInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber);
};

}  // namespace swift::extension::apis

#endif
