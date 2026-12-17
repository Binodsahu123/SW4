#include "kiwi_sockets_engine.h"

#include <arpa/inet.h>
#include <cerrno>
#include <cstring>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <sstream>
#include <sys/socket.h>
#include <sys/types.h>
#include <unistd.h>

namespace swift::extension {

namespace {

std::string JsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    out.push_back('"');
    for (unsigned char c : raw) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default: out.push_back(static_cast<char>(c)); break;
        }
    }
    out.push_back('"');
    return out;
}

std::string Base64Encode(const uint8_t* data, size_t len) {
    static constexpr char kTable[] =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string out;
    out.reserve(((len + 2) / 3) * 4);
    for (size_t i = 0; i < len; i += 3) {
        uint32_t b0 = data[i];
        uint32_t b1 = (i + 1 < len) ? data[i + 1] : 0;
        uint32_t b2 = (i + 2 < len) ? data[i + 2] : 0;
        uint32_t triple = (b0 << 16) | (b1 << 8) | b2;
        out.push_back(kTable[(triple >> 18) & 0x3F]);
        out.push_back(kTable[(triple >> 12) & 0x3F]);
        out.push_back((i + 1 < len) ? kTable[(triple >> 6) & 0x3F] : '=');
        out.push_back((i + 2 < len) ? kTable[triple & 0x3F] : '=');
    }
    return out;
}

int ErrnoToNetError(int err) {
    switch (err) {
        case 0: return 0;
        case ECONNREFUSED: return -102;   // ERR_CONNECTION_REFUSED
        case ETIMEDOUT: return -118;      // ERR_CONNECTION_TIMED_OUT
        case ENETUNREACH:
        case EHOSTUNREACH: return -109;   // ERR_ADDRESS_UNREACHABLE
        case EADDRINUSE: return -147;     // ERR_ADDRESS_IN_USE
        case ECONNRESET: return -101;     // ERR_CONNECTION_RESET
        case EPIPE:
        case ENOTCONN: return -15;        // ERR_SOCKET_NOT_CONNECTED
        case EACCES:
        case EPERM: return -10;           // ERR_ACCESS_DENIED
        default: return -2;               // ERR_FAILED
    }
}

void SetNonBlocking(int fd, bool nonBlock) {
    if (fd < 0) return;
    int flags = fcntl(fd, F_GETFL, 0);
    if (flags < 0) return;
    if (nonBlock) fcntl(fd, F_SETFL, flags | O_NONBLOCK);
    else fcntl(fd, F_SETFL, flags & ~O_NONBLOCK);
}

std::string SockAddrToIp(const struct sockaddr* sa, int32_t* outPort) {
    char buf[INET6_ADDRSTRLEN] = {0};
    if (sa->sa_family == AF_INET) {
        const auto* sin = reinterpret_cast<const struct sockaddr_in*>(sa);
        inet_ntop(AF_INET, &sin->sin_addr, buf, sizeof(buf));
        if (outPort) *outPort = ntohs(sin->sin_port);
        return buf;
    } else if (sa->sa_family == AF_INET6) {
        const auto* sin6 = reinterpret_cast<const struct sockaddr_in6*>(sa);
        inet_ntop(AF_INET6, &sin6->sin6_addr, buf, sizeof(buf));
        if (outPort) *outPort = ntohs(sin6->sin6_port);
        return buf;
    }
    if (outPort) *outPort = 0;
    return "";
}

}  // namespace

KiwiSocketsEngine& KiwiSocketsEngine::GetInstance() {
    static KiwiSocketsEngine* instance = new KiwiSocketsEngine();
    return *instance;
}

std::string KiwiSocketsEngine::DnsResolveJson(const std::string& hostname) {
    if (hostname.empty()) {
        return "{\"resultCode\":-105}";
    }
    struct addrinfo hints{};
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    struct addrinfo* res = nullptr;
    int rc = getaddrinfo(hostname.c_str(), nullptr, &hints, &res);
    if (rc != 0 || !res) {
        if (res) freeaddrinfo(res);
        return "{\"resultCode\":-105}"; // ERR_NAME_NOT_RESOLVED
    }
    int32_t dummyPort = 0;
    std::string ip = SockAddrToIp(res->ai_addr, &dummyPort);
    freeaddrinfo(res);
    if (ip.empty()) {
        return "{\"resultCode\":-105}";
    }
    std::ostringstream oss;
    oss << "{\"resultCode\":0,\"address\":" << JsonEscape(ip) << "}";
    return oss.str();
}

void KiwiSocketsEngine::RefreshLocalEndpoint(KiwiSocketEntry& e) {
    if (e.fd < 0) return;
    struct sockaddr_storage ss{};
    socklen_t len = sizeof(ss);
    if (getsockname(e.fd, reinterpret_cast<struct sockaddr*>(&ss), &len) == 0) {
        e.localAddress = SockAddrToIp(reinterpret_cast<struct sockaddr*>(&ss), &e.localPort);
    }
}

std::string KiwiSocketsEngine::SocketEntryToJson(const KiwiSocketEntry& e) {
    std::ostringstream oss;
    oss << "{\"socketId\":" << e.socketId
        << ",\"persistent\":" << (e.persistent ? "true" : "false")
        << ",\"paused\":" << (e.paused ? "true" : "false")
        << ",\"bufferSize\":" << e.bufferSize
        << ",\"connected\":" << (e.connected ? "true" : "false");
    if (!e.name.empty()) oss << ",\"name\":" << JsonEscape(e.name);
    if (!e.localAddress.empty()) {
        oss << ",\"localAddress\":" << JsonEscape(e.localAddress)
            << ",\"localPort\":" << e.localPort;
    }
    if (!e.peerAddress.empty()) {
        oss << ",\"peerAddress\":" << JsonEscape(e.peerAddress)
            << ",\"peerPort\":" << e.peerPort;
    }
    oss << "}";
    return oss.str();
}

int32_t KiwiSocketsEngine::CreateSocket(
    const std::string& extensionId,
    KiwiSocketType type,
    bool persistent,
    const std::string& name,
    int32_t bufferSize) {
    int sockType = (type == KiwiSocketType::UDP) ? SOCK_DGRAM : SOCK_STREAM;
    int fd = socket(AF_INET, sockType, 0);
    if (fd < 0) {
        return -1;
    }
    if (type == KiwiSocketType::TCP_SERVER || type == KiwiSocketType::UDP) {
        int reuse = 1;
        setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &reuse, sizeof(reuse));
    }
    SetNonBlocking(fd, true);

    std::lock_guard<std::mutex> lock(m_mutex);
    int32_t id = m_nextSocketId++;
    KiwiSocketEntry entry;
    entry.socketId = id;
    entry.fd = fd;
    entry.type = type;
    entry.extensionId = extensionId;
    entry.persistent = persistent;
    entry.name = name;
    entry.bufferSize = bufferSize > 0 ? bufferSize : 4096;
    m_sockets[id] = std::move(entry);
    return id;
}

bool KiwiSocketsEngine::UpdateSocket(
    const std::string& extensionId,
    int32_t socketId,
    bool hasPersistent, bool persistent,
    bool hasName, const std::string& name,
    bool hasBufferSize, int32_t bufferSize) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId) return false;
    if (hasPersistent) it->second.persistent = persistent;
    if (hasName) it->second.name = name;
    if (hasBufferSize && bufferSize > 0) it->second.bufferSize = bufferSize;
    return true;
}

bool KiwiSocketsEngine::SetPaused(const std::string& extensionId, int32_t socketId, bool paused) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId) return false;
    it->second.paused = paused;
    return true;
}

int32_t KiwiSocketsEngine::SetKeepAlive(const std::string& extensionId, int32_t socketId, bool enable, int32_t delaySec) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.fd < 0) return -15;
    int val = enable ? 1 : 0;
    if (setsockopt(it->second.fd, SOL_SOCKET, SO_KEEPALIVE, &val, sizeof(val)) != 0) {
        return ErrnoToNetError(errno);
    }
    if (enable && delaySec > 0) {
        setsockopt(it->second.fd, IPPROTO_TCP, TCP_KEEPIDLE, &delaySec, sizeof(delaySec));
    }
    return 0;
}

int32_t KiwiSocketsEngine::SetNoDelay(const std::string& extensionId, int32_t socketId, bool noDelay) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.fd < 0) return -15;
    int val = noDelay ? 1 : 0;
    if (setsockopt(it->second.fd, IPPROTO_TCP, TCP_NODELAY, &val, sizeof(val)) != 0) {
        return ErrnoToNetError(errno);
    }
    return 0;
}

int32_t KiwiSocketsEngine::TcpConnect(
    const std::string& extensionId,
    int32_t socketId,
    const std::string& peerAddress,
    int32_t peerPort) {
    int fd = -1;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_sockets.find(socketId);
        if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::TCP) {
            return -15;
        }
        fd = it->second.fd;
    }
    if (fd < 0) return -15;

    struct addrinfo hints{};
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_STREAM;
    struct addrinfo* res = nullptr;
    std::string portStr = std::to_string(peerPort);
    if (getaddrinfo(peerAddress.c_str(), portStr.c_str(), &hints, &res) != 0 || !res) {
        if (res) freeaddrinfo(res);
        return -105;
    }

    SetNonBlocking(fd, false);
    struct timeval tv{5, 0};
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));
    int rc = connect(fd, res->ai_addr, res->ai_addrlen);
    int savedErrno = errno;
    freeaddrinfo(res);
    SetNonBlocking(fd, true);

    if (rc != 0) {
        return ErrnoToNetError(savedErrno);
    }

    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it != m_sockets.end()) {
        it->second.connected = true;
        it->second.peerAddress = peerAddress;
        it->second.peerPort = peerPort;
        RefreshLocalEndpoint(it->second);
    }
    return 0;
}

std::string KiwiSocketsEngine::TcpSend(
    const std::string& extensionId,
    int32_t socketId,
    const uint8_t* data,
    size_t len) {
    int fd = -1;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_sockets.find(socketId);
        if (it == m_sockets.end() || it->second.extensionId != extensionId || !it->second.connected) {
            return "{\"resultCode\":-15,\"bytesSent\":0}";
        }
        fd = it->second.fd;
    }
    if (fd < 0) return "{\"resultCode\":-15,\"bytesSent\":0}";

    ssize_t sent = send(fd, data, len, MSG_NOSIGNAL);
    if (sent < 0) {
        std::ostringstream oss;
        oss << "{\"resultCode\":" << ErrnoToNetError(errno) << ",\"bytesSent\":0}";
        return oss.str();
    }
    std::ostringstream oss;
    oss << "{\"resultCode\":0,\"bytesSent\":" << sent << "}";
    return oss.str();
}

bool KiwiSocketsEngine::DisconnectSocket(const std::string& extensionId, int32_t socketId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId) return false;
    if (it->second.fd >= 0) {
        shutdown(it->second.fd, SHUT_RDWR);
    }
    it->second.connected = false;
    return true;
}

bool KiwiSocketsEngine::CloseSocket(const std::string& extensionId, int32_t socketId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId) return false;
    if (it->second.fd >= 0) {
        close(it->second.fd);
        it->second.fd = -1;
    }
    m_sockets.erase(it);
    return true;
}

int32_t KiwiSocketsEngine::TcpServerListen(
    const std::string& extensionId,
    int32_t socketId,
    const std::string& address,
    int32_t port,
    int32_t backlog) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::TCP_SERVER) {
        return -15;
    }
    int fd = it->second.fd;
    struct sockaddr_in sin{};
    sin.sin_family = AF_INET;
    sin.sin_port = htons(static_cast<uint16_t>(port));
    if (address.empty() || address == "0.0.0.0") {
        sin.sin_addr.s_addr = htonl(INADDR_ANY);
    } else if (inet_pton(AF_INET, address.c_str(), &sin.sin_addr) != 1) {
        return -2;
    }
    if (bind(fd, reinterpret_cast<struct sockaddr*>(&sin), sizeof(sin)) != 0) {
        return ErrnoToNetError(errno);
    }
    if (listen(fd, backlog > 0 ? backlog : 5) != 0) {
        return ErrnoToNetError(errno);
    }
    it->second.connected = true;
    RefreshLocalEndpoint(it->second);
    return 0;
}

int32_t KiwiSocketsEngine::TcpServerAcceptNonBlocking(const std::string& extensionId, int32_t serverSocketId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(serverSocketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::TCP_SERVER) {
        return -1;
    }
    struct sockaddr_in peer{};
    socklen_t len = sizeof(peer);
    int clientFd = accept(it->second.fd, reinterpret_cast<struct sockaddr*>(&peer), &len);
    if (clientFd < 0) return -1;
    SetNonBlocking(clientFd, true);
    int32_t clientId = m_nextSocketId++;
    KiwiSocketEntry client;
    client.socketId = clientId;
    client.fd = clientFd;
    client.type = KiwiSocketType::TCP;
    client.extensionId = extensionId;
    client.connected = true;
    client.peerAddress = SockAddrToIp(reinterpret_cast<struct sockaddr*>(&peer), &client.peerPort);
    RefreshLocalEndpoint(client);
    m_sockets[clientId] = std::move(client);
    return clientId;
}

int32_t KiwiSocketsEngine::UdpBind(
    const std::string& extensionId,
    int32_t socketId,
    const std::string& address,
    int32_t port) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) {
        return -15;
    }
    struct sockaddr_in sin{};
    sin.sin_family = AF_INET;
    sin.sin_port = htons(static_cast<uint16_t>(port));
    if (address.empty() || address == "0.0.0.0") {
        sin.sin_addr.s_addr = htonl(INADDR_ANY);
    } else if (inet_pton(AF_INET, address.c_str(), &sin.sin_addr) != 1) {
        return -2;
    }
    if (bind(it->second.fd, reinterpret_cast<struct sockaddr*>(&sin), sizeof(sin)) != 0) {
        return ErrnoToNetError(errno);
    }
    it->second.connected = true;
    RefreshLocalEndpoint(it->second);
    return 0;
}

std::string KiwiSocketsEngine::UdpSend(
    const std::string& extensionId,
    int32_t socketId,
    const uint8_t* data,
    size_t len,
    const std::string& address,
    int32_t port) {
    int fd = -1;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto it = m_sockets.find(socketId);
        if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) {
            return "{\"resultCode\":-15,\"bytesSent\":0}";
        }
        fd = it->second.fd;
    }
    struct addrinfo hints{};
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_DGRAM;
    struct addrinfo* res = nullptr;
    std::string portStr = std::to_string(port);
    if (getaddrinfo(address.c_str(), portStr.c_str(), &hints, &res) != 0 || !res) {
        if (res) freeaddrinfo(res);
        return "{\"resultCode\":-105,\"bytesSent\":0}";
    }
    ssize_t sent = sendto(fd, data, len, 0, res->ai_addr, res->ai_addrlen);
    int savedErrno = errno;
    freeaddrinfo(res);
    if (sent < 0) {
        std::ostringstream oss;
        oss << "{\"resultCode\":" << ErrnoToNetError(savedErrno) << ",\"bytesSent\":0}";
        return oss.str();
    }
    std::ostringstream oss;
    oss << "{\"resultCode\":0,\"bytesSent\":" << sent << "}";
    return oss.str();
}

int32_t KiwiSocketsEngine::UdpJoinGroup(const std::string& extensionId, int32_t socketId, const std::string& address) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) return -15;
    struct ip_mreq mreq{};
    if (inet_pton(AF_INET, address.c_str(), &mreq.imr_multiaddr) != 1) return -2;
    mreq.imr_interface.s_addr = htonl(INADDR_ANY);
    if (setsockopt(it->second.fd, IPPROTO_IP, IP_ADD_MEMBERSHIP, &mreq, sizeof(mreq)) != 0) {
        return ErrnoToNetError(errno);
    }
    it->second.multicastGroups.push_back(address);
    return 0;
}

int32_t KiwiSocketsEngine::UdpLeaveGroup(const std::string& extensionId, int32_t socketId, const std::string& address) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) return -15;
    struct ip_mreq mreq{};
    if (inet_pton(AF_INET, address.c_str(), &mreq.imr_multiaddr) != 1) return -2;
    mreq.imr_interface.s_addr = htonl(INADDR_ANY);
    if (setsockopt(it->second.fd, IPPROTO_IP, IP_DROP_MEMBERSHIP, &mreq, sizeof(mreq)) != 0) {
        return ErrnoToNetError(errno);
    }
    return 0;
}

int32_t KiwiSocketsEngine::UdpSetMulticastTtl(const std::string& extensionId, int32_t socketId, int32_t ttl) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) return -15;
    unsigned char val = static_cast<unsigned char>(ttl);
    return setsockopt(it->second.fd, IPPROTO_IP, IP_MULTICAST_TTL, &val, sizeof(val)) == 0 ? 0 : ErrnoToNetError(errno);
}

int32_t KiwiSocketsEngine::UdpSetMulticastLoopback(const std::string& extensionId, int32_t socketId, bool enabled) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) return -15;
    unsigned char val = enabled ? 1 : 0;
    return setsockopt(it->second.fd, IPPROTO_IP, IP_MULTICAST_LOOP, &val, sizeof(val)) == 0 ? 0 : ErrnoToNetError(errno);
}

int32_t KiwiSocketsEngine::UdpSetBroadcast(const std::string& extensionId, int32_t socketId, bool enabled) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId || it->second.type != KiwiSocketType::UDP) return -15;
    int val = enabled ? 1 : 0;
    return setsockopt(it->second.fd, SOL_SOCKET, SO_BROADCAST, &val, sizeof(val)) == 0 ? 0 : ErrnoToNetError(errno);
}

std::string KiwiSocketsEngine::GetSocketInfoJson(const std::string& extensionId, int32_t socketId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_sockets.find(socketId);
    if (it == m_sockets.end() || it->second.extensionId != extensionId) return "";
    return SocketEntryToJson(it->second);
}

std::string KiwiSocketsEngine::GetSocketsJson(const std::string& extensionId, KiwiSocketType type) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& [_, entry] : m_sockets) {
        if (entry.extensionId == extensionId && entry.type == type) {
            if (!first) oss << ",";
            first = false;
            oss << SocketEntryToJson(entry);
        }
    }
    oss << "]";
    return oss.str();
}

std::string KiwiSocketsEngine::PollIncomingEventsJson() {
    std::vector<KiwiSocketEntry> candidates;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        for (const auto& [_, e] : m_sockets) {
            if (!e.paused && e.fd >= 0 && e.connected) {
                candidates.push_back(e);
            }
        }
    }
    if (candidates.empty()) return "[]";

    std::vector<struct pollfd> pfds(candidates.size());
    for (size_t i = 0; i < candidates.size(); ++i) {
        pfds[i].fd = candidates[i].fd;
        pfds[i].events = POLLIN;
        pfds[i].revents = 0;
    }
    if (poll(pfds.data(), static_cast<nfds_t>(pfds.size()), 0) <= 0) {
        return "[]";
    }

    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (size_t i = 0; i < candidates.size(); ++i) {
        if (!(pfds[i].revents & (POLLIN | POLLERR | POLLHUP))) continue;
        const auto& c = candidates[i];
        if (c.type == KiwiSocketType::TCP_SERVER) {
            int32_t clientId = TcpServerAcceptNonBlocking(c.extensionId, c.socketId);
            if (clientId > 0) {
                if (!first) oss << ",";
                first = false;
                oss << "{\"extensionId\":" << JsonEscape(c.extensionId)
                    << ",\"event\":\"sockets.tcpServer.onAccept\""
                    << ",\"payload\":{\"socketId\":" << c.socketId
                    << ",\"clientSocketId\":" << clientId << "}}";
            }
        } else if (c.type == KiwiSocketType::TCP) {
            std::vector<uint8_t> buf(static_cast<size_t>(c.bufferSize > 0 ? c.bufferSize : 4096));
            ssize_t n = recv(c.fd, buf.data(), buf.size(), 0);
            if (n > 0) {
                if (!first) oss << ",";
                first = false;
                oss << "{\"extensionId\":" << JsonEscape(c.extensionId)
                    << ",\"event\":\"sockets.tcp.onReceive\""
                    << ",\"payload\":{\"socketId\":" << c.socketId
                    << ",\"dataBase64\":" << JsonEscape(Base64Encode(buf.data(), static_cast<size_t>(n))) << "}}";
            } else if (n == 0 || (n < 0 && errno != EAGAIN && errno != EWOULDBLOCK)) {
                int errCode = (n == 0) ? -100 : ErrnoToNetError(errno);
                if (!first) oss << ",";
                first = false;
                oss << "{\"extensionId\":" << JsonEscape(c.extensionId)
                    << ",\"event\":\"sockets.tcp.onReceiveError\""
                    << ",\"payload\":{\"socketId\":" << c.socketId
                    << ",\"resultCode\":" << errCode << "}}";
                DisconnectSocket(c.extensionId, c.socketId);
            }
        } else if (c.type == KiwiSocketType::UDP) {
            std::vector<uint8_t> buf(static_cast<size_t>(c.bufferSize > 0 ? c.bufferSize : 4096));
            struct sockaddr_storage src{};
            socklen_t srcLen = sizeof(src);
            ssize_t n = recvfrom(c.fd, buf.data(), buf.size(), 0, reinterpret_cast<struct sockaddr*>(&src), &srcLen);
            if (n > 0) {
                int32_t remotePort = 0;
                std::string remoteAddr = SockAddrToIp(reinterpret_cast<struct sockaddr*>(&src), &remotePort);
                if (!first) oss << ",";
                first = false;
                oss << "{\"extensionId\":" << JsonEscape(c.extensionId)
                    << ",\"event\":\"sockets.udp.onReceive\""
                    << ",\"payload\":{\"socketId\":" << c.socketId
                    << ",\"dataBase64\":" << JsonEscape(Base64Encode(buf.data(), static_cast<size_t>(n)))
                    << ",\"remoteAddress\":" << JsonEscape(remoteAddr)
                    << ",\"remotePort\":" << remotePort << "}}";
            }
        }
    }
    oss << "]";
    return oss.str();
}

void KiwiSocketsEngine::CloseAllForExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    for (auto it = m_sockets.begin(); it != m_sockets.end();) {
        if (it->second.extensionId == extensionId) {
            if (it->second.fd >= 0) close(it->second.fd);
            it = m_sockets.erase(it);
        } else {
            ++it;
        }
    }
}

void KiwiSocketsEngine::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    for (auto& [_, e] : m_sockets) {
        if (e.fd >= 0) close(e.fd);
    }
    m_sockets.clear();
}

}  // namespace swift::extension
