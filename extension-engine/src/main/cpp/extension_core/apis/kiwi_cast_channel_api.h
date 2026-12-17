#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_CAST_CHANNEL_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_CAST_CHANNEL_API_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/cast_channel/cast_channel_api.cc` C++17 implementation.
 */
struct CastChannelRecord {
    int32_t channelId = 0;
    int32_t socketId = -1;
    std::string extensionId;
    std::string ipAddress;
    int32_t port = 8009;
    std::string auth = "ssl_verified";
    std::string readyState = "connecting"; // "connecting", "open", "closing", "closed"
};

class KiwiCastChannelApi {
public:
    static KiwiCastChannelApi& GetInstance();
    std::string Open(const std::string& extensionId, const std::string& ipAddress, int32_t port, const std::string& auth);
    std::string Send(const std::string& extensionId, int32_t channelId, const uint8_t* payload, size_t len);
    std::string Close(const std::string& extensionId, int32_t channelId);
    void ClearExtension(const std::string& extensionId);

private:
    KiwiCastChannelApi() = default;
    mutable std::mutex m_mutex;
    int32_t m_nextId = 1;
    std::unordered_map<int32_t, CastChannelRecord> m_channels;
};

}  // namespace swift::extension::apis

#endif
