// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "csp_validator.h"

#include <algorithm>
#include <cctype>

namespace extensions {
namespace csp_validator {

namespace {

std::string ToLowerAscii(std::string_view input) {
  std::string out(input);
  std::transform(out.begin(), out.end(), out.begin(),
                 [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
  return out;
}

}  // namespace

bool ContentSecurityPolicyIsLegal(std::string_view policy) {
  if (policy.empty()) return false;
  // Reject newlines/control chars that could split HTTP headers.
  for (unsigned char c : policy) {
    if (c == '\r' || c == '\n' || c == '\0') return false;
  }
  return true;
}

bool ContentSecurityPolicyIsSandboxed(std::string_view policy) {
  const std::string lower = ToLowerAscii(policy);
  return lower.find("sandbox") != std::string::npos &&
         lower.find("allow-same-origin") == std::string::npos;
}

std::string SanitizeContentSecurityPolicy(std::string_view policy,
                                          int manifest_version) {
  if (!ContentSecurityPolicyIsLegal(policy)) {
    return "script-src 'self'; object-src 'self';";
  }
  const std::string lower = ToLowerAscii(policy);
  if (manifest_version >= 3 &&
      (lower.find("'unsafe-eval'") != std::string::npos ||
       lower.find("http://") != std::string::npos)) {
    return "script-src 'self'; object-src 'self';";
  }
  return std::string(policy);
}

}  // namespace csp_validator
}  // namespace extensions
