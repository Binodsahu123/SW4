#include "kiwi_serial_api.h"
#include "../kiwi_device_hardware_bridge.h"

namespace swift::extension::apis {

int32_t KiwiSerialApi::Connect(const std::string& extensionId, const std::string& path, int32_t bitrate) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "serial", path, bitrate > 0 ? bitrate : 9600);
}
bool KiwiSerialApi::Update(const std::string& extensionId, int32_t connectionId, int32_t bitrate, bool paused, bool dtr, bool rts) {
    return KiwiDeviceHardwareBridge::GetInstance().UpdateSerialHandle(extensionId, connectionId, bitrate, paused, dtr, rts);
}
bool KiwiSerialApi::Disconnect(const std::string& extensionId, int32_t connectionId) {
    return KiwiDeviceHardwareBridge::GetInstance().CloseHandle(extensionId, connectionId);
}
std::string KiwiSerialApi::GetConnectionsJson(const std::string& extensionId) {
    return KiwiDeviceHardwareBridge::GetInstance().ListHandlesJson(extensionId, "serial");
}

}  // namespace swift::extension::apis
