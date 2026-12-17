# Upstream Import Map — Kiwi Browser `chrome/` Extension Modules

## Source

- **Repository:** `https://github.com/kiwibrowser/src.next`
- **Branch:** `kiwi`
- **Commit SHA:** `7be7edd1532148f22103cb4c5a1964d96297836f`
- **Imported Date:** 2026-12-16
- **Target Directory:** `kiwi-chrome-extensions/`

## Imported File Breakdown (707 upstream files)

| Upstream Path | File Count | Description |
|---|---:|---|
| `chrome/browser/extensions/` | 565 | Browser-side Chrome extension APIs and service logic |
| `chrome/browser/resources/extensions/` | 76 | Extensions manager WebUI resources |
| `chrome/browser/ui/extensions/` | 61 | Extension UI, popup, and toolbar integration |
| `chrome/android/java/res/drawable-*/ic_extensions.png` | 5 | Android extension icon drawables (`hdpi`–`xxxhdpi`) |
| **Total upstream files** | **707** | Complete import of Kiwi's `chrome/` extension folders |

## Build & Integration Note

Like `kiwi-extensions/`, these files are Chromium/Kiwi C++, WebUI, and Android resource files that depend on the wider Chromium source tree. They are stored as an upstream reference folder and are **not** wired into `settings.gradle.kts` as a Gradle module.
