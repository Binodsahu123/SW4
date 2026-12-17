#pragma once
#include "base/strings/string_piece.h"
#include <initializer_list>
#include <string>

namespace base {
inline std::string StrCat(std::initializer_list<StringPiece> pieces) {
  std::string out;
  size_t total = 0;
  for (auto p : pieces) total += p.size();
  out.reserve(total);
  for (auto p : pieces) out.append(p);
  return out;
}
}  // namespace base
