// Copyright (c) 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_INCOGNITO_INFO_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_INCOGNITO_INFO_H_

#include <string>
#include <string_view>

namespace extensions {

enum class IncognitoMode {
  kNone = 0,
  kSpanning = 1,
  kSplit = 2,
  kNotAllowed = 3,
};

// Adapted in-place for Android C++17 (Chromium Extension/base deps removed).
struct IncognitoInfo {
  explicit IncognitoInfo(IncognitoMode mode);
  ~IncognitoInfo();

  IncognitoMode mode;

  static IncognitoMode ParseMode(std::string_view value, bool is_hosted_app = false);
  static bool IsSplitMode(const IncognitoInfo* info);
  static bool IsIncognitoAllowed(const IncognitoInfo* info);
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_INCOGNITO_INFO_H_
