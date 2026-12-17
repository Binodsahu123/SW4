#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_AUTOFILL_PASSWORDS_SAFEBROWSING_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_AUTOFILL_PASSWORDS_SAFEBROWSING_API_H

#include <mutex>
#include <string>
#include <vector>

namespace swift::extension::apis {

/**
 * Kiwi Browser `autofill_private`, `passwords_private`, `safe_browsing_private`,
 * and `bookmark_manager_private` C++17 state core.
 */
class KiwiAutofillPasswordsSafeBrowsingApi {
public:
    static KiwiAutofillPasswordsSafeBrowsingApi& GetInstance();
    void SetAutofillAddressesJson(const std::string& json);
    std::string GetAutofillAddressesJson() const;
    void SetSavedPasswordsCount(int count);
    int GetSavedPasswordsCount() const;

private:
    KiwiAutofillPasswordsSafeBrowsingApi() = default;
    mutable std::mutex m_mutex;
    std::string m_addressesJson = "[]";
    int m_passwordsCount = 0;
};

}  // namespace swift::extension::apis

#endif
