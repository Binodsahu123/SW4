#include "kiwi_hid_api.h"
#include "../kiwi_device_hardware_bridge.h"

namespace swift::extension::apis {

int32_t KiwiHidApi::Connect(const std::string& extensionId, int32_t deviceId) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "hid", std::to_string(deviceId), 0);
}
bool KiwiHidApi::Disconnect(const std::string& extensionId, int32_t connectionId) {
    return KiwiDeviceHardwareBridge::GetInstance().CloseHandle(extensionId, connectionId);
}
std::string KiwiHidApi::ListConnectionsJson(const std::string& extensionId) {
    return KiwiDeviceHardwareBridge::GetInstance().ListHandlesJson(extensionId, "hid");
}

}  // namespace swift::extension::apis
