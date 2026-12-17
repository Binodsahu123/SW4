#include "kiwi_manifest_handler.h"

#include <algorithm>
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

const char* IncognitoModeToString(IncognitoMode mode) {
    switch (mode) {
        case IncognitoMode::SPLIT: return "split";
        case IncognitoMode::NOT_ALLOWED: return "not_allowed";
        case IncognitoMode::SPANNING:
        default: return "spanning";
    }
}

}  // namespace

KiwiManifestHandler& KiwiManifestHandler::GetInstance() {
    static KiwiManifestHandler* instance = new KiwiManifestHandler();
    return *instance;
}

const std::string& KiwiManifestHandler::DefaultExtensionPagesCsp() {
    static const std::string kDefaultCsp = "script-src 'self'; object-src 'self';";
    return kDefaultCsp;
}

const std::string& KiwiManifestHandler::DefaultSandboxCsp() {
    static const std::string kDefaultSandboxCsp =
        "sandbox allow-scripts allow-forms allow-popups allow-modals; "
        "script-src 'self' 'unsafe-inline' 'unsafe-eval'; child-src 'self';";
    return kDefaultSandboxCsp;
}

std::string KiwiManifestHandler::NormalizeRelativePath(const std::string& path) {
    std::string clean = path;
    std::replace(clean.begin(), clean.end(), '\\', '/');
    while (!clean.empty() && clean.front() == '/') {
        clean.erase(clean.begin());
    }
    const size_t q = clean.find('?');
    if (q != std::string::npos) clean.resize(q);
    const size_t h = clean.find('#');
    if (h != std::string::npos) clean.resize(h);
    return clean;
}

bool KiwiManifestHandler::GlobMatches(const std::string& pattern, const std::string& path) {
    const std::string normPattern = NormalizeRelativePath(pattern);
    const std::string normPath = NormalizeRelativePath(path);
    if (normPattern == "*" || normPattern == "**") return true;
    if (normPattern.empty() || normPath.empty()) return false;

    size_t p = 0;
    size_t s = 0;
    size_t starIdx = std::string::npos;
    size_t matchIdx = 0;

    while (s < normPath.size()) {
        if (p < normPattern.size() && (normPattern[p] == '?' || normPattern[p] == normPath[s])) {
            ++p;
            ++s;
        } else if (p < normPattern.size() && normPattern[p] == '*') {
            starIdx = p++;
            matchIdx = s;
        } else if (starIdx != std::string::npos) {
            p = starIdx + 1;
            s = ++matchIdx;
        } else {
            return false;
        }
    }
    while (p < normPattern.size() && normPattern[p] == '*') {
        ++p;
    }
    return p == normPattern.size();
}

bool KiwiManifestHandler::MatchesUrlPattern(const std::string& pattern, const std::string& url) {
    if (pattern == "<all_urls>") {
        return url.rfind("http://", 0) == 0 || url.rfind("https://", 0) == 0 ||
               url.rfind("file://", 0) == 0 || url.rfind("ftp://", 0) == 0;
    }
    const size_t schemePos = pattern.find("://");
    const size_t urlSchemePos = url.find("://");
    if (schemePos == std::string::npos || urlSchemePos == std::string::npos) return false;

    const std::string patScheme = ToLowerAscii(pattern.substr(0, schemePos));
    const std::string urlScheme = ToLowerAscii(url.substr(0, urlSchemePos));
    if (patScheme == "*") {
        if (urlScheme != "http" && urlScheme != "https") return false;
    } else if (patScheme != urlScheme) {
        return false;
    }

    const std::string patRest = pattern.substr(schemePos + 3);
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

void KiwiManifestHandler::RegisterManifest(const ManifestMetadata& metadata) {
    if (metadata.extensionId.empty()) return;

    ManifestMetadata normalized = metadata;
    if (normalized.extensionPagesCsp.empty()) {
        normalized.extensionPagesCsp = DefaultExtensionPagesCsp();
    }
    if (normalized.sandboxCsp.empty()) {
        normalized.sandboxCsp = DefaultSandboxCsp();
    }
    normalized.optionsPage = NormalizeRelativePath(normalized.optionsPage);
    normalized.defaultPopup = NormalizeRelativePath(normalized.defaultPopup);
    normalized.backgroundServiceWorker = NormalizeRelativePath(normalized.backgroundServiceWorker);
    normalized.backgroundPage = NormalizeRelativePath(normalized.backgroundPage);
    for (auto& sp : normalized.sandboxPages) {
        sp = NormalizeRelativePath(sp);
    }

    std::lock_guard<std::mutex> lock(m_mutex);
    m_manifests[normalized.extensionId] = std::move(normalized);
}

void KiwiManifestHandler::UnregisterManifest(const std::string& extensionId) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_manifests.erase(extensionId);
}

void KiwiManifestHandler::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_manifests.clear();
}

bool KiwiManifestHandler::HasManifest(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_manifests.find(extensionId) != m_manifests.end();
}

bool KiwiManifestHandler::IsIncognitoAllowed(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_manifests.find(extensionId);
    if (it == m_manifests.end()) return true;
    return it->second.incognitoMode != IncognitoMode::NOT_ALLOWED;
}

bool KiwiManifestHandler::IsIncognitoSplitMode(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_manifests.find(extensionId);
    if (it == m_manifests.end()) return false;
    return it->second.incognitoMode == IncognitoMode::SPLIT;
}

std::string KiwiManifestHandler::GetResourceCsp(const std::string& extensionId,
                                                const std::string& relativePath) const {
    const std::string normPath = NormalizeRelativePath(relativePath);
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_manifests.find(extensionId);
    if (it == m_manifests.end()) {
        return DefaultExtensionPagesCsp();
    }
    for (const auto& sandboxPage : it->second.sandboxPages) {
        if (!sandboxPage.empty() && GlobMatches(sandboxPage, normPath)) {
            return it->second.sandboxCsp.empty() ? DefaultSandboxCsp() : it->second.sandboxCsp;
        }
    }
    return it->second.extensionPagesCsp.empty()
        ? DefaultExtensionPagesCsp()
        : it->second.extensionPagesCsp;
}

bool KiwiManifestHandler::IsResourceWebAccessible(const std::string& extensionId,
                                                  const std::string& relativePath,
                                                  const std::string& initiatorUrl) const {
    const std::string normPath = NormalizeRelativePath(relativePath);
    if (normPath.empty()) return false;

    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_manifests.find(extensionId);
    if (it == m_manifests.end()) return false;

    const auto& meta = it->second;
    for (const auto& entry : meta.webAccessibleResources) {
        bool resourceMatched = false;
        for (const auto& resPattern : entry.resources) {
            if (GlobMatches(resPattern, normPath)) {
                resourceMatched = true;
                break;
            }
        }
        if (!resourceMatched) continue;

        if (meta.manifestVersion < 3 ||
            (entry.matches.empty() && entry.extensionIds.empty() && !entry.allowAllExtensions)) {
            return true;
        }
        if (initiatorUrl.empty()) continue;

        for (const auto& matchPattern : entry.matches) {
            if (MatchesUrlPattern(matchPattern, initiatorUrl)) {
                return true;
            }
        }
        if (entry.allowAllExtensions && initiatorUrl.rfind("chrome-extension://", 0) == 0) {
            return true;
        }
        for (const auto& allowedExtId : entry.extensionIds) {
            if (!allowedExtId.empty() &&
                initiatorUrl.rfind("chrome-extension://" + allowedExtId + "/", 0) == 0) {
                return true;
            }
        }
    }
    return false;
}

std::string KiwiManifestHandler::BuildMetadataJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_manifests.find(extensionId);
    if (it == m_manifests.end()) return "{}";
    const auto& m = it->second;
    std::ostringstream oss;
    oss << "{\"extensionId\":" << JsonEscape(m.extensionId)
        << ",\"manifestVersion\":" << m.manifestVersion
        << ",\"name\":" << JsonEscape(m.name)
        << ",\"version\":" << JsonEscape(m.version)
        << ",\"defaultLocale\":" << JsonEscape(m.defaultLocale)
        << ",\"incognitoMode\":" << JsonEscape(IncognitoModeToString(m.incognitoMode))
        << ",\"extensionPagesCsp\":" << JsonEscape(m.extensionPagesCsp)
        << ",\"sandboxCsp\":" << JsonEscape(m.sandboxCsp)
        << ",\"optionsPage\":" << JsonEscape(m.optionsPage)
        << ",\"optionsOpenInTab\":" << (m.optionsOpenInTab ? "true" : "false")
        << ",\"defaultPopup\":" << JsonEscape(m.defaultPopup)
        << ",\"defaultTitle\":" << JsonEscape(m.defaultTitle)
        << ",\"backgroundServiceWorker\":" << JsonEscape(m.backgroundServiceWorker)
        << ",\"backgroundIsModule\":" << (m.backgroundIsModule ? "true" : "false")
        << ",\"backgroundPage\":" << JsonEscape(m.backgroundPage)
        << ",\"backgroundPersistent\":" << (m.backgroundPersistent ? "true" : "false")
        << ",\"webAccessibleResourceEntries\":" << m.webAccessibleResources.size()
        << "}";
    return oss.str();
}

}  // namespace kiwi::extension
