#ifndef KIWI_EXTENSION_ENGINE_KIWI_MANIFEST_HANDLER_H
#define KIWI_EXTENSION_ENGINE_KIWI_MANIFEST_HANDLER_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace kiwi::extension {

/**
 * Ported from `kiwi-extensions/common/manifest_handlers/incognito_info.h`.
 */
enum class IncognitoMode : int32_t {
    SPANNING = 0,
    SPLIT = 1,
    NOT_ALLOWED = 2,
};

/**
 * Ported from `kiwi-extensions/common/manifest_handlers/web_accessible_resources_info.h`.
 */
struct WebAccessibleResourceEntry {
    std::vector<std::string> resources;
    std::vector<std::string> matches;
    std::vector<std::string> extensionIds;
    bool useDynamicUrl = false;
    bool allowAllExtensions = false;
};

/**
 * Consolidated C++17 manifest metadata for `:kiwi-extension-engine`, modeled on
 * `kiwi-extensions/common/manifest_handlers/` (`CSPInfo`, `IncognitoInfo`,
 * `OptionsPageInfo`, `WebAccessibleResourcesInfo`, `BackgroundInfo`, `ExtensionActionHandler`).
 */
struct ManifestMetadata {
    std::string extensionId;
    int32_t manifestVersion = 3;
    std::string name;
    std::string version;
    std::string defaultLocale;

    IncognitoMode incognitoMode = IncognitoMode::SPANNING;

    std::string extensionPagesCsp;
    std::string sandboxCsp;
    std::vector<std::string> sandboxPages;

    std::string optionsPage;
    bool optionsOpenInTab = false;

    std::string defaultPopup;
    std::string defaultTitle;

    std::string backgroundServiceWorker;
    bool backgroundIsModule = false;
    std::string backgroundPage;
    bool backgroundPersistent = false;

    std::vector<WebAccessibleResourceEntry> webAccessibleResources;
};

class KiwiManifestHandler {
public:
    static KiwiManifestHandler& GetInstance();

    static const std::string& DefaultExtensionPagesCsp();
    static const std::string& DefaultSandboxCsp();

    void RegisterManifest(const ManifestMetadata& metadata);
    void UnregisterManifest(const std::string& extensionId);
    void ClearAll();

    bool HasManifest(const std::string& extensionId) const;
    bool IsIncognitoAllowed(const std::string& extensionId) const;
    bool IsIncognitoSplitMode(const std::string& extensionId) const;

    std::string GetResourceCsp(const std::string& extensionId,
                               const std::string& relativePath) const;

    bool IsResourceWebAccessible(const std::string& extensionId,
                                 const std::string& relativePath,
                                 const std::string& initiatorUrl) const;

    std::string BuildMetadataJson(const std::string& extensionId) const;

private:
    KiwiManifestHandler() = default;
    ~KiwiManifestHandler() = default;

    static std::string NormalizeRelativePath(const std::string& path);
    static bool GlobMatches(const std::string& pattern, const std::string& path);
    static bool MatchesUrlPattern(const std::string& pattern, const std::string& url);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, ManifestMetadata> m_manifests;
};

}  // namespace kiwi::extension

#endif  // KIWI_EXTENSION_ENGINE_KIWI_MANIFEST_HANDLER_H
