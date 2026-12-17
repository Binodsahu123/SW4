#include "kiwi_sockets_tcp_api.h"
#include "../kiwi_sockets_engine.h"

namespace swift::extension::apis {

int32_t KiwiSocketsTcpApi::Create(const std::string& extensionId, bool persistent, const std::string& name, int32_t bufferSize) {
    return KiwiSocketsEngine::GetInstance().CreateSocket(extensionId, KiwiSocketType::TCP, persistent, name, bufferSize);
}
bool KiwiSocketsTcpApi::Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name, bool hasBufferSize, int32_t bufferSize) {
    return KiwiSocketsEngine::GetInstance().UpdateSocket(extensionId, socketId, hasPersistent, persistent, hasName, name, hasBufferSize, bufferSize);
}
bool KiwiSocketsTcpApi::SetPaused(const std::string& extensionId, int32_t socketId, bool paused) {
    return KiwiSocketsEngine::GetInstance().SetPaused(extensionId, socketId, paused);
}
int32_t KiwiSocketsTcpApi::SetKeepAlive(const std::string& extensionId, int32_t socketId, bool enable, int32_t delaySec) {
    return KiwiSocketsEngine::GetInstance().SetKeepAlive(extensionId, socketId, enable, delaySec);
}
int32_t KiwiSocketsTcpApi::SetNoDelay(const std::string& extensionId, int32_t socketId, bool noDelay) {
    return KiwiSocketsEngine::GetInstance().SetNoDelay(extensionId, socketId, noDelay);
}
int32_t KiwiSocketsTcpApi::Connect(const std::string& extensionId, int32_t socketId, const std::string& peerAddress, int32_t peerPort) {
    return KiwiSocketsEngine::GetInstance().TcpConnect(extensionId, socketId, peerAddress, peerPort);
}
std::string KiwiSocketsTcpApi::Send(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len) {
    return KiwiSocketsEngine::GetInstance().TcpSend(extensionId, socketId, data, len);
}
bool KiwiSocketsTcpApi::Disconnect(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().DisconnectSocket(extensionId, socketId);
}
bool KiwiSocketsTcpApi::Close(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, socketId);
}
std::string KiwiSocketsTcpApi::GetInfoJson(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().GetSocketInfoJson(extensionId, socketId);
}
std::string KiwiSocketsTcpApi::GetSocketsJson(const std::string& extensionId) {
    return KiwiSocketsEngine::GetInstance().GetSocketsJson(extensionId, KiwiSocketType::TCP);
}

}  // namespace swift::extension::apis
