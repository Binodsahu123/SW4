#ifndef KIWI_EXTENSION_ENGINE_KIWI_CONTENT_SCRIPTS_H
#define KIWI_EXTENSION_ENGINE_KIWI_CONTENT_SCRIPTS_H

#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace kiwi::extension {

/**
 * Ported from `kiwi-extension-engine/upstream/kiwi-src-next/extensions/common/manifest_handlers/content_scripts_handler.h`
 * and `user_script.h` — adapted from Blink IsolatedWorld injection to AndroidX WebView injection.
 */
struct ContentScriptRule {
    std::string extensionId;
    std::string scriptId;
    std::vector<std::string> matches;
    std::vector<std::string> excludeMatches;
    std::vector<std::string> jsFiles;
    std::vector<std::string> cssFiles;
    std::string runAt = "document_idle";  // document_start | document_end | document_idle
    std::string world = "ISOLATED";       // ISOLATED | MAIN
    bool allFrames = false;
};

class KiwiContentScripts {
public:
    static KiwiContentScripts& GetInstance();

    void RegisterRules(const std::string& extensionId,
                       const std::vector<ContentScriptRule>& rules);
    void UnregisterExtension(const std::string& extensionId);
    void ClearAll();

    std::string MatchScriptsJson(const std::string& url,
                                 const std::string& runAt) const;

private:
    KiwiContentScripts() = default;
    ~KiwiContentScripts() = default;

    static bool MatchesUrlPattern(const std::string& pattern, const std::string& url);
    static bool GlobMatches(const std::string& pattern, const std::string& text);

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::vector<ContentScriptRule>> m_rulesByExt;
};

}  // namespace kiwi::extension

#endif  // KIWI_EXTENSION_ENGINE_KIWI_CONTENT_SCRIPTS_H
