package com.swift.browser.permissionengine

import java.util.regex.Pattern

/**
 * Canonical Host and URL Match Pattern parser and matcher for extension host permissions.
 * Conforms to Chrome Extension Match Patterns specification.
 */
object ExtensionHostPatternMatcher {

    class ParsedPattern(val rawPattern: String) {
        val isAllUrls: Boolean = rawPattern.trim() == "<all_urls>"
        val scheme: String
        val host: String
        val port: String?
        val path: String
        val isValid: Boolean

        init {
            val trimmed = rawPattern.trim()
            if (isAllUrls) {
                scheme = "*"
                host = "*"
                port = null
                path = "/*"
                isValid = true
            } else {
                val schemeSep = trimmed.indexOf("://")
                if (schemeSep > 0) {
                    val parsedScheme = trimmed.substring(0, schemeSep).lowercase()
                    val remainder = trimmed.substring(schemeSep + 3)
                    val pathSep = remainder.indexOf('/')
                    val rawParsedHost = (if (pathSep >= 0) remainder.substring(0, pathSep) else remainder).lowercase()
                    val (parsedHost, parsedPort) = splitHostAndPort(rawParsedHost)
                    val parsedPath = if (pathSep >= 0) remainder.substring(pathSep) else "/*"

                    scheme = parsedScheme
                    host = if (parsedScheme == "file") "" else parsedHost.trimEnd('.')
                    port = if (parsedScheme == "file" || parsedPort == "*") null else parsedPort
                    path = parsedPath
                    isValid = isValidScheme(scheme) &&
                        (scheme == "file" || (isValidHost(host) && isValidPort(port))) &&
                        isValidPath(path)
                } else {
                    scheme = "*"
                    host = "*"
                    port = null
                    path = "/*"
                    isValid = false
                }
            }
        }

        private fun splitHostAndPort(authority: String): Pair<String, String?> {
            if (authority.startsWith("[")) {
                val close = authority.indexOf(']')
                if (close < 0) return authority to null
                val hostPart = authority.substring(0, close + 1)
                val rest = authority.substring(close + 1)
                val portPart = if (rest.startsWith(":")) rest.substring(1).takeIf { it.isNotEmpty() } else null
                return hostPart to portPart
            }
            val colonIdx = authority.lastIndexOf(':')
            return if (colonIdx > 0) {
                authority.substring(0, colonIdx) to authority.substring(colonIdx + 1).takeIf { it.isNotEmpty() }
            } else {
                authority to null
            }
        }

        private fun isValidScheme(s: String): Boolean {
            return s == "*" || s == "http" || s == "https" || s == "file" || s == "ws" || s == "wss" || s == "ftp"
        }

        private fun isValidHost(h: String): Boolean {
            if (h == "*") return true
            if (h.isBlank()) return false
            if (h.startsWith("*.")) {
                val domain = h.substring(2)
                return domain.isNotBlank() && !domain.contains("*")
            }
            return !h.contains("*")
        }

        private fun isValidPort(p: String?): Boolean {
            if (p == null) return true
            val portNum = p.toIntOrNull() ?: return false
            return portNum in 1..65535
        }

        private fun isValidPath(p: String): Boolean {
            return p.startsWith("/")
        }

        fun matchesUrl(urlStr: String): Boolean {
            if (urlStr.isBlank() || !isValid) return false
            if (isAllUrls) {
                val trimmed = urlStr.trim().lowercase()
                return trimmed.startsWith("http://") || trimmed.startsWith("https://") ||
                        trimmed.startsWith("ws://") || trimmed.startsWith("wss://") ||
                        trimmed.startsWith("file://") || trimmed.startsWith("ftp://")
            }

            val trimmed = urlStr.trim()
            val schemeSep = trimmed.indexOf("://")
            if (schemeSep <= 0) return false

            val urlScheme = trimmed.substring(0, schemeSep).lowercase()
            val remainder = trimmed.substring(schemeSep + 3)

            // Scheme Check
            if (scheme != "*") {
                if (scheme != urlScheme) return false
            } else {
                if (urlScheme != "http" && urlScheme != "https" && urlScheme != "ws" && urlScheme != "wss") {
                    return false
                }
            }

            if (urlScheme == "file") {
                val slashIdx = remainder.indexOf('/')
                val rawPath = if (slashIdx >= 0) remainder.substring(slashIdx) else "/"
                val urlPath = rawPath.substringBefore('#')
                if (path == "/*" || path == "*") return true
                return try {
                    val regexStr = "^" + Pattern.quote(path).replace("*", "\\E.*\\Q") + "$"
                    Pattern.compile(regexStr, Pattern.CASE_INSENSITIVE).matcher(urlPath).matches()
                } catch (_: Exception) {
                    false
                }
            }

            val pathStartIdx = remainder.indexOfAny(charArrayOf('/', '?', '#'))
            val rawAuthority = (if (pathStartIdx >= 0) remainder.substring(0, pathStartIdx) else remainder)
                .substringAfterLast('@')
            val (rawUrlHost, rawUrlPort) = splitHostAndPort(rawAuthority.lowercase())
            val urlHost = rawUrlHost.trimEnd('.')
            val effectiveUrlPort = rawUrlPort ?: when (urlScheme) {
                "http", "ws" -> "80"
                "https", "wss" -> "443"
                "ftp" -> "21"
                else -> null
            }

            val urlPath = when {
                pathStartIdx < 0 -> "/"
                remainder[pathStartIdx] == '/' -> remainder.substring(pathStartIdx).substringBefore('#')
                remainder[pathStartIdx] == '?' -> "/" + remainder.substring(pathStartIdx).substringBefore('#')
                else -> "/"
            }

            // Host Check
            if (host != "*") {
                if (host.startsWith("*.")) {
                    val rootDomain = host.substring(2)
                    if (urlHost != rootDomain && !urlHost.endsWith(".$rootDomain")) {
                        return false
                    }
                } else {
                    if (host != urlHost) return false
                }
            }

            // Port Check (when explicit port is specified on pattern)
            if (port != null && port != effectiveUrlPort) {
                return false
            }

            // Path Check
            if (path == "/*" || path == "*") return true

            return try {
                val regexStr = "^" + Pattern.quote(path).replace("*", "\\E.*\\Q") + "$"
                Pattern.compile(regexStr, Pattern.CASE_INSENSITIVE).matcher(urlPath).matches()
            } catch (e: Exception) {
                false
            }
        }
    }

    fun matches(pattern: String, urlStr: String): Boolean {
        if (pattern.isBlank() || urlStr.isBlank()) return false
        return ParsedPattern(pattern).matchesUrl(urlStr)
    }

    fun matchesAny(patterns: Collection<String>, urlStr: String): Boolean {
        if (patterns.isEmpty() || urlStr.isBlank()) return false
        for (p in patterns) {
            if (matches(p, urlStr)) return true
        }
        return false
    }

    fun isValidPattern(pattern: String): Boolean {
        if (pattern.isBlank()) return false
        return ParsedPattern(pattern).isValid
    }

    fun normalizePattern(pattern: String): String {
        val trimmed = pattern.trim()
        if (trimmed == "<all_urls>") return "<all_urls>"
        val parsed = ParsedPattern(trimmed)
        if (!parsed.isValid) return trimmed
        val s = parsed.scheme
        val h = if (parsed.port != null) "${parsed.host}:${parsed.port}" else parsed.host
        val p = parsed.path
        return "$s://$h$p"
    }

    /**
     * Checks if childPattern is a valid subset of parentPattern.
     * Used to verify that requested optional host permissions are contained within or permitted
     * by declared optional host patterns.
     */
    fun isSubsetPattern(childPattern: String, parentPattern: String): Boolean {
        val child = ParsedPattern(childPattern)
        val parent = ParsedPattern(parentPattern)

        if (!child.isValid || !parent.isValid) return false
        if (parent.isAllUrls) return true
        if (child.isAllUrls && !parent.isAllUrls) return false

        // Scheme subset check
        if (parent.scheme != "*") {
            if (child.scheme != parent.scheme) return false
        }

        // Host subset check
        if (parent.host != "*") {
            if (parent.host.startsWith("*.")) {
                val parentDomain = parent.host.substring(2)
                if (child.host.startsWith("*.")) {
                    val childDomain = child.host.substring(2)
                    if (childDomain != parentDomain && !childDomain.endsWith(".$parentDomain")) {
                        return false
                    }
                } else {
                    if (child.host != parentDomain && !child.host.endsWith(".$parentDomain")) {
                        return false
                    }
                }
            } else {
                if (child.host != parent.host) return false
            }
        }

        // Port subset check
        if (parent.port != null && child.port != parent.port) {
            return false
        }

        // Path subset check
        if (parent.path != "/*" && parent.path != "*") {
            if (child.path != parent.path && !child.path.startsWith(parent.path.removeSuffix("*"))) {
                return false
            }
        }

        return true
    }
}
