# Upstream Import Map — Kiwi Browser `extensions/`

## Source

- **Repository:** `https://github.com/kiwibrowser/src.next`
- **Branch:** `kiwi`
- **Commit SHA:** `7be7edd1532148f22103cb4c5a1964d96297836f`
- **Upstream Path:** `extensions/`
- **Tree SHA:** `45054ca70af246226348328cf8e1a2a257f0ea61`
- **Imported Date:** 2026-12-16
- **Target Directory:** `kiwi-extensions/`

## Imported File Breakdown (569 upstream files)

| Path | File Count | Description |
|---|---:|---|
| `kiwi-extensions/` (root) | 7 | `BUILD.gn`, `COMMON_METADATA`, `DEPS`, `DIR_METADATA`, `OWNERS`, `README.md`, `extensions_resources.grd` |
| `kiwi-extensions/browser/` | 350 | Chromium/Kiwi browser-process extension implementation |
| `kiwi-extensions/common/` | 212 | Shared extension models, permissions, and features (includes 68 files in `common/manifest_handlers/`) |
| **Total upstream files** | **569** | Complete byte-for-byte import of `extensions/` from `kiwibrowser/src.next@kiwi` |

## Build & Integration Note

`kiwi-extensions/` contains Chromium/Kiwi C++ and GN build files (`BUILD.gn`, `DEPS`, `.cc`/`.h`, `.mojom`, etc.) that depend on the wider Chromium source tree (`//base`, `//content`, `//mojo`, `//gin`, `//v8`). Therefore, it is stored as a standalone upstream reference folder and is **not** wired into `settings.gradle.kts` as a Gradle module. Swift Browser's active Android extension runtime remains in `:extension-engine` and `:extension-v8-runtime`.
