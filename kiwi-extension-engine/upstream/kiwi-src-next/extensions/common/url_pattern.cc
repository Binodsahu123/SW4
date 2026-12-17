// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2012 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/url_pattern.h"

#include <algorithm>
#include <cctype>
#include <cstdlib>

const char URLPattern::kAllUrlsPattern[] = "<all_urls>";

namespace {

std::string ToLowerAscii(std::string_view s) {
  std::string out(s);
  std::transform(out.begin(), out.end(), out.begin(),
                 [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
  return out;
}

int SchemeMaskForName(std::string_view scheme) {
  if (scheme == "http") return URLPattern::SCHEME_HTTP;
  if (scheme == "https") return URLPattern::SCHEME_HTTPS;
  if (scheme == "file") return URLPattern::SCHEME_FILE;
  if (scheme == "ftp") return URLPattern::SCHEME_FTP;
  if (scheme == "chrome") return URLPattern::SCHEME_CHROMEUI;
  if (scheme == "chrome-extension") return URLPattern::SCHEME_EXTENSION;
  if (scheme == "filesystem") return URLPattern::SCHEME_FILESYSTEM;
  if (scheme == "ws") return URLPattern::SCHEME_WS;
  if (scheme == "wss") return URLPattern::SCHEME_WSS;
  if (scheme == "data") return URLPattern::SCHEME_DATA;
  return URLPattern::SCHEME_NONE;
}

}  // namespace

URLPattern::URLPattern()
    : valid_schemes_(SCHEME_NONE),
      match_all_urls_(false),
      match_subdomains_(false),
      port_("*") {}

URLPattern::URLPattern(int valid_schemes)
    : valid_schemes_(valid_schemes),
      match_all_urls_(false),
      match_subdomains_(false),
      port_("*") {}

URLPattern::URLPattern(int valid_schemes, std::string_view pattern)
    : valid_schemes_(valid_schemes),
      match_all_urls_(false),
      match_subdomains_(false),
      port_("*") {
  Parse(pattern);
}

URLPattern::URLPattern(const URLPattern& other) = default;
URLPattern::URLPattern(URLPattern&& other) noexcept = default;
URLPattern& URLPattern::operator=(const URLPattern& other) = default;
URLPattern& URLPattern::operator=(URLPattern&& other) noexcept = default;
URLPattern::~URLPattern() = default;

bool URLPattern::operator<(const URLPattern& other) const {
  return GetAsString() < other.GetAsString();
}

bool URLPattern::operator==(const URLPattern& other) const {
  return GetAsString() == other.GetAsString() &&
         valid_schemes_ == other.valid_schemes_;
}

bool URLPattern::operator!=(const URLPattern& other) const {
  return !(*this == other);
}

bool URLPattern::IsValidScheme(std::string_view scheme, int valid_schemes) {
  if (scheme == "*") {
    return (valid_schemes & (SCHEME_HTTP | SCHEME_HTTPS)) != 0;
  }
  const int mask = SchemeMaskForName(scheme);
  return mask != SCHEME_NONE && (valid_schemes & mask) != 0;
}

bool URLPattern::GlobMatches(std::string_view pattern, std::string_view text) {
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

URLPattern::ParseResult URLPattern::Parse(std::string_view pattern) {
  spec_.clear();
  match_all_urls_ = false;
  match_subdomains_ = false;
  scheme_.clear();
  host_.clear();
  port_ = "*";
  path_.clear();

  if (pattern == kAllUrlsPattern) {
    match_all_urls_ = true;
    scheme_ = "*";
    host_ = "*";
    path_ = "/*";
    return ParseResult::kSuccess;
  }

  const size_t scheme_end = pattern.find("://");
  if (scheme_end == std::string_view::npos) {
    return ParseResult::kMissingSchemeSeparator;
  }

  scheme_ = ToLowerAscii(pattern.substr(0, scheme_end));
  if (!IsValidScheme(scheme_, valid_schemes_)) {
    return ParseResult::kInvalidScheme;
  }

  std::string_view rest = pattern.substr(scheme_end + 3);
  const size_t path_start = rest.find('/');
  if (path_start == std::string_view::npos) {
    return ParseResult::kEmptyPath;
  }

  std::string_view host_port = rest.substr(0, path_start);
  path_ = std::string(rest.substr(path_start));

  if (scheme_ != "file") {
    if (host_port.empty()) {
      return ParseResult::kEmptyHost;
    }
    const size_t colon = host_port.rfind(':');
    if (colon != std::string_view::npos && host_port.find(']') == std::string_view::npos) {
      port_ = std::string(host_port.substr(colon + 1));
      host_port = host_port.substr(0, colon);
      if (port_.empty()) return ParseResult::kInvalidPort;
      if (port_ != "*") {
        for (char c : port_) {
          if (!std::isdigit(static_cast<unsigned char>(c))) return ParseResult::kInvalidPort;
        }
        long p = std::strtol(port_.c_str(), nullptr, 10);
        if (p < 0 || p > 65535) return ParseResult::kInvalidPort;
      }
    }

    std::string lower_host = ToLowerAscii(host_port);
    if (lower_host == "*") {
      match_subdomains_ = true;
      host_.clear();
    } else if (lower_host.rfind("*.", 0) == 0) {
      match_subdomains_ = true;
      host_ = lower_host.substr(2);
      if (host_.empty() || host_.find('*') != std::string::npos) {
        return ParseResult::kInvalidHostWildcard;
      }
    } else {
      if (lower_host.find('*') != std::string::npos) {
        return ParseResult::kInvalidHostWildcard;
      }
      host_ = std::move(lower_host);
    }
  } else {
    host_ = std::string(host_port);
  }

  return ParseResult::kSuccess;
}

bool URLPattern::MatchesScheme(std::string_view scheme) const {
  std::string lower = ToLowerAscii(scheme);
  if (!IsValidScheme(lower, valid_schemes_)) return false;
  if (scheme_ == "*") {
    return lower == "http" || lower == "https";
  }
  return scheme_ == lower;
}

bool URLPattern::MatchesHost(std::string_view host) const {
  if (scheme_ == "file") return true;
  std::string lower = ToLowerAscii(host);
  if (match_subdomains_) {
    if (host_.empty()) return true;
    if (lower == host_) return true;
    if (lower.size() > host_.size() + 1 &&
        lower.compare(lower.size() - host_.size() - 1, host_.size() + 1, "." + host_) == 0) {
      return true;
    }
    return false;
  }
  return lower == host_;
}

bool URLPattern::MatchesPort(std::string_view port) const {
  if (port_ == "*") return true;
  return port_ == port;
}

bool URLPattern::MatchesPath(std::string_view path) const {
  return GlobMatches(path_, path);
}

bool URLPattern::MatchesURL(std::string_view url) const {
  const size_t scheme_end = url.find("://");
  if (scheme_end == std::string_view::npos) return false;
  std::string_view url_scheme = url.substr(0, scheme_end);
  if (!MatchesScheme(url_scheme)) return false;

  if (match_all_urls_) return true;

  std::string_view rest = url.substr(scheme_end + 3);
  const size_t slash = rest.find('/');
  std::string_view host_port = (slash == std::string_view::npos) ? rest : rest.substr(0, slash);
  std::string_view url_path = (slash == std::string_view::npos) ? "/" : rest.substr(slash);

  std::string_view url_host = host_port;
  std::string_view url_port = "";
  const size_t colon = host_port.rfind(':');
  if (colon != std::string_view::npos && host_port.find(']') == std::string_view::npos) {
    url_host = host_port.substr(0, colon);
    url_port = host_port.substr(colon + 1);
  }

  return MatchesHost(url_host) && MatchesPort(url_port) && MatchesPath(url_path);
}

const std::string& URLPattern::GetAsString() const {
  if (!spec_.empty()) return spec_;
  if (match_all_urls_) {
    spec_ = kAllUrlsPattern;
    return spec_;
  }
  spec_ = scheme_ + "://";
  if (match_subdomains_) {
    spec_ += host_.empty() ? "*" : ("*." + host_);
  } else {
    spec_ += host_;
  }
  if (port_ != "*") {
    spec_ += ":" + port_;
  }
  spec_ += path_;
  return spec_;
}

const char* URLPattern::GetParseResultString(ParseResult parse_result) {
  switch (parse_result) {
    case ParseResult::kSuccess: return "Success";
    case ParseResult::kMissingSchemeSeparator: return "Missing scheme separator";
    case ParseResult::kInvalidScheme: return "Invalid scheme";
    case ParseResult::kWrongNetworkPathSeparator: return "Wrong network path separator";
    case ParseResult::kEmptyHost: return "Empty host";
    case ParseResult::kInvalidHostWildcard: return "Invalid host wildcard";
    case ParseResult::kInvalidHost: return "Invalid host";
    case ParseResult::kEmptyPath: return "Empty path";
    case ParseResult::kInvalidPort: return "Invalid port";
    default: return "Unknown error";
  }
}
