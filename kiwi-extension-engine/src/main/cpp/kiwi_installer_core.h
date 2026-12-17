#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace kiwi_installer {

struct CrxParseResult {
  bool valid = false;
  uint32_t version = 0;
  uint32_t zip_offset = 0;
  std::string extension_id;
  std::string error;
};

CrxParseResult ParseCrxHeader(const std::vector<uint8_t>& bytes);
bool IsExtensionDownload(const std::string& url,
                         const std::string& mime_type,
                         const std::string& content_disposition);
std::string BuildWebstoreCrxUrl(const std::string& extension_id,
                                const std::string& prod_version);
bool IsSafeArchiveEntryPath(const std::string& entry_path);

}  // namespace kiwi_installer
