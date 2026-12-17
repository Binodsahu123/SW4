#include "kiwi_browsing_data_api.h"
#include "../kiwi_cookies_browsing_core.h"

namespace swift::extension::apis {

uint32_t KiwiBrowsingDataApi::ParseDataMask(const std::string& dataToRemoveJson) {
    return KiwiCookiesBrowsingCore::ParseBrowsingDataMask(dataToRemoveJson);
}

}  // namespace swift::extension::apis
