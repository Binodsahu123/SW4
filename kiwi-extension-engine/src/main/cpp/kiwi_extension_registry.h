#ifndef KIWI_EXTENSION_ENGINE_KIWI_EXTENSION_REGISTRY_H
#define KIWI_EXTENSION_ENGINE_KIWI_EXTENSION_REGISTRY_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace kiwi::extension {

/**
 * Ported from `kiwi-extensions/browser/extension_registry.h`.
 * Holds the mutually-exclusive lifecycle sets of installed extensions
 * (`ENABLED`, `DISABLED`, `TERMINATED`, `BLOCKLISTED`, `BLOCKED`) and ready flags.
 */
class KiwiExtensionRegistry {
public:
    enum IncludeFlag : int32_t {
        NONE = 0,
        ENABLED = 1 << 0,
        DISABLED = 1 << 1,
        TERMINATED = 1 << 2,
        BLOCKLISTED = 1 << 3,
        BLOCKED = 1 << 4,
        EVERYTHING = (1 << 5) - 1,
    };

    struct Entry {
        std::string extensionId;
        std::string version;
        std::string installPath;
        int32_t manifestVersion = 3;
        int32_t generationId = 1;
        IncludeFlag state = ENABLED;
        bool ready = false;
    };

    static KiwiExtensionRegistry& GetInstance();

    int32_t AddEnabled(const std::string& extensionId,
                       const std::string& version,
                       const std::string& installPath,
                       int32_t manifestVersion);
    bool AddDisabled(const std::string& extensionId);
    bool AddTerminated(const std::string& extensionId);
    bool AddBlocklisted(const std::string& extensionId);
    bool AddBlocked(const std::string& extensionId);
    bool SetReady(const std::string& extensionId, bool ready);
    bool RemoveExtension(const std::string& extensionId);

    bool HasExtension(const std::string& extensionId, int32_t includeMask = EVERYTHING) const;
    int32_t GetGeneration(const std::string& extensionId) const;
    std::string GetVersion(const std::string& extensionId) const;
    std::vector<Entry> GetExtensions(int32_t includeMask = EVERYTHING) const;
    std::string BuildRegistryJson(int32_t includeMask = EVERYTHING) const;
    void ClearAll();

private:
    KiwiExtensionRegistry() = default;
    ~KiwiExtensionRegistry() = default;

    bool MoveToState(const std::string& extensionId, IncludeFlag targetState, bool clearReady);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, Entry> m_entries;
};

}  // namespace kiwi::extension

#endif  // KIWI_EXTENSION_ENGINE_KIWI_EXTENSION_REGISTRY_H
