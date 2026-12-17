#include "kiwi_bluetooth_api.h"
#include "../kiwi_device_hardware_bridge.h"

namespace swift::extension::apis {

int32_t KiwiBluetoothApi::OpenSocket(const std::string& extensionId, const std::string& profileUuid) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "bt_socket", profileUuid, 0);
}
bool KiwiBluetoothApi::CloseSocket(const std::string& extensionId, int32_t socketId) {
    return KiwiDeviceHardwareBridge::GetInstance().CloseHandle(extensionId, socketId);
}
std::string KiwiBluetoothApi::ListSocketsJson(const std::string& extensionId) {
    return KiwiDeviceHardwareBridge::GetInstance().ListHandlesJson(extensionId, "bt_socket");
}
int32_t KiwiBluetoothApi::ConnectGatt(const std::string& extensionId, const std::string& deviceAddress) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "ble_gatt", deviceAddress, 0);
}
bool KiwiBluetoothApi::DisconnectGatt(const std::string& extensionId, int32_t handleId) {
    return KiwiDeviceHardwareBridge::GetInstance().CloseHandle(extensionId, handleId);
}

}  // namespace swift::extension::apis
