#pragma once
#include "base/strings/string_piece.h"
#include <charconv>
#include <string>

namespace base {
inline bool StringToInt(StringPiece input, int* output) {
  if (!output || input.empty()) return false;
  auto [ptr, ec] = std::from_chars(input.data(), input.data() + input.size(), *output);
  return ec == std::errc{} && ptr == input.data() + input.size();
}
inline bool StringToUint(StringPiece input, unsigned* output) {
  if (!output || input.empty()) return false;
  auto [ptr, ec] = std::from_chars(input.data(), input.data() + input.size(), *output);
  return ec == std::errc{} && ptr == input.data() + input.size();
}
inline std::string NumberToString(int value) { return std::to_string(value); }
inline std::string NumberToString(size_t value) { return std::to_string(value); }
}  // namespace base
