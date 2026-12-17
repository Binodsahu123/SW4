#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SETTINGS_LANGUAGE_OVERRIDES_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SETTINGS_LANGUAGE_OVERRIDES_API_H

#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `language_settings_private`, `settings_private`, `settings_overrides`,
 * `command_line_private`, `system_private`, `recovery_private`, and `resources_private` C++17 core.
 */
class KiwiSettingsLanguageOverridesApi {
public:
    static KiwiSettingsLanguageOverridesApi& GetInstance();
    void SetPref(const std::string& name, const std::string& valueJson);
    std::string GetPref(const std::string& name) const;
    std::string GetAllPrefsJson() const;

private:
    KiwiSettingsLanguageOverridesApi() = default;
    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::string> m_prefs;
};

}  // namespace swift::extension::apis

#endif
