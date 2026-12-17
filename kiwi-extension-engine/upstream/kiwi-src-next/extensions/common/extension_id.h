// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2016 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_EXTENSION_ID_H_
#define EXTENSIONS_COMMON_EXTENSION_ID_H_

#include <string>
#include <string_view>

namespace extensions {

using ExtensionId = std::string;

inline bool IsValidExtensionId(std::string_view id) {
  if (id.size() != 32) return false;
  for (char c : id) {
    if (c < 'a' || c > 'p') return false;
  }
  return true;
}

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_EXTENSION_ID_H_
