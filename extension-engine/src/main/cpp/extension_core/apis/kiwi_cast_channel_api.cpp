#include "kiwi_cast_channel_api.h"
#include "../kiwi_sockets_engine.h"

#include <sstream>

namespace swift::extension::apis {

KiwiCastChannelApi& KiwiCastChannelApi::GetInstance() {
    static KiwiCastChannelApi* instance = new KiwiCastChannelApi();
    return *instance;
}

std::string KiwiCastChannelApi::Open(const std::string& extensionId, const std::string& ipAddress, int32_t port, const std::string& auth) {
    int32_t sockId = KiwiSocketsEngine::GetInstance().CreateSocket(extensionId, KiwiSocketType::TCP, false, "cast_channel", 4096);
    int32_t rc = (sockId > 0 && !ipAddress.empty())
        ? KiwiSocketsEngine::GetInstance().TcpConnect(extensionId, sockId, ipAddress, port > 0 ? port : 8009)
        : -2;

    std::lock_guard<std::mutex> lock(m_mutex);
    int32_t chId = m_nextId++;
    CastChannelRecord rec;
    rec.channelId = chId;
    rec.socketId = sockId;
    rec.extensionId = extensionId;
    rec.ipAddress = ipAddress;
    rec.port = port > 0 ? port : 8009;
    rec.auth = auth.empty() ? "ssl_verified" : auth;
    rec.readyState = (rc == 0) ? "open" : "closed";
    m_channels[chId] = rec;

    std::ostringstream oss;
    oss << "{\"channelId\":" << chId
        << ",\"readyState\":\"" << rec.readyState << "\""
        << ",\"socketId\":" << sockId << "}";
    return oss.str();
}

std::string KiwiCastChannelApi::Send(const std::string& extensionId, int32_t channelId, const uint8_t* payload, size_t len) {
    int32_t sockId = -1;
    std::string state = "closed";
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_channels.find(channelId);
        if (it != m_channels.end() && it->second.extensionId == extensionId) {
            sockId = it->second.socketId;
            state = it->second.readyState;
        }
    }
    if (sockId > 0 && state == "open") {
        KiwiSocketsEngine::GetInstance().TcpSend(extensionId, sockId, payload, len);
    }
    std::ostringstream oss;
    oss << "{\"channelId\":" << channelId << ",\"readyState\":\"" << state << "\"}";
    return oss.str();
}

std::string KiwiCastChannelApi::Close(const std::string& extensionId, int32_t channelId) {
    int32_t sockId = -1;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_channels.find(channelId);
        if (it != m_channels.end() && it->second.extensionId == extensionId) {
            sockId = it->second.socketId;
            m_channels.erase(it);
        }
    }
    if (sockId > 0) KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, sockId);
    std::ostringstream oss;
    oss << "{\"channelId\":" << channelId << ",\"readyState\":\"closed\"}";
    return oss.str();
}

void KiwiCastChannelApi::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    for (auto it = m_channels.begin(); it != m_channels.end();) {
        if (it->second.extensionId == extensionId) {
            if (it->second.socketId > 0) KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, it->second.socketId);
            it = m_channels.erase(it);
        } else {
            ++it;
        }
    }
}

}  // namespace swift::extension::apis
