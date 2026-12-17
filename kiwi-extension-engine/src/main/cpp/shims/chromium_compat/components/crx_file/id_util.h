#pragma once
#include "base/strings/string_piece.h"
#include <string>

namespace crx_file::id_util {
inline bool IdIsValid(base::StringPiece id) {
  if (id.size() != 32) return false;
  for (char c : id) if (c < 'a' || c > 'p') return false;
  return true;
}
}  // namespace crx_file::id_util
