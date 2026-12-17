#pragma once
#include <atomic>
namespace base {
class AtomicSequenceNumber {
 public:
  int GetNext() { return seq_.fetch_add(1, std::memory_order_relaxed); }
 private:
  std::atomic<int> seq_{0};
};
}  // namespace base
