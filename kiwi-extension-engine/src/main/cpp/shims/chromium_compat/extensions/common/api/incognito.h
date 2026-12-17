#pragma once
#include "base/values.h"
#include <string>

namespace extensions::api::incognito {
enum IncognitoMode {
  INCOGNITO_MODE_NONE = 0,
  INCOGNITO_MODE_SPANNING,
  INCOGNITO_MODE_SPLIT,
  INCOGNITO_MODE_NOT_ALLOWED,
  INCOGNITO_MODE_LAST = INCOGNITO_MODE_NOT_ALLOWED
};

struct ManifestKeys {
  static constexpr const char kIncognito[] = "incognito";
  IncognitoMode incognito = INCOGNITO_MODE_NONE;
  static bool ParseFromDictionary(const base::Value::Dict& dict,
                                  ManifestKeys* out,
                                  std::u16string* /*error*/) {
    if (const std::string* val = dict.FindString(kIncognito)) {
      if (*val == "spanning") out->incognito = INCOGNITO_MODE_SPANNING;
      else if (*val == "split") out->incognito = INCOGNITO_MODE_SPLIT;
      else if (*val == "not_allowed") out->incognito = INCOGNITO_MODE_NOT_ALLOWED;
    }
    return true;
  }
};
}  // namespace extensions::api::incognito
