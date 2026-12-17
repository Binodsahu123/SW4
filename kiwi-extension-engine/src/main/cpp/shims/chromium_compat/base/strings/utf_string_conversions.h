#pragma once
#include "base/strings/string_piece.h"
#include <string>

namespace base {
inline std::string UTF16ToUTF8(StringPiece16 utf16) {
  std::string out;
  out.reserve(utf16.size());
  for (char16_t ch : utf16) {
    if (ch < 0x80) out.push_back(static_cast<char>(ch));
    else if (ch < 0x800) {
      out.push_back(static_cast<char>(0xC0 | (ch >> 6)));
      out.push_back(static_cast<char>(0x80 | (ch & 0x3F)));
    } else {
      out.push_back(static_cast<char>(0xE0 | (ch >> 12)));
      out.push_back(static_cast<char>(0x80 | ((ch >> 6) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | (ch & 0x3F)));
    }
  }
  return out;
}

inline std::u16string UTF8ToUTF16(StringPiece utf8) {
  std::u16string out;
  out.reserve(utf8.size());
  for (unsigned char c : utf8) out.push_back(static_cast<char16_t>(c));
  return out;
}

inline std::u16string ASCIIToUTF16(StringPiece ascii) { return UTF8ToUTF16(ascii); }
inline std::string UTF16ToASCII(StringPiece16 utf16) { return UTF16ToUTF8(utf16); }
}  // namespace base
