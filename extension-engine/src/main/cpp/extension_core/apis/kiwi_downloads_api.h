#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_DOWNLOADS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_DOWNLOADS_API_H

#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `downloads` & `downloads_internal` C++17 filename & safety API.
 */
class KiwiDownloadsApi {
public:
    static std::string SanitizeFilename(const std::string& rawFilename, const std::string& fallbackUrl);
};

}  // namespace swift::extension::apis

#endif
