#pragma once
#include "base/feature_list.h"
namespace extensions_features {
inline constexpr base::Feature kAllowWasmInMV3 = {"AllowWasmInMV3", base::FEATURE_ENABLED_BY_DEFAULT};
inline constexpr base::Feature kExtensionManifestV2DeprecationWarning = {"ExtensionManifestV2DeprecationWarning", base::FEATURE_DISABLED_BY_DEFAULT};
inline constexpr base::Feature kContentScriptsMatchOriginAsFallback = {"ContentScriptsMatchOriginAsFallback", base::FEATURE_ENABLED_BY_DEFAULT};
}  // namespace extensions_features
