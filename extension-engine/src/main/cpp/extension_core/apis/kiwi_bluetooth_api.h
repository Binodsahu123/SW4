#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_BLUETOOTH_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_BLUETOOTH_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/bluetooth/`, `bluetooth_low_energy/`,
 * and `bluetooth_socket/` C++17 session core.
 */
class KiwiBluetoothApi {
public:
    static int32_t OpenSocket(const std::string& extensionId, const std::string& profileUuid);
    static bool CloseSocket(const std::string& extensionId, int32_t socketId);
    static std::string ListSocketsJson(const std::string& extensionId);
    static int32_t ConnectGatt(const std::string& extensionId, const std::string& deviceAddress);
    static bool DisconnectGatt(const std::string& extensionId, int32_t handleId);
};

}  // namespace swift::extension::apis

#endif
