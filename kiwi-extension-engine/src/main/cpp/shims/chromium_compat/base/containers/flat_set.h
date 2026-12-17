#pragma once
#include <set>
#include <vector>
namespace base {
template <typename Key, typename Compare = std::less<Key>>
class flat_set : public std::set<Key, Compare> {
 public:
  using std::set<Key, Compare>::set;
  flat_set() = default;
  explicit flat_set(const std::vector<Key>& v) : std::set<Key, Compare>(v.begin(), v.end()) {}
  explicit flat_set(std::vector<Key>&& v) : std::set<Key, Compare>(std::make_move_iterator(v.begin()), std::make_move_iterator(v.end())) {}
};
}  // namespace base
