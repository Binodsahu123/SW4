#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_SETTINGS_PRIVACY_DEVTOOLS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_SETTINGS_PRIVACY_DEVTOOLS_API_H

#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `content_settings`, `font_settings`, `preference` (`privacy`),
 * `debugger`, and `desktop_capture` C++17 state core.
 */
class KiwiSettingsPrivacyDevtoolsApi {
public:
    static KiwiSettingsPrivacyDevtoolsApi& GetInstance();
    void SetPreference(const std::string& extensionId, const std::string& key, const std::string& valueJson);
    std::string GetPreference(const std::string& extensionId, const std::string& key) const;
    void ClearPreference(const std::string& extensionId, const std::string& key);
    void ClearExtension(const std::string& extensionId);

private:
    KiwiSettingsPrivacyDevtoolsApi() = default;
    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::string> m_prefs;
};

}  // namespace swift::extension::apis

#endif
