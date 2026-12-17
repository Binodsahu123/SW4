#pragma once
#include <string>
#include <string_view>
#define FILE_PATH_LITERAL(x) x

namespace base {
class FilePath {
 public:
  using CharType = char;
  using StringType = std::string;
  using StringPieceType = std::string_view;

  FilePath() = default;
  explicit FilePath(std::string path) : path_(std::move(path)) {}
  const std::string& value() const { return path_; }
  bool empty() const { return path_.empty(); }
  FilePath Append(std::string_view component) const {
    if (path_.empty()) return FilePath(std::string(component));
    return FilePath(path_ + "/" + std::string(component));
  }
  bool operator==(const FilePath& other) const { return path_ == other.path_; }
  bool operator<(const FilePath& other) const { return path_ < other.path_; }

 private:
  std::string path_;
};
}  // namespace base
