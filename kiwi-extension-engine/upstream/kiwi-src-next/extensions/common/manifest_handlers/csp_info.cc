// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/csp_info.h"
#include "extensions/common/csp_validator.h"

namespace extensions {

CSPInfo::CSPInfo(std::string extension_pages_csp)
    : extension_pages_csp(std::move(extension_pages_csp)),
      sandbox_csp(GetDefaultSandboxCSP()) {}

CSPInfo::~CSPInfo() = default;

// static
const std::string& CSPInfo::GetDefaultExtensionPagesCSP() {
  static const std::string kDefault = "script-src 'self'; object-src 'self';";
  return kDefault;
}

// static
const std::string& CSPInfo::GetDefaultSandboxCSP() {
  static const std::string kDefaultSandbox =
      "sandbox allow-scripts allow-forms allow-popups allow-modals; "
      "script-src 'self' 'unsafe-inline' 'unsafe-eval'; child-src 'self';";
  return kDefaultSandbox;
}

// static
const std::string& CSPInfo::GetExtensionPagesCSP(const CSPInfo* info) {
  if (!info || info->extension_pages_csp.empty()) {
    return GetDefaultExtensionPagesCSP();
  }
  return info->extension_pages_csp;
}

// static
const std::string& CSPInfo::GetSandboxContentSecurityPolicy(const CSPInfo* info) {
  if (!info || info->sandbox_csp.empty()) {
    return GetDefaultSandboxCSP();
  }
  return info->sandbox_csp;
}

// static
const std::string& CSPInfo::GetResourceContentSecurityPolicy(
    const CSPInfo* info,
    std::string_view relative_path) {
  if (info) {
    while (!relative_path.empty() && relative_path.front() == '/') {
      relative_path.remove_prefix(1);
    }
    for (const auto& page : info->sandbox_pages) {
      if (page == relative_path) {
        return GetSandboxContentSecurityPolicy(info);
      }
    }
  }
  return GetExtensionPagesCSP(info);
}

}  // namespace extensions
