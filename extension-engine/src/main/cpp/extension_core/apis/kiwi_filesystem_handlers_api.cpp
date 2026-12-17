#include "kiwi_filesystem_handlers_api.h"
#include "../kiwi_app_platform_core.h"

#include <cctype>

namespace swift::extension::apis {

std::string KiwiFileSystemHandlersApi::RetainEntry(const std::string& extensionId, const std::string& path) {
    return KiwiAppPlatformCore::GetInstance().RetainFileEntry(extensionId, path);
}
std::string KiwiFileSystemHandlersApi::RestoreEntry(const std::string& extensionId, const std::string& entryId) {
    return KiwiAppPlatformCore::GetInstance().RestoreFileEntry(extensionId, entryId);
}
bool KiwiFileSystemHandlersApi::IsRestorable(const std::string& extensionId, const std::string& entryId) {
    return KiwiAppPlatformCore::GetInstance().IsEntryRestorable(extensionId, entryId);
}
bool KiwiFileSystemHandlersApi::MatchesExtension(const std::string& filename, const std::string& allowedExt) {
    if (allowedExt == "*" || allowedExt == "*.*") return true;
    auto toLow = [](std::string s) {
        for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        return s;
    };
    std::string f = toLow(filename);
    std::string e = toLow(allowedExt);
    if (!e.empty() && e.front() != '.') e = "." + e;
    return f.size() >= e.size() && f.compare(f.size() - e.size(), e.size(), e) == 0;
}

}  // namespace swift::extension::apis
