#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_AUDIO_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_AUDIO_API_H

#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extensions/browser/api/audio/audio_api.cc` C++17 state core.
 */
class KiwiAudioApi {
public:
    static KiwiAudioApi& GetInstance();
    void SetMute(const std::string& streamType, bool muted);
    bool GetMute(const std::string& streamType) const;
    void SetDeviceGain(const std::string& deviceId, int level);
    int GetDeviceGain(const std::string& deviceId) const;

private:
    KiwiAudioApi() = default;
    mutable std::mutex m_mutex;
    bool m_inputMuted = false;
    bool m_outputMuted = false;
    std::unordered_map<std::string, int> m_deviceGains;
};

}  // namespace swift::extension::apis

#endif
