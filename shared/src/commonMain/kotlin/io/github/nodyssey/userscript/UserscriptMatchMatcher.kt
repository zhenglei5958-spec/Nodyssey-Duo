package io.github.nodyssey.userscript

/**
 * Pure Kotlin URL matcher for `@match`, `@exclude`, `@include`, and `@connect` allowlists.
 */
object UserscriptMatchMatcher {
    private val URL_REGEX = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*)://([^/?#]+)(/[^#]*)?(?:#.*)?$""")

    /** True when [meta] matches [url] and is not excluded by `@exclude`. */
    fun matchesScript(
        meta: UserscriptMeta,
        url: String,
    ): Boolean {
        val parsed = parseUrl(url) ?: return false
        if (parsed.scheme != "http" && parsed.scheme != "https") return false
        if (meta.exclude.any { matchesPattern(it, parsed, url) }) return false
        val targets = meta.match + meta.include
        return targets.any { matchesPattern(it, parsed, url) }
    }

    /** True when [pattern] (standard match pattern or simple glob / `/regex/`) matches [url]. */
    fun matchesPattern(
        pattern: String,
        url: String,
    ): Boolean {
        val parsed = parseUrl(url) ?: return false
        return matchesPattern(pattern, parsed, url)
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
    fun hostOf(url: String): String? = parseUrl(url)?.hostWithoutPort?.lowercase()

    /** Returns true if [url] uses HTTPS with a valid non-empty host. */
    fun isHttpsUrl(url: String): Boolean {
        val parsed = parseUrl(url.trim()) ?: return false
        return parsed.scheme == "https" && parsed.hostWithoutPort.isNotBlank()
    }

    private fun matchesPattern(
        rawPattern: String,
        url: ParsedUrl,
        fullUrl: String,
    ): Boolean {
        val pattern = rawPattern.trim()
        if (pattern.isEmpty()) return false
        if (pattern == "<all_urls>") return url.scheme == "http" || url.scheme == "https"

        // `/regex/` form supported by Tampermonkey `@include` / `@exclude`
        if (pattern.length >= 3 && pattern.startsWith("/") && pattern.endsWith("/")) {
            val body = pattern.substring(1, pattern.length - 1)
            return body.isNotEmpty() && runCatching { Regex(body).containsMatchIn(fullUrl) }.getOrDefault(false)
        }

        val matchParts = URL_REGEX.matchEntire(pattern)
        if (matchParts == null) {
            return globToRegex(pattern).matches(fullUrl)
        }

        val schemePat = matchParts.groupValues[1].lowercase()
        val hostPat = matchParts.groupValues[2].lowercase()
        val pathPat = matchParts.groupValues[3].ifEmpty { "/" }

        val schemeOk =
            when (schemePat) {
                "*" -> url.scheme == "http" || url.scheme == "https"
                else -> schemePat == url.scheme
            }
        if (!schemeOk) return false

        val hostOk = matchHost(hostPat, url.hostWithoutPort.lowercase(), url.port)
        if (!hostOk) return false

        return globToRegex(pathPat).matches(url.pathAndQuery)
    }

    private fun matchHost(
        hostPattern: String,
        targetHost: String,
        targetPort: String?,
    ): Boolean {
        val (patHost, patPort) = splitHostPort(hostPattern)
        if (patPort != null && patPort != "*" && patPort != targetPort) return false

        return when {
            patHost == "*" -> true

            patHost.startsWith("*.") -> {
                val base = patHost.removePrefix("*.")
                targetHost == base || targetHost.endsWith(".$base")
            }

            patHost.contains('*') -> globToRegex(patHost).matches(targetHost)

            else -> targetHost == patHost
        }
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

    private fun parseUrl(raw: String): ParsedUrl? {
        val trimmed = raw.trim()
        val m = URL_REGEX.matchEntire(trimmed) ?: return null
        val scheme = m.groupValues[1].lowercase()
        val authority = m.groupValues[2]
        val path = m.groupValues[3].ifEmpty { "/" }
        val (host, port) = splitHostPort(authority.substringAfter('@'))
        if (host.isEmpty()) return null
        return ParsedUrl(scheme = scheme, hostWithoutPort = host, port = port, pathAndQuery = path)
    }

    private fun globToRegex(pattern: String): Regex {
        val sb = StringBuilder("^")
        for (ch in pattern) {
            if (ch == '*') {
                sb.append(".*")
            } else {
                sb.append(Regex.escape(ch.toString()))
            }
        }
        sb.append("$")
        return Regex(sb.toString())
    }

    private fun isIpLiteral(host: String): Boolean {
        if (':' in host) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }
    }

    private data class ParsedUrl(
        val scheme: String,
        val hostWithoutPort: String,
        val port: String?,
        val pathAndQuery: String,
    )
}
