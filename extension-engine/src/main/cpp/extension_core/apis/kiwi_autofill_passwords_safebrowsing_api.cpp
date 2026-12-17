#include "kiwi_autofill_passwords_safebrowsing_api.h"

namespace swift::extension::apis {

KiwiAutofillPasswordsSafeBrowsingApi& KiwiAutofillPasswordsSafeBrowsingApi::GetInstance() {
    static KiwiAutofillPasswordsSafeBrowsingApi* instance = new KiwiAutofillPasswordsSafeBrowsingApi();
    return *instance;
}

void KiwiAutofillPasswordsSafeBrowsingApi::SetAutofillAddressesJson(const std::string& json) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_addressesJson = json.empty() ? "[]" : json;
}

std::string KiwiAutofillPasswordsSafeBrowsingApi::GetAutofillAddressesJson() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_addressesJson;
}

void KiwiAutofillPasswordsSafeBrowsingApi::SetSavedPasswordsCount(int count) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_passwordsCount = count;
}

int KiwiAutofillPasswordsSafeBrowsingApi::GetSavedPasswordsCount() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_passwordsCount;
}

}  // namespace swift::extension::apis
