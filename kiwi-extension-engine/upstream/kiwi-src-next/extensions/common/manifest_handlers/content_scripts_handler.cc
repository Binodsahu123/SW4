// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/content_scripts_handler.h"

namespace extensions {

ContentScriptsInfo::ContentScriptsInfo() = default;
ContentScriptsInfo::~ContentScriptsInfo() = default;

// static
const std::vector<std::unique_ptr<UserScript>>& ContentScriptsInfo::GetContentScripts(
    const ContentScriptsInfo* info) {
  static const std::vector<std::unique_ptr<UserScript>> kEmpty;
  return info ? info->content_scripts : kEmpty;
}

// static
bool ContentScriptsInfo::ExtensionHasScriptAtURL(const ContentScriptsInfo* info,
                                                 std::string_view url) {
  if (!info) return false;
  for (const auto& script : info->content_scripts) {
    if (script && script->MatchesURL(url)) return true;
  }
  return false;
}

}  // namespace extensions
