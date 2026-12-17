#pragma once
#include <algorithm>

namespace base {
template <typename Container, typename Value>
bool Contains(const Container& container, const Value& value) {
  return std::find(container.begin(), container.end(), value) != container.end();
}
}  // namespace base
