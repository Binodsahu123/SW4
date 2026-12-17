#pragma once
#include <utility>
namespace base {
template <typename T>
class NoDestructor {
 public:
  template <typename... Args>
  explicit NoDestructor(Args&&... args) : val_(std::forward<Args>(args)...) {}
  T* get() { return &val_; }
  const T* get() const { return &val_; }
  T& operator*() { return val_; }
  const T& operator*() const { return val_; }
  T* operator->() { return &val_; }
  const T* operator->() const { return &val_; }
 private:
  T val_;
};
}  // namespace base
