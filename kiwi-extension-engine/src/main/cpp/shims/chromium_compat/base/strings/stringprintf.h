#pragma once
#include <cstdarg>
#include <cstdio>
#include <string>
#include <vector>

namespace base {
inline std::string StringPrintf(const char* format, ...) {
  va_list args;
  va_start(args, format);
  va_list args_copy;
  va_copy(args_copy, args);
  int len = std::vsnprintf(nullptr, 0, format, args);
  va_end(args);
  if (len <= 0) {
    va_end(args_copy);
    return "";
  }
  std::string out(static_cast<size_t>(len) + 1, '\0');
  std::vsnprintf(out.data(), out.size(), format, args_copy);
  va_end(args_copy);
  out.resize(static_cast<size_t>(len));
  return out;
}
}  // namespace base
