// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/default_locale_handler.h"

#include <cctype>

namespace extensions {

// static
bool LocaleInfo::IsValidLocaleSyntax(std::string_view locale) {
  if (locale.size() < 2 || locale.size() > 16) return false;
  for (unsigned char c : locale) {
    if (!(std::isalnum(c) || c == '_' || c == '-')) return false;
  }
  return true;
}

// static
const std::string& LocaleInfo::GetDefaultLocale(const LocaleInfo* info) {
  static const std::string kEmpty;
  return info ? info->default_locale : kEmpty;
}

}  // namespace extensions
