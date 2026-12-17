#pragma once
#include "base/strings/string_piece.h"
#include "url/url_constants.h"
#include <string>

namespace url {
struct Component {
  Component() = default;
  Component(int b, int l) : begin(b), len(l) {}
  int begin = 0;
  int len = -1;
};

inline bool IsStandard(const char* spec, const Component& comp) {
  if (!spec || comp.len <= 0) return false;
  base::StringPiece s(spec + comp.begin, static_cast<size_t>(comp.len));
  return s == "http" || s == "https" || s == "ftp" || s == "ws" || s == "wss" ||
         s == "chrome" || s == "chrome-extension" || s == "file" || s == "filesystem";
}

inline int DefaultPortForScheme(const char* scheme, int len) {
  if (!scheme || len <= 0) return -1;
  base::StringPiece s(scheme, static_cast<size_t>(len));
  if (s == "http" || s == "ws") return 80;
  if (s == "https" || s == "wss") return 443;
  if (s == "ftp") return 21;
  return -1;
}

struct CanonHostInfo {
  enum Family { NEUTRAL = 0, BROKEN = 1, IPV4 = 2, IPV6 = 3 };
  Family family = NEUTRAL;
  bool IsIPAddress() const { return family == IPV4 || family == IPV6; }
};

inline constexpr int PORT_UNSPECIFIED = -1;
}  // namespace url
