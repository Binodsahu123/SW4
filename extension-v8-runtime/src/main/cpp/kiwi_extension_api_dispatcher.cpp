#include "kiwi_extension_api_dispatcher.h"
#include "kiwi_message_router.h"
#include "kiwi_permission_gate.h"

#include <arpa/inet.h>
#include <atomic>
#include <cctype>
#include <netdb.h>
#include <sstream>
#include <sys/socket.h>
#include <vector>

namespace orion::v8runtime {

namespace {

std::atomic<uint64_t> g_fastPathCalls{0};
std::atomic<uint64_t> g_rejectedCalls{0};
std::atomic<uint64_t> g_forwardedCalls{0};

bool IsValidApiName(const std::string& apiName) {
    if (apiName.empty() || apiName.size() > KiwiExtensionApiDispatcher::kMaxApiNameBytes) {
        return false;
    }
    for (unsigned char c : apiName) {
        if (!(std::isalnum(c) || c == '.' || c == '_' || c == '-')) {
            return false;
        }
    }
    return true;
}

std::string JsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    out.push_back('"');
    for (unsigned char c : raw) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned int>(c));
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
                break;
        }
    }
    out.push_back('"');
    return out;
}

// Extracts the first string element from `{"args":["..."]}` or `["..."]` without allocating a full DOM.
std::string ExtractFirstArgString(const std::string& payloadJson) {
    size_t pos = payloadJson.find("\"args\"");
    if (pos != std::string::npos) {
        pos = payloadJson.find('[', pos);
    } else {
        pos = payloadJson.find('[');
    }
    if (pos == std::string::npos) return "";
    size_t q1 = payloadJson.find('"', pos + 1);
    if (q1 == std::string::npos) return "";
    std::string out;
    for (size_t i = q1 + 1; i < payloadJson.size(); ++i) {
        char c = payloadJson[i];
        if (c == '\\' && i + 1 < payloadJson.size()) {
            char next = payloadJson[++i];
            switch (next) {
                case '"': out.push_back('"'); break;
                case '\\': out.push_back('\\'); break;
                case '/': out.push_back('/'); break;
                case 'n': out.push_back('\n'); break;
                case 'r': out.push_back('\r'); break;
                case 't': out.push_back('\t'); break;
                default: out.push_back(next); break;
            }
        } else if (c == '"') {
            return out;
        } else {
            out.push_back(c);
        }
    }
    return "";
}

std::vector<std::string> ExtractI18nSubstitutions(const std::string& payloadJson) {
    std::vector<std::string> subs;
    size_t pos = payloadJson.find("\"args\"");
    if (pos != std::string::npos) {
        pos = payloadJson.find('[', pos);
    } else {
        pos = payloadJson.find('[');
    }
    if (pos == std::string::npos) return subs;
    // Skip first argument string ("messageName")
    size_t q1 = payloadJson.find('"', pos + 1);
    if (q1 == std::string::npos) return subs;
    pos = q1 + 1;
    while (pos < payloadJson.size()) {
        if (payloadJson[pos] == '\\') {
            pos += 2;
            continue;
        }
        if (payloadJson[pos] == '"') {
            ++pos;
            break;
        }
        ++pos;
    }
    size_t comma = payloadJson.find(',', pos);
    if (comma == std::string::npos) return subs;
    pos = comma + 1;
    while (pos < payloadJson.size() && std::isspace(static_cast<unsigned char>(payloadJson[pos]))) ++pos;
    if (pos >= payloadJson.size()) return subs;

    auto readStr = [&](size_t& p) -> std::string {
        std::string s;
        if (p >= payloadJson.size() || payloadJson[p] != '"') return s;
        ++p;
        while (p < payloadJson.size()) {
            char c = payloadJson[p++];
            if (c == '"') break;
            if (c == '\\' && p < payloadJson.size()) {
                char n = payloadJson[p++];
                switch (n) {
                    case '"': s.push_back('"'); break;
                    case '\\': s.push_back('\\'); break;
                    case '/': s.push_back('/'); break;
                    case 'n': s.push_back('\n'); break;
                    case 'r': s.push_back('\r'); break;
                    case 't': s.push_back('\t'); break;
                    default: s.push_back(n); break;
                }
            } else {
                s.push_back(c);
            }
        }
        return s;
    };

    if (payloadJson[pos] == '"') {
        subs.push_back(readStr(pos));
    } else if (payloadJson[pos] == '[') {
        ++pos;
        while (pos < payloadJson.size() && subs.size() < 9) {
            while (pos < payloadJson.size() &&
                   (std::isspace(static_cast<unsigned char>(payloadJson[pos])) || payloadJson[pos] == ',')) {
                ++pos;
            }
            if (pos >= payloadJson.size() || payloadJson[pos] == ']') break;
            if (payloadJson[pos] == '"') {
                subs.push_back(readStr(pos));
            } else {
                size_t start = pos;
                while (pos < payloadJson.size() && payloadJson[pos] != ',' && payloadJson[pos] != ']' &&
                       !std::isspace(static_cast<unsigned char>(payloadJson[pos]))) {
                    ++pos;
                }
                if (pos > start) {
                    subs.push_back(payloadJson.substr(start, pos - start));
                }
            }
        }
    }
    return subs;
}

std::string ExtractJsonStringField(const std::string& json, const char* key) {
    const std::string pattern = std::string("\"") + key + "\"";
    size_t kpos = json.find(pattern);
    if (kpos == std::string::npos) return "";
    size_t colon = json.find(':', kpos + pattern.size());
    if (colon == std::string::npos) return "";
    size_t q1 = json.find('"', colon + 1);
    if (q1 == std::string::npos) return "";
    size_t q2 = q1 + 1;
    while (q2 < json.size()) {
        if (json[q2] == '\\') {
            q2 += 2;
            continue;
        }
        if (json[q2] == '"') break;
        ++q2;
    }
    if (q2 >= json.size()) return "";
    return json.substr(q1 + 1, q2 - q1 - 1);
}

} // namespace

std::string KiwiExtensionApiDispatcher::BuildCanonicalExtensionUrl(
    const std::string& extensionId,
    const std::string& rawPath) {
    if (rawPath.empty()) {
        return "chrome-extension://" + extensionId + "/";
    }
    const std::string prefix = "chrome-extension://" + extensionId + "/";
    if (rawPath.rfind(prefix, 0) == 0 || rawPath.rfind("chrome-extension://", 0) == 0) {
        return rawPath;
    }
    const size_t suffixPos = rawPath.find_first_of("?#");
    const std::string basePath = suffixPos == std::string::npos ? rawPath : rawPath.substr(0, suffixPos);
    const std::string suffix = suffixPos == std::string::npos ? "" : rawPath.substr(suffixPos);

    std::vector<std::string> stack;
    std::stringstream ss(basePath);
    std::string seg;
    while (std::getline(ss, seg, '/')) {
        if (seg.empty() || seg == ".") continue;
        if (seg == "..") {
            if (!stack.empty()) stack.pop_back();
        } else {
            stack.push_back(seg);
        }
    }

    std::string cleanPath;
    for (size_t i = 0; i < stack.size(); ++i) {
        if (i > 0) cleanPath.push_back('/');
        cleanPath += stack[i];
    }
    return prefix + cleanPath + suffix;
}

std::string KiwiExtensionApiDispatcher::GetPlatformInfoJson() {
#if defined(__aarch64__)
    return "{\"os\":\"android\",\"arch\":\"arm64\",\"nacl_arch\":\"arm\"}";
#elif defined(__arm__)
    return "{\"os\":\"android\",\"arch\":\"arm\",\"nacl_arch\":\"arm\"}";
#elif defined(__x86_64__)
    return "{\"os\":\"android\",\"arch\":\"x86-64\",\"nacl_arch\":\"x86-64\"}";
#elif defined(__i386__)
    return "{\"os\":\"android\",\"arch\":\"x86-32\",\"nacl_arch\":\"x86-32\"}";
#else
    return "{\"os\":\"android\",\"arch\":\"arm64\",\"nacl_arch\":\"arm\"}";
#endif
}

KiwiApiDispatchOutcome KiwiExtensionApiDispatcher::Dispatch(
    const std::string& extensionId,
    int generationId,
    const std::string& apiName,
    const std::string& requestId,
    const std::string& payloadJson) {
    KiwiApiDispatchOutcome outcome;

    if (extensionId.empty() || generationId <= 0 || requestId.empty() || !IsValidApiName(apiName)) {
        g_rejectedCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.rejected = true;
        outcome.errorMessage = "INVALID_API_CALL";
        return outcome;
    }

    if (payloadJson.size() > kMaxPayloadBytes) {
        g_rejectedCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.rejected = true;
        outcome.errorMessage = "PAYLOAD_TOO_LARGE";
        return outcome;
    }

    // Native C++ Permission Gate: reject unauthorized chrome.* API calls
    // locally inside :v8worker before crossing JNI/Binder into the browser process.
    std::string denialReason;
    if (!KiwiPermissionGate::GetInstance().CheckApiCall(
            extensionId, apiName, payloadJson, denialReason)) {
        g_rejectedCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.rejected = true;
        outcome.errorMessage = std::move(denialReason);
        return outcome;
    }

    // Native C++ fast-paths (zero JNI/Binder round-trip).
    if (apiName == "runtime.getPlatformInfo") {
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.resultJson = GetPlatformInfoJson();
        return outcome;
    }

    if (apiName == "runtime.id") {
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.resultJson = JsonEscape(extensionId);
        return outcome;
    }

    if (apiName == "runtime.getManifest") {
        std::string cachedManifest;
        if (KiwiPermissionGate::GetInstance().GetManifestJson(extensionId, cachedManifest)) {
            g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
            outcome.handledLocally = true;
            outcome.resultJson = std::move(cachedManifest);
            return outcome;
        }
    }

    if (apiName == "runtime.getURL" || apiName == "extension.getURL") {
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        const std::string rel = ExtractFirstArgString(payloadJson);
        outcome.resultJson = JsonEscape(BuildCanonicalExtensionUrl(extensionId, rel));
        return outcome;
    }

    if (apiName == "extension.isAllowedIncognitoAccess") {
        if (KiwiPermissionGate::GetInstance().IsConfigured(extensionId)) {
            g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
            outcome.handledLocally = true;
            outcome.resultJson = KiwiPermissionGate::GetInstance().IsAllowedInPrivate(extensionId)
                ? "true" : "false";
            return outcome;
        }
    }

    if (apiName == "extension.isAllowedFileSchemeAccess") {
        if (KiwiPermissionGate::GetInstance().IsConfigured(extensionId)) {
            g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
            outcome.handledLocally = true;
            outcome.resultJson = KiwiPermissionGate::GetInstance().IsAllowedFileSchemeAccess(extensionId)
                ? "true" : "false";
            return outcome;
        }
    }

    if (apiName == "identity.getRedirectURL") {
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        std::string rel = ExtractFirstArgString(payloadJson);
        while (!rel.empty() && rel.front() == '/') rel.erase(rel.begin());
        std::string lowerId;
        lowerId.reserve(extensionId.size());
        for (unsigned char c : extensionId) lowerId.push_back(static_cast<char>(std::tolower(c)));
        outcome.resultJson = JsonEscape("https://" + lowerId + ".chromiumapp.org/" + rel);
        return outcome;
    }

    if (apiName == "i18n.getUILanguage") {
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.resultJson = "\"en-US\"";
        return outcome;
    }

    if (apiName == "i18n.getMessage") {
        const std::string msgKey = ExtractFirstArgString(payloadJson);
        const auto subs = ExtractI18nSubstitutions(payloadJson);
        std::string localized;
        if (KiwiPermissionGate::GetInstance().TryGetI18nMessage(
                extensionId, msgKey, subs, localized)) {
            g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
            outcome.handledLocally = true;
            outcome.resultJson = JsonEscape(localized);
            return outcome;
        }
    }

    // Fast-path POSIX DNS resolution directly inside `:v8worker` without Binder IPC.
    if (apiName == "dns.resolve") {
        const std::string host = ExtractFirstArgString(payloadJson);
        const bool invalidHost = host.empty() || host.size() > 255 ||
            host.find("://") != std::string::npos ||
            host.find('/') != std::string::npos ||
            host.find_first_of(" \t\r\n") != std::string::npos;
        if (invalidHost) {
            g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
            outcome.handledLocally = true;
            outcome.resultJson = "{\"resultCode\":-105}";
            return outcome;
        }
        struct addrinfo hints{};
        hints.ai_family = AF_UNSPEC;
        hints.ai_socktype = SOCK_STREAM;
        struct addrinfo* res = nullptr;
        if (getaddrinfo(host.c_str(), nullptr, &hints, &res) == 0 && res) {
            char ipBuf[INET6_ADDRSTRLEN] = {0};
            if (res->ai_addr->sa_family == AF_INET) {
                const auto* sin = reinterpret_cast<const struct sockaddr_in*>(res->ai_addr);
                inet_ntop(AF_INET, &sin->sin_addr, ipBuf, sizeof(ipBuf));
            } else if (res->ai_addr->sa_family == AF_INET6) {
                const auto* sin6 = reinterpret_cast<const struct sockaddr_in6*>(res->ai_addr);
                inet_ntop(AF_INET6, &sin6->sin6_addr, ipBuf, sizeof(ipBuf));
            }
            freeaddrinfo(res);
            if (ipBuf[0] != '\0') {
                g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
                outcome.handledLocally = true;
                outcome.resultJson = std::string("{\"resultCode\":0,\"address\":") + JsonEscape(ipBuf) + "}";
                return outcome;
            }
        } else if (res) {
            freeaddrinfo(res);
        }
        g_fastPathCalls.fetch_add(1, std::memory_order_relaxed);
        outcome.handledLocally = true;
        outcome.resultJson = "{\"resultCode\":-105}";
        return outcome;
    }

    // Track port lifecycle in native C++ KiwiMessageRouter before crossing JNI/Binder.
    if (apiName == "runtime.portConnect") {
        std::string chId = ExtractJsonStringField(payloadJson, "channelId");
        if (chId.empty()) chId = ExtractFirstArgString(payloadJson);
        if (!chId.empty()) {
            KiwiMessageRouter::GetInstance().OpenPort(chId, extensionId, generationId, "");
        }
    } else if (apiName == "runtime.portDisconnect" || apiName == "port.disconnect") {
        std::string chId = ExtractJsonStringField(payloadJson, "channelId");
        if (chId.empty()) chId = ExtractFirstArgString(payloadJson);
        if (!chId.empty()) {
            KiwiMessageRouter::GetInstance().ClosePort(chId);
        }
    } else if (apiName == "runtime.portPostMessage" || apiName == "port.postMessage") {
        std::string chId = ExtractJsonStringField(payloadJson, "channelId");
        if (chId.empty()) chId = ExtractFirstArgString(payloadJson);
        if (!chId.empty()) {
            KiwiMessageRouter::GetInstance().ValidatePortMessage(chId, extensionId, generationId);
        }
    }

    g_forwardedCalls.fetch_add(1, std::memory_order_relaxed);
    return outcome;
}

uint64_t KiwiExtensionApiDispatcher::GetFastPathCount() {
    return g_fastPathCalls.load(std::memory_order_relaxed);
}

uint64_t KiwiExtensionApiDispatcher::GetRejectedCount() {
    return g_rejectedCalls.load(std::memory_order_relaxed);
}

uint64_t KiwiExtensionApiDispatcher::GetForwardedCount() {
    return g_forwardedCalls.load(std::memory_order_relaxed);
}

} // namespace orion::v8runtime
