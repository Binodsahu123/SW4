// Copyright (c) 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.
#ifndef EXTENSIONS_COMMON_URL_PATTERN_H_
#define EXTENSIONS_COMMON_URL_PATTERN_H_

#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

// Adapted in-place for Android C++17 (Chromium base/net/GURL dependencies removed).
class URLPattern {
 public:
  enum SchemeMasks {
    SCHEME_NONE = 0,
    SCHEME_HTTP = 1 << 0,
    SCHEME_HTTPS = 1 << 1,
    SCHEME_FILE = 1 << 2,
    SCHEME_FTP = 1 << 3,
    SCHEME_CHROMEUI = 1 << 4,
    SCHEME_EXTENSION = 1 << 5,
    SCHEME_FILESYSTEM = 1 << 6,
    SCHEME_WS = 1 << 7,
    SCHEME_WSS = 1 << 8,
    SCHEME_DATA = 1 << 9,
    SCHEME_UUID_IN_PACKAGE = 1 << 10,
    SCHEME_CHROMESEARCH = 1 << 11,
    SCHEME_ALL = -1,
  };

  enum class ParseResult {
    kSuccess = 0,
    kMissingSchemeSeparator,
    kInvalidScheme,
    kWrongNetworkPathSeparator,
    kEmptyHost,
    kInvalidHostWildcard,
    kInvalidHost,
    kEmptyPath,
    kInvalidPort,
    kNumParseResults,
  };

  static const char kAllUrlsPattern[];

  URLPattern();
  explicit URLPattern(int valid_schemes);
  URLPattern(int valid_schemes, std::string_view pattern);
  URLPattern(const URLPattern& other);
  URLPattern(URLPattern&& other) noexcept;
  URLPattern& operator=(const URLPattern& other);
  URLPattern& operator=(URLPattern&& other) noexcept;
  ~URLPattern();

  bool operator<(const URLPattern& other) const;
  bool operator==(const URLPattern& other) const;
  bool operator!=(const URLPattern& other) const;

  ParseResult Parse(std::string_view pattern);

  int valid_schemes() const { return valid_schemes_; }
  void SetValidSchemes(int valid_schemes) { valid_schemes_ = valid_schemes; }

  const std::string& host() const { return host_; }
  const std::string& scheme() const { return scheme_; }
  const std::string& port() const { return port_; }
  const std::string& path() const { return path_; }
  bool match_all_urls() const { return match_all_urls_; }
  bool match_subdomains() const { return match_subdomains_; }

  bool MatchesURL(std::string_view url) const;
  bool MatchesScheme(std::string_view scheme) const;
  bool MatchesHost(std::string_view host) const;
  bool MatchesPath(std::string_view path) const;
  bool MatchesPort(std::string_view port) const;

  const std::string& GetAsString() const;
  static const char* GetParseResultString(ParseResult parse_result);

 private:
  static bool IsValidScheme(std::string_view scheme, int valid_schemes);
  static bool GlobMatches(std::string_view pattern, std::string_view text);

  int valid_schemes_;
  bool match_all_urls_;
  std::string scheme_;
  std::string host_;
  bool match_subdomains_;
  std::string port_;
  std::string path_;
  mutable std::string spec_;
};

#endif  // EXTENSIONS_COMMON_URL_PATTERN_H_
