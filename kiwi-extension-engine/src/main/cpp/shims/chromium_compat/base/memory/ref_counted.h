#pragma once
#include <atomic>
#include <memory>
#include <utility>

namespace base {

template <typename T>
class RefCountedThreadSafe {
 public:
  void AddRef() const { ref_count_.fetch_add(1, std::memory_order_relaxed); }
  void Release() const {
    if (ref_count_.fetch_sub(1, std::memory_order_acq_rel) == 1) {
      delete static_cast<const T*>(this);
    }
  }
 protected:
  virtual ~RefCountedThreadSafe() = default;
 private:
  mutable std::atomic<int> ref_count_{0};
};

template <typename T>
using RefCounted = RefCountedThreadSafe<T>;

}  // namespace base

template <typename T>
class scoped_refptr {
 public:
  scoped_refptr() = default;
  scoped_refptr(std::nullptr_t) : ptr_(nullptr) {}
  scoped_refptr(T* p) : ptr_(p) { if (ptr_) ptr_->AddRef(); }
  scoped_refptr(const scoped_refptr& r) : ptr_(r.ptr_) { if (ptr_) ptr_->AddRef(); }
  template <typename U>
  scoped_refptr(const scoped_refptr<U>& r) : ptr_(r.get()) { if (ptr_) ptr_->AddRef(); }
  scoped_refptr(scoped_refptr&& r) noexcept : ptr_(r.ptr_) { r.ptr_ = nullptr; }
  template <typename U>
  scoped_refptr(scoped_refptr<U>&& r) noexcept : ptr_(r.release()) {}
  ~scoped_refptr() { if (ptr_) ptr_->Release(); }

  scoped_refptr& operator=(std::nullptr_t) { reset(); return *this; }
  scoped_refptr& operator=(T* p) {
    if (p) p->AddRef();
    if (ptr_) ptr_->Release();
    ptr_ = p;
    return *this;
  }
  scoped_refptr& operator=(const scoped_refptr& r) { return *this = r.ptr_; }
  scoped_refptr& operator=(scoped_refptr&& r) noexcept {
    if (this != &r) {
      if (ptr_) ptr_->Release();
      ptr_ = r.ptr_;
      r.ptr_ = nullptr;
    }
    return *this;
  }

  T* get() const { return ptr_; }
  T& operator*() const { return *ptr_; }
  T* operator->() const { return ptr_; }
  explicit operator bool() const { return ptr_ != nullptr; }
  T* release() { T* p = ptr_; ptr_ = nullptr; return p; }
  void reset() { if (ptr_) ptr_->Release(); ptr_ = nullptr; }
  bool operator==(const scoped_refptr& o) const { return ptr_ == o.ptr_; }
  bool operator!=(const scoped_refptr& o) const { return ptr_ != o.ptr_; }
  bool operator==(std::nullptr_t) const { return ptr_ == nullptr; }
  bool operator!=(std::nullptr_t) const { return ptr_ != nullptr; }

 private:
  T* ptr_ = nullptr;
};

namespace base {
template <typename T, typename... Args>
scoped_refptr<T> MakeRefCounted(Args&&... args) {
  return scoped_refptr<T>(new T(std::forward<Args>(args)...));
}
template <typename T>
scoped_refptr<T> WrapRefCounted(T* t) { return scoped_refptr<T>(t); }
}  // namespace base
