#include "kiwi_sockets_tcp_server_api.h"
#include "../kiwi_sockets_engine.h"

namespace swift::extension::apis {

int32_t KiwiSocketsTcpServerApi::Create(const std::string& extensionId, bool persistent, const std::string& name) {
    return KiwiSocketsEngine::GetInstance().CreateSocket(extensionId, KiwiSocketType::TCP_SERVER, persistent, name, 4096);
}
bool KiwiSocketsTcpServerApi::Update(const std::string& extensionId, int32_t socketId, bool hasPersistent, bool persistent, bool hasName, const std::string& name) {
    return KiwiSocketsEngine::GetInstance().UpdateSocket(extensionId, socketId, hasPersistent, persistent, hasName, name, false, 0);
}
bool KiwiSocketsTcpServerApi::SetPaused(const std::string& extensionId, int32_t socketId, bool paused) {
    return KiwiSocketsEngine::GetInstance().SetPaused(extensionId, socketId, paused);
}
int32_t KiwiSocketsTcpServerApi::Listen(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port, int32_t backlog) {
    return KiwiSocketsEngine::GetInstance().TcpServerListen(extensionId, socketId, address, port, backlog);
}
bool KiwiSocketsTcpServerApi::Disconnect(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().DisconnectSocket(extensionId, socketId);
}
bool KiwiSocketsTcpServerApi::Close(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().CloseSocket(extensionId, socketId);
}
std::string KiwiSocketsTcpServerApi::GetInfoJson(const std::string& extensionId, int32_t socketId) {
    return KiwiSocketsEngine::GetInstance().GetSocketInfoJson(extensionId, socketId);
}
std::string KiwiSocketsTcpServerApi::GetSocketsJson(const std::string& extensionId) {
    return KiwiSocketsEngine::GetInstance().GetSocketsJson(extensionId, KiwiSocketType::TCP_SERVER);
}

}  // namespace swift::extension::apis
