#include "kiwi_api_router.h"

namespace kiwi_api {

bool IsApiCallPermitted(const std::string& extension_id,
                        const std::unordered_set<std::string>& permissions,
                        const std::string& api_name) {
  if (extension_id.empty()) return false;
  auto dot = api_name.find('.');
  std::string ns = (dot == std::string::npos) ? api_name : api_name.substr(0, dot);

  // Core always-allowed extension namespaces
  if (ns == "runtime" || ns == "i18n" || ns == "extension") {
    return true;
  }

  // WebUI management namespaces (only for trusted WebUI host ID)
  if (ns == "developerPrivate" || ns == "management") {
    return extension_id == "kiwi-extensions-webui" || permissions.count("management") > 0;
  }

  // Explicit manifest permission check (deny-by-default)
  return permissions.count(ns) > 0;
}

}  // namespace kiwi_api
