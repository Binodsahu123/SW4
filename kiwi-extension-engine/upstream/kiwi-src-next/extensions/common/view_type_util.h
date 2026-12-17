// Adapted in-place for Android C++17 (mojom::ViewType replaced with C++17 enum)
// Copyright 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_VIEW_TYPE_UTIL_H_
#define EXTENSIONS_COMMON_VIEW_TYPE_UTIL_H_

#include <string>

namespace extensions {

enum class ViewType {
  kInvalid = 0,
  kAppWindow = 1,
  kBackgroundContents = 2,
  kComponent = 3,
  kExtensionBackgroundPage = 4,
  kExtensionDialog = 5,
  kExtensionGuest = 6,
  kExtensionPopup = 7,
  kTabContents = 8,
};

bool GetViewTypeFromString(const std::string& view_type,
                           ViewType* view_type_out);

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_VIEW_TYPE_UTIL_H_
