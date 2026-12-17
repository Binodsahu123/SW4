#include "kiwi_manifest_handler.h"
#include "kiwi_extension_ui_prefs_core.h"
#include "kiwi_url_pattern_matcher.h"

#include <algorithm>
#include <sstream>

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

const char* IncognitoModeToString(KiwiIncognitoMode mode) {
    switch (mode) {
        case KiwiIncognitoMode::SPLIT: return "split";
        case KiwiIncognitoMode::NOT_ALLOWED: return "not_allowed";
        case KiwiIncognitoMode::SPANNING:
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

void KiwiManifestHandler::RegisterManifestMetadata(const KiwiManifestMetadata& metadata) {
    if (metadata.extensionId.empty()) return;

    KiwiManifestMetadata normalized = metadata;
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

    {
        std::lock_guard<std::mutex> lock(m_mutex);
        m_metadata[normalized.extensionId] = normalized;
    }

    // Seed default action popup/title into KiwiExtensionUiPrefsCore so toolbar/popup
    // queries immediately reflect manifest defaults before runtime overrides.
    if (!normalized.defaultTitle.empty()) {
        KiwiExtensionUiPrefsCore::GetInstance().SetActionTitle(
            normalized.extensionId, normalized.defaultTitle);
    }
    if (!normalized.defaultPopup.empty()) {
        KiwiExtensionUiPrefsCore::GetInstance().SetActionPopup(
            normalized.extensionId, normalized.defaultPopup);
    }
}

void KiwiManifestHandler::UnregisterExtension(const std::string& extensionId) {
    if (extensionId.empty()) return;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_metadata.erase(extensionId);
}

void KiwiManifestHandler::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_metadata.clear();
}

bool KiwiManifestHandler::HasMetadata(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_metadata.find(extensionId) != m_metadata.end();
}

bool KiwiManifestHandler::IsIncognitoAllowed(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_metadata.find(extensionId);
    if (it == m_metadata.end()) return true;
    return it->second.incognitoMode != KiwiIncognitoMode::NOT_ALLOWED;
}

bool KiwiManifestHandler::IsIncognitoSplitMode(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_metadata.find(extensionId);
    if (it == m_metadata.end()) return false;
    return it->second.incognitoMode == KiwiIncognitoMode::SPLIT;
}

std::string KiwiManifestHandler::GetResourceCsp(const std::string& extensionId,
                                                const std::string& relativePath) const {
    const std::string normPath = NormalizeRelativePath(relativePath);
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_metadata.find(extensionId);
    if (it == m_metadata.end()) {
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
    auto it = m_metadata.find(extensionId);
    if (it == m_metadata.end()) return false;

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

        // MV2 entries have no `matches` or `extensionIds` restriction.
        if (meta.manifestVersion < 3 ||
            (entry.matches.empty() && entry.extensionIds.empty() && !entry.allowAllExtensions)) {
            return true;
        }

        if (initiatorUrl.empty()) {
            continue;
        }

        for (const auto& matchPattern : entry.matches) {
            if (KiwiUrlPatternMatcher::MatchesPattern(matchPattern, initiatorUrl)) {
                return true;
            }
        }

        if (entry.allowAllExtensions &&
            initiatorUrl.rfind("chrome-extension://", 0) == 0) {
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

std::string KiwiManifestHandler::BuildManifestMetadataJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_metadata.find(extensionId);
    if (it == m_metadata.end()) return "{}";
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

}  // namespace swift::extension
