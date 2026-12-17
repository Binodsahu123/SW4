#pragma once
#include <utility>
namespace base {
template <typename T>
class AutoReset {
 public:
  AutoReset(T* scoped_variable, T new_value)
      : scoped_variable_(scoped_variable), original_value_(std::move(*scoped_variable)) {
    *scoped_variable_ = std::move(new_value);
  }
  ~AutoReset() { *scoped_variable_ = std::move(original_value_); }
  AutoReset(const AutoReset&) = delete;
  AutoReset& operator=(const AutoReset&) = delete;
 private:
  T* scoped_variable_;
  T original_value_;
};
}  // namespace base
