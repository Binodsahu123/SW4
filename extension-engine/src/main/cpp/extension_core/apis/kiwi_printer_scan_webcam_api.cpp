#include "kiwi_printer_scan_webcam_api.h"
#include "../kiwi_device_hardware_bridge.h"

#include <sstream>

namespace swift::extension::apis {

KiwiPrinterScanWebcamApi& KiwiPrinterScanWebcamApi::GetInstance() {
    static KiwiPrinterScanWebcamApi* instance = new KiwiPrinterScanWebcamApi();
    return *instance;
}

void KiwiPrinterScanWebcamApi::SetWebcamConfig(const std::string& cameraId, const WebcamConfig& cfg) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_webcams[cameraId] = cfg;
}

std::string KiwiPrinterScanWebcamApi::GetWebcamConfigJson(const std::string& cameraId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_webcams.find(cameraId);
    const WebcamConfig cfg = (it == m_webcams.end()) ? WebcamConfig{} : it->second;
    std::ostringstream oss;
    oss << "{\"pan\":" << cfg.pan
        << ",\"tilt\":" << cfg.tilt
        << ",\"zoom\":" << cfg.zoom
        << ",\"focusMode\":\"" << cfg.focusMode << "\"}";
    return oss.str();
}

int32_t KiwiPrinterScanWebcamApi::OpenWebcamSession(const std::string& extensionId, const std::string& cameraId) {
    return KiwiDeviceHardwareBridge::GetInstance().OpenHandle(extensionId, "webcam", cameraId, 0);
}

void KiwiPrinterScanWebcamApi::RecordPrintResult(int32_t requestId, const std::string& status) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_printResults[requestId] = status;
}

}  // namespace swift::extension::apis
