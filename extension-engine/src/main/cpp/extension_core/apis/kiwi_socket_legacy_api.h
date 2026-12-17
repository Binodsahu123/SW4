#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKET_LEGACY_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKET_LEGACY_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/socket/socket_api.cc` C++17 legacy socket API.
 */
class KiwiSocketLegacyApi {
public:
    static int32_t Create(const std::string& extensionId, const std::string& type);
    static int32_t Connect(const std::string& extensionId, int32_t socketId, const std::string& host, int32_t port);
    static int32_t Bind(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port);
    static int32_t Listen(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port, int32_t backlog);
    static int32_t Accept(const std::string& extensionId, int32_t socketId);
    static std::string Write(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len);
    static void Disconnect(const std::string& extensionId, int32_t socketId);
    static void Destroy(const std::string& extensionId, int32_t socketId);
    static std::string GetInfoJson(const std::string& extensionId, int32_t socketId);
};

}  // namespace swift::extension::apis

#endif
