#pragma once
#include <string>
#include <unordered_set>

namespace kiwi_api {

bool IsApiCallPermitted(const std::string& extension_id,
                        const std::unordered_set<std::string>& permissions,
                        const std::string& api_name);

}  // namespace kiwi_api
