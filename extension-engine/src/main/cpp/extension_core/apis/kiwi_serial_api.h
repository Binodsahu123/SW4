#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SERIAL_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SERIAL_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/serial/serial_api.cc` C++17 port manager.
 */
class KiwiSerialApi {
public:
    static int32_t Connect(const std::string& extensionId, const std::string& path, int32_t bitrate);
    static bool Update(const std::string& extensionId, int32_t connectionId, int32_t bitrate, bool paused, bool dtr, bool rts);
    static bool Disconnect(const std::string& extensionId, int32_t connectionId);
    static std::string GetConnectionsJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
