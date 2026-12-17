// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/web_accessible_resources_info.h"

namespace extensions {

namespace {

bool GlobMatches(std::string_view pattern, std::string_view text) {
  if (pattern == "*" || pattern == "**") return true;
  size_t p = 0, s = 0, star_idx = std::string_view::npos, match_idx = 0;
  while (s < text.size()) {
    if (p < pattern.size() && (pattern[p] == '?' || pattern[p] == text[s])) {
      ++p;
      ++s;
    } else if (p < pattern.size() && pattern[p] == '*') {
      star_idx = p++;
      match_idx = s;
    } else if (star_idx != std::string_view::npos) {
      p = star_idx + 1;
      s = ++match_idx;
    } else {
      return false;
    }
  }
  while (p < pattern.size() && pattern[p] == '*') ++p;
  return p == pattern.size();
}

}  // namespace

WebAccessibleResourcesInfo::WebAccessibleResourcesInfo() = default;
WebAccessibleResourcesInfo::~WebAccessibleResourcesInfo() = default;

WebAccessibleResourcesInfo::Entry::Entry() = default;
WebAccessibleResourcesInfo::Entry::Entry(Entry&& other) noexcept = default;
WebAccessibleResourcesInfo::Entry::~Entry() = default;

// static
bool WebAccessibleResourcesInfo::HasWebAccessibleResources(
    const WebAccessibleResourcesInfo* info) {
  return info && !info->web_accessible_resources.empty();
}

// static
bool WebAccessibleResourcesInfo::IsResourceWebAccessible(
    const WebAccessibleResourcesInfo* info,
    int manifest_version,
    std::string_view relative_path,
    std::string_view initiator_url) {
  if (!info || relative_path.empty()) return false;
  while (!relative_path.empty() && relative_path.front() == '/') {
    relative_path.remove_prefix(1);
  }
  for (const auto& entry : info->web_accessible_resources) {
    bool resource_matched = false;
    for (const auto& pat : entry.resources) {
      if (GlobMatches(pat, relative_path)) {
        resource_matched = true;
        break;
      }
    }
    if (!resource_matched) continue;

    if (manifest_version < 3 ||
        (entry.matches.is_empty() && entry.extension_ids.empty() && !entry.allow_all_extensions)) {
      return true;
    }
    if (!initiator_url.empty() && entry.matches.MatchesURL(initiator_url)) {
      return true;
    }
    if (entry.allow_all_extensions && initiator_url.rfind("chrome-extension://", 0) == 0) {
      return true;
    }
  }
  return false;
}

// static
bool WebAccessibleResourcesInfo::ShouldUseDynamicUrl(
    const WebAccessibleResourcesInfo* info,
    std::string_view resource) {
  if (!info) return false;
  for (const auto& entry : info->web_accessible_resources) {
    if (!entry.use_dynamic_url) continue;
    for (const auto& pat : entry.resources) {
      if (GlobMatches(pat, resource)) return true;
    }
  }
  return false;
}

}  // namespace extensions
