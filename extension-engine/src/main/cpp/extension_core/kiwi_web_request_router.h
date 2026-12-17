#ifndef SWIFT_EXTENSION_CORE_KIWI_WEB_REQUEST_ROUTER_H
#define SWIFT_EXTENSION_CORE_KIWI_WEB_REQUEST_ROUTER_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 mirror of Kiwi/Chromium `extensions::ExtensionWebRequestEventRouter`
 * and `extension_web_request_api_helpers` (`extensions/browser/api/web_request/`).
 */
enum KiwiWebRequestExtraInfoFlags : uint32_t {
    kExtraNone = 0,
    kExtraRequestHeaders = 1u << 0,
    kExtraResponseHeaders = 1u << 1,
    kExtraBlocking = 1u << 2,
    kExtraAsyncBlocking = 1u << 3,
    kExtraRequestBody = 1u << 4,
    kExtraHeaders = 1u << 5
};

struct KiwiWebRequestFilter {
    std::vector<std::string> urls;
    std::vector<std::string> types;
    int32_t tabId = -1;
    int32_t windowId = -1;

    bool Matches(const std::string& url,
                 const std::string& resourceType,
                 int32_t reqTabId,
                 int32_t reqWindowId) const;
};

struct KiwiWebRequestListener {
    std::string extensionId;
    std::string eventName;
    std::string listenerId;
    KiwiWebRequestFilter filter;
    uint32_t extraInfoSpec = kExtraNone;
    int64_t installOrder = 0;
};

struct KiwiHeaderOp {
    std::string name;
    std::string value;
    bool remove = false;
};

class KiwiWebRequestRouter {
public:
    static KiwiWebRequestRouter& GetInstance();

    static uint32_t ParseExtraInfoSpec(const std::vector<std::string>& specs);

    bool AddEventListener(
        const std::string& extensionId,
        const std::string& eventName,
        const std::string& listenerId,
        const KiwiWebRequestFilter& filter,
        uint32_t extraInfoSpec,
        int64_t installOrder);

    bool RemoveEventListener(
        const std::string& extensionId,
        const std::string& eventName,
        const std::string& listenerId);

    void RemoveAllForExtension(const std::string& extensionId);

    std::vector<KiwiWebRequestListener> GetMatchingListeners(
        const std::string& eventName,
        const std::string& url,
        const std::string& resourceType,
        int32_t tabId,
        int32_t windowId,
        uint32_t* outCombinedExtraInfoSpec = nullptr) const;

    bool HasSubscribers(const std::string& eventName) const;

    std::string GetMatchingListenersJson(
        const std::string& eventName,
        const std::string& url,
        const std::string& resourceType,
        int32_t tabId,
        int32_t windowId) const;

    /**
     * Merges multiple extension `onBeforeRequest` blocking responses in Kiwi
     * precedence order (cancel > redirectUrl).
     */
    static std::string MergeBeforeRequestResponsesJson(const std::string& responsesArrayJson);

    void ClearAll();

private:
    KiwiWebRequestRouter() = default;
    ~KiwiWebRequestRouter() = default;

    static std::string CanonicalEventName(const std::string& eventName);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::vector<KiwiWebRequestListener>> m_listeners;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_WEB_REQUEST_ROUTER_H
