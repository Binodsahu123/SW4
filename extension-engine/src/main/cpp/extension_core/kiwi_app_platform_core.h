#ifndef SWIFT_EXTENSION_CORE_KIWI_APP_PLATFORM_CORE_H
#define SWIFT_EXTENSION_CORE_KIWI_APP_PLATFORM_CORE_H

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 state machine for Kiwi Chrome App & Platform APIs:
 *   - `app.window` / `app.currentWindowInternal` / `app.runtime`
 *   - `fileSystem` retained entries & `fileHandlers`
 *   - `virtualKeyboard` / `virtualKeyboardPrivate`
 *   - `displaySource`, `feedbackPrivate`, `cecPrivate`, `lockScreen.data`, `mediaPerceptionPrivate`
 */
struct KiwiAppWindowState {
    std::string windowId;
    std::string extensionId;
    std::string url;
    int32_t left = 0;
    int32_t top = 0;
    int32_t width = 800;
    int32_t height = 600;
    std::string state = "normal"; // "normal", "minimized", "maximized", "fullscreen"
    bool focused = true;
    bool alwaysOnTop = false;
    bool visible = true;
};

class KiwiAppPlatformCore {
public:
    static KiwiAppPlatformCore& GetInstance();

    // app.window
    std::string CreateAppWindow(const std::string& extensionId,
                                const std::string& windowId,
                                const std::string& url,
                                int32_t width,
                                int32_t height);
    bool UpdateAppWindowBounds(const std::string& extensionId,
                               const std::string& windowId,
                               int32_t left,
                               int32_t top,
                               int32_t width,
                               int32_t height);
    bool SetAppWindowState(const std::string& extensionId,
                           const std::string& windowId,
                           const std::string& state);
    bool CloseAppWindow(const std::string& extensionId, const std::string& windowId);
    std::string GetAppWindowsJson(const std::string& extensionId) const;

    // fileSystem retained entries
    std::string RetainFileEntry(const std::string& extensionId, const std::string& path);
    std::string RestoreFileEntry(const std::string& extensionId, const std::string& entryId) const;
    bool IsEntryRestorable(const std::string& extensionId, const std::string& entryId) const;

    // lockScreen.data (per-extension encrypted-scope key/value items)
    std::string CreateLockScreenItem(const std::string& extensionId, const std::string& itemId);
    bool SetLockScreenItemData(const std::string& extensionId, const std::string& itemId, const std::string& data);
    std::string GetLockScreenItemData(const std::string& extensionId, const std::string& itemId) const;
    std::string GetAllLockScreenItemsJson(const std::string& extensionId) const;
    bool DeleteLockScreenItem(const std::string& extensionId, const std::string& itemId);

    void ClearExtension(const std::string& extensionId);
    void ClearAll();

private:
    KiwiAppPlatformCore() = default;
    ~KiwiAppPlatformCore() = default;

    static std::string WindowToJson(const KiwiAppWindowState& w);

    mutable std::mutex m_mutex;
    int32_t m_nextEntrySeq = 1;
    std::unordered_map<std::string, std::vector<KiwiAppWindowState>> m_windows;
    std::unordered_map<std::string, std::unordered_map<std::string, std::string>> m_retainedFiles;
    std::unordered_map<std::string, std::unordered_map<std::string, std::string>> m_lockScreenData;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_APP_PLATFORM_CORE_H
