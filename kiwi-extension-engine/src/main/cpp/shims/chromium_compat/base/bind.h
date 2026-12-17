#pragma once
#include "base/callback.h"
#include <tuple>
namespace base {
template <typename F, typename... BoundArgs>
auto BindRepeating(F&& f, BoundArgs&&... bound_args) {
  return [fn = std::forward<F>(f), tup = std::make_tuple(std::forward<BoundArgs>(bound_args)...)](auto&&... args) {
    return std::apply([&](auto&... b) { return fn(b..., std::forward<decltype(args)>(args)...); }, tup);
  };
}
template <typename F, typename... BoundArgs>
auto BindOnce(F&& f, BoundArgs&&... bound_args) {
  return BindRepeating(std::forward<F>(f), std::forward<BoundArgs>(bound_args)...);
}
}  // namespace base
