#pragma once
#include <algorithm>
#include <set>
#include <vector>

namespace base {
template <typename SetA, typename SetB>
auto STLSetIntersection(const SetA& a, const SetB& b) -> SetA {
  SetA result;
  std::set_intersection(a.begin(), a.end(), b.begin(), b.end(),
                        std::inserter(result, result.end()));
  return result;
}
template <typename SetA, typename SetB>
auto STLSetDifference(const SetA& a, const SetB& b) -> SetA {
  SetA result;
  std::set_difference(a.begin(), a.end(), b.begin(), b.end(),
                      std::inserter(result, result.end()));
  return result;
}
template <typename SetA, typename SetB>
auto STLSetUnion(const SetA& a, const SetB& b) -> SetA {
  SetA result;
  std::set_union(a.begin(), a.end(), b.begin(), b.end(),
                 std::inserter(result, result.end()));
  return result;
}
}  // namespace base
