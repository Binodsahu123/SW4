// Copyright (c) 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_DEFAULT_LOCALE_HANDLER_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_DEFAULT_LOCALE_HANDLER_H_

#include <string>
#include <string_view>

namespace extensions {

// Adapted in-place for Android C++17 (Chromium base/ui/grit deps removed).
struct LocaleInfo {
  std::string default_locale;

  static bool IsValidLocaleSyntax(std::string_view locale);
  static const std::string& GetDefaultLocale(const LocaleInfo* info);
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_DEFAULT_LOCALE_HANDLER_H_
