#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_ACTION_MENUS_COMMANDS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_ACTION_MENUS_COMMANDS_API_H

#include <string>

namespace swift::extension::apis {

/**
 * Kiwi Browser `extension_action`, `context_menus`, `commands`, `omnibox`,
 * and `notifications` C++17 API.
 */
class KiwiActionMenusCommandsApi {
public:
    static void SetBadgeText(const std::string& extensionId, const std::string& text);
    static void SetTitle(const std::string& extensionId, const std::string& title);
    static void SetPopup(const std::string& extensionId, const std::string& popupPath);
    static std::string GetActionStateJson(const std::string& extensionId);
    static void RemoveAllContextMenus(const std::string& extensionId);
    static std::string ListContextMenusJson(const std::string& extensionId);
};

}  // namespace swift::extension::apis

#endif
