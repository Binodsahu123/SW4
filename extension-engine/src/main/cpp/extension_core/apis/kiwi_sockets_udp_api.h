#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_UDP_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_UDP_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/sockets_udp/sockets_udp_api.cc` C++17 implementation.
 */
class KiwiSocketsUdpApi {
public:
    static int32_t Create(const std::string& extensionId, bool persistent, const std::string& name, int32_t bufferSize);
    static bool Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name, bool hasBufferSize, int32_t bufferSize);
    static bool SetPaused(const std::string& extensionId, int32_t socketId, bool paused);
    static int32_t Bind(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port);
    static std::string Send(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len, const std::string& address, int32_t port);
    static bool Close(const std::string& extensionId, int32_t socketId);
    static int32_t JoinGroup(const std::string& extensionId, int32_t socketId, const std::string& address);
    static int32_t LeaveGroup(const std::string& extensionId, int32_t socketId, const std::string& address);
    static int32_t SetMulticastTtl(const std::string& extensionId, int32_t socketId, int32_t ttl);
    static int32_t SetMulticastLoopback(const std::string& extensionId, int32_t socketId, bool enabled);
    static int32_t SetBroadcast(const std::string& extensionId, int32_t socketId, bool enabled);
    static std::string GetInfoJson(const std::string& extensionId, int32_t socketId);
    static std::string GetSocketsJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
