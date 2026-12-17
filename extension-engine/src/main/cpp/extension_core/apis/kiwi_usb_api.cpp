#include "kiwi_usb_api.h"
#include "../kiwi_device_hardware_bridge.h"

namespace swift::extension::apis {

int32_t KiwiUsbApi::OpenDevice(const std::string& extensionId, const std::string& deviceKey) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "usb", deviceKey, 0);
}
bool KiwiUsbApi::CloseDevice(const std::string& extensionId, int32_t handleId) {
    return KiwiDeviceHardwareBridge::GetInstance().CloseHandle(extensionId, handleId);
}
bool KiwiUsbApi::ClaimInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber) {
    return KiwiDeviceHardwareBridge::GetInstance().ClaimUsbInterface(extensionId, handleId, interfaceNumber);
}
bool KiwiUsbApi::ReleaseInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber) {
    return KiwiDeviceHardwareBridge::GetInstance().ReleaseUsbInterface(extensionId, handleId, interfaceNumber);
}

}  // namespace swift::extension::apis
