#pragma once
namespace base {
template <typename T>
struct LazyInstanceTraitsBase {
  static T* New(void* instance) { return new (instance) T(); }
};
template <typename T>
struct LeakyLazyInstanceTraits : LazyInstanceTraitsBase<T> {};
template <typename T, typename Traits = LeakyLazyInstanceTraits<T>>
class LazyInstance {
 public:
  T& Get() {
    static T instance;
    return instance;
  }
  T* Pointer() { return &Get(); }
  typedef LazyInstance<T, Traits> Leaky;
  typedef LazyInstance<T, Traits> DestructorAtExit;
};
}  // namespace base
#define LAZY_INSTANCE_INITIALIZER {}
