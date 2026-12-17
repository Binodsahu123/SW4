// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/options_page_info.h"

namespace extensions {

OptionsPageInfo::OptionsPageInfo(std::string options_page,
                                 bool chrome_styles,
                                 bool open_in_tab)
    : options_page_(std::move(options_page)),
      chrome_styles_(chrome_styles),
      open_in_tab_(open_in_tab) {}

OptionsPageInfo::~OptionsPageInfo() = default;

// static
const std::string& OptionsPageInfo::GetOptionsPage(const OptionsPageInfo* info) {
  static const std::string kEmpty;
  return info ? info->options_page_ : kEmpty;
}

// static
bool OptionsPageInfo::HasOptionsPage(const OptionsPageInfo* info) {
  return info && !info->options_page_.empty();
}

// static
bool OptionsPageInfo::ShouldUseChromeStyle(const OptionsPageInfo* info) {
  return info ? info->chrome_styles_ : false;
}

// static
bool OptionsPageInfo::ShouldOpenInTab(const OptionsPageInfo* info) {
  return info ? info->open_in_tab_ : false;
}

// static
std::string OptionsPageInfo::ResolveOptionsPath(std::string_view options_ui_page,
                                                std::string_view legacy_options_page) {
  if (!options_ui_page.empty()) return std::string(options_ui_page);
  return std::string(legacy_options_page);
}

}  // namespace extensions
