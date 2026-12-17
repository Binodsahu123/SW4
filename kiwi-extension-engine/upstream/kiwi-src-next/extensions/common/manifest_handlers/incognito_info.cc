// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/incognito_info.h"

namespace extensions {

IncognitoInfo::IncognitoInfo(IncognitoMode mode)
    : mode(mode == IncognitoMode::kNone ? IncognitoMode::kSpanning : mode) {}

IncognitoInfo::~IncognitoInfo() = default;

// static
IncognitoMode IncognitoInfo::ParseMode(std::string_view value, bool is_hosted_app) {
  if (value == "split") return IncognitoMode::kSplit;
  if (value == "not_allowed") return IncognitoMode::kNotAllowed;
  if (value == "spanning") return IncognitoMode::kSpanning;
  return is_hosted_app ? IncognitoMode::kSplit : IncognitoMode::kSpanning;
}

// static
bool IncognitoInfo::IsSplitMode(const IncognitoInfo* info) {
  return info ? info->mode == IncognitoMode::kSplit : false;
}

// static
bool IncognitoInfo::IsIncognitoAllowed(const IncognitoInfo* info) {
  return info ? info->mode != IncognitoMode::kNotAllowed : true;
}

}  // namespace extensions
