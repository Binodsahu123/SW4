#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_TCP_SERVER_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_TCP_SERVER_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/sockets_tcp_server/sockets_tcp_server_api.cc` C++17 implementation.
 */
class KiwiSocketsTcpServerApi {
public:
    static int32_t Create(const std::string& extensionId, bool persistent, const std::string& name);
    static bool Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name);
    static bool SetPaused(const std::string& extensionId, int32_t socketId, bool paused);
    static int32_t Listen(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port, int32_t backlog);
    static bool Disconnect(const std::string& extensionId, int32_t socketId);
    static bool Close(const std::string& extensionId, int32_t socketId);
    static std::string GetInfoJson(const std::string& extensionId, int32_t socketId);
    static std::string GetSocketsJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
