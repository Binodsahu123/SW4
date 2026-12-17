#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_PRINTER_SCAN_WEBCAM_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_PRINTER_SCAN_WEBCAM_API_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `printer_provider`, `printer_provider_internal`, `document_scan`,
 * and `webcam_private` C++17 session & control core.
 */
struct WebcamConfig {
    double pan = 0.0;
    double tilt = 0.0;
    double zoom = 1.0;
    std::string focusMode = "continuous";
};

class KiwiPrinterScanWebcamApi {
public:
    static KiwiPrinterScanWebcamApi& GetInstance();
    void SetWebcamConfig(const std::string& cameraId, const WebcamConfig& cfg);
    std::string GetWebcamConfigJson(const std::string& cameraId) const;
    int32_t OpenWebcamSession(const std::string& extensionId, const std::string& cameraId);
    void RecordPrintResult(int32_t requestId, const std::string& status);

private:
    KiwiPrinterScanWebcamApi() = default;
    mutable std::mutex m_mutex;
    std::unordered_map<std::string, WebcamConfig> m_webcams;
    std::unordered_map<int32_t, std::string> m_printResults;
};

}  // namespace swift::extension::apis

#endif
