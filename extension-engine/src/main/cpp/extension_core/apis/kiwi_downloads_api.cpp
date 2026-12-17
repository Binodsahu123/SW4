#include "kiwi_downloads_api.h"
#include "../kiwi_cookies_browsing_core.h"

namespace swift::extension::apis {

std::string KiwiDownloadsApi::SanitizeFilename(const std::string& rawFilename, const std::string& fallbackUrl) {
    return KiwiCookiesBrowsingCore::SanitizeDownloadFilename(rawFilename, fallbackUrl);
}

}  // namespace swift::extension::apis
