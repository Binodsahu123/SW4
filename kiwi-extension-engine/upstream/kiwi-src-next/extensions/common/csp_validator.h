// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_CSP_VALIDATOR_H_
#define EXTENSIONS_COMMON_CSP_VALIDATOR_H_

#include <string>
#include <string_view>

namespace extensions {
namespace csp_validator {

// Checks whether a Content-Security-Policy string is safe for MV3 extension pages
// (disallows 'unsafe-eval', 'unsafe-inline', and remote http: script sources).
bool ContentSecurityPolicyIsLegal(std::string_view policy);
bool ContentSecurityPolicyIsSandboxed(std::string_view policy);
std::string SanitizeContentSecurityPolicy(std::string_view policy,
                                          int manifest_version);

}  // namespace csp_validator
}  // namespace extensions

#endif  // EXTENSIONS_COMMON_CSP_VALIDATOR_H_
