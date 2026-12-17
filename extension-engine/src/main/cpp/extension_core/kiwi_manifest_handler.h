#ifndef SWIFT_EXTENSION_CORE_KIWI_MANIFEST_HANDLER_H
#define SWIFT_EXTENSION_CORE_KIWI_MANIFEST_HANDLER_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Mirrors Chromium/Kiwi `api::incognito::IncognitoMode` from
 * `kiwi-extensions/common/manifest_handlers/incognito_info.h`.
 */
enum class KiwiIncognitoMode : int32_t {
    SPANNING = 0,
    SPLIT = 1,
    NOT_ALLOWED = 2,
};

/**
 * Mirrors `WebAccessibleResourcesInfo::Entry` from
 * `kiwi-extensions/common/manifest_handlers/web_accessible_resources_info.h`.
 */
struct KiwiWebAccessibleResourceEntry {
    std::vector<std::string> resources;
    std::vector<std::string> matches;
    std::vector<std::string> extensionIds;
    bool useDynamicUrl = false;
    bool allowAllExtensions = false;
};

/**
 * Consolidated native C++17 manifest metadata modeled on Kiwi's
 * `extensions/common/manifest_handlers/` (`CSPInfo`, `IncognitoInfo`,
 * `OptionsPageInfo`, `WebAccessibleResourcesInfo`, `BackgroundInfo`,
 * and `ExtensionActionHandler`).
 */
struct KiwiManifestMetadata {
    std::string extensionId;
    int32_t manifestVersion = 3;
    std::string name;
    std::string version;
    std::string defaultLocale;

    // IncognitoInfo
    KiwiIncognitoMode incognitoMode = KiwiIncognitoMode::SPANNING;

    // CSPInfo
    std::string extensionPagesCsp;
    std::string sandboxCsp;
    std::vector<std::string> sandboxPages;

    // OptionsPageInfo
    std::string optionsPage;
    bool optionsOpenInTab = false;

    // ActionInfo (action / browser_action / page_action)
    std::string defaultPopup;
    std::string defaultTitle;

    // BackgroundInfo
    std::string backgroundServiceWorker;
    bool backgroundIsModule = false;
    std::string backgroundPage;
    bool backgroundPersistent = false;

    // WebAccessibleResourcesInfo
    std::vector<KiwiWebAccessibleResourceEntry> webAccessibleResources;
};

class KiwiManifestHandler {
public:
    static KiwiManifestHandler& GetInstance();

    static const std::string& DefaultExtensionPagesCsp();
    static const std::string& DefaultSandboxCsp();

    void RegisterManifestMetadata(const KiwiManifestMetadata& metadata);
    void UnregisterExtension(const std::string& extensionId);
    void ClearAll();

    bool HasMetadata(const std::string& extensionId) const;
    bool IsIncognitoAllowed(const std::string& extensionId) const;
    bool IsIncognitoSplitMode(const std::string& extensionId) const;

    std::string GetResourceCsp(const std::string& extensionId,
                               const std::string& relativePath) const;

    bool IsResourceWebAccessible(const std::string& extensionId,
                                 const std::string& relativePath,
                                 const std::string& initiatorUrl) const;

    std::string BuildManifestMetadataJson(const std::string& extensionId) const;

private:
    KiwiManifestHandler() = default;
    ~KiwiManifestHandler() = default;

    static std::string NormalizeRelativePath(const std::string& path);
    static bool GlobMatches(const std::string& pattern, const std::string& path);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, KiwiManifestMetadata> m_metadata;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_MANIFEST_HANDLER_H
