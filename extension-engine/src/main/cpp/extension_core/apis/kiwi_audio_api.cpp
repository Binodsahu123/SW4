#include "kiwi_audio_api.h"

namespace swift::extension::apis {

KiwiAudioApi& KiwiAudioApi::GetInstance() {
    static KiwiAudioApi* instance = new KiwiAudioApi();
    return *instance;
}

void KiwiAudioApi::SetMute(const std::string& streamType, bool muted) {
    std::lock_guard<std::mutex> lock(m_mutex);
    if (streamType == "input" || streamType == "INPUT") m_inputMuted = muted;
    else m_outputMuted = muted;
}

bool KiwiAudioApi::GetMute(const std::string& streamType) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return (streamType == "input" || streamType == "INPUT") ? m_inputMuted : m_outputMuted;
}

void KiwiAudioApi::SetDeviceGain(const std::string& deviceId, int level) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_deviceGains[deviceId] = level < 0 ? 0 : (level > 100 ? 100 : level);
}

int KiwiAudioApi::GetDeviceGain(const std::string& deviceId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_deviceGains.find(deviceId);
    return it == m_deviceGains.end() ? 100 : it->second;
}

}  // namespace swift::extension::apis
