#pragma once
namespace base {
struct Feature {
  const char* name;
  int default_state;
};
enum FeatureState {
  FEATURE_DISABLED_BY_DEFAULT = 0,
  FEATURE_ENABLED_BY_DEFAULT = 1,
};
class FeatureList {
 public:
  static bool IsEnabled(const Feature& f) { return f.default_state == FEATURE_ENABLED_BY_DEFAULT; }
};
}  // namespace base
#define BASE_FEATURE(feature, name, default_state) \
  const base::Feature feature = { name, default_state }
