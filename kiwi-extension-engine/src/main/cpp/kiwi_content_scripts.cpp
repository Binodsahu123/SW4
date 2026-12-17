#include "kiwi_content_scripts.h"

#include <cctype>
#include <sstream>

namespace kiwi::extension {

namespace {

std::string ToLowerAscii(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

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

}  // namespace

KiwiContentScripts& KiwiContentScripts::GetInstance() {
    static KiwiContentScripts* instance = new KiwiContentScripts();
    return *instance;
}

bool KiwiContentScripts::GlobMatches(const std::string& pattern, const std::string& text) {
    if (pattern == "*" || pattern == "**") return true;
    size_t p = 0, s = 0, starIdx = std::string::npos, matchIdx = 0;
    while (s < text.size()) {
        if (p < pattern.size() && (pattern[p] == '?' || pattern[p] == text[s])) {
            ++p;
            ++s;
        } else if (p < pattern.size() && pattern[p] == '*') {
            starIdx = p++;
            matchIdx = s;
        } else if (starIdx != std::string::npos) {
            p = starIdx + 1;
            s = ++matchIdx;
        } else {
            return false;
        }
    }
    while (p < pattern.size() && pattern[p] == '*') ++p;
    return p == pattern.size();
}

bool KiwiContentScripts::MatchesUrlPattern(const std::string& pattern, const std::string& url) {
    if (pattern == "<all_urls>") {
        return url.rfind("http://", 0) == 0 || url.rfind("https://", 0) == 0;
    }
    const size_t patSchemePos = pattern.find("://");
    const size_t urlSchemePos = url.find("://");
    if (patSchemePos == std::string::npos || urlSchemePos == std::string::npos) return false;

    const std::string patScheme = ToLowerAscii(pattern.substr(0, patSchemePos));
    const std::string urlScheme = ToLowerAscii(url.substr(0, urlSchemePos));
    if (patScheme == "*") {
        if (urlScheme != "http" && urlScheme != "https") return false;
    } else if (patScheme != urlScheme) {
        return false;
    }

    const std::string patRest = pattern.substr(patSchemePos + 3);
    const std::string urlRest = url.substr(urlSchemePos + 3);
    const size_t patSlash = patRest.find('/');
    if (patSlash == std::string::npos) return false;

    const std::string patHost = ToLowerAscii(patRest.substr(0, patSlash));
    const std::string patPath = patRest.substr(patSlash);

    const size_t urlSlash = urlRest.find('/');
    const std::string urlHostPort = ToLowerAscii(urlSlash == std::string::npos ? urlRest : urlRest.substr(0, urlSlash));
    const std::string urlPath = urlSlash == std::string::npos ? "/" : urlRest.substr(urlSlash);
    const size_t colonPos = urlHostPort.find(':');
    const std::string urlHost = colonPos == std::string::npos ? urlHostPort : urlHostPort.substr(0, colonPos);

    if (patHost != "*") {
        if (patHost.rfind("*.", 0) == 0) {
            const std::string base = patHost.substr(2);
            if (urlHost != base &&
                (urlHost.size() <= base.size() + 1 ||
                 urlHost.compare(urlHost.size() - base.size() - 1, base.size() + 1, "." + base) != 0)) {
                return false;
            }
        } else if (patHost != urlHost) {
            return false;
        }
    }
    return GlobMatches(patPath, urlPath);
}

void KiwiContentScripts::RegisterRules(const std::string& extensionId,
                                       const std::vector<ContentScriptRule>& rules) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_rulesByExt[extensionId] = rules;
}

void KiwiContentScripts::UnregisterExtension(const std::string& extensionId) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_rulesByExt.erase(extensionId);
}

void KiwiContentScripts::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_rulesByExt.clear();
}

std::string KiwiContentScripts::MatchScriptsJson(const std::string& url,
                                                 const std::string& runAt) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& [extId, rules] : m_rulesByExt) {
        for (const auto& rule : rules) {
            if (!runAt.empty() && rule.runAt != runAt) continue;

            bool included = false;
            for (const auto& m : rule.matches) {
                if (MatchesUrlPattern(m, url)) {
                    included = true;
                    break;
                }
            }
            if (!included) continue;

            bool excluded = false;
            for (const auto& ex : rule.excludeMatches) {
                if (MatchesUrlPattern(ex, url)) {
                    excluded = true;
                    break;
                }
            }
            if (excluded) continue;

            if (!first) oss << ",";
            first = false;
            oss << "{\"extensionId\":" << JsonEscape(extId)
                << ",\"scriptId\":" << JsonEscape(rule.scriptId)
                << ",\"world\":" << JsonEscape(rule.world)
                << ",\"runAt\":" << JsonEscape(rule.runAt)
                << ",\"js\":[";
            for (size_t i = 0; i < rule.jsFiles.size(); ++i) {
                if (i > 0) oss << ",";
                oss << JsonEscape(rule.jsFiles[i]);
            }
            oss << "],\"css\":[";
            for (size_t i = 0; i < rule.cssFiles.size(); ++i) {
                if (i > 0) oss << ",";
                oss << JsonEscape(rule.cssFiles[i]);
            }
            oss << "]}";
        }
    }
    oss << "]";
    return oss.str();
}

}  // namespace kiwi::extension
