#include "kiwi_proxy_pac_engine.h"

#include <algorithm>
#include <cctype>
#include <cstdlib>
#include <sstream>
#include <unordered_map>
#include <unordered_set>

namespace swift::extension {

namespace {

constexpr size_t kMaxPacScriptBytes = 2 * 1024 * 1024; // 2 MiB safety cap
constexpr size_t kMaxProxyEndpoints = 32;
constexpr size_t kMaxBypassRules = 256;

std::string ToLowerAscii(const std::string& input) {
    std::string out;
    out.reserve(input.size());
    for (unsigned char c : input) {
        out.push_back(static_cast<char>(std::tolower(c)));
    }
    return out;
}

std::string ToUpperAscii(const std::string& input) {
    std::string out;
    out.reserve(input.size());
    for (unsigned char c : input) {
        out.push_back(static_cast<char>(std::toupper(c)));
    }
    return out;
}

std::string Trim(const std::string& s) {
    size_t start = 0;
    while (start < s.size() && std::isspace(static_cast<unsigned char>(s[start]))) ++start;
    size_t end = s.size();
    while (end > start && std::isspace(static_cast<unsigned char>(s[end - 1]))) --end;
    return s.substr(start, end - start);
}

std::string EscapeJson(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 16);
    for (unsigned char c : input) {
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
                    std::snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned int>(c));
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

bool ParseIpv4(const std::string& ip, uint32_t& out) {
    out = 0;
    int part = 0;
    int digits = 0;
    int parts = 0;
    for (size_t i = 0; i <= ip.size(); ++i) {
        if (i == ip.size() || ip[i] == '.') {
            if (digits == 0 || part > 255) return false;
            out = (out << 8) | static_cast<uint32_t>(part);
            part = 0;
            digits = 0;
            ++parts;
        } else if (ip[i] >= '0' && ip[i] <= '9') {
            part = part * 10 + (ip[i] - '0');
            ++digits;
            if (digits > 3) return false;
        } else {
            return false;
        }
    }
    return parts == 4;
}

bool IsIdentChar(char c) {
    return std::isalnum(static_cast<unsigned char>(c)) || c == '_' || c == '$';
}

bool IsHostChar(char c) {
    return std::isalnum(static_cast<unsigned char>(c)) ||
           c == '.' || c == '-' || c == ':' || c == '[' || c == ']' ||
           c == '@' || c == '_' || c == '%';
}

// Extracts top-level `var/let/const name = "literal"` and numeric constants so
// dynamic PAC expressions like `"HTTPS " + host + ":" + port` resolve cleanly.
std::unordered_map<std::string, std::string> ExtractSimpleJsVars(const std::string& src) {
    std::unordered_map<std::string, std::string> vars;
    size_t i = 0;
    const size_t n = src.size();
    while (i < n && vars.size() < 256) {
        if ((i == 0 || !IsIdentChar(src[i - 1])) &&
            ((src.compare(i, 4, "var ") == 0) ||
             (src.compare(i, 4, "let ") == 0) ||
             (src.compare(i, 6, "const ") == 0))) {
            size_t pos = i + (src[i] == 'c' ? 6 : 4);
            while (pos < n && std::isspace(static_cast<unsigned char>(src[pos]))) ++pos;
            size_t nameStart = pos;
            while (pos < n && IsIdentChar(src[pos])) ++pos;
            std::string name = src.substr(nameStart, pos - nameStart);
            while (pos < n && std::isspace(static_cast<unsigned char>(src[pos]))) ++pos;
            if (!name.empty() && pos < n && src[pos] == '=') {
                ++pos;
                while (pos < n && std::isspace(static_cast<unsigned char>(src[pos]))) ++pos;
                if (pos < n && (src[pos] == '"' || src[pos] == '\'' || src[pos] == '`')) {
                    char quote = src[pos++];
                    std::string val;
                    while (pos < n && src[pos] != quote) {
                        if (src[pos] == '\\' && pos + 1 < n) {
                            ++pos;
                        }
                        val.push_back(src[pos++]);
                    }
                    if (!val.empty()) {
                        vars[name] = val;
                    }
                } else if (pos < n && std::isdigit(static_cast<unsigned char>(src[pos]))) {
                    size_t numStart = pos;
                    while (pos < n && std::isdigit(static_cast<unsigned char>(src[pos]))) ++pos;
                    vars[name] = src.substr(numStart, pos - numStart);
                }
            }
            i = pos;
            continue;
        }
        ++i;
    }
    return vars;
}

// Rewrites simple JS string concatenations `"HTTPS " + host + ":" + port` into
// concrete strings using extracted constants.
std::string ExpandSimpleConcatenations(const std::string& src,
                                       const std::unordered_map<std::string, std::string>& vars) {
    if (vars.empty()) return src;
    std::string out;
    out.reserve(src.size() + 128);
    size_t i = 0;
    const size_t n = src.size();
    while (i < n) {
        if (src[i] == '"' || src[i] == '\'' || src[i] == '`') {
            char q = src[i];
            size_t end = i + 1;
            std::string acc;
            while (end < n && src[end] != q) {
                if (src[end] == '\\' && end + 1 < n) {
                    acc.push_back(src[end + 1]);
                    end += 2;
                } else {
                    acc.push_back(src[end++]);
                }
            }
            if (end < n) {
                size_t look = end + 1;
                bool expandedAny = false;
                while (look < n) {
                    size_t ws = look;
                    while (ws < n && std::isspace(static_cast<unsigned char>(src[ws]))) ++ws;
                    if (ws >= n || src[ws] != '+') break;
                    size_t rhs = ws + 1;
                    while (rhs < n && std::isspace(static_cast<unsigned char>(src[rhs]))) ++rhs;
                    if (rhs < n && (src[rhs] == '"' || src[rhs] == '\'' || src[rhs] == '`')) {
                        char rq = src[rhs++];
                        while (rhs < n && src[rhs] != rq) {
                            if (src[rhs] == '\\' && rhs + 1 < n) {
                                acc.push_back(src[rhs + 1]);
                                rhs += 2;
                            } else {
                                acc.push_back(src[rhs++]);
                            }
                        }
                        if (rhs < n) {
                            look = rhs + 1;
                            expandedAny = true;
                            continue;
                        }
                        break;
                    } else if (rhs < n && IsIdentChar(src[rhs])) {
                        size_t idEnd = rhs;
                        while (idEnd < n && IsIdentChar(src[idEnd])) ++idEnd;
                        std::string ident = src.substr(rhs, idEnd - rhs);
                        auto it = vars.find(ident);
                        if (it != vars.end()) {
                            acc += it->second;
                            look = idEnd;
                            expandedAny = true;
                            continue;
                        }
                        break;
                    } else {
                        break;
                    }
                }
                if (expandedAny) {
                    out.push_back('"');
                    out += acc;
                    out.push_back('"');
                    i = look;
                    continue;
                }
            }
        }
        out.push_back(src[i++]);
    }
    return out;
}

bool ParseHostPortWithOptionalAuth(const std::string& rawToken,
                                   std::string& outHost,
                                   int32_t& outPort,
                                   std::string& outUser,
                                   std::string& outPass) {
    outHost.clear();
    outPort = 0;
    outUser.clear();
    outPass.clear();

    std::string authority = Trim(rawToken);
    if (authority.empty()) return false;

    const size_t atPos = authority.rfind('@');
    if (atPos != std::string::npos) {
        std::string userInfo = authority.substr(0, atPos);
        authority = authority.substr(atPos + 1);
        const size_t colon = userInfo.find(':');
        if (colon != std::string::npos) {
            outUser = userInfo.substr(0, colon);
            outPass = userInfo.substr(colon + 1);
        } else {
            outUser = userInfo;
        }
    }

    if (authority.empty()) return false;
    if (authority.front() == '[') {
        const size_t close = authority.find(']');
        if (close == std::string::npos || close + 2 > authority.size() || authority[close + 1] != ':') {
            return false;
        }
        outHost = authority.substr(0, close + 1);
        const std::string portStr = authority.substr(close + 2);
        char* endPtr = nullptr;
        long p = std::strtol(portStr.c_str(), &endPtr, 10);
        if (!endPtr || *endPtr != '\0' || p < 1 || p > 65535) return false;
        outPort = static_cast<int32_t>(p);
        return true;
    }

    const size_t colon = authority.rfind(':');
    if (colon == std::string::npos || colon == 0 || colon + 1 >= authority.size()) {
        return false;
    }
    outHost = authority.substr(0, colon);
    const std::string portStr = authority.substr(colon + 1);
    char* endPtr = nullptr;
    long p = std::strtol(portStr.c_str(), &endPtr, 10);
    if (!endPtr || *endPtr != '\0' || p < 1 || p > 65535) return false;
    outPort = static_cast<int32_t>(p);
    return !outHost.empty();
}

void ExtractBypassCalls(const std::string& src,
                        const std::string& fnName,
                        std::vector<std::string>& outRules,
                        std::unordered_set<std::string>& seen) {
    size_t pos = 0;
    while ((pos = src.find(fnName, pos)) != std::string::npos && outRules.size() < kMaxBypassRules) {
        size_t paren = src.find('(', pos + fnName.size());
        if (paren == std::string::npos) break;
        size_t close = src.find(')', paren + 1);
        if (close == std::string::npos) break;
        std::string argBlock = src.substr(paren + 1, close - paren - 1);
        // Second argument in shExpMatch(host, "*.example.com") / dnsDomainIs(host, ".example.com")
        size_t comma = argBlock.find(',');
        if (comma != std::string::npos) {
            std::string rawPattern = Trim(argBlock.substr(comma + 1));
            if (rawPattern.size() >= 2 &&
                ((rawPattern.front() == '"' && rawPattern.back() == '"') ||
                 (rawPattern.front() == '\'' && rawPattern.back() == '\''))) {
                std::string pat = Trim(rawPattern.substr(1, rawPattern.size() - 2));
                if (!pat.empty() && pat != "*" && pat != "*.*" && seen.insert(pat).second) {
                    outRules.push_back(pat);
                }
            }
        }
        pos = close + 1;
    }
}

} // namespace

KiwiPacParseResult KiwiProxyPacEngine::ParsePacScript(const std::string& pacData) {
    KiwiPacParseResult result;
    if (pacData.empty() || pacData.size() > kMaxPacScriptBytes) {
        return result;
    }

    const auto vars = ExtractSimpleJsVars(pacData);
    const std::string expanded = ExpandSimpleConcatenations(pacData, vars);

    // 1. Scan for all PAC proxy directives: HTTPS, HTTP, PROXY, SOCKS5, SOCKS4, SOCKS, DIRECT
    static const char* kKeywords[] = {"HTTPS", "HTTP", "PROXY", "SOCKS5", "SOCKS4", "SOCKS"};
    std::unordered_set<std::string> seenProxies;

    const std::string upper = ToUpperAscii(expanded);
    if (upper.find("DIRECT") != std::string::npos) {
        result.hasDirectFallback = true;
    }

    const size_t n = expanded.size();
    for (size_t i = 0; i < n && result.proxies.size() < kMaxProxyEndpoints; ++i) {
        if (i > 0 && IsIdentChar(expanded[i - 1])) continue;
        for (const char* kw : kKeywords) {
            const size_t kwLen = std::char_traits<char>::length(kw);
            if (i + kwLen + 3 >= n) continue;
            if (upper.compare(i, kwLen, kw) != 0) continue;
            if (!std::isspace(static_cast<unsigned char>(expanded[i + kwLen]))) continue;

            size_t tokStart = i + kwLen;
            while (tokStart < n && std::isspace(static_cast<unsigned char>(expanded[tokStart]))) {
                ++tokStart;
            }
            size_t tokEnd = tokStart;
            while (tokEnd < n && IsHostChar(expanded[tokEnd])) {
                ++tokEnd;
            }
            if (tokEnd <= tokStart) continue;

            std::string token = expanded.substr(tokStart, tokEnd - tokStart);
            std::string host;
            int32_t port = 0;
            std::string user;
            std::string pass;
            if (!ParseHostPortWithOptionalAuth(token, host, port, user, pass)) {
                continue;
            }

            std::string normScheme;
            if (std::string(kw) == "HTTPS") normScheme = "https";
            else if (std::string(kw) == "SOCKS5") normScheme = "socks5";
            else if (std::string(kw) == "SOCKS4") normScheme = "socks4";
            else if (std::string(kw) == "SOCKS") normScheme = "socks5";
            else normScheme = "http";

            std::string dedupKey = normScheme + "://" + ToLowerAscii(host) + ":" + std::to_string(port);
            if (seenProxies.insert(dedupKey).second) {
                KiwiProxyEndpoint ep;
                ep.scheme = normScheme;
                ep.host = host;
                ep.port = port;
                ep.username = user;
                ep.password = pass;
                result.proxies.push_back(std::move(ep));
            }
            i = tokEnd;
            break;
        }
    }

    // 2. Extract bypass host patterns from PAC DIRECT checks
    std::unordered_set<std::string> seenBypass;
    ExtractBypassCalls(expanded, "shExpMatch", result.bypassRules, seenBypass);
    ExtractBypassCalls(expanded, "dnsDomainIs", result.bypassRules, seenBypass);
    ExtractBypassCalls(expanded, "localHostOrDomainIs", result.bypassRules, seenBypass);

    return result;
}

std::string KiwiProxyPacEngine::ParsePacScriptToJson(const std::string& pacData) {
    const auto parsed = ParsePacScript(pacData);
    std::ostringstream oss;
    oss << "{\"proxies\":[";
    for (size_t i = 0; i < parsed.proxies.size(); ++i) {
        const auto& ep = parsed.proxies[i];
        if (i > 0) oss << ',';
        oss << "{\"scheme\":\"" << EscapeJson(ep.scheme)
            << "\",\"host\":\"" << EscapeJson(ep.host)
            << "\",\"port\":" << ep.port
            << ",\"username\":\"" << EscapeJson(ep.username)
            << "\",\"password\":\"" << EscapeJson(ep.password) << "\"}";
    }
    oss << "],\"bypassRules\":[";
    for (size_t i = 0; i < parsed.bypassRules.size(); ++i) {
        if (i > 0) oss << ',';
        oss << '"' << EscapeJson(parsed.bypassRules[i]) << '"';
    }
    oss << "],\"hasDirectFallback\":" << (parsed.hasDirectFallback ? "true" : "false") << '}';
    return oss.str();
}

bool KiwiProxyPacEngine::ShExpMatch(const std::string& str, const std::string& pattern) {
    if (pattern.size() > 2048 || str.size() > 8192) return false;
    const std::string s = ToLowerAscii(str);
    const std::string p = ToLowerAscii(pattern);
    size_t si = 0, pi = 0;
    size_t starIdx = std::string::npos;
    size_t matchIdx = 0;
    while (si < s.size()) {
        if (pi < p.size() && (p[pi] == '?' || p[pi] == s[si])) {
            ++si;
            ++pi;
        } else if (pi < p.size() && p[pi] == '*') {
            starIdx = pi++;
            matchIdx = si;
        } else if (starIdx != std::string::npos) {
            pi = starIdx + 1;
            si = ++matchIdx;
        } else {
            return false;
        }
    }
    while (pi < p.size() && p[pi] == '*') ++pi;
    return pi == p.size();
}

bool KiwiProxyPacEngine::DnsDomainIs(const std::string& host, const std::string& domain) {
    const std::string h = ToLowerAscii(host);
    const std::string d = ToLowerAscii(domain);
    if (h.empty() || d.empty() || h.size() < d.size()) return false;
    if (h == d) return true;
    if (d.front() == '.') {
        return h.compare(h.size() - d.size(), d.size(), d) == 0;
    }
    return h.size() > d.size() &&
           h.compare(h.size() - d.size(), d.size(), d) == 0 &&
           h[h.size() - d.size() - 1] == '.';
}

bool KiwiProxyPacEngine::IsPlainHostName(const std::string& host) {
    return !host.empty() && host.find('.') == std::string::npos;
}

bool KiwiProxyPacEngine::IsInNet(const std::string& ipv4,
                                 const std::string& pattern,
                                 const std::string& mask) {
    uint32_t ipVal = 0, patVal = 0, maskVal = 0;
    if (!ParseIpv4(ipv4, ipVal) || !ParseIpv4(pattern, patVal) || !ParseIpv4(mask, maskVal)) {
        return false;
    }
    return (ipVal & maskVal) == (patVal & maskVal);
}

bool KiwiProxyPacEngine::MatchesBypassRule(const std::string& host, const std::string& rule) {
    const std::string h = ToLowerAscii(Trim(host));
    const std::string r = ToLowerAscii(Trim(rule));
    if (h.empty() || r.empty()) return false;
    if (r == "<local>") {
        return IsPlainHostName(h) || h == "localhost" || h == "127.0.0.1" || h == "::1";
    }
    if (r.find('*') != std::string::npos || r.find('?') != std::string::npos) {
        return ShExpMatch(h, r);
    }
    if (r.front() == '.') {
        return DnsDomainIs(h, r);
    }
    return h == r || DnsDomainIs(h, r);
}

} // namespace swift::extension
