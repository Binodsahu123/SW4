#include "kiwi_sockets_udp_api.h"
#include "../kiwi_sockets_engine.h"

namespace swift::extension::apis {

int32_t KiwiSocketsUdpApi::Create(const std::string& extensionId, bool persistent, const std::string& name, int32_t bufferSize) {
    return KiwiSocketsEngine::GetInstance().CreateSocket(extensionId, KiwiSocketType::UDP, persistent, name, bufferSize);
}
bool KiwiSocketsUdpApi::Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name, bool hasBufferSize, int32_t bufferSize) {
    return KiwiSocketsEngine::GetInstance().UpdateSocket(extensionId, socketId, hasPersistent, persistent, hasName, name, hasBufferSize, bufferSize);
}
bool KiwiSocketsUdpApi::SetPaused(const std::string& extensionId, int32_t socketId, bool paused) {
    return KiwiSocketsEngine::GetInstance().SetPaused(extensionId, socketId, paused);
}
int32_t KiwiSocketsUdpApi::Bind(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port) {
    return KiwiSocketsEngine::GetInstance().UdpBind(extensionId, socketId, address, port);
}
std::string KiwiSocketsUdpApi::Send(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len, const std::string& address, int32_t port) {
    return KiwiSocketsEngine::GetInstance().UdpSend(extensionId, socketId, data, len, address, port);
}
bool KiwiSocketsUdpApi::Close(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, socketId);
}
int32_t KiwiSocketsUdpApi::JoinGroup(const std::string& extensionId, int32_t socketId, const std::string& address) {
    return KiwiSocketsEngine::GetInstance().UdpJoinGroup(extensionId, socketId, address);
}
int32_t KiwiSocketsUdpApi::LeaveGroup(const std::string& extensionId, int32_t socketId, const std::string& address) {
    return KiwiSocketsEngine::GetInstance().UdpLeaveGroup(extensionId, socketId, address);
}
int32_t KiwiSocketsUdpApi::SetMulticastTtl(const std::string& extensionId, int32_t socketId, int32_t ttl) {
    return KiwiSocketsEngine::GetInstance().UdpSetMulticastTtl(extensionId, socketId, ttl);
}
int32_t KiwiSocketsUdpApi::SetMulticastLoopback(const std::string& extensionId, int32_t socketId, bool enabled) {
    return KiwiSocketsEngine::GetInstance().UdpSetMulticastLoopback(extensionId, socketId, enabled);
}
int32_t KiwiSocketsUdpApi::SetBroadcast(const std::string& extensionId, int32_t socketId, bool enabled) {
    return KiwiSocketsEngine::GetInstance().UdpSetBroadcast(extensionId, socketId, enabled);
}
std::string KiwiSocketsUdpApi::GetInfoJson(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().GetSocketInfoJson(extensionId, socketId);
}
std::string KiwiSocketsUdpApi::GetSocketsJson(const std::string& extensionId) {
    return KiwiSocketsEngine::GetInstance().GetSocketsJson(extensionId, KiwiSocketType::UDP);
}

}  // namespace swift::extension::apis
