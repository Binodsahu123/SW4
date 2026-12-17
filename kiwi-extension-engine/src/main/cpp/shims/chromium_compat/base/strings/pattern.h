#pragma once
#include "base/strings/string_piece.h"

namespace base {

inline bool MatchPattern(StringPiece str, StringPiece pattern) {
  size_t s = 0, p = 0, star = StringPiece::npos, match = 0;
  while (s < str.size()) {
    if (p < pattern.size() && (pattern[p] == '?' || pattern[p] == str[s])) {
      ++s;
      ++p;
    } else if (p < pattern.size() && pattern[p] == '*') {
      star = p++;
      match = s;
    } else if (star != StringPiece::npos) {
      p = star + 1;
      s = ++match;
    } else {
      return false;
    }
  }
  while (p < pattern.size() && pattern[p] == '*') ++p;
  return p == pattern.size();
}

}  // namespace base
