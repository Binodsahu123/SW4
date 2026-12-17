#pragma once
#include <functional>
namespace base {
template <typename Sig>
class RepeatingCallback;

template <typename R, typename... Args>
class RepeatingCallback<R(Args...)> {
 public:
  RepeatingCallback() = default;
  template <typename F>
  RepeatingCallback(F&& f) : fn_(std::forward<F>(f)) {}
  R Run(Args... args) const { return fn_(std::forward<Args>(args)...); }
  explicit operator bool() const { return static_cast<bool>(fn_); }
 private:
  std::function<R(Args...)> fn_;
};

template <typename Sig>
using OnceCallback = RepeatingCallback<Sig>;
}  // namespace base
