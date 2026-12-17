#pragma once
#include <memory>
namespace base {
template <typename T>
class RefCountedThreadSafe {
 public:
  void AddRef() const {}
  void Release() const {}
};
}  // namespace base
template <typename T>
using scoped_refptr = std::shared_ptr<T>;
