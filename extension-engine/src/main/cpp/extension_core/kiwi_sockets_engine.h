#ifndef SWIFT_EXTENSION_CORE_KIWI_SOCKETS_ENGINE_H
#define SWIFT_EXTENSION_CORE_KIWI_SOCKETS_ENGINE_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native POSIX C++17 implementation of Kiwi/Chromium's:
 *  - `chrome.dns` (`extensions/browser/api/dns/`)
 *  - `chrome.sockets.tcp` (`extensions/browser/api/sockets_tcp/`)
 *  - `chrome.sockets.tcpServer` (`extensions/browser/api/sockets_tcp_server/`)
 *  - `chrome.sockets.udp` (`extensions/browser/api/sockets_udp/`)
 *  - `chrome.socket` (legacy)
 *  - `chrome.cast.channel` (`extensions/browser/api/cast_channel/`)
 */
enum class KiwiSocketType : int32_t {
    TCP = 0,
    TCP_SERVER = 1,
    UDP = 2
};

struct KiwiSocketEntry {
    int32_t socketId = 0;
    int fd = -1;
    KiwiSocketType type = KiwiSocketType::TCP;
    std::string extensionId;
    bool persistent = false;
    std::string name;
    int32_t bufferSize = 4096;
    bool paused = false;
    bool connected = false;
    std::string localAddress;
    int32_t localPort = 0;
    std::string peerAddress;
    int32_t peerPort = 0;
    std::vector<std::string> multicastGroups;
};

class KiwiSocketsEngine {
public:
    static KiwiSocketsEngine& GetInstance();

    // chrome.dns.resolve(hostname)
    static std::string DnsResolveJson(const std::string& hostname);

    // chrome.sockets.tcp
    int32_t CreateSocket(const std::string& extensionId,
                         KiwiSocketType type,
                         bool persistent,
                         const std::string& name,
                         int32_t bufferSize);

    bool UpdateSocket(const std::string& extensionId,
                      int32_t socketId,
                      bool hasPersistent, bool persistent,
                      bool hasName, const std::string& name,
                      bool hasBufferSize, int32_t bufferSize);

    bool SetPaused(const std::string& extensionId, int32_t socketId, bool paused);
    int32_t SetKeepAlive(const std::string& extensionId, int32_t socketId, bool enable, int32_t delaySec);
    int32_t SetNoDelay(const std::string& extensionId, int32_t socketId, bool noDelay);

    int32_t TcpConnect(const std::string& extensionId, int32_t socketId, const std::string& peerAddress, int32_t peerPort);
    std::string TcpSend(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len);
    bool DisconnectSocket(const std::string& extensionId, int32_t socketId);
    bool CloseSocket(const std::string& extensionId, int32_t socketId);

    // chrome.sockets.tcpServer
    int32_t TcpServerListen(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port, int32_t backlog);
    int32_t TcpServerAcceptNonBlocking(const std::string& extensionId, int32_t serverSocketId);

    // chrome.sockets.udp
    int32_t UdpBind(const std::string& extensionId, int32_t socketId, const std::string& address, int32_t port);
    std::string UdpSend(const std::string& extensionId, int32_t socketId, const uint8_t* data, size_t len, const std::string& address, int32_t port);
    int32_t UdpJoinGroup(const std::string& extensionId, int32_t socketId, const std::string& address);
    int32_t UdpLeaveGroup(const std::string& extensionId, int32_t socketId, const std::string& address);
    int32_t UdpSetMulticastTtl(const std::string& extensionId, int32_t socketId, int32_t ttl);
    int32_t UdpSetMulticastLoopback(const std::string& extensionId, int32_t socketId, bool enabled);
    int32_t UdpSetBroadcast(const std::string& extensionId, int32_t socketId, bool enabled);

    // Queries & Non-blocking Poll
    std::string GetSocketInfoJson(const std::string& extensionId, int32_t socketId) const;
    std::string GetSocketsJson(const std::string& extensionId, KiwiSocketType type) const;

    /**
     * Polls all non-paused TCP, TCP-server, and UDP sockets for readable data / incoming
     * connections and returns a JSON array of events to dispatch to extensions.
     */
    std::string PollIncomingEventsJson();

    void CloseAllForExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiSocketsEngine() = default;
    ~KiwiSocketsEngine() = default;

    static std::string SocketEntryToJson(const KiwiSocketEntry& e);
    static void RefreshLocalEndpoint(KiwiSocketEntry& e);

    mutable std::mutex m_mutex;
    int32_t m_nextSocketId = 1;
    std::unordered_map<int32_t, KiwiSocketEntry> m_sockets;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_SOCKETS_ENGINE_H
