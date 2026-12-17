#pragma once
#include "base/strings/string_piece.h"
#include "base/strings/string_util.h"
#include <string>
#include <vector>

namespace base {

enum WhitespaceHandling { KEEP_WHITESPACE, TRIM_WHITESPACE };
enum SplitResult { SPLIT_WANT_ALL, SPLIT_WANT_NONEMPTY };

inline std::vector<std::string> SplitString(StringPiece input,
                                            StringPiece separators,
                                            WhitespaceHandling whitespace,
                                            SplitResult result_type) {
  std::vector<std::string> out;
  size_t pos = 0;
  while (pos <= input.size()) {
    size_t next = input.find_first_of(separators, pos);
    if (next == StringPiece::npos) next = input.size();
    StringPiece tok = input.substr(pos, next - pos);
    std::string s = (whitespace == TRIM_WHITESPACE) ? TrimWhitespaceASCII(tok) : std::string(tok);
    if (result_type == SPLIT_WANT_ALL || !s.empty()) out.push_back(std::move(s));
    if (next == input.size()) break;
    pos = next + 1;
  }
  return out;
}

inline std::vector<StringPiece> SplitStringPiece(StringPiece input,
                                                 StringPiece separators,
                                                 WhitespaceHandling whitespace,
                                                 SplitResult result_type) {
  std::vector<StringPiece> out;
  size_t pos = 0;
  while (pos <= input.size()) {
    size_t next = input.find_first_of(separators, pos);
    if (next == StringPiece::npos) next = input.size();
    StringPiece tok = input.substr(pos, next - pos);
    if (whitespace == TRIM_WHITESPACE) {
      while (!tok.empty() && (tok.front() == ' ' || tok.front() == '\t')) tok.remove_prefix(1);
      while (!tok.empty() && (tok.back() == ' ' || tok.back() == '\t')) tok.remove_suffix(1);
    }
    if (result_type == SPLIT_WANT_ALL || !tok.empty()) out.push_back(tok);
    if (next == input.size()) break;
    pos = next + 1;
  }
  return out;
}

}  // namespace base
