package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** High-level rule kind compatible with clean-room keyword export/import maps. */
@Serializable
enum class DuoKeywordRuleType {
    @SerialName("block")
    BLOCK,

    @SerialName("highlight")
    HIGHLIGHT,
}

/** Enforcement action applied when a rule matches. */
@Serializable
enum class DuoKeywordAction {
    @SerialName("fold")
    FOLD,

    @SerialName("hide")
    HIDE,

    @SerialName("highlight")
    HIGHLIGHT,
}

/** Surface where keyword rules are evaluated. */
enum class DuoRuleScope {
    POST_LIST_TITLE,
    MAIN_POST,
    COMMENT,
}

/**
 * One user-defined keyword or `/regex/flags` rule.
 *
 * Literal rules split on ASCII `,` or fullwidth `，` with OR semantics.
 * Matching is always case-insensitive.
 */
@Immutable
@Serializable
data class DuoKeywordRule(
    val pattern: String,
    val type: DuoKeywordRuleType = DuoKeywordRuleType.BLOCK,
    val mode: DuoKeywordAction = defaultActionFor(type),
    val color: String? = null,
    val time: String = "",
) {
    /** Canonical action normalized so `HIGHLIGHT` type always highlights and `BLOCK` defaults to `FOLD`. */
    fun normalizedAction(): DuoKeywordAction = when (type) {
        DuoKeywordRuleType.HIGHLIGHT -> DuoKeywordAction.HIGHLIGHT
        DuoKeywordRuleType.BLOCK -> if (mode == DuoKeywordAction.HIDE) DuoKeywordAction.HIDE else DuoKeywordAction.FOLD
    }

    companion object {
        fun defaultActionFor(type: DuoKeywordRuleType): DuoKeywordAction = when (type) {
            DuoKeywordRuleType.BLOCK -> DuoKeywordAction.FOLD
            DuoKeywordRuleType.HIGHLIGHT -> DuoKeywordAction.HIGHLIGHT
        }
    }
}

/** Inclusive-exclusive character range inside text to highlight. */
@Immutable
data class DuoTextRange(
    val start: Int,
    val endExclusive: Int,
)

@Immutable
data class DuoKeywordMatchResult(
    val action: DuoKeywordAction?,
    val matchedRules: List<DuoKeywordRule>,
    val highlightRanges: List<DuoTextRange>,
) {
    val isHidden: Boolean get() = action == DuoKeywordAction.HIDE
    val isFolded: Boolean get() = action == DuoKeywordAction.FOLD
    val isHighlighted: Boolean get() = action == DuoKeywordAction.HIGHLIGHT || highlightRanges.isNotEmpty()
    val matchedLabels: List<String> get() = matchedRules.map { it.pattern }

    companion object {
        val None = DuoKeywordMatchResult(
            action = null,
            matchedRules = emptyList(),
            highlightRanges = emptyList(),
        )
    }
}

/** Serialized rule payload keyed by pattern string for portable JSON maps. */
@Serializable
data class DuoKeywordRuleEntryJson(
    val type: String = "block",
    val mode: String? = null,
    val color: String? = null,
    val time: String = "",
) {
    fun toRule(pattern: String): DuoKeywordRule {
        val ruleType = if (type.equals("highlight", ignoreCase = true)) {
            DuoKeywordRuleType.HIGHLIGHT
        } else {
            DuoKeywordRuleType.BLOCK
        }
        val ruleMode = when (ruleType) {
            DuoKeywordRuleType.HIGHLIGHT -> DuoKeywordAction.HIGHLIGHT
            DuoKeywordRuleType.BLOCK -> if (mode.equals("hide", ignoreCase = true)) {
                DuoKeywordAction.HIDE
            } else {
                DuoKeywordAction.FOLD
            }
        }
        return DuoKeywordRule(
            pattern = pattern,
            type = ruleType,
            mode = ruleMode,
            color = color,
            time = time,
        )
    }

    companion object {
        fun fromRule(rule: DuoKeywordRule): DuoKeywordRuleEntryJson = DuoKeywordRuleEntryJson(
            type = when (rule.type) {
                DuoKeywordRuleType.BLOCK -> "block"
                DuoKeywordRuleType.HIGHLIGHT -> "highlight"
            },
            mode = when (rule.normalizedAction()) {
                DuoKeywordAction.FOLD -> "fold"
                DuoKeywordAction.HIDE -> "hide"
                DuoKeywordAction.HIGHLIGHT -> null
            },
            color = rule.color,
            time = rule.time,
        )
    }
}
