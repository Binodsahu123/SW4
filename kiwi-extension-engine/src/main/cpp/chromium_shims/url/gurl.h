#pragma once
#include <string>
#include <string_view>

class GURL {
 public:
  GURL() = default;
  explicit GURL(std::string spec) : spec_(std::move(spec)) {}
  explicit GURL(std::string_view spec) : spec_(spec) {}
  bool is_valid() const { return !spec_.empty(); }
  bool is_empty() const { return spec_.empty(); }
  const std::string& spec() const { return spec_; }
  bool operator==(const GURL& other) const { return spec_ == other.spec_; }
  bool operator<(const GURL& other) const { return spec_ < other.spec_; }

 private:
  std::string spec_;
};
