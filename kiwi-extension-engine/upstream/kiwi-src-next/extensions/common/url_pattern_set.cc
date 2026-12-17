// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/url_pattern_set.h"

namespace extensions {

URLPatternSet::URLPatternSet() = default;
URLPatternSet::URLPatternSet(const URLPatternSet& rhs) = default;
URLPatternSet::URLPatternSet(URLPatternSet&& rhs) noexcept = default;
URLPatternSet::URLPatternSet(std::set<URLPattern> patterns)
    : patterns_(std::move(patterns)) {}
URLPatternSet::~URLPatternSet() = default;

URLPatternSet& URLPatternSet::operator=(const URLPatternSet& rhs) = default;
URLPatternSet& URLPatternSet::operator=(URLPatternSet&& rhs) noexcept = default;

bool URLPatternSet::operator==(const URLPatternSet& rhs) const {
  return patterns_ == rhs.patterns_;
}

bool URLPatternSet::AddPattern(const URLPattern& pattern) {
  return patterns_.insert(pattern).second;
}

void URLPatternSet::AddPatterns(const URLPatternSet& set) {
  patterns_.insert(set.patterns_.begin(), set.patterns_.end());
}

void URLPatternSet::ClearPatterns() {
  patterns_.clear();
}

bool URLPatternSet::MatchesURL(std::string_view url) const {
  for (const auto& pattern : patterns_) {
    if (pattern.MatchesURL(url)) return true;
  }
  return false;
}

bool URLPatternSet::MatchesAllURLs() const {
  for (const auto& pattern : patterns_) {
    if (pattern.match_all_urls()) return true;
  }
  return false;
}

std::vector<std::string> URLPatternSet::ToStringVector() const {
  std::vector<std::string> out;
  out.reserve(patterns_.size());
  for (const auto& pattern : patterns_) {
    out.push_back(pattern.GetAsString());
  }
  return out;
}

}  // namespace extensions
