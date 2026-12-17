// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_OPTIONS_PAGE_INFO_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_OPTIONS_PAGE_INFO_H_

#include <string>
#include <string_view>

namespace extensions {

// Adapted in-place for Android C++17 (Chromium GURL/base::Value deps removed).
class OptionsPageInfo {
 public:
  OptionsPageInfo(std::string options_page,
                  bool chrome_styles,
                  bool open_in_tab);
  ~OptionsPageInfo();

  static const std::string& GetOptionsPage(const OptionsPageInfo* info);
  static bool HasOptionsPage(const OptionsPageInfo* info);
  static bool ShouldUseChromeStyle(const OptionsPageInfo* info);
  static bool ShouldOpenInTab(const OptionsPageInfo* info);
  static std::string ResolveOptionsPath(std::string_view options_ui_page,
                                        std::string_view legacy_options_page);

 private:
  std::string options_page_;
  bool chrome_styles_;
  bool open_in_tab_;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_OPTIONS_PAGE_INFO_H_
