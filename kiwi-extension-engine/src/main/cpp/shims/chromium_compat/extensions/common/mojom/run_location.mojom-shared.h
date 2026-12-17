#pragma once
namespace extensions::mojom {
enum class RunLocation : int {
  kUndefined = 0,
  kDocumentStart = 1,
  kDocumentEnd = 2,
  kDocumentIdle = 3,
  kRunDeferred = 4,
  kBrowserDriven = 5,
  kMaxValue = kBrowserDriven,
};
}  // namespace extensions::mojom
