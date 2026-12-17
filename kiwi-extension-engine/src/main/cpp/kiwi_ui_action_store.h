#ifndef KIWI_EXTENSION_ENGINE_KIWI_UI_ACTION_STORE_H
#define KIWI_EXTENSION_ENGINE_KIWI_UI_ACTION_STORE_H

#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace kiwi::extension {

/**
 * Ported from `kiwi-chrome-extensions/chrome/browser/ui/extensions/`
 * (`ExtensionActionViewController`, toolbar badge/popup/title, and context menus).
 */
struct ToolbarActionState {
    std::string title;
    std::string badgeText;
    std::string badgeBgColor = "#4285F4";
    std::string badgeTextColor = "#FFFFFF";
    std::string popupPath;
    std::string iconPath;
    bool enabled = true;
};

struct ContextMenuItem {
    std::string id;
    std::string extensionId;
    std::string title;
    std::string parentId;
    std::vector<std::string> contexts;
    bool visible = true;
    bool enabled = true;
};

class KiwiUiActionStore {
public:
    static KiwiUiActionStore& GetInstance();

    void SetActionDefaults(const std::string& extensionId,
                           const std::string& title,
                           const std::string& popupPath,
                           const std::string& iconPath);
    void SetBadgeText(const std::string& extensionId, const std::string& text);
    void SetBadgeColors(const std::string& extensionId,
                        const std::string& bgColor,
                        const std::string& textColor);
    void SetTitle(const std::string& extensionId, const std::string& title);
    void SetPopup(const std::string& extensionId, const std::string& popupPath);
    void SetEnabled(const std::string& extensionId, bool enabled);
    std::string GetActionStateJson(const std::string& extensionId) const;

    void UpsertContextMenu(const ContextMenuItem& item);
    bool RemoveContextMenu(const std::string& extensionId, const std::string& itemId);
    std::string ListContextMenusJson(const std::string& extensionId) const;

    void ClearExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiUiActionStore() = default;
    ~KiwiUiActionStore() = default;

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, ToolbarActionState> m_actions;
    std::unordered_map<std::string, std::vector<ContextMenuItem>> m_menus;
};

}  // namespace kiwi::extension

#endif  // KIWI_EXTENSION_ENGINE_KIWI_UI_ACTION_STORE_H
