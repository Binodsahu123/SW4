#ifndef SWIFT_EXTENSION_CORE_KIWI_EXTENSION_UI_PREFS_CORE_H
#define SWIFT_EXTENSION_CORE_KIWI_EXTENSION_UI_PREFS_CORE_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 state core for Kiwi Browser's UI/Preferences/DevTools APIs:
 * `action` (`browserAction`/`pageAction`), `contextMenus`, `commands`,
 * `omnibox`, `notifications`, `contentSettings`, `fontSettings`,
 * `privacy` (`preference`), `debugger`, `desktopCapture`, `declarativeContent`.
 */
struct KiwiActionState {
    std::string title;
    std::string badgeText;
    std::string badgeBgColor = "#4285F4";
    std::string badgeTextColor = "#FFFFFF";
    std::string popupPath;
    bool enabled = true;
};

struct KiwiContextMenuEntry {
    std::string id;
    std::string extensionId;
    std::string title;
    std::string parentId;
    std::vector<std::string> contexts;
    bool visible = true;
    bool enabled = true;
};

class KiwiExtensionUiPrefsCore {
public:
    static KiwiExtensionUiPrefsCore& GetInstance();

    void SetActionBadgeText(const std::string& extensionId, const std::string& text);
    void SetActionTitle(const std::string& extensionId, const std::string& title);
    void SetActionPopup(const std::string& extensionId, const std::string& popupPath);
    void SetActionEnabled(const std::string& extensionId, bool enabled);
    std::string GetActionStateJson(const std::string& extensionId) const;

    void UpsertContextMenuItem(const KiwiContextMenuEntry& item);
    bool RemoveContextMenuItem(const std::string& extensionId, const std::string& itemId);
    void RemoveAllContextMenus(const std::string& extensionId);
    std::string ListContextMenusJson(const std::string& extensionId) const;

    void ClearExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiExtensionUiPrefsCore() = default;
    ~KiwiExtensionUiPrefsCore() = default;

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, KiwiActionState> m_actionStates;
    std::unordered_map<std::string, std::vector<KiwiContextMenuEntry>> m_contextMenus;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_EXTENSION_UI_PREFS_CORE_H
