#pragma once
#include "base/strings/string_piece.h"
#include <string>

namespace base {
class StringTokenizer {
 public:
  enum { RETURN_DELIMS = 1 << 0 };
  StringTokenizer(StringPiece input, StringPiece delims)
      : input_(input), delims_(delims), pos_(0) {}
  void set_options(int options) { options_ = options; }
  bool GetNext() {
    token_is_delim_ = false;
    if (pos_ >= input_.size()) return false;
    if (delims_.find(input_[pos_]) != StringPiece::npos) {
      if (options_ & RETURN_DELIMS) {
        token_ = input_.substr(pos_, 1);
        token_is_delim_ = true;
        ++pos_;
        return true;
      }
      while (pos_ < input_.size() && delims_.find(input_[pos_]) != StringPiece::npos) ++pos_;
      if (pos_ >= input_.size()) return false;
    }
    size_t start = pos_;
    while (pos_ < input_.size() && delims_.find(input_[pos_]) == StringPiece::npos) ++pos_;
    token_ = input_.substr(start, pos_ - start);
    return true;
  }
  bool token_is_delim() const { return token_is_delim_; }
  StringPiece token_piece() const { return token_; }
  std::string token() const { return std::string(token_); }
 private:
  StringPiece input_;
  StringPiece delims_;
  size_t pos_;
  int options_ = 0;
  bool token_is_delim_ = false;
  StringPiece token_;
};
}  // namespace base
