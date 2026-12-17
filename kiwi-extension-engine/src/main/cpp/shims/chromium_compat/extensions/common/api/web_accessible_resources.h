#pragma once
#include "base/values.h"
#include <memory>
#include <string>
#include <vector>

namespace extensions::api::web_accessible_resources {

struct WebAccessibleResource {
  std::vector<std::string> resources;
  std::unique_ptr<std::vector<std::string>> matches;
  std::unique_ptr<std::vector<std::string>> extension_ids;
  std::unique_ptr<bool> use_dynamic_url;
};

struct ManifestKeys {
  static constexpr const char kWebAccessibleResources[] = "web_accessible_resources";
  std::vector<WebAccessibleResource> web_accessible_resources;

  static bool ParseFromDictionary(const base::Value::Dict& dict,
                                  ManifestKeys* out,
                                  std::u16string* /*error*/) {
    const base::Value::List* list = dict.FindList(kWebAccessibleResources);
    if (!list) return false;
    for (const auto& item : *list) {
      const base::Value::Dict* d = item.GetIfDict();
      if (!d) return false;
      WebAccessibleResource entry;
      if (const auto* res = d->FindList("resources")) {
        for (const auto& r : *res) if (r.is_string()) entry.resources.push_back(r.GetString());
      }
      if (const auto* m = d->FindList("matches")) {
        entry.matches = std::make_unique<std::vector<std::string>>();
        for (const auto& r : *m) if (r.is_string()) entry.matches->push_back(r.GetString());
      }
      if (const auto* ids = d->FindList("extension_ids")) {
        entry.extension_ids = std::make_unique<std::vector<std::string>>();
        for (const auto& r : *ids) if (r.is_string()) entry.extension_ids->push_back(r.GetString());
      }
      if (auto ud = d->FindBool("use_dynamic_url")) {
        entry.use_dynamic_url = std::make_unique<bool>(*ud);
      }
      out->web_accessible_resources.push_back(std::move(entry));
    }
    return true;
  }
};

}  // namespace extensions::api::web_accessible_resources
