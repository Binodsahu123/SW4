#pragma once
#include "base/strings/string_piece.h"
#include <algorithm>
#include <cctype>
#include <initializer_list>
#include <string>
#include <vector>

namespace base {

enum class CompareCase { SENSITIVE, INSENSITIVE_ASCII };

inline char ToLowerASCII(char c) {
  return (c >= 'A' && c <= 'Z') ? static_cast<char>(c - 'A' + 'a') : c;
}
inline char ToUpperASCII(char c) {
  return (c >= 'a' && c <= 'z') ? static_cast<char>(c - 'a' + 'A') : c;
}

inline std::string ToLowerASCII(StringPiece str) {
  std::string out(str);
  for (char& c : out) c = ToLowerASCII(c);
  return out;
}

inline bool EqualsCaseInsensitiveASCII(StringPiece a, StringPiece b) {
  if (a.size() != b.size()) return false;
  for (size_t i = 0; i < a.size(); ++i) {
    if (ToLowerASCII(a[i]) != ToLowerASCII(b[i])) return false;
  }
  return true;
}

inline int CompareCaseInsensitiveASCII(StringPiece a, StringPiece b) {
  size_t n = std::min(a.size(), b.size());
  for (size_t i = 0; i < n; ++i) {
    char ca = ToLowerASCII(a[i]);
    char cb = ToLowerASCII(b[i]);
    if (ca != cb) return ca < cb ? -1 : 1;
  }
  if (a.size() == b.size()) return 0;
  return a.size() < b.size() ? -1 : 1;
}

template <typename Char>
inline bool IsAsciiUpper(Char c) {
  return c >= 'A' && c <= 'Z';
}

template <typename Char>
inline bool IsAsciiLower(Char c) {
  return c >= 'a' && c <= 'z';
}

inline bool StartsWith(StringPiece str, StringPiece search_for, CompareCase case_sensitivity = CompareCase::SENSITIVE) {
  if (search_for.size() > str.size()) return false;
  StringPiece prefix = str.substr(0, search_for.size());
  return case_sensitivity == CompareCase::SENSITIVE
      ? prefix == search_for
      : EqualsCaseInsensitiveASCII(prefix, search_for);
}

inline bool StartsWith(StringPiece16 str, StringPiece16 search_for, CompareCase case_sensitivity = CompareCase::SENSITIVE) {
  if (search_for.size() > str.size()) return false;
  StringPiece16 prefix = str.substr(0, search_for.size());
  if (case_sensitivity == CompareCase::SENSITIVE) return prefix == search_for;
  for (size_t i = 0; i < prefix.size(); ++i) {
    char16_t a = prefix[i], b = search_for[i];
    if (a >= 'A' && a <= 'Z') a = static_cast<char16_t>(a - 'A' + 'a');
    if (b >= 'A' && b <= 'Z') b = static_cast<char16_t>(b - 'A' + 'a');
    if (a != b) return false;
  }
  return true;
}

inline bool EndsWith(StringPiece str, StringPiece search_for, CompareCase case_sensitivity = CompareCase::SENSITIVE) {
  if (search_for.size() > str.size()) return false;
  StringPiece suffix = str.substr(str.size() - search_for.size());
  return case_sensitivity == CompareCase::SENSITIVE
      ? suffix == search_for
      : EqualsCaseInsensitiveASCII(suffix, search_for);
}

inline bool IsAsciiAlpha(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }
inline bool IsAsciiDigit(char c) { return c >= '0' && c <= '9'; }
inline bool IsAsciiPrintable(char c) { return c >= 0x20 && c <= 0x7E; }
inline bool IsHexDigit(char c) {
  return IsAsciiDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
}

inline std::string TrimWhitespaceASCII(StringPiece input, int /*positions*/ = 3) {
  size_t start = 0;
  while (start < input.size() && (input[start] == ' ' || input[start] == '\t' || input[start] == '\r' || input[start] == '\n')) ++start;
  size_t end = input.size();
  while (end > start && (input[end - 1] == ' ' || input[end - 1] == '\t' || input[end - 1] == '\r' || input[end - 1] == '\n')) --end;
  return std::string(input.substr(start, end - start));
}

inline std::string JoinString(const std::vector<std::string>& parts, StringPiece sep) {
  std::string out;
  for (size_t i = 0; i < parts.size(); ++i) {
    if (i > 0) out.append(sep);
    out.append(parts[i]);
  }
  return out;
}

inline std::string JoinString(const std::vector<StringPiece>& parts, StringPiece sep) {
  std::string out;
  for (size_t i = 0; i < parts.size(); ++i) {
    if (i > 0) out.append(sep);
    out.append(parts[i]);
  }
  return out;
}

inline std::string ReplaceStringPlaceholders(StringPiece format_string,
                                             const std::vector<std::string>& subst,
                                             std::vector<size_t>* offsets) {
  std::string out;
  for (size_t i = 0; i < format_string.size(); ++i) {
    if (format_string[i] == '$' && i + 1 < format_string.size()) {
      char next = format_string[i + 1];
      if (next >= '1' && next <= '9') {
        size_t idx = static_cast<size_t>(next - '1');
        if (offsets) offsets->push_back(out.size());
        if (idx < subst.size()) out.append(subst[idx]);
        ++i;
        continue;
      } else if (next == '$') {
        out.push_back('$');
        ++i;
        continue;
      }
    }
    out.push_back(format_string[i]);
  }
  return out;
}

inline bool IsStringUTF8(StringPiece /*str*/) { return true; }
inline bool IsStringASCII(StringPiece str) {
  for (unsigned char c : str) if (c > 0x7F) return false;
  return true;
}

inline void ReplaceSubstringsAfterOffset(std::string* str,
                                         size_t start_offset,
                                         StringPiece find_this,
                                         StringPiece replace_with) {
  if (!str || find_this.empty() || start_offset >= str->size()) return;
  size_t pos = start_offset;
  while ((pos = str->find(find_this, pos)) != std::string::npos) {
    str->replace(pos, find_this.size(), replace_with);
    pos += replace_with.size();
  }
}

inline const std::string& EmptyString() {
  static const std::string kEmpty;
  return kEmpty;
}

enum TrimPositions { TRIM_NONE = 0, TRIM_LEADING = 1 << 0, TRIM_TRAILING = 1 << 1, TRIM_ALL = TRIM_LEADING | TRIM_TRAILING };

inline TrimPositions TrimWhitespaceASCII(StringPiece input,
                                         TrimPositions positions,
                                         std::string* output) {
  size_t start = 0;
  size_t end = input.size();
  auto is_ws = [](unsigned char c) { return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f' || c == '\v'; };
  if (positions & TRIM_LEADING) {
    while (start < end && is_ws(static_cast<unsigned char>(input[start]))) ++start;
  }
  if (positions & TRIM_TRAILING) {
    while (end > start && is_ws(static_cast<unsigned char>(input[end - 1]))) --end;
  }
  if (output) output->assign(input.data() + start, end - start);
  return positions;
}

}  // namespace base
