#pragma once
namespace extensions::mojom {
enum class ExecutionWorld : int {
  kIsolated = 0,
  kMain = 1,
  kMaxValue = kMain,
};
}  // namespace extensions::mojom
