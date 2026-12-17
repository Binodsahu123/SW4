#pragma once
#include <cstddef>
#include <vector>
namespace base {
template <typename T>
class span {
 public:
  span() = default;
  span(T* data, size_t size) : data_(data), size_(size) {}
  template <size_t N>
  constexpr span(T (&arr)[N]) : data_(arr), size_(N) {}
  template <typename U>
  span(const std::vector<U>& v) : data_(v.data()), size_(v.size()) {}
  T* data() const { return data_; }
  size_t size() const { return size_; }
  bool empty() const { return size_ == 0; }
  T* begin() const { return data_; }
  T* end() const { return data_ + size_; }
  T& operator[](size_t i) const { return data_[i]; }
 private:
  T* data_ = nullptr;
  size_t size_ = 0;
};
}  // namespace base
