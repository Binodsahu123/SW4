#include "kiwi_socket_legacy_api.h"
#include "../kiwi_sockets_engine.h"

namespace swift::extension::apis {

int32_t KiwiSocketLegacyApi::Create(const std::string& extensionId, const std::string& type) {
    KiwiSocketType st = (type == "udp") ? KiwiSocketType::UDP : KiwiSocketType::TCP;
    return KiwiSocketsEngine::GetInstance().CreateSocket(extensionId, st, false, "legacy", 4096);
}
int32_t KiwiSocketLegacyApi::Connect(const std::string& extensionId, int32_t socketId, const std::string& host, int32_t port) {
    return KiwiSocketsEngine::GetInstance().TcpConnect(extensionId, socketId, host, port);
}
int32_t KiwiSocketLegacyApi::Bind(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port) {
    return KiwiSocketsEngine::GetInstance().UdpBind(extensionId, socketId, address, port);
}
int32_t KiwiSocketLegacyApi::Listen(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port, int32_t backlog) {
    return KiwiSocketsEngine::GetInstance().TcpServerListen(extensionId, socketId, address, port, backlog);
}
int32_t KiwiSocketLegacyApi::Accept(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().TcpServerAcceptNonBlocking(extensionId, socketId);
}
std::string KiwiSocketLegacyApi::Write(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len) {
    return KiwiSocketsEngine::GetInstance().TcpSend(extensionId, socketId, data, len);
}
void KiwiSocketLegacyApi::Disconnect(const std::string& extensionId, int32_t socketId) {
    KiwiSocketsEngine::GetInstance().DisconnectSocket(extensionId, socketId);
}
void KiwiSocketLegacyApi::Destroy(const std::string& extensionId, int32_t socketId) {
    KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, socketId);
}
std::string KiwiSocketLegacyApi::GetInfoJson(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().GetSocketInfoJson(extensionId, socketId);
}

}  // namespace swift::extension::apis
