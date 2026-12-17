#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_FILESYSTEM_HANDLERS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_FILESYSTEM_HANDLERS_API_H

#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `file_system` and `file_handlers` C++17 retained-entry & MIME matcher API.
 */
class KiwiFileSystemHandlersApi {
public:
    static std::string RetainEntry(const std::string& extensionId, const std::string& path);
    static std::string RestoreEntry(const std::string& extensionId, const std::string& entryId);
    static bool IsRestorable(const std::string& extensionId, const std::string& entryId);
    static bool MatchesExtension(const std::string& filename, const std::string& allowedExt);
};

}  // namespace swift::extension::apis

#endif
