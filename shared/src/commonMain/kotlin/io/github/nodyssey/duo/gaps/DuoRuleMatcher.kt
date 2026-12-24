package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable

/**
 * Pre-compiled keyword rules ready for fast repeated evaluation during feed/comment rendering.
 */
@Immutable
class CompiledDuoRules internal constructor(
    internal val entries: List<CompiledRule>,
) {
    internal data class CompiledRule(
        val rule: DuoKeywordRule,
        val action: DuoKeywordAction,
        val regex: Regex? = null,
        val literalsLower: List<String> = emptyList(),
    )

    val isEmpty: Boolean get() = entries.isEmpty()

    /** Evaluates [text] for [scope] with optional friend exemption (friends are highlight-only). */
    fun match(
        text: String,
        scope: DuoRuleScope,
        isFriend: Boolean = false,
    ): DuoKeywordMatchResult {
        if (entries.isEmpty() || text.isEmpty()) return DuoKeywordMatchResult.None

        val allowSuppress = scope != DuoRuleScope.MAIN_POST && !isFriend
        var suppressAction: DuoKeywordAction? = null
        val matched = mutableListOf<DuoKeywordRule>()
        val rawRanges = mutableListOf<DuoTextRange>()
        var loweredText: String? = null

        for (entry in entries) {
            val isHighlightRule = entry.action == DuoKeywordAction.HIGHLIGHT
            if (!isHighlightRule && !allowSuppress) continue

            val hits = if (entry.regex != null) {
                collectRegexRanges(text, entry.regex)
            } else {
                val haystack = loweredText ?: text.lowercase().also { loweredText = it }
                collectLiteralRanges(haystack, entry.literalsLower)
            }
            if (!hits.matched) continue

            matched += entry.rule
            if (isHighlightRule) {
                rawRanges += hits.ranges
            } else {
                suppressAction = when {
                    entry.action == DuoKeywordAction.HIDE -> DuoKeywordAction.HIDE
                    suppressAction == DuoKeywordAction.HIDE -> DuoKeywordAction.HIDE
                    else -> DuoKeywordAction.FOLD
                }
            }
        }

        if (matched.isEmpty()) return DuoKeywordMatchResult.None

        val mergedRanges = mergeRanges(rawRanges)
        val finalAction = when {
            suppressAction != null -> suppressAction
            mergedRanges.isNotEmpty() -> DuoKeywordAction.HIGHLIGHT
            else -> null
        }
        return DuoKeywordMatchResult(
            action = finalAction,
            matchedRules = matched,
            highlightRanges = mergedRanges,
        )
    }

    private data class RuleMatchHits(
        val matched: Boolean,
        val ranges: List<DuoTextRange>,
    )

    private fun collectRegexRanges(
        text: String,
        regex: Regex,
    ): RuleMatchHits {
        var found = false
        val ranges = mutableListOf<DuoTextRange>()
        var match = regex.find(text)
        var guard = 0
        while (match != null && guard < MAX_MATCHES_PER_RULE) {
            found = true
            val start = match.range.first
            val end = match.range.last + 1
            if (end > start) {
                ranges += DuoTextRange(start = start, endExclusive = end)
            } else {
                // Zero-width regex matched: record no highlight span and advance safely.
                if (start >= text.length) break
                match = regex.find(text, startIndex = start + 1)
                guard++
                continue
            }
            match = match.next()
            guard++
        }
        return RuleMatchHits(matched = found, ranges = ranges)
    }

    private fun collectLiteralRanges(
        haystackLower: String,
        needlesLower: List<String>,
    ): RuleMatchHits {
        val ranges = mutableListOf<DuoTextRange>()
        for (needle in needlesLower) {
            var from = 0
            var guard = 0
            while (from < haystackLower.length && guard < MAX_MATCHES_PER_RULE) {
                val index = haystackLower.indexOf(needle, startIndex = from)
                if (index < 0) break
                val end = index + needle.length
                ranges += DuoTextRange(start = index, endExclusive = end)
                from = end
                guard++
            }
        }
        return RuleMatchHits(matched = ranges.isNotEmpty(), ranges = ranges)
    }

    private fun mergeRanges(ranges: List<DuoTextRange>): List<DuoTextRange> {
        if (ranges.size <= 1) return ranges
        val sorted = ranges.sortedWith(compareBy<DuoTextRange> { it.start }.thenBy { it.endExclusive })
        val merged = mutableListOf<DuoTextRange>()
        var current = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.start <= current.endExclusive) {
                if (next.endExclusive > current.endExclusive) {
                    current = DuoTextRange(current.start, next.endExclusive)
                }
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    companion object {
        val Empty = CompiledDuoRules(emptyList())
        private const val MAX_MATCHES_PER_RULE = 256
    }
}

/**
 * Compiles keyword rules (comma-separated OR literals incl. fullwidth `，`, or `/regex/flags`)
 * and provides low-level list-row rank gating.
 */
object DuoRuleMatcher {
    private val REGEX_SYNTAX = Regex("""^/(.+)/([a-zA-Z]*)$""")
    private val COMMA_SPLIT = Regex("""[，,]""")

    fun compile(rules: List<DuoKeywordRule>): CompiledDuoRules {
        if (rules.isEmpty()) return CompiledDuoRules.Empty
        val compiled = rules.mapNotNull(::compileOne)
        return CompiledDuoRules(compiled)
    }

    fun looksLikeRegexRule(pattern: String): Boolean =
        REGEX_SYNTAX.matches(pattern.trim())

    fun isValidRegexRule(pattern: String): Boolean {
        val match = REGEX_SYNTAX.matchEntire(pattern.trim()) ?: return false
        return compileRegex(match.groupValues[1], match.groupValues[2]) != null
    }

    /**
     * Low-level list-page gate: hides a locked thread row when [enabled] is true and
     * the post's required rank exceeds the signed-in user's rank (defaulting to 0).
     */
    fun shouldHideByRank(
        enabled: Boolean,
        needRank: Int?,
        myRank: Int?,
    ): Boolean {
        if (!enabled || needRank == null) return false
        return needRank > (myRank ?: 0)
    }

    private fun compileOne(rule: DuoKeywordRule): CompiledDuoRules.CompiledRule? {
        val trimmed = rule.pattern.trim()
        if (trimmed.isEmpty()) return null
        val action = rule.normalizedAction()
        val regexMatch = REGEX_SYNTAX.matchEntire(trimmed)
        if (regexMatch != null) {
            val regex = compileRegex(regexMatch.groupValues[1], regexMatch.groupValues[2]) ?: return null
            return CompiledDuoRules.CompiledRule(
                rule = rule,
                action = action,
                regex = regex,
            )
        }
        val literals = trimmed
            .split(COMMA_SPLIT)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (literals.isEmpty()) return null
        return CompiledDuoRules.CompiledRule(
            rule = rule,
            action = action,
            literalsLower = literals,
        )
    }

    private fun compileRegex(
        body: String,
        flags: String,
    ): Regex? {
        if (body.isEmpty()) return null
        val options = mutableSetOf(RegexOption.IGNORE_CASE)
        for (flag in flags) {
            // Ignore JS-specific global/sticky/unicode flags cleanly.
            when (flag.lowercaseChar()) {
                'm' -> options += RegexOption.MULTILINE
                's' -> options += RegexOption.DOT_MATCHES_ALL
                else -> Unit
            }
        }
        return runCatching { Regex(body, options) }.getOrNull()
    }
}
