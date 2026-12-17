#pragma once
#include "base/values.h"
#include <memory>
#include <string>

namespace extensions::api::extensions_manifest_types {

struct OptionsUI {
  std::string page;
  std::unique_ptr<bool> chrome_style;
  std::unique_ptr<bool> open_in_tab;

  static std::unique_ptr<OptionsUI> FromValue(const base::Value& value,
                                              std::u16string* /*error*/) {
    const base::Value::Dict* dict = value.GetIfDict();
    if (!dict) return nullptr;
    auto out = std::make_unique<OptionsUI>();
    if (const std::string* p = dict->FindString("page")) out->page = *p;
    if (auto cs = dict->FindBool("chrome_style")) out->chrome_style = std::make_unique<bool>(*cs);
    if (auto ot = dict->FindBool("open_in_tab")) out->open_in_tab = std::make_unique<bool>(*ot);
    return out;
  }
};

}  // namespace extensions::api::extensions_manifest_types
