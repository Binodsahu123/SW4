#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_TCP_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SOCKETS_TCP_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/sockets_tcp/sockets_tcp_api.cc` C++17 interface
 * backed by POSIX `KiwiSocketsEngine`.
 */
class KiwiSocketsTcpApi {
public:
    static int32_t Create(const std::string& extensionId, bool persistent, const std::string& name, int32_t bufferSize);
    static bool Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name, bool hasBufferSize, int32_t bufferSize);
    static bool SetPaused(const std::string& extensionId, int32_t socketId, bool paused);
    static int32_t SetKeepAlive(const std::string& extensionId, int32_t socketId, bool enable, int32_t delaySec);
    static int32_t SetNoDelay(const std::string& extensionId, int32_t socketId, bool noDelay);
    static int32_t Connect(const std::string& extensionId, int32_t socketId, const std::string& peerAddress, int32_t peerPort);
    static std::string Send(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len);
    static bool Disconnect(const std::string& extensionId, int32_t socketId);
    static bool Close(const std::string& extensionId, int32_t socketId);
    static std::string GetInfoJson(const std::string& extensionId, int32_t socketId);
    static std::string GetSocketsJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
