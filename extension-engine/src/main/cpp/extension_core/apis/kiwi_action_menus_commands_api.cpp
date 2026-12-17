#include "kiwi_action_menus_commands_api.h"
#include "../kiwi_extension_ui_prefs_core.h"

namespace swift::extension::apis {

void KiwiActionMenusCommandsApi::SetBadgeText(const std::string& extensionId, const std::string& text) {
    KiwiExtensionUiPrefsCore::GetInstance().SetActionBadgeText(extensionId, text);
}
void KiwiActionMenusCommandsApi::SetTitle(const std::string& extensionId, const std::string& title) {
    KiwiExtensionUiPrefsCore::GetInstance().SetActionTitle(extensionId, title);
}
void KiwiActionMenusCommandsApi::SetPopup(const std::string& extensionId, const std::string& popupPath) {
    KiwiExtensionUiPrefsCore::GetInstance().SetActionPopup(extensionId, popupPath);
}
std::string KiwiActionMenusCommandsApi::GetActionStateJson(const std::string& extensionId) {
    return KiwiExtensionUiPrefsCore::GetInstance().GetActionStateJson(extensionId);
}
void KiwiActionMenusCommandsApi::RemoveAllContextMenus(const std::string& extensionId) {
    KiwiExtensionUiPrefsCore::GetInstance().RemoveAllContextMenus(extensionId);
}
std::string KiwiActionMenusCommandsApi::ListContextMenusJson(const std::string& extensionId) {
    return KiwiExtensionUiPrefsCore::GetInstance().ListContextMenusJson(extensionId);
}

}  // namespace swift::extension::apis
