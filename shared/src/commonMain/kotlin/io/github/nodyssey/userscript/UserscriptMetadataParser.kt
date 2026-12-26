package io.github.nodyssey.userscript

/**
 * Pure Kotlin parser for standard `==UserScript==` metadata blocks and dotted version strings.
 */
object UserscriptMetadataParser {
    private const val HEADER_OPEN = "// ==UserScript=="
    private const val HEADER_CLOSE = "// ==/UserScript=="
    private val DIRECTIVE_REGEX = Regex("""^//\s*@([A-Za-z0-9:_-]+)\s+(.+?)\s*$""")
    private val SLUG_NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val VERSION_TOKEN_REGEX = Regex("""[0-9]+|[A-Za-z]+""")

    /**
     * Parses the metadata header from [source]. Returns `null` if no valid `==UserScript==` block
     * or non-empty `@name` is found.
     */
    fun parse(source: String): UserscriptMeta? {
        val headerLines = extractHeaderLines(source) ?: return null
        val singleValues = mutableMapOf<String, String>()
        val match = mutableListOf<String>()
        val exclude = mutableListOf<String>()
        val include = mutableListOf<String>()
        val require = mutableListOf<String>()
        val grant = mutableListOf<String>()
        val connect = mutableListOf<String>()

        for (rawLine in headerLines) {
            val matchResult = DIRECTIVE_REGEX.matchEntire(rawLine.trim()) ?: continue
            val key = matchResult.groupValues[1].lowercase()
            val value = matchResult.groupValues[2].trim()
            if (value.isEmpty()) continue
            when (key) {
                "match" -> match += value

                "exclude", "exclude-match" -> exclude += value

                "include" -> include += value

                "require" -> require += value

                "grant" -> if (value != "none") grant += value

                "connect" -> connect += value

                else -> if (!singleValues.containsKey(key)) {
                    singleValues[key] = value
                }
            }
        }

        val name = singleValues["name"]?.takeIf { it.isNotBlank() } ?: return null
        return UserscriptMeta(
            name = name,
            namespace = singleValues["namespace"].orEmpty(),
            version = singleValues["version"].orEmpty().ifBlank { "0.0.0" },
            author = singleValues["author"].orEmpty(),
            description = singleValues["description"].orEmpty(),
            match = match.distinct(),
            exclude = exclude.distinct(),
            include = include.distinct(),
            require = require.distinct(),
            grant = grant.distinct(),
            connect = connect.distinct(),
            runAt = UserscriptRunAt.fromHeader(singleValues["run-at"]),
            updateUrl = singleValues["updateurl"],
            downloadUrl = singleValues["downloadurl"],
            icon = singleValues["icon"] ?: singleValues["icon64"],
            homepageUrl = singleValues["homepageurl"] ?: singleValues["homepage"] ?: singleValues["website"],
            rawHeader = headerLines.joinToString("\n"),
        )
    }

    /** Generates a stable script ID derived from `@namespace` + `@name`. */
    fun stableId(meta: UserscriptMeta): String {
        val raw = "${meta.namespace.trim()}|${meta.name.trim()}".lowercase()
        val slug = raw.replace(SLUG_NON_ALNUM_REGEX, "-").trim('-').take(40).ifEmpty { "script" }
        val hash = fnv1a64Hex(raw)
        return "$slug-${hash.take(12)}"
    }

    /**
     * Compares two userscript version strings (e.g. `6.2.7`, `v6.2.5`, `1.0.0-beta.1`).
     * Returns `< 0` if [left] < [right], `0` if equal, `> 0` if [left] > [right].
     */
    fun compareVersions(
        left: String,
        right: String,
    ): Int {
        val cleanLeft = left.trim().removePrefix("v").removePrefix("V")
        val cleanRight = right.trim().removePrefix("v").removePrefix("V")
        if (cleanLeft == cleanRight) return 0

        val (leftCore, leftPre) = splitPreRelease(cleanLeft)
        val (rightCore, rightPre) = splitPreRelease(cleanRight)

        val leftParts = leftCore.split('.').map { it.trim() }
        val rightParts = rightCore.split('.').map { it.trim() }
        val maxLen = maxOf(leftParts.size, rightParts.size)
        for (i in 0 until maxLen) {
            val lPart = leftParts.getOrNull(i) ?: "0"
            val rPart = rightParts.getOrNull(i) ?: "0"
            val cmp = compareSegment(lPart, rPart)
            if (cmp != 0) return cmp
        }

        return when {
            leftPre == rightPre -> 0

            // Release always sorts higher than pre-release.
            leftPre == null -> 1

            rightPre == null -> -1

            else -> comparePreRelease(leftPre, rightPre)
        }
    }

    private fun extractHeaderLines(source: String): List<String>? {
        val firstOpen = source.indexOf(HEADER_OPEN)
        if (firstOpen < 0) return null
        val firstClose = source.indexOf(HEADER_CLOSE, startIndex = firstOpen + HEADER_OPEN.length)
        if (firstClose < 0) return null

        val sliceStart = source.lastIndexOf('\n', startIndex = firstOpen).let { if (it < 0) 0 else it + 1 }
        var inside = false
        val collected = mutableListOf<String>()
        var cursor = sliceStart
        while (cursor <= source.length) {
            val nl = source.indexOf('\n', startIndex = cursor)
            val lineEnd = if (nl < 0) source.length else nl
            val trimmed = source.substring(cursor, lineEnd).trimEnd('\r').removePrefix("\uFEFF").trim()
            if (!inside) {
                if (trimmed == HEADER_OPEN) {
                    inside = true
                    collected += trimmed
                }
            } else {
                collected += trimmed
                if (trimmed == HEADER_CLOSE) return collected
            }
            if (nl < 0) break
            cursor = nl + 1
        }
        return null
    }

    private fun splitPreRelease(version: String): Pair<String, String?> {
        val dash = version.indexOf('-')
        val plus = version.indexOf('+')
        val end = if (plus >= 0) plus else version.length
        return if (dash in 0 until end) {
            version.substring(0, dash) to version.substring(dash + 1, end)
        } else {
            version.substring(0, end) to null
        }
    }

    private fun compareSegment(
        left: String,
        right: String,
    ): Int {
        val lNum = left.toLongOrNull()
        val rNum = right.toLongOrNull()
        if (lNum != null && rNum != null) return lNum.compareTo(rNum)

        val lTokens = VERSION_TOKEN_REGEX.findAll(left).map { it.value }.toList()
        val rTokens = VERSION_TOKEN_REGEX.findAll(right).map { it.value }.toList()
        val max = maxOf(lTokens.size, rTokens.size)
        for (i in 0 until max) {
            val lt = lTokens.getOrNull(i) ?: return -1
            val rt = rTokens.getOrNull(i) ?: return 1
            val ln = lt.toLongOrNull()
            val rn = rt.toLongOrNull()
            val cmp =
                when {
                    ln != null && rn != null -> ln.compareTo(rn)
                    ln != null -> 1
                    rn != null -> -1
                    else -> lt.lowercase().compareTo(rt.lowercase())
                }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun comparePreRelease(
        left: String,
        right: String,
    ): Int {
        val lp = left.split('.')
        val rp = right.split('.')
        val max = maxOf(lp.size, rp.size)
        for (i in 0 until max) {
            val l = lp.getOrNull(i) ?: return -1
            val r = rp.getOrNull(i) ?: return 1
            val ln = l.toLongOrNull()
            val rn = r.toLongOrNull()
            val cmp =
                when {
                    ln != null && rn != null -> ln.compareTo(rn)
                    ln != null -> -1
                    rn != null -> 1
                    else -> l.lowercase().compareTo(r.lowercase())
                }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun fnv1a64Hex(input: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
        val prime = 0x100000001b3L
        for (byte in input.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xffL)
            hash *= prime
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }
}
