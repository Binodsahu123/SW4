#include "kiwi_settings_language_overrides_api.h"

#include <sstream>

namespace swift::extension::apis {

KiwiSettingsLanguageOverridesApi& KiwiSettingsLanguageOverridesApi::GetInstance() {
    static KiwiSettingsLanguageOverridesApi* instance = new KiwiSettingsLanguageOverridesApi();
    return *instance;
}

void KiwiSettingsLanguageOverridesApi::SetPref(const std::string& name, const std::string& valueJson) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_prefs[name] = valueJson;
}

std::string KiwiSettingsLanguageOverridesApi::GetPref(const std::string& name) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_prefs.find(name);
    return it == m_prefs.end() ? "null" : it->second;
}

std::string KiwiSettingsLanguageOverridesApi::GetAllPrefsJson() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& [k, v] : m_prefs) {
        if (!first) oss << ",";
        first = false;
        oss << "{\"key\":\"" << k << "\",\"value\":" << (v.empty() ? "null" : v) << "}";
    }
    oss << "]";
    return oss.str();
}

}  // namespace swift::extension::apis
