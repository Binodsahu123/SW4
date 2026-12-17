// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/user_script.h"

#include <atomic>

namespace extensions {

namespace {
std::atomic<uint64_t> g_next_script_id{1};
}  // namespace

const char UserScript::kFileExtension[] = ".user.js";
const char UserScript::kGeneratedIDPrefix = '_';

UserScript::File::File(const std::string& extension_root,
                       const std::string& relative_path,
                       const std::string& url)
    : extension_root_(extension_root),
      relative_path_(relative_path),
      url_(url) {}

UserScript::File::File() = default;
UserScript::File::File(const File& other) = default;
UserScript::File::~File() = default;

UserScript::UserScript() = default;
UserScript::~UserScript() = default;

// static
std::string UserScript::GenerateUserScriptID() {
  return std::string(1, kGeneratedIDPrefix) +
         std::to_string(g_next_script_id.fetch_add(1, std::memory_order_relaxed));
}

// static
bool UserScript::IsURLUserScript(std::string_view url, std::string_view mime_type) {
  const std::string_view ext(kFileExtension);
  const bool ends_with_ext = url.size() >= ext.size() &&
                             url.compare(url.size() - ext.size(), ext.size(), ext) == 0;
  return ends_with_ext && mime_type != "text/html";
}

// static
int UserScript::ValidUserScriptSchemes(bool can_execute_script_everywhere) {
  if (can_execute_script_everywhere) return URLPattern::SCHEME_ALL;
  return URLPattern::SCHEME_HTTP | URLPattern::SCHEME_HTTPS | URLPattern::SCHEME_FILE;
}

// static
bool UserScript::IsIDGenerated(std::string_view id) {
  return !id.empty() && id.front() == kGeneratedIDPrefix;
}

bool UserScript::MatchesURL(std::string_view url) const {
  if (!url_patterns_.MatchesURL(url)) return false;
  if (exclude_url_patterns_.MatchesURL(url)) return false;
  return true;
}

}  // namespace extensions
