#pragma once
namespace base {
class ThreadChecker {
 public:
  bool CalledOnValidThread() const { return true; }
  void DetachFromThread() {}
};
}  // namespace base
#define DCHECK_CALLED_ON_VALID_THREAD(name) (void)(name)
#define THREAD_CHECKER(name) ::base::ThreadChecker name
