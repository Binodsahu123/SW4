#pragma once
#include <string>
namespace l10n_util {
inline std::u16string GetStringUTF16(int /*message_id*/) { return u"Extension error"; }
inline std::string GetStringUTF8(int /*message_id*/) { return "Extension error"; }
inline std::string GetStringFUTF8(int /*message_id*/, const std::u16string& a) {
  std::string out;
  for (char16_t c : a) if (c < 0x80) out.push_back(static_cast<char>(c));
  return out;
}
inline std::u16string GetStringFUTF16(int /*message_id*/, const std::u16string& a) { return a; }
inline std::u16string GetStringFUTF16(int /*message_id*/, const std::u16string& a, const std::u16string& b) {
  return a + u": " + b;
}
inline bool IsValidLocaleSyntax(const std::string& locale) {
  return !locale.empty() && locale.size() <= 35;
}
}  // namespace l10n_util
