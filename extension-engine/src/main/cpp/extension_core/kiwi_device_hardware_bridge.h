#ifndef SWIFT_EXTENSION_CORE_KIWI_DEVICE_HARDWARE_BRIDGE_H
#define SWIFT_EXTENSION_CORE_KIWI_DEVICE_HARDWARE_BRIDGE_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 session & device-handle registry for Chrome/Kiwi hardware APIs:
 *   - `usb` (`UsbDeviceConnectionHandle`)
 *   - `hid` (`HidConnectionId`)
 *   - `serial` (`SerialConnectionId`)
 *   - `bluetoothSocket` (`BluetoothSocketId`)
 *   - `bluetoothLowEnergy` (GATT connections)
 *   - `audio`, `printerProvider`, `documentScan`, `webcamPrivate`
 */
struct KiwiHardwareHandle {
    int32_t handleId = 0;
    std::string extensionId;
    std::string kind;      // "usb", "hid", "serial", "bt_socket", "ble_gatt", "webcam"
    std::string deviceKey; // OS device path / address / cameraId
    int32_t bitrate = 9600;
    bool paused = false;
    bool dtr = false;
    bool rts = false;
    std::vector<int32_t> claimedInterfaces;
};

class KiwiDeviceHardwareBridge {
public:
    static KiwiDeviceHardwareBridge& GetInstance();

    int32_t OpenHandle(const std::string& extensionId,
                       const std::string& kind,
                       const std::string& deviceKey,
                       int32_t bitrate = 9600);

    bool CloseHandle(const std::string& extensionId, int32_t handleId);

    bool UpdateSerialHandle(const std::string& extensionId,
                            int32_t handleId,
                            int32_t bitrate,
                            bool paused,
                            bool dtr,
                            bool rts);

    bool ClaimUsbInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber);
    bool ReleaseUsbInterface(const std::string& extensionId, int32_t handleId, int32_t interfaceNumber);

    std::string ListHandlesJson(const std::string& extensionId, const std::string& kind) const;
    std::string GetHandleJson(const std::string& extensionId, int32_t handleId) const;

    void CloseAllForExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiDeviceHardwareBridge() = default;
    ~KiwiDeviceHardwareBridge() = default;

    mutable std::mutex m_mutex;
    int32_t m_nextHandleId = 1;
    std::unordered_map<int32_t, KiwiHardwareHandle> m_handles;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_DEVICE_HARDWARE_BRIDGE_H
