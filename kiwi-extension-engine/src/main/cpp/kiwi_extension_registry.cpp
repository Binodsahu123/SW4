#include "kiwi_extension_registry.h"

#include <sstream>

namespace kiwi::extension {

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

const char* StateToString(KiwiExtensionRegistry::IncludeFlag state) {
    switch (state) {
        case KiwiExtensionRegistry::ENABLED: return "enabled";
        case KiwiExtensionRegistry::DISABLED: return "disabled";
        case KiwiExtensionRegistry::TERMINATED: return "terminated";
        case KiwiExtensionRegistry::BLOCKLISTED: return "blocklisted";
        case KiwiExtensionRegistry::BLOCKED: return "blocked";
        default: return "unknown";
    }
}

}  // namespace

KiwiExtensionRegistry& KiwiExtensionRegistry::GetInstance() {
    static KiwiExtensionRegistry* instance = new KiwiExtensionRegistry();
    return *instance;
}

int32_t KiwiExtensionRegistry::AddEnabled(const std::string& extensionId,
                                          const std::string& version,
                                          const std::string& installPath,
                                          int32_t manifestVersion) {
    if (extensionId.empty()) return 0;
    std::lock_guard<std::mutex> lock(m_mutex);
    auto& e = m_entries[extensionId];
    if (e.extensionId.empty()) {
        e.extensionId = extensionId;
        e.generationId = 1;
    } else {
        e.generationId += 1;
    }
    e.version = version;
    e.installPath = installPath;
    e.manifestVersion = manifestVersion;
    e.state = ENABLED;
    e.ready = false;
    return e.generationId;
}

bool KiwiExtensionRegistry::MoveToState(const std::string& extensionId,
                                        IncludeFlag targetState,
                                        bool clearReady) {
    if (extensionId.empty()) return false;
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_entries.find(extensionId);
    if (it == m_entries.end()) return false;
    it->second.state = targetState;
    it->second.generationId += 1;
    if (clearReady) it->second.ready = false;
    return true;
}

bool KiwiExtensionRegistry::AddDisabled(const std::string& extensionId) {
    return MoveToState(extensionId, DISABLED, true);
}

bool KiwiExtensionRegistry::AddTerminated(const std::string& extensionId) {
    return MoveToState(extensionId, TERMINATED, true);
}

bool KiwiExtensionRegistry::AddBlocklisted(const std::string& extensionId) {
    return MoveToState(extensionId, BLOCKLISTED, true);
}

bool KiwiExtensionRegistry::AddBlocked(const std::string& extensionId) {
    return MoveToState(extensionId, BLOCKED, true);
}

bool KiwiExtensionRegistry::SetReady(const std::string& extensionId, bool ready) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_entries.find(extensionId);
    if (it == m_entries.end() || it->second.state != ENABLED) return false;
    it->second.ready = ready;
    return true;
}

bool KiwiExtensionRegistry::RemoveExtension(const std::string& extensionId) {
    if (extensionId.empty()) return false;
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_entries.erase(extensionId) > 0;
}

bool KiwiExtensionRegistry::HasExtension(const std::string& extensionId, int32_t includeMask) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_entries.find(extensionId);
    if (it == m_entries.end()) return false;
    return (static_cast<int32_t>(it->second.state) & includeMask) != 0;
}

int32_t KiwiExtensionRegistry::GetGeneration(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_entries.find(extensionId);
    return it == m_entries.end() ? 0 : it->second.generationId;
}

std::string KiwiExtensionRegistry::GetVersion(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_entries.find(extensionId);
    return it == m_entries.end() ? "" : it->second.version;
}

std::vector<KiwiExtensionRegistry::Entry> KiwiExtensionRegistry::GetExtensions(int32_t includeMask) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::vector<Entry> out;
    out.reserve(m_entries.size());
    for (const auto& [_, entry] : m_entries) {
        if ((static_cast<int32_t>(entry.state) & includeMask) != 0) {
            out.push_back(entry);
        }
    }
    return out;
}

std::string KiwiExtensionRegistry::BuildRegistryJson(int32_t includeMask) const {
    auto entries = GetExtensions(includeMask);
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < entries.size(); ++i) {
        if (i > 0) oss << ",";
        const auto& e = entries[i];
        oss << "{\"extensionId\":" << JsonEscape(e.extensionId)
            << ",\"version\":" << JsonEscape(e.version)
            << ",\"installPath\":" << JsonEscape(e.installPath)
            << ",\"manifestVersion\":" << e.manifestVersion
            << ",\"generationId\":" << e.generationId
            << ",\"state\":" << JsonEscape(StateToString(e.state))
            << ",\"ready\":" << (e.ready ? "true" : "false")
            << "}";
    }
    oss << "]";
    return oss.str();
}

void KiwiExtensionRegistry::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_entries.clear();
}

}  // namespace kiwi::extension
