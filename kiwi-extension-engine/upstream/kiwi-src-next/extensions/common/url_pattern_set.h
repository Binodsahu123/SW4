// Copyright (c) 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_URL_PATTERN_SET_H_
#define EXTENSIONS_COMMON_URL_PATTERN_SET_H_

#include <set>
#include <string>
#include <string_view>
#include <vector>

#include "extensions/common/url_pattern.h"

namespace extensions {

// Adapted in-place for Android C++17 (base/values & GURL dependencies removed).
class URLPatternSet {
 public:
  using const_iterator = std::set<URLPattern>::const_iterator;
  using iterator = std::set<URLPattern>::iterator;

  URLPatternSet();
  URLPatternSet(const URLPatternSet& rhs);
  URLPatternSet(URLPatternSet&& rhs) noexcept;
  explicit URLPatternSet(std::set<URLPattern> patterns);
  ~URLPatternSet();

  URLPatternSet& operator=(const URLPatternSet& rhs);
  URLPatternSet& operator=(URLPatternSet&& rhs) noexcept;
  bool operator==(const URLPatternSet& rhs) const;

  bool is_empty() const { return patterns_.empty(); }
  size_t size() const { return patterns_.size(); }
  const std::set<URLPattern>& patterns() const { return patterns_; }
  const_iterator begin() const { return patterns_.begin(); }
  const_iterator end() const { return patterns_.end(); }

  bool AddPattern(const URLPattern& pattern);
  void AddPatterns(const URLPatternSet& set);
  void ClearPatterns();

  bool MatchesURL(std::string_view url) const;
  bool MatchesAllURLs() const;
  std::vector<std::string> ToStringVector() const;

 private:
  std::set<URLPattern> patterns_;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_URL_PATTERN_SET_H_
