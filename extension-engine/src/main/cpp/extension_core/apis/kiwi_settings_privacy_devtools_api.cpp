#include "kiwi_settings_privacy_devtools_api.h"

namespace swift::extension::apis {

KiwiSettingsPrivacyDevtoolsApi& KiwiSettingsPrivacyDevtoolsApi::GetInstance() {
    static KiwiSettingsPrivacyDevtoolsApi* instance = new KiwiSettingsPrivacyDevtoolsApi();
    return *instance;
}

void KiwiSettingsPrivacyDevtoolsApi::SetPreference(const std::string& extensionId, const std::string& key, const std::string& valueJson) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_prefs[extensionId + "|" + key] = valueJson;
}

std::string KiwiSettingsPrivacyDevtoolsApi::GetPreference(const std::string& extensionId, const std::string& key) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_prefs.find(extensionId + "|" + key);
    return it == m_prefs.end() ? "" : it->second;
}

void KiwiSettingsPrivacyDevtoolsApi::ClearPreference(const std::string& extensionId, const std::string& key) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_prefs.erase(extensionId + "|" + key);
}

void KiwiSettingsPrivacyDevtoolsApi::ClearExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    const std::string prefix = extensionId + "|";
    for (auto it = m_prefs.begin(); it != m_prefs.end();) {
        if (it->first.rfind(prefix, 0) == 0) it = m_prefs.erase(it);
        else ++it;
    }
}

}  // namespace swift::extension::apis
