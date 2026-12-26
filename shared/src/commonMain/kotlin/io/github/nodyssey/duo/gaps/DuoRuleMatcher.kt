package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable

/**
 * Flat-array Aho-Corasick automaton over distinct lowercased literal needles.
 * Scans in single-pass O(N) time and produces the exact same per-needle non-overlapping ranges as
 * repeated `indexOf` scanning.
 */
internal class LiteralAutomaton private constructor(
    val needleCount: Int,
    private val needleLengths: IntArray,
    private val nodeEdgeStart: IntArray,
    private val nodeEdgeCount: IntArray,
    private val edgeChars: CharArray,
    private val edgeTargets: IntArray,
    private val fail: IntArray,
    private val dictLink: IntArray,
    private val nodeOutputHead: IntArray,
    private val outputNeedleId: IntArray,
    private val outputNext: IntArray,
) {
    fun scan(
        haystackLower: String,
        needsRangesMask: BooleanArray?,
        maxMatchesPerNeedle: Int,
    ): AutomatonHits? {
        var state = 0
        var matchedMask: BooleanArray? = null
        var nextFrom: IntArray? = null
        var counts: IntArray? = null
        var rangesByNeedle: Array<MutableList<DuoTextRange>?>? = null

        for (i in 0 until haystackLower.length) {
            state = step(state, haystackLower[i])
            var outState = if (nodeOutputHead[state] >= 0) state else dictLink[state]
            if (outState < 0) continue

            val endExclusive = i + 1
            val mask = matchedMask ?: BooleanArray(needleCount).also { matchedMask = it }
            while (outState >= 0) {
                var outIdx = nodeOutputHead[outState]
                while (outIdx >= 0) {
                    val needleId = outputNeedleId[outIdx]
                    mask[needleId] = true
                    if (needsRangesMask != null && needsRangesMask[needleId]) {
                        val nf = nextFrom ?: IntArray(needleCount).also { nextFrom = it }
                        val ct = counts ?: IntArray(needleCount).also { counts = it }
                        val start = endExclusive - needleLengths[needleId]
                        if (start >= nf[needleId] && ct[needleId] < maxMatchesPerNeedle) {
                            nf[needleId] = endExclusive
                            ct[needleId]++
                            val bucketArr =
                                rangesByNeedle
                                    ?: arrayOfNulls<MutableList<DuoTextRange>>(needleCount).also { rangesByNeedle = it }
                            val bucket =
                                bucketArr[needleId]
                                    ?: mutableListOf<DuoTextRange>().also { bucketArr[needleId] = it }
                            bucket += DuoTextRange(start = start, endExclusive = endExclusive)
                        }
                    }
                    outIdx = outputNext[outIdx]
                }
                outState = dictLink[outState]
            }
        }
        val finalMask = matchedMask ?: return null
        return AutomatonHits(finalMask, rangesByNeedle)
    }

    private fun step(state: Int, ch: Char): Int {
        var s = state
        while (true) {
            val next = findTarget(s, ch)
            if (next >= 0) return next
            if (s == 0) return 0
            s = fail[s]
        }
    }

    private fun findTarget(state: Int, ch: Char): Int {
        val start = nodeEdgeStart[state]
        val count = nodeEdgeCount[state]
        if (count == 0) return -1
        val end = start + count
        if (count <= 4) {
            for (i in start until end) {
                if (edgeChars[i] == ch) return edgeTargets[i]
            }
            return -1
        }
        var lo = start
        var hi = end - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val midCh = edgeChars[mid]
            when {
                midCh < ch -> lo = mid + 1
                midCh > ch -> hi = mid - 1
                else -> return edgeTargets[mid]
            }
        }
        return -1
    }

    internal class AutomatonHits(
        val matched: BooleanArray,
        val rangesByNeedle: Array<MutableList<DuoTextRange>?>?,
    )

    companion object {
        fun build(distinctNeedles: List<String>): LiteralAutomaton? {
            if (distinctNeedles.isEmpty()) return null

            class TempNode {
                val edges = mutableListOf<Pair<Char, Int>>()
                val outputs = mutableListOf<Int>()
            }

            val nodes = mutableListOf(TempNode())
            val lengths = IntArray(distinctNeedles.size)

            distinctNeedles.forEachIndexed { needleId, needle ->
                lengths[needleId] = needle.length
                var curr = 0
                for (ch in needle) {
                    val existing = nodes[curr].edges.firstOrNull { it.first == ch }?.second
                    curr =
                        if (existing != null) {
                            existing
                        } else {
                            val nextIdx = nodes.size
                            nodes += TempNode()
                            nodes[curr].edges += ch to nextIdx
                            nextIdx
                        }
                }
                nodes[curr].outputs += needleId
            }

            val nodeCount = nodes.size
            val nodeEdgeStart = IntArray(nodeCount)
            val nodeEdgeCount = IntArray(nodeCount)
            val totalEdges = nodes.sumOf { it.edges.size }
            val edgeChars = CharArray(totalEdges)
            val edgeTargets = IntArray(totalEdges)

            val nodeOutputHead = IntArray(nodeCount) { -1 }
            val totalOutputs = nodes.sumOf { it.outputs.size }
            val outputNeedleId = IntArray(totalOutputs)
            val outputNext = IntArray(totalOutputs) { -1 }

            var edgeCursor = 0
            var outCursor = 0
            for (u in 0 until nodeCount) {
                val sortedEdges = nodes[u].edges.sortedBy { it.first }
                nodeEdgeStart[u] = edgeCursor
                nodeEdgeCount[u] = sortedEdges.size
                for ((ch, target) in sortedEdges) {
                    edgeChars[edgeCursor] = ch
                    edgeTargets[edgeCursor] = target
                    edgeCursor++
                }
                for (needleId in nodes[u].outputs) {
                    outputNeedleId[outCursor] = needleId
                    outputNext[outCursor] = nodeOutputHead[u]
                    nodeOutputHead[u] = outCursor
                    outCursor++
                }
            }

            val fail = IntArray(nodeCount)
            val dictLink = IntArray(nodeCount) { -1 }
            val automaton = LiteralAutomaton(
                needleCount = distinctNeedles.size,
                needleLengths = lengths,
                nodeEdgeStart = nodeEdgeStart,
                nodeEdgeCount = nodeEdgeCount,
                edgeChars = edgeChars,
                edgeTargets = edgeTargets,
                fail = fail,
                dictLink = dictLink,
                nodeOutputHead = nodeOutputHead,
                outputNeedleId = outputNeedleId,
                outputNext = outputNext,
            )

            val queue = IntArray(nodeCount)
            var head = 0
            var tail = 0
            val rootStart = nodeEdgeStart[0]
            for (e in rootStart until rootStart + nodeEdgeCount[0]) {
                val child = edgeTargets[e]
                fail[child] = 0
                queue[tail++] = child
            }
            while (head < tail) {
                val u = queue[head++]
                val start = nodeEdgeStart[u]
                for (e in start until start + nodeEdgeCount[u]) {
                    val ch = edgeChars[e]
                    val v = edgeTargets[e]
                    val f = automaton.step(fail[u], ch)
                    fail[v] = f
                    dictLink[v] = if (nodeOutputHead[f] >= 0) f else dictLink[f]
                    queue[tail++] = v
                }
            }
            return automaton
        }
    }
}

/**
 * Pre-compiled keyword rules ready for fast repeated evaluation during feed/comment rendering.
 */
@Immutable
class CompiledDuoRules internal constructor(
    private val sourceRules: List<DuoKeywordRule>,
    internal val entries: List<CompiledRule>,
    private val automaton: LiteralAutomaton? = null,
    private val highlightNeedleMask: BooleanArray? = null,
    private val hasHighlightRules: Boolean = false,
    private val hasSuppressRules: Boolean = false,
    private val hasHideRules: Boolean = false,
) {
    internal class CompiledRule(
        val rule: DuoKeywordRule,
        val action: DuoKeywordAction,
        val regex: Regex? = null,
        val needleIds: IntArray = EMPTY_INTS,
    )

    val isEmpty: Boolean get() = entries.isEmpty()

    /** Fast boolean short-circuit predicate for row hiding (`isDuoPostHiddenFast` / hot feed). */
    fun shouldHide(
        text: String,
        scope: DuoRuleScope,
        isFriend: Boolean = false,
    ): Boolean {
        if (!hasHideRules || scope == DuoRuleScope.MAIN_POST || isFriend || text.isEmpty()) return false
        var acHits: LiteralAutomaton.AutomatonHits? = null
        var acScanned = false
        for (entry in entries) {
            if (entry.action != DuoKeywordAction.HIDE) continue
            if (entry.regex != null) {
                if (entry.regex.containsMatchIn(text)) return true
            } else if (automaton != null) {
                if (!acScanned) {
                    acScanned = true
                    acHits = automaton.scan(lowercaseIfNeeded(text), needsRangesMask = null, MAX_MATCHES_PER_RULE)
                }
                val mask = acHits?.matched
                if (mask != null && entry.needleIds.any { mask[it] }) return true
            }
        }
        return false
    }

    /** Evaluates [text] for [scope] with optional friend exemption (friends are highlight-only). */
    fun match(
        text: String,
        scope: DuoRuleScope,
        isFriend: Boolean = false,
    ): DuoKeywordMatchResult {
        if (entries.isEmpty() || text.isEmpty()) return DuoKeywordMatchResult.None
        val allowSuppress = scope != DuoRuleScope.MAIN_POST && !isFriend
        if (!allowSuppress && !hasHighlightRules) return DuoKeywordMatchResult.None
        if (allowSuppress && !hasSuppressRules && !hasHighlightRules) return DuoKeywordMatchResult.None

        val acHits =
            if (automaton != null) {
                val rangeMask = if (hasHighlightRules) highlightNeedleMask else null
                automaton.scan(lowercaseIfNeeded(text), rangeMask, MAX_MATCHES_PER_RULE)
            } else {
                null
            }

        var suppressAction: DuoKeywordAction? = null
        var matched: MutableList<DuoKeywordRule>? = null
        var rawRanges: MutableList<DuoTextRange>? = null

        for (entry in entries) {
            val isHighlightRule = entry.action == DuoKeywordAction.HIGHLIGHT
            if (!isHighlightRule && !allowSuppress) continue

            if (entry.regex != null) {
                if (isHighlightRule) {
                    val ranges = collectRegexRangesOrNull(text, entry.regex) ?: continue
                    (matched ?: mutableListOf<DuoKeywordRule>().also { matched = it }) += entry.rule
                    if (ranges.isNotEmpty()) {
                        (rawRanges ?: mutableListOf<DuoTextRange>().also { rawRanges = it }) += ranges
                    }
                } else {
                    if (!entry.regex.containsMatchIn(text)) continue
                    (matched ?: mutableListOf<DuoKeywordRule>().also { matched = it }) += entry.rule
                    suppressAction = mergeSuppress(suppressAction, entry.action)
                }
            } else {
                val mask = acHits?.matched ?: continue
                var ruleHit = false
                for (id in entry.needleIds) {
                    if (mask[id]) {
                        ruleHit = true
                        if (!isHighlightRule) break
                        acHits.rangesByNeedle?.get(id)?.let { ranges ->
                            (rawRanges ?: mutableListOf<DuoTextRange>().also { rawRanges = it }) += ranges
                        }
                    }
                }
                if (!ruleHit) continue
                (matched ?: mutableListOf<DuoKeywordRule>().also { matched = it }) += entry.rule
                if (!isHighlightRule) {
                    suppressAction = mergeSuppress(suppressAction, entry.action)
                }
            }
        }

        val matchedList = matched ?: return DuoKeywordMatchResult.None
        val mergedRanges = rawRanges?.let(::mergeRanges).orEmpty()
        val finalAction = when {
            suppressAction != null -> suppressAction
            mergedRanges.isNotEmpty() -> DuoKeywordAction.HIGHLIGHT
            else -> null
        }
        return DuoKeywordMatchResult(
            action = finalAction,
            matchedRules = matchedList,
            highlightRanges = mergedRanges,
        )
    }

    private fun mergeSuppress(
        current: DuoKeywordAction?,
        incoming: DuoKeywordAction,
    ): DuoKeywordAction =
        if (incoming == DuoKeywordAction.HIDE || current == DuoKeywordAction.HIDE) {
            DuoKeywordAction.HIDE
        } else {
            DuoKeywordAction.FOLD
        }

    private fun collectRegexRangesOrNull(
        text: String,
        regex: Regex,
    ): List<DuoTextRange>? {
        var found = false
        var ranges: MutableList<DuoTextRange>? = null
        var match = regex.find(text)
        var guard = 0
        while (match != null && guard < MAX_MATCHES_PER_RULE) {
            found = true
            val start = match.range.first
            val end = match.range.last + 1
            if (end > start) {
                (ranges ?: mutableListOf<DuoTextRange>().also { ranges = it }) +=
                    DuoTextRange(start = start, endExclusive = end)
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
        if (!found) return null
        return ranges ?: emptyList()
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

    override fun equals(other: Any?): Boolean =
        this === other || (other is CompiledDuoRules && sourceRules == other.sourceRules)

    override fun hashCode(): Int = sourceRules.hashCode()

    companion object {
        private val EMPTY_INTS = IntArray(0)
        val Empty = CompiledDuoRules(emptyList(), emptyList())
        private const val MAX_MATCHES_PER_RULE = 256

        private fun lowercaseIfNeeded(text: String): String {
            for (i in 0 until text.length) {
                val c = text[i]
                if (c.code < 128) {
                    if (c in 'A'..'Z') return text.lowercase()
                } else if (c.isHighSurrogate() || c.isUpperCase() || c.isTitleCase() || c.lowercaseChar() != c) {
                    return text.lowercase()
                }
            }
            return text
        }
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
        val needleIndex = LinkedHashMap<String, Int>()
        val distinctNeedles = mutableListOf<String>()
        val highlightNeedleIds = mutableListOf<Int>()
        val entries = mutableListOf<CompiledDuoRules.CompiledRule>()
        var hasHighlight = false
        var hasSuppress = false
        var hasHide = false

        for (rule in rules) {
            val trimmed = rule.pattern.trim()
            if (trimmed.isEmpty()) continue
            val action = rule.normalizedAction()
            val regexMatch = REGEX_SYNTAX.matchEntire(trimmed)
            if (regexMatch != null) {
                val regex = compileRegex(regexMatch.groupValues[1], regexMatch.groupValues[2]) ?: continue
                entries += CompiledDuoRules.CompiledRule(
                    rule = rule,
                    action = action,
                    regex = regex,
                )
            } else {
                val literals =
                    trimmed
                        .split(COMMA_SPLIT)
                        .map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                if (literals.isEmpty()) continue
                val ids = IntArray(literals.size)
                for (i in literals.indices) {
                    val lit = literals[i]
                    val id = needleIndex.getOrPut(lit) {
                        val nextId = distinctNeedles.size
                        distinctNeedles += lit
                        nextId
                    }
                    ids[i] = id
                    if (action == DuoKeywordAction.HIGHLIGHT) {
                        highlightNeedleIds += id
                    }
                }
                entries += CompiledDuoRules.CompiledRule(
                    rule = rule,
                    action = action,
                    needleIds = ids,
                )
            }
            if (action == DuoKeywordAction.HIGHLIGHT) {
                hasHighlight = true
            } else {
                hasSuppress = true
                if (action == DuoKeywordAction.HIDE) hasHide = true
            }
        }

        if (entries.isEmpty()) return CompiledDuoRules.Empty
        val automaton = LiteralAutomaton.build(distinctNeedles)
        val rangeMask =
            if (automaton != null && hasHighlight) {
                BooleanArray(distinctNeedles.size).also { mask ->
                    for (id in highlightNeedleIds) mask[id] = true
                }
            } else {
                null
            }
        return CompiledDuoRules(
            sourceRules = rules.toList(),
            entries = entries,
            automaton = automaton,
            highlightNeedleMask = rangeMask,
            hasHighlightRules = hasHighlight,
            hasSuppressRules = hasSuppress,
            hasHideRules = hasHide,
        )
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
