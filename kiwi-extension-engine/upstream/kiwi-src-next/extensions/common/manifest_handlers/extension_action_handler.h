// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTENSION_ACTION_HANDLER_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTENSION_ACTION_HANDLER_H_

#include <map>
#include <string>

namespace extensions {

// Adapted in-place for Android C++17 (Chromium ActionInfo/Extension deps removed).
struct ActionInfo {
  enum class Type {
    kAction = 0,
    kBrowser = 1,
    kPage = 2,
  };

  ActionInfo(Type type = Type::kAction);
  ~ActionInfo();

  Type type;
  std::string default_title;
  std::string default_popup_url;
  std::map<int, std::string> default_icon;
  bool synthesized = false;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTENSION_ACTION_HANDLER_H_
