package io.github.nodyssey.ui.duo.gaps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.duo.gaps.DuoBlacklistMode
import io.github.nodyssey.duo.gaps.DuoGapsStore
import io.github.nodyssey.duo.gaps.DuoRuleScope
import io.github.nodyssey.duo.gaps.DuoTextRange
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.duo_gap_badge_blacklist
import io.github.nodyssey.ui.resources.duo_gap_badge_friend
import io.github.nodyssey.ui.resources.duo_gap_fold_blacklist
import io.github.nodyssey.ui.resources.duo_gap_fold_blacklist_remark
import io.github.nodyssey.ui.resources.duo_gap_fold_hide
import io.github.nodyssey.ui.resources.duo_gap_fold_keyword
import io.github.nodyssey.ui.resources.duo_gap_fold_show
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.TonalTagShape
import io.github.plaza.designsys.component.tonalTagTextStyle
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

/**
 * Predicate for post-list rows combining the low-level rank gate, official blacklist mode,
 * and keyword HIDE action (with automatic friend exemption inside [store]).
 */
fun duoShouldHidePostRow(
    store: DuoGapsStore,
    title: String,
    authorUsername: String?,
    lockLevel: Int?,
    myRank: Int?,
): Boolean {
    if (store.shouldHidePostByRank(needRank = lockLevel, myRank = myRank)) return true
    val blacklist = store.relationStore.activeBlacklistEntryFor(authorUsername)
    if (blacklist?.mode == DuoBlacklistMode.OFFICIAL) return true
    val match = store.evaluateContent(
        text = title,
        scope = DuoRuleScope.POST_LIST_TITLE,
        authorUsername = authorUsername,
    )
    return match.isHidden
}

/** Container tint applied to rows/comments that match a highlight rule. */
@Composable
fun duoHighlightContainerColor(): Color =
    if (LocalPlazaDarkTheme.current) Color(0xFF111C1B) else Color(0xFFF3FBF9)

/**
 * Builds an [AnnotatedString] with keyword highlight spans over [text].
 */
@Composable
fun buildDuoHighlightedText(
    text: String,
    ranges: List<DuoTextRange>,
    highlightColorHex: String? = null,
): AnnotatedString {
    val darkTheme = LocalPlazaDarkTheme.current
    return remember(text, ranges, highlightColorHex, darkTheme) {
        if (ranges.isEmpty() || text.isEmpty()) {
            AnnotatedString(text)
        } else {
            val defaultBg = if (darkTheme) Color(0xFF084843) else Color(0xFFB8EAE0)
            val bg = parseHexColorOrNull(highlightColorHex)?.copy(alpha = if (darkTheme) 0.35f else 0.45f) ?: defaultBg
            val fg = if (darkTheme) Color(0xFFADF0DD) else Color(0xFF0D3D38)

            buildAnnotatedString {
                append(text)
                for (range in ranges) {
                    val start = range.start.coerceIn(0, text.length)
                    val end = range.endExclusive.coerceIn(start, text.length)
                    if (end > start) {
                        addStyle(
                            style = SpanStyle(background = bg, color = fg, fontWeight = FontWeight.Medium),
                            start = start,
                            end = end,
                        )
                    }
                }
            }
        }
    }
}

/** Single-line collapsible divider bar for folded keyword matches. */
@Composable
fun DuoKeywordFoldBar(
    matchedPatterns: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = remember(matchedPatterns) { matchedPatterns.distinct().joinToString(", ") }
    DuoFoldBar(
        reasonText = stringResource(Res.string.duo_gap_fold_keyword, label),
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
    )
}

/** Single-line collapsible divider bar for folded blacklisted authors. */
@Composable
fun DuoBlacklistFoldBar(
    username: String,
    remark: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reason = if (remark.isNotBlank()) {
        stringResource(Res.string.duo_gap_fold_blacklist_remark, username, remark)
    } else {
        stringResource(Res.string.duo_gap_fold_blacklist, username)
    }
    DuoFoldBar(
        reasonText = reason,
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
    )
}

@Composable
private fun DuoFoldBar(
    reasonText: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PlazaIcon(
                imageVector = if (expanded) PlazaIcons.Visibility else PlazaIcons.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = reasonText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(if (expanded) Res.string.duo_gap_fold_hide else Res.string.duo_gap_fold_show),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Inline badge for local friends. */
@Composable
fun DuoFriendBadge(
    modifier: Modifier = Modifier,
    remark: String = "",
    highlightHex: String? = null,
) {
    val accent = remember(highlightHex) { parseHexColorOrNull(highlightHex) ?: Color(0xFFE08A1E) }
    val label = if (remark.isNotBlank()) {
        "${stringResource(Res.string.duo_gap_badge_friend)} · $remark"
    } else {
        stringResource(Res.string.duo_gap_badge_friend)
    }
    TonalTag(
        text = label,
        containerColor = accent.copy(alpha = 0.16f),
        contentColor = accent,
        icon = PlazaIcons.Group,
        modifier = modifier,
    )
}

/** Inline outlined badge for blacklisted users in MARK mode. */
@Composable
fun DuoBlacklistBadge(
    modifier: Modifier = Modifier,
    remark: String = "",
) {
    val darkTheme = LocalPlazaDarkTheme.current
    val ink = if (darkTheme) Color(0xFFE0625C) else Color(0xFF8B1C1C)
    val label = if (remark.isNotBlank()) {
        "${stringResource(Res.string.duo_gap_badge_blacklist)} · $remark"
    } else {
        stringResource(Res.string.duo_gap_badge_blacklist)
    }
    Row(
        modifier = modifier
            .clip(TonalTagShape)
            .background(ink.copy(alpha = 0.1f))
            .border(1.dp, ink.copy(alpha = 0.65f), TonalTagShape)
            .padding(horizontal = 7.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        PlazaIcon(
            imageVector = PlazaIcons.Block,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = label,
            style = tonalTagTextStyle(),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Author name accent tint on post-list rows. */
fun duoAuthorNameColor(
    isFriend: Boolean,
    isBlacklistedMarked: Boolean,
    friendHighlightHex: String? = null,
    darkTheme: Boolean = false,
): Color? = when {
    isFriend -> parseHexColorOrNull(friendHighlightHex) ?: Color(0xFFE08A1E)
    isBlacklistedMarked -> if (darkTheme) Color(0xFFE0625C) else Color(0xFFE5484D)
    else -> null
}

/** Safe parser for `#RRGGBB` / `#AARRGGBB` hex colors. */
fun parseHexColorOrNull(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    val argb = when (clean.length) {
        6 -> clean.toLongOrNull(radix = 16)?.let { 0xFF000000L or it } ?: return null
        8 -> clean.toLongOrNull(radix = 16) ?: return null
        else -> return null
    }
    return Color(argb)
}
