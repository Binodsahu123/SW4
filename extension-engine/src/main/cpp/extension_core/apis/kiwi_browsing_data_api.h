#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_BROWSING_DATA_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_BROWSING_DATA_API_H

#include <cstdint>
#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `chrome/browser/extensions/api/browsing_data/browsing_data_api.cc` C++17 API.
 */
class KiwiBrowsingDataApi {
public:
    static uint32_t ParseDataMask(const std::string& dataToRemoveJson);
};

}  // namespace swift::extension::apis

#endif
