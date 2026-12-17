#pragma once
#include "base/strings/utf_string_conversions.h"
#include <string>
#include <string_view>

namespace base {

class FilePath {
 public:
  using StringType = std::string;
  using CharType = char;
  static constexpr CharType kSeparators[] = "/";

  FilePath() = default;
  explicit FilePath(std::string_view path) : path_(path) {}

  const StringType& value() const { return path_; }
  std::string AsUTF8Unsafe() const { return path_; }
  std::u16string LossyDisplayName() const { return base::UTF8ToUTF16(path_); }
  bool empty() const { return path_.empty(); }

  FilePath Append(std::string_view component) const {
    if (path_.empty()) return FilePath(component);
    if (path_.back() == '/') return FilePath(path_ + std::string(component));
    return FilePath(path_ + "/" + std::string(component));
  }
  FilePath AppendASCII(std::string_view component) const { return Append(component); }

  bool operator==(const FilePath& other) const { return path_ == other.path_; }
  bool operator!=(const FilePath& other) const { return path_ != other.path_; }
  bool operator<(const FilePath& other) const { return path_ < other.path_; }

 private:
  StringType path_;
};

}  // namespace base

#define FILE_PATH_LITERAL(x) x
