#pragma once
namespace base {
template <typename T>
struct DefaultSingletonTraits {};
template <typename T, typename Traits = DefaultSingletonTraits<T>>
class Singleton {
 public:
  static T* get() {
    static T instance;
    return &instance;
  }
};
}  // namespace base
