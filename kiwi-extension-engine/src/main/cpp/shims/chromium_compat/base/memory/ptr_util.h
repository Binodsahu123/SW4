#pragma once
#include <memory>
namespace base {
template <typename T>
std::unique_ptr<T> WrapUnique(T* ptr) {
  return std::unique_ptr<T>(ptr);
}
}  // namespace base
