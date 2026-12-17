#include "kiwi_web_request_router.h"
#include "kiwi_url_pattern_matcher.h"

#include <algorithm>
#include <cctype>
#include <sstream>

namespace swift::extension {

namespace {

std::string ToLower(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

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

}  // namespace

std::string KiwiWebRequestRouter::CanonicalEventName(const std::string& eventName) {
    if (eventName.rfind("webRequest.", 0) == 0) return eventName;
    return "webRequest." + eventName;
}

uint32_t KiwiWebRequestRouter::ParseExtraInfoSpec(const std::vector<std::string>& specs) {
    uint32_t flags = kExtraNone;
    for (const auto& s : specs) {
        const std::string low = ToLower(s);
        if (low == "requestheaders") flags |= kExtraRequestHeaders;
        else if (low == "responseheaders") flags |= kExtraResponseHeaders;
        else if (low == "blocking") flags |= kExtraBlocking;
        else if (low == "asyncblocking") flags |= kExtraAsyncBlocking;
        else if (low == "requestbody") flags |= kExtraRequestBody;
        else if (low == "extraheaders") flags |= kExtraHeaders;
    }
    return flags;
}

bool KiwiWebRequestFilter::Matches(
    const std::string& url,
    const std::string& resourceType,
    int32_t reqTabId,
    int32_t reqWindowId) const {
    if (tabId >= 0 && reqTabId != tabId) return false;
    if (windowId >= 0 && reqWindowId != windowId) return false;

    if (!types.empty()) {
        const std::string reqType = ToLower(resourceType);
        bool typeMatched = false;
        for (const auto& t : types) {
            if (ToLower(t) == reqType) {
                typeMatched = true;
                break;
            }
        }
        if (!typeMatched) return false;
    }

    if (!urls.empty()) {
        bool urlMatched = false;
        for (const auto& pattern : urls) {
            if (KiwiUrlPatternMatcher::MatchesPattern(pattern, url)) {
                urlMatched = true;
                break;
            }
        }
        if (!urlMatched) return false;
    }

    return true;
}

KiwiWebRequestRouter& KiwiWebRequestRouter::GetInstance() {
    static KiwiWebRequestRouter* instance = new KiwiWebRequestRouter();
    return *instance;
}

bool KiwiWebRequestRouter::AddEventListener(
    const std::string& extensionId,
    const std::string& eventName,
    const std::string& listenerId,
    const KiwiWebRequestFilter& filter,
    uint32_t extraInfoSpec,
    int64_t installOrder) {
    if (extensionId.empty() || eventName.empty()) return false;
    const std::string canon = CanonicalEventName(eventName);
    const std::string normExt = ToLower(extensionId);

    std::lock_guard<std::mutex> lock(m_mutex);
    auto& list = m_listeners[canon];
    if (!listenerId.empty()) {
        list.erase(
            std::remove_if(list.begin(), list.end(), [&](const KiwiWebRequestListener& l) {
                return l.extensionId == normExt && l.listenerId == listenerId;
            }),
            list.end());
    }
    KiwiWebRequestListener entry;
    entry.extensionId = normExt;
    entry.eventName = canon;
    entry.listenerId = listenerId;
    entry.filter = filter;
    entry.extraInfoSpec = extraInfoSpec;
    entry.installOrder = installOrder;
    list.push_back(std::move(entry));
    return true;
}

bool KiwiWebRequestRouter::RemoveEventListener(
    const std::string& extensionId,
    const std::string& eventName,
    const std::string& listenerId) {
    const std::string canon = CanonicalEventName(eventName);
    const std::string normExt = ToLower(extensionId);
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_listeners.find(canon);
    if (it == m_listeners.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(), [&](const KiwiWebRequestListener& l) {
            return l.extensionId == normExt && (listenerId.empty() || l.listenerId == listenerId);
        }),
        list.end());
    return list.size() < before;
}

void KiwiWebRequestRouter::RemoveAllForExtension(const std::string& extensionId) {
    const std::string normExt = ToLower(extensionId);
    std::lock_guard<std::mutex> lock(m_mutex);
    for (auto& [_, list] : m_listeners) {
        list.erase(
            std::remove_if(list.begin(), list.end(), [&](const KiwiWebRequestListener& l) {
                return l.extensionId == normExt;
            }),
            list.end());
    }
}

std::vector<KiwiWebRequestListener> KiwiWebRequestRouter::GetMatchingListeners(
    const std::string& eventName,
    const std::string& url,
    const std::string& resourceType,
    int32_t tabId,
    int32_t windowId,
    uint32_t* outCombinedExtraInfoSpec) const {
    const std::string canon = CanonicalEventName(eventName);
    std::vector<KiwiWebRequestListener> matched;
    uint32_t combined = kExtraNone;

    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_listeners.find(canon);
    if (it != m_listeners.end()) {
        for (const auto& l : it->second) {
            if (l.filter.Matches(url, resourceType, tabId, windowId)) {
                matched.push_back(l);
                combined |= l.extraInfoSpec;
            }
        }
    }
    if (outCombinedExtraInfoSpec) *outCombinedExtraInfoSpec = combined;
    return matched;
}

bool KiwiWebRequestRouter::HasSubscribers(const std::string& eventName) const {
    const std::string canon = CanonicalEventName(eventName);
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_listeners.find(canon);
    return it != m_listeners.end() && !it->second.empty();
}

std::string KiwiWebRequestRouter::GetMatchingListenersJson(
    const std::string& eventName,
    const std::string& url,
    const std::string& resourceType,
    int32_t tabId,
    int32_t windowId) const {
    uint32_t combined = 0;
    auto list = GetMatchingListeners(eventName, url, resourceType, tabId, windowId, &combined);
    std::ostringstream oss;
    oss << "{\"extraInfoSpec\":" << combined << ",\"listeners\":[";
    for (size_t i = 0; i < list.size(); ++i) {
        if (i > 0) oss << ",";
        oss << "{\"extensionId\":" << JsonEscape(list[i].extensionId)
            << ",\"listenerId\":" << JsonEscape(list[i].listenerId)
            << ",\"extraInfoSpec\":" << list[i].extraInfoSpec << "}";
    }
    oss << "]}";
    return oss.str();
}

std::string KiwiWebRequestRouter::MergeBeforeRequestResponsesJson(const std::string& responsesArrayJson) {
    // Kiwi conflict resolution: cancel takes precedence over redirectUrl.
    if (responsesArrayJson.find("\"cancel\":true") != std::string::npos) {
        return "{\"cancel\":true}";
    }
    size_t rpos = responsesArrayJson.find("\"redirectUrl\":\"");
    if (rpos != std::string::npos) {
        size_t vs = rpos + 15;
        size_t ve = responsesArrayJson.find('"', vs);
        if (ve != std::string::npos && ve > vs) {
            return std::string("{\"redirectUrl\":") + JsonEscape(responsesArrayJson.substr(vs, ve - vs)) + "}";
        }
    }
    return "{}";
}

void KiwiWebRequestRouter::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_listeners.clear();
}

}  // namespace swift::extension
