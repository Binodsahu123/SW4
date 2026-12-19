#pragma once
#include "base/strings/string_piece.h"
#include <string>
#include <cstdint>
#include <cstdio>

namespace crx_file::id_util {
inline bool IdIsValid(base::StringPiece id) {
  if (id.size() != 32) return false;
  for (char c : id) if (c < 'a' || c > 'p') return false;
  return true;
}
inline std::string HashedIdInHex(const std::string& id) {
  // Deterministic 64-char hex digest (FNV-1a folded) for compatibility shim
  std::string out;
  out.reserve(64);
  for (int round = 0; round < 4; ++round) {
    uint64_t h = 14695981039346656037ULL ^ (static_cast<uint64_t>(round) * 0x9e3779b97f4a7c15ULL);
    for (unsigned char c : id) {
      h ^= c;
      h *= 1099511628211ULL;
    }
    char buf[17];
    std::snprintf(buf, sizeof(buf), "%016llx", static_cast<unsigned long long>(h));
    out += buf;
  }
  return out;
}
}  // namespace crx_file::id_util
