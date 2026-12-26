package io.github.nodyssey.userscript

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Pure Kotlin URL matcher for `@match`, `@exclude`, `@include`, and `@connect` allowlists.
 */
object UserscriptMatchMatcher {
    private const val MAX_PATTERN_CACHE_SIZE = 256
    private val patternCache = MutableStateFlow<Map<String, CompiledPattern>>(emptyMap())

    /** True when [meta] matches [url] and is not excluded by `@exclude`. */
    fun matchesScript(
        meta: UserscriptMeta,
        url: String,
    ): Boolean {
        val parsed = parseUrl(url) ?: return false
        if (parsed.scheme != "http" && parsed.scheme != "https") return false
        for (ex in meta.exclude) {
            if (compilePattern(ex).matches(parsed, url)) return false
        }
        for (m in meta.match) {
            if (compilePattern(m).matches(parsed, url)) return true
        }
        for (inc in meta.include) {
            if (compilePattern(inc).matches(parsed, url)) return true
        }
        return false
    }

    /** True when [pattern] (standard match pattern or simple glob / `/regex/`) matches [url]. */
    fun matchesPattern(
        pattern: String,
        url: String,
    ): Boolean {
        val parsed = parseUrl(url) ?: return false
        return compilePattern(pattern).matches(parsed, url)
    }

    /**
     * Checks whether a `GM_xmlhttpRequest` target [url] is permitted by `@connect` rules.
     *
     * Always denies non-`http(s)` schemes and requires an explicit `@connect` entry.
     * Following Tampermonkey semantics:
     * - `*` matches any http(s) host
     * - `self` matches [pageHost] exactly (case-insensitive)
     * - `*.example.com` matches subdomains of `example.com`
     * - `example.com` matches `example.com` and any `*.example.com` subdomain
     * - IPv4 / IPv6 literals match exactly
     */
    fun isConnectAllowed(
        url: String,
        connectRules: List<String>,
        pageHost: String?,
    ): Boolean {
        val parsed = parseUrl(url) ?: return false
        if (parsed.scheme != "http" && parsed.scheme != "https") return false
        val targetHost = parsed.hostWithoutPort.lowercase()
        val normalizedPageHost = pageHost?.trim()?.lowercase()?.substringBefore(':')

        // Same-origin requests are allowed implicitly even when @connect omits `self`.
        if (!normalizedPageHost.isNullOrEmpty() && targetHost == normalizedPageHost) {
            return true
        }
        if (connectRules.isEmpty()) return false

        for (rawRule in connectRules) {
            val rule = rawRule.trim().lowercase()
            if (rule.isEmpty()) continue
            when {
                rule == "*" -> return true

                rule == "self" -> {
                    if (!normalizedPageHost.isNullOrEmpty() && targetHost == normalizedPageHost) return true
                }

                rule.startsWith("*.") -> {
                    val suffix = rule.removePrefix("*.")
                    if (suffix.isNotEmpty() && targetHost.endsWith(".$suffix")) return true
                }

                else -> {
                    val ruleHost = rule.removePrefix("[").removeSuffix("]")
                    val cleanTarget = targetHost.removePrefix("[").removeSuffix("]")
                    if (cleanTarget == ruleHost) return true
                    if (!isIpLiteral(ruleHost) && cleanTarget.endsWith(".$ruleHost")) return true
                }
            }
        }
        return false
    }

    /** Extracts the lowercase hostname (without port) from an HTTP(S) URL. */
    fun hostOf(url: String): String? = parseUrl(url)?.hostLower

    /** Returns true if [url] uses HTTPS with a valid non-empty host. */
    fun isHttpsUrl(url: String): Boolean {
        val parsed = parseUrl(url.trim()) ?: return false
        return parsed.scheme == "https" && parsed.hostWithoutPort.isNotBlank()
    }

    private sealed interface CompiledPattern {
        fun matches(url: ParsedUrl, fullUrl: String): Boolean

        data object Never : CompiledPattern {
            override fun matches(url: ParsedUrl, fullUrl: String): Boolean = false
        }

        data object AllHttpUrls : CompiledPattern {
            override fun matches(url: ParsedUrl, fullUrl: String): Boolean =
                url.scheme == "http" || url.scheme == "https"
        }

        class RawRegex(private val regex: Regex) : CompiledPattern {
            override fun matches(url: ParsedUrl, fullUrl: String): Boolean = regex.containsMatchIn(fullUrl)
        }

        class FullUrlGlob(private val glob: String) : CompiledPattern {
            override fun matches(url: ParsedUrl, fullUrl: String): Boolean = wildcardMatch(glob, fullUrl)
        }

        class StructuredMatch(
            private val anyHttpScheme: Boolean,
            private val exactScheme: String,
            private val patHost: String,
            private val patPort: String?,
            private val pathPat: String,
        ) : CompiledPattern {
            override fun matches(url: ParsedUrl, fullUrl: String): Boolean {
                val schemeOk =
                    if (anyHttpScheme) {
                        url.scheme == "http" || url.scheme == "https"
                    } else {
                        exactScheme == url.scheme
                    }
                if (!schemeOk) return false
                if (patPort != null && patPort != "*" && patPort != url.port) return false

                val hostOk =
                    when {
                        patHost == "*" -> true

                        patHost.startsWith("*.") -> {
                            val base = patHost.substring(2)
                            url.hostLower == base ||
                                (
                                    url.hostLower.length > base.length &&
                                        url.hostLower.endsWith(base) &&
                                        url.hostLower[url.hostLower.length - base.length - 1] == '.'
                                    )
                        }

                        '*' in patHost -> wildcardMatch(patHost, url.hostLower)

                        else -> url.hostLower == patHost
                    }
                if (!hostOk) return false

                return wildcardMatch(pathPat, url.pathAndQuery)
            }
        }
    }

    private fun compilePattern(rawPattern: String): CompiledPattern {
        patternCache.value[rawPattern]?.let { return it }
        val built = buildCompiledPattern(rawPattern)
        patternCache.update { current ->
            if (current.containsKey(rawPattern)) {
                current
            } else if (current.size >= MAX_PATTERN_CACHE_SIZE) {
                val trimmed = LinkedHashMap<String, CompiledPattern>(MAX_PATTERN_CACHE_SIZE)
                var skip = current.size / 2
                for ((k, v) in current) {
                    if (skip > 0) {
                        skip--
                        continue
                    }
                    trimmed[k] = v
                }
                trimmed[rawPattern] = built
                trimmed
            } else {
                current + (rawPattern to built)
            }
        }
        return built
    }

    private fun buildCompiledPattern(rawPattern: String): CompiledPattern {
        val pattern = rawPattern.trim()
        if (pattern.isEmpty()) return CompiledPattern.Never
        if (pattern == "<all_urls>") return CompiledPattern.AllHttpUrls

        // `/regex/` form supported by Tampermonkey `@include` / `@exclude`
        if (pattern.length >= 3 && pattern.startsWith("/") && pattern.endsWith("/")) {
            val body = pattern.substring(1, pattern.length - 1)
            val regex = if (body.isEmpty()) null else runCatching { Regex(body) }.getOrNull()
            return if (regex != null) CompiledPattern.RawRegex(regex) else CompiledPattern.Never
        }

        val parts = splitUrlPattern(pattern) ?: return CompiledPattern.FullUrlGlob(pattern)
        val (patHost, patPort) = splitHostPort(parts.second.lowercase())
        return CompiledPattern.StructuredMatch(
            anyHttpScheme = parts.first == "*",
            exactScheme = parts.first.lowercase(),
            patHost = patHost,
            patPort = patPort,
            pathPat = parts.third.ifEmpty { "/" },
        )
    }

    private fun wildcardMatch(pattern: String, text: String): Boolean {
        if (pattern == "*") return true
        if (pattern == "/*") return text.startsWith('/')
        val firstStar = pattern.indexOf('*')
        if (firstStar < 0) return pattern == text
        if (firstStar == pattern.lastIndex) {
            return text.length >= firstStar && text.regionMatches(0, pattern, 0, firstStar)
        }
        var p = 0
        var t = 0
        var starIdx = -1
        var matchIdx = 0
        while (t < text.length) {
            if (p < pattern.length && pattern[p] == text[t]) {
                p++
                t++
            } else if (p < pattern.length && pattern[p] == '*') {
                starIdx = p++
                matchIdx = t
            } else if (starIdx >= 0) {
                p = starIdx + 1
                t = ++matchIdx
            } else {
                return false
            }
        }
        while (p < pattern.length && pattern[p] == '*') p++
        return p == pattern.length
    }

    private fun splitHostPort(authority: String): Pair<String, String?> {
        if (authority.startsWith("[")) {
            val end = authority.indexOf(']')
            if (end < 0) return authority to null
            val host = authority.substring(0, end + 1)
            val rest = authority.substring(end + 1)
            return if (rest.startsWith(":")) host to rest.substring(1) else host to null
        }
        val colon = authority.lastIndexOf(':')
        return if (colon > 0) {
            authority.substring(0, colon) to authority.substring(colon + 1)
        } else {
            authority to null
        }
    }

    private fun splitUrlPattern(
        trimmed: String,
        allowWildcardScheme: Boolean = true,
    ): Triple<String, String, String>? {
        val sep = trimmed.indexOf("://")
        if (sep <= 0) return null
        val rawScheme = trimmed.substring(0, sep)
        if (!(allowWildcardScheme && rawScheme == "*")) {
            if (!rawScheme[0].isAsciiAlpha()) return null
            for (i in 1 until rawScheme.length) {
                val c = rawScheme[i]
                if (!c.isAsciiAlpha() && c !in '0'..'9' && c != '+' && c != '.' && c != '-') return null
            }
        }
        val authStart = sep + 3
        var authEnd = authStart
        while (authEnd < trimmed.length) {
            val c = trimmed[authEnd]
            if (c == '/' || c == '?' || c == '#') break
            authEnd++
        }
        if (authEnd == authStart) return null
        if (authEnd < trimmed.length && trimmed[authEnd] == '?') return null
        val authority = trimmed.substring(authStart, authEnd)
        val path =
            if (authEnd < trimmed.length && trimmed[authEnd] == '/') {
                val hash = trimmed.indexOf('#', startIndex = authEnd)
                if (hash < 0) trimmed.substring(authEnd) else trimmed.substring(authEnd, hash)
            } else {
                ""
            }
        return Triple(rawScheme, authority, path)
    }

    private fun parseUrl(raw: String): ParsedUrl? {
        val parts = splitUrlPattern(raw.trim(), allowWildcardScheme = false) ?: return null
        val scheme =
            when {
                parts.first.equals("https", ignoreCase = true) -> "https"
                parts.first.equals("http", ignoreCase = true) -> "http"
                else -> parts.first.lowercase()
            }
        val (host, port) = splitHostPort(parts.second.substringAfter('@'))
        if (host.isEmpty()) return null
        return ParsedUrl(
            scheme = scheme,
            hostWithoutPort = host,
            hostLower = host.lowercase(),
            port = port,
            pathAndQuery = parts.third.ifEmpty { "/" },
        )
    }

    private fun isIpLiteral(host: String): Boolean {
        if (':' in host) return true
        if (host.length !in 7..15 || host[0] !in '0'..'9') return false
        var dots = 0
        var value = 0
        var digits = 0
        for (c in host) {
            if (c == '.') {
                if (digits == 0 || value > 255) return false
                dots++
                if (dots > 3) return false
                value = 0
                digits = 0
            } else if (c in '0'..'9') {
                value = value * 10 + (c - '0')
                digits++
                if (digits > 3) return false
            } else {
                return false
            }
        }
        return dots == 3 && digits > 0 && value <= 255
    }

    private fun Char.isAsciiAlpha(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private data class ParsedUrl(
        val scheme: String,
        val hostWithoutPort: String,
        val hostLower: String,
        val port: String?,
        val pathAndQuery: String,
    )
}
