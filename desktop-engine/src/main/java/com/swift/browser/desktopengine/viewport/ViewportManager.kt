package com.swift.browser.desktopengine.viewport

object ViewportManager {
    private const val DESKTOP_WIDTH = 1280
    private const val DESKTOP_SCALE = 0.25f

    fun getDesktopViewportScript(width: Int = DESKTOP_WIDTH, scale: Float = DESKTOP_SCALE): String {
        return """
            (function() {
                var targetContent = 'width=$width, initial-scale=$scale, maximum-scale=5.0, user-scalable=yes';
                function enforceDesktopViewport() {
                    var meta = document.querySelector('meta[name="viewport"]');
                    if (!meta) {
                        meta = document.createElement('meta');
                        meta.name = 'viewport';
                        (document.head || document.documentElement).appendChild(meta);
                    }
                    if (meta.content !== targetContent) {
                        meta.content = targetContent;
                    }
                }
                enforceDesktopViewport();
                if (!window.__swiftDesktopViewportObserver && document.head) {
                    window.__swiftDesktopViewportObserver = new MutationObserver(enforceDesktopViewport);
                    window.__swiftDesktopViewportObserver.observe(document.head, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
                }
                try { window.dispatchEvent(new Event('resize')); } catch (_) {}
            })();
        """.trimIndent()
    }

    fun getMobileViewportRestoreScript(): String {
        return """
            (function() {
                if (window.__swiftDesktopViewportObserver) {
                    window.__swiftDesktopViewportObserver.disconnect();
                    window.__swiftDesktopViewportObserver = null;
                }
                var meta = document.querySelector('meta[name="viewport"]');
                if (meta) {
                    meta.content = 'width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes';
                }
                try { window.dispatchEvent(new Event('resize')); } catch (_) {}
            })();
        """.trimIndent()
    }
}
