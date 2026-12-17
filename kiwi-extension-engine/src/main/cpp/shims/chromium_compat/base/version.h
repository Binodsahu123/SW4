#pragma once
#include "base/strings/string_piece.h"
#include "base/strings/string_number_conversions.h"
#include <string>
#include <vector>

namespace base {
class Version {
 public:
  Version() = default;
  explicit Version(StringPiece version_str) {
    size_t pos = 0;
    while (pos < version_str.size()) {
      size_t dot = version_str.find('.', pos);
      if (dot == StringPiece::npos) dot = version_str.size();
      uint32_t num = 0;
      if (!StringToUint(version_str.substr(pos, dot - pos), &num)) {
        components_.clear();
        return;
      }
      components_.push_back(num);
      if (dot == version_str.size()) break;
      pos = dot + 1;
    }
  }
  explicit Version(std::vector<uint32_t> components) : components_(std::move(components)) {}
  bool IsValid() const { return !components_.empty(); }
  const std::vector<uint32_t>& components() const { return components_; }
  std::string GetString() const {
    std::string out;
    for (size_t i = 0; i < components_.size(); ++i) {
      if (i > 0) out.push_back('.');
      out += std::to_string(components_[i]);
    }
    return out;
  }
  int CompareTo(const Version& other) const {
    size_t n = std::max(components_.size(), other.components_.size());
    for (size_t i = 0; i < n; ++i) {
      uint32_t a = i < components_.size() ? components_[i] : 0;
      uint32_t b = i < other.components_.size() ? other.components_[i] : 0;
      if (a != b) return a < b ? -1 : 1;
    }
    return 0;
  }
  bool operator==(const Version& o) const { return CompareTo(o) == 0; }
  bool operator!=(const Version& o) const { return CompareTo(o) != 0; }
  bool operator<(const Version& o) const { return CompareTo(o) < 0; }
 private:
  std::vector<uint32_t> components_;
};
}  // namespace base
