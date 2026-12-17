// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_CONTENT_SCRIPTS_HANDLER_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_CONTENT_SCRIPTS_HANDLER_H_

#include <memory>
#include <string_view>
#include <vector>

#include "extensions/common/user_script.h"

namespace extensions {

// Adapted in-place for Android C++17 (using adapted UserScript).
struct ContentScriptsInfo {
  ContentScriptsInfo();
  ~ContentScriptsInfo();

  static const std::vector<std::unique_ptr<UserScript>>& GetContentScripts(
      const ContentScriptsInfo* info);
  static bool ExtensionHasScriptAtURL(const ContentScriptsInfo* info,
                                      std::string_view url);

  std::vector<std::unique_ptr<UserScript>> content_scripts;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_CONTENT_SCRIPTS_HANDLER_H_
