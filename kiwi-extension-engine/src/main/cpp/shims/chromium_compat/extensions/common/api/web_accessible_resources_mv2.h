#pragma once
#include "base/values.h"
#include <string>
#include <vector>

namespace extensions::api::web_accessible_resources_mv2 {
struct ManifestKeys {
  static constexpr const char kWebAccessibleResources[] = "web_accessible_resources";
  std::vector<std::string> web_accessible_resources;
  static bool ParseFromDictionary(const base::Value::Dict& dict,
                                  ManifestKeys* out,
                                  std::u16string* /*error*/) {
    const base::Value::List* list = dict.FindList(kWebAccessibleResources);
    if (!list) return false;
    for (const auto& item : *list) {
      if (!item.is_string()) return false;
      out->web_accessible_resources.push_back(item.GetString());
    }
    return true;
  }
};
}  // namespace extensions::api::web_accessible_resources_mv2
