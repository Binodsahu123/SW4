#pragma once
#include "third_party/abseil-cpp/absl/types/optional.h"
namespace extensions::mojom {
enum class ManifestLocation {
  kInvalidLocation = 0,
  kInternal,
  kExternalPref,
  kExternalRegistry,
  kUnpacked,
  kComponent,
  kExternalPrefDownload,
  kExternalPolicy,
  kExternalPolicyDownload,
  kCommandLine,
  kExternalComponent,
  kMaxValue = kExternalComponent,
};
}  // namespace extensions::mojom
