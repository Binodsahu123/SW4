// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_CSP_INFO_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_CSP_INFO_H_

#include <string>
#include <string_view>
#include <vector>

namespace extensions {

// Adapted in-place for Android C++17 (using adapted csp_validator.h).
struct CSPInfo {
  explicit CSPInfo(std::string extension_pages_csp);
  ~CSPInfo();

  std::string extension_pages_csp;
  std::string sandbox_csp;
  std::vector<std::string> sandbox_pages;

  static const std::string& GetDefaultExtensionPagesCSP();
  static const std::string& GetDefaultSandboxCSP();
  static const std::string& GetExtensionPagesCSP(const CSPInfo* info);
  static const std::string& GetSandboxContentSecurityPolicy(const CSPInfo* info);
  static const std::string& GetResourceContentSecurityPolicy(
      const CSPInfo* info,
      std::string_view relative_path);
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_CSP_INFO_H_
