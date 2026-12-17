#include "kiwi_device_hardware_bridge.h"

#include <algorithm>
#include <sstream>

namespace swift::extension {

namespace {

std::string JsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    out.push_back('"');
    for (unsigned char c : raw) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default: out.push_back(static_cast<char>(c)); break;
        }
    }
    out.push_back('"');
    return out;
}

std::string HandleToJson(const KiwiHardwareHandle& h) {
    std::ostringstream oss;
    oss << "{\"connectionId\":" << h.handleId
        << ",\"handle\":" << h.handleId
        << ",\"kind\":" << JsonEscape(h.kind)
        << ",\"deviceKey\":" << JsonEscape(h.deviceKey)
        << ",\"bitrate\":" << h.bitrate
        << ",\"paused\":" << (h.paused ? "true" : "false")
        << ",\"dtr\":" << (h.dtr ? "true" : "false")
        << ",\"rts\":" << (h.rts ? "true" : "false")
        << "}";
    return oss.str();
}

}  // namespace

KiwiDeviceHardwareBridge& KiwiDeviceHardwareBridge::GetInstance() {
    static KiwiDeviceHardwareBridge* instance = new KiwiDeviceHardwareBridge();
    return *instance;
}

int32_t KiwiDeviceHardwareBridge::OpenHandle(
    const std::string& extensionId,
    const std::string& kind,
    const std::string& deviceKey,
    int32_t bitrate) {
    if (extensionId.empty() || kind.empty()) return -1;
    std::lock_guard<std::mutex> lock(m_mutex);
    int32_t id = m_nextHandleId++;
    KiwiHardwareHandle h;
    h.handleId = id;
    h.extensionId = extensionId;
    h.kind = kind;
    h.deviceKey = deviceKey;
    h.bitrate = bitrate > 0 ? bitrate : 9600;
    m_handles[id] = std::move(h);
    return id;
}

bool KiwiDeviceHardwareBridge::CloseHandle(const std::string& extensionId, int32_t handleId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_handles.find(handleId);
    if (it == m_handles.end() || it->second.extensionId != extensionId) return false;
    m_handles.erase(it);
    return true;
}

bool KiwiDeviceHardwareBridge::UpdateSerialHandle(
    const std::string& extensionId,
    int32_t handleId,
    int32_t bitrate,
    bool paused,
    bool dtr,
    bool rts) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_handles.find(handleId);
    if (it == m_handles.end() || it->second.extensionId != extensionId) return false;
    if (bitrate > 0) it->second.bitrate = bitrate;
    it->second.paused = paused;
    it->second.dtr = dtr;
    it->second.rts = rts;
    return true;
}

bool KiwiDeviceHardwareBridge::ClaimUsbInterface(
    const std::string& extensionId,
    int32_t handleId,
    int32_t interfaceNumber) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_handles.find(handleId);
    if (it == m_handles.end() || it->second.extensionId != extensionId) return false;
    auto& list = it->second.claimedInterfaces;
    if (std::find(list.begin(), list.end(), interfaceNumber) == list.end()) {
        list.push_back(interfaceNumber);
    }
    return true;
}

bool KiwiDeviceHardwareBridge::ReleaseUsbInterface(
    const std::string& extensionId,
    int32_t handleId,
    int32_t interfaceNumber) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_handles.find(handleId);
    if (it == m_handles.end() || it->second.extensionId != extensionId) return false;
    auto& list = it->second.claimedInterfaces;
    list.erase(std::remove(list.begin(), list.end(), interfaceNumber), list.end());
    return true;
}

std::string KiwiDeviceHardwareBridge::ListHandlesJson(
    const std::string& extensionId,
    const std::string& kind) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& [_, h] : m_handles) {
        if (h.extensionId == extensionId && (kind.empty() || h.kind == kind)) {
            if (!first) oss << ",";
            first = false;
            oss << HandleToJson(h);
        }
    }
    oss << "]";
    return oss.str();
}

std::string KiwiDeviceHardwareBridge::GetHandleJson(
    const std::string& extensionId,
    int32_t handleId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_handles.find(handleId);
    if (it == m_handles.end() || it->second.extensionId != extensionId) return "";
    return HandleToJson(it->second);
}

void KiwiDeviceHardwareBridge::CloseAllForExtension(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    for (auto it = m_handles.begin(); it != m_handles.end();) {
        if (it->second.extensionId == extensionId) it = m_handles.erase(it);
        else ++it;
    }
}

void KiwiDeviceHardwareBridge::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_handles.clear();
}

}  // namespace swift::extension
