#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace kiwi::extension {

struct CrxHeaderInfo {
    bool valid = false;
    bool isCrx = false;
    uint32_t version = 0;
    size_t zipOffset = 0;
    std::string extensionId;
    std::string error;
};

/**
 * Unified Android C++17 port of Kiwi Browser's upstream downloading & installing rules:
 * - `chrome/browser/download/download_crx_util.cc`
 * - `chrome/browser/extensions/crx_installer.cc`
 * - `chrome/browser/extensions/webstore_installer.cc`
 * - `extensions/browser/zipfile_installer.cc`
 * - `extensions/browser/crx_file_info.cc`
 */
class KiwiInstallerCore {
public:
    static bool IsExtensionDownload(const std::string& url,
                                    const std::string& mimeType,
                                    const std::string& contentDisposition);

    static bool IsTrustedWebstoreUrl(const std::string& url);

    static std::string BuildWebstoreCrxUrl(const std::string& extensionId,
                                           const std::string& prodVersion);

    static CrxHeaderInfo InspectCrxHeader(const uint8_t* data, size_t size);

    static std::string InspectCrxHeaderJson(const uint8_t* data, size_t size);

    static bool IsSafeArchiveEntryPath(const std::string& entryName);
};

}  // namespace kiwi::extension
