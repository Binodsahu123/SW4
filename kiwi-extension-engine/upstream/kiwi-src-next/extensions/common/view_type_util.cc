// Adapted in-place for Android C++17 (mojom::ViewType replaced with C++17 enum)
// Copyright 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/view_type_util.h"

#include <string_view>

namespace extensions {

bool GetViewTypeFromString(const std::string& view_type,
                           ViewType* view_type_out) {
  static const struct {
    ViewType type;
    std::string_view name;
  } constexpr kTypeMap[] = {
      {ViewType::kAppWindow, "APP_WINDOW"},
      {ViewType::kExtensionBackgroundPage, "BACKGROUND"},
      {ViewType::kExtensionDialog, "EXTENSION_DIALOG"},
      {ViewType::kExtensionPopup, "POPUP"},
      {ViewType::kTabContents, "TAB"},
  };

  for (const auto& entry : kTypeMap) {
    if (entry.name == view_type) {
      *view_type_out = entry.type;
      return true;
    }
  }

  return false;
}

}  // namespace extensions
