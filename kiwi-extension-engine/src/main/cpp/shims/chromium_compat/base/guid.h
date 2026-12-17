#pragma once
#include "base/strings/string_piece.h"
#include <string>
#include <random>
#include <cstdio>

namespace base {
class GUID {
 public:
  GUID() = default;
  static GUID GenerateRandomV4() {
    std::random_device rd;
    uint32_t a = rd(), b = rd(), c = rd(), d = rd();
    char buf[40];
    std::snprintf(buf, sizeof(buf), "%08x-%04x-4%03x-%04x-%04x%08x",
                  a, (b >> 16) & 0xFFFF, b & 0x0FFF,
                  0x8000 | ((c >> 16) & 0x3FFF), c & 0xFFFF, d);
    GUID g;
    g.lowercase_ = buf;
    return g;
  }
  static GUID ParseCaseInsensitive(StringPiece input) {
    GUID g;
    g.lowercase_ = std::string(input);
    return g;
  }
  bool is_valid() const { return !lowercase_.empty(); }
  const std::string& AsLowercaseString() const { return lowercase_; }
  bool operator==(const GUID& o) const { return lowercase_ == o.lowercase_; }
  bool operator!=(const GUID& o) const { return lowercase_ != o.lowercase_; }
 private:
  std::string lowercase_;
};
}  // namespace base
