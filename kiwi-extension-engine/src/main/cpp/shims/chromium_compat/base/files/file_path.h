#pragma once
#include "base/strings/utf_string_conversions.h"
#include <string>
#include <string_view>
#include <vector>

namespace base {

class FilePath {
 public:
  using StringType = std::string;
  using CharType = char;
  static constexpr CharType kSeparators[] = "/";
  static constexpr CharType kCurrentDirectory[] = ".";
  static constexpr CharType kParentDirectory[] = "..";

  FilePath() = default;
  explicit FilePath(std::string_view path) : path_(path) {}

  const StringType& value() const { return path_; }
  std::string AsUTF8Unsafe() const { return path_; }
  std::u16string LossyDisplayName() const { return base::UTF8ToUTF16(path_); }
  bool empty() const { return path_.empty(); }

  std::vector<StringType> GetComponents() const {
    std::vector<StringType> comps;
    if (path_.empty()) return comps;
    size_t i = 0;
    if (path_[0] == '/') {
      comps.push_back("/");
      i = 1;
    }
    while (i < path_.size()) {
      size_t slash = path_.find('/', i);
      if (slash == std::string::npos) {
        if (i < path_.size()) comps.push_back(path_.substr(i));
        break;
      }
      if (slash > i) comps.push_back(path_.substr(i, slash - i));
      i = slash + 1;
    }
    return comps;
  }

  FilePath Append(std::string_view component) const {
    if (path_.empty()) return FilePath(component);
    if (path_.back() == '/') return FilePath(path_ + std::string(component));
    return FilePath(path_ + "/" + std::string(component));
  }
  FilePath Append(const FilePath& component) const { return Append(component.path_); }
  FilePath AppendASCII(std::string_view component) const { return Append(component); }

  bool IsParent(const FilePath& child) const {
    if (path_.empty() || child.path_.size() <= path_.size()) return false;
    if (child.path_.compare(0, path_.size(), path_) != 0) return false;
    if (path_.back() == '/') return true;
    return child.path_[path_.size()] == '/';
  }

  bool operator==(const FilePath& other) const { return path_ == other.path_; }
  bool operator!=(const FilePath& other) const { return path_ != other.path_; }
  bool operator<(const FilePath& other) const { return path_ < other.path_; }

 private:
  StringType path_;
};

}  // namespace base

#define FILE_PATH_LITERAL(x) x
