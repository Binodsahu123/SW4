#pragma once
#include <algorithm>
#include <vector>

namespace base {
template <typename ObserverType>
class ObserverList {
 public:
  using Unchecked = ObserverList<ObserverType>;

  class Iterator {
   public:
    explicit Iterator(typename std::vector<ObserverType*>::const_iterator it) : it_(it) {}
    ObserverType& operator*() const { return **it_; }
    Iterator& operator++() { ++it_; return *this; }
    bool operator!=(const Iterator& o) const { return it_ != o.it_; }
   private:
    typename std::vector<ObserverType*>::const_iterator it_;
  };

  void AddObserver(ObserverType* obs) {
    if (obs && std::find(observers_.begin(), observers_.end(), obs) == observers_.end()) {
      observers_.push_back(obs);
    }
  }
  void RemoveObserver(ObserverType* obs) {
    observers_.erase(std::remove(observers_.begin(), observers_.end(), obs), observers_.end());
  }
  bool HasObserver(const ObserverType* obs) const {
    return std::find(observers_.begin(), observers_.end(), obs) != observers_.end();
  }
  void Clear() { observers_.clear(); }
  bool empty() const { return observers_.empty(); }
  Iterator begin() const { return Iterator(observers_.begin()); }
  Iterator end() const { return Iterator(observers_.end()); }
 private:
  std::vector<ObserverType*> observers_;
};
}  // namespace base
