package io.github.nodyssey.ui.duo.gaps

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nodyssey.duo.gaps.DuoRulingRecord
import io.github.nodyssey.duo.gaps.DuoRulingTone
import io.github.nodyssey.duo.gaps.DuoRulingsRepository
import io.github.nodyssey.duo.gaps.DuoRulingsResult
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.duo_gap_ruling_card_title
import io.github.nodyssey.ui.resources.duo_gap_ruling_date_unknown
import io.github.nodyssey.ui.resources.duo_gap_ruling_empty
import io.github.nodyssey.ui.resources.duo_gap_ruling_error
import io.github.nodyssey.ui.resources.duo_gap_ruling_error_status
import io.github.nodyssey.ui.resources.duo_gap_ruling_loading
import io.github.nodyssey.ui.resources.duo_gap_ruling_other_action
import io.github.nodyssey.ui.resources.duo_gap_ruling_reason
import io.github.nodyssey.ui.resources.duo_gap_ruling_refresh
import io.github.nodyssey.ui.resources.duo_gap_ruling_sheet_title
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerDivider
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

private sealed interface RulingsCardState {
    data object Loading : RulingsCardState

    data class Loaded(val records: List<DuoRulingRecord>) : RulingsCardState

    data class Failed(val statusCode: Int?) : RulingsCardState
}

/**
 * Per-user moderation record card backed by [DuoRulingsRepository].
 * Displays loading, empty, error-retry, and tone-colored record states.
 */
@Composable
fun DuoRulingsCard(
    username: String,
    repository: DuoRulingsRepository,
    modifier: Modifier = Modifier,
    autoLoad: Boolean = true,
) {
    var state by remember(username) { mutableStateOf<RulingsCardState>(RulingsCardState.Loading) }
    var reloadKey by remember(username) { mutableIntStateOf(0) }
    val darkTheme = LocalPlazaDarkTheme.current
    val eink = LocalEinkMode.current
    val sizeSpec = if (eink) snap<IntSize>() else spring<IntSize>(dampingRatio = 0.92f, stiffness = 560f)

    LaunchedEffect(username, repository, reloadKey, autoLoad) {
        if (!autoLoad && reloadKey == 0) return@LaunchedEffect
        state = RulingsCardState.Loading
        val result = repository.fetch(username = username, forceRefresh = reloadKey > 0)
        state = when (result) {
            is DuoRulingsResult.Success -> RulingsCardState.Loaded(result.records)
            is DuoRulingsResult.Error -> RulingsCardState.Failed(result.statusCode)
        }
    }

    LayerCard(modifier = modifier.animateContentSize(animationSpec = sizeSpec)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                PlazaIcon(
                    imageVector = PlazaIcons.Gavel,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(Res.string.duo_gap_ruling_card_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            IconButton(
                onClick = { reloadKey++ },
                modifier = Modifier.size(32.dp),
            ) {
                PlazaIcon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(Res.string.duo_gap_ruling_refresh),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        AnimatedContent(
            targetState = state,
            transitionSpec = {
                val fadeSpec = if (eink) snap<Float>() else spring<Float>(dampingRatio = 0.92f, stiffness = 560f)
                (fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec)).using(SizeTransform(clip = false) { _, _ -> sizeSpec })
            },
            label = "duo-rulings-state",
        ) { current ->
            when (current) {
                RulingsCardState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.padding(vertical = Spacing.xs),
                    ) {
                        PlazaSpinner(size = 18.dp, strokeWidth = 2.dp)
                        Text(
                            text = stringResource(Res.string.duo_gap_ruling_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is RulingsCardState.Failed -> {
                    val label = current.statusCode?.let { code ->
                        stringResource(Res.string.duo_gap_ruling_error_status, code)
                    } ?: stringResource(Res.string.duo_gap_ruling_error)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { reloadKey++ }
                            .padding(vertical = Spacing.xs),
                    )
                }

                is RulingsCardState.Loaded -> {
                    if (current.records.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.duo_gap_ruling_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = Spacing.xs),
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            current.records.forEachIndexed { index, record ->
                                if (index > 0) {
                                    LayerDivider(startInset = 0.dp)
                                }
                                RulingRecordRow(record = record, darkTheme = darkTheme)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Modal sheet presenting [DuoRulingsCard] for [username]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuoRulingsSheet(
    username: String,
    repository: DuoRulingsRepository,
    onDismiss: () -> Unit,
) {
    PlazaSheet(
        onDismiss = onDismiss,
        title = stringResource(Res.string.duo_gap_ruling_sheet_title, username),
        fitNativeSheetContent = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl, vertical = Spacing.sm)
                .padding(bottom = Spacing.lg),
        ) {
            DuoRulingsCard(
                username = username,
                repository = repository,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RulingRecordRow(
    record: DuoRulingRecord,
    darkTheme: Boolean,
) {
    val dateLabel = record.dateShanghai ?: stringResource(Res.string.duo_gap_ruling_date_unknown)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (record.isFallback || record.parts.isEmpty()) {
                val color = rulingToneInk(DuoRulingTone.NEUTRAL, darkTheme)
                TonalTag(
                    text = stringResource(Res.string.duo_gap_ruling_other_action),
                    containerColor = color.copy(alpha = 0.14f),
                    contentColor = color,
                )
            } else {
                record.parts.forEach { part ->
                    val ink = rulingToneInk(part.tone, darkTheme)
                    TonalTag(
                        text = part.text,
                        containerColor = ink.copy(alpha = 0.14f),
                        contentColor = ink,
                    )
                }
            }
        }
        record.reason?.let { reason ->
            Text(
                text = stringResource(Res.string.duo_gap_ruling_reason, reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun rulingToneInk(
    tone: DuoRulingTone,
    darkTheme: Boolean,
): Color = when (tone) {
    DuoRulingTone.WARNING -> if (darkTheme) Color(0xFFEAB48C) else Color(0xFF945123)
    DuoRulingTone.POSITIVE -> if (darkTheme) Color(0xFF7ED9A8) else Color(0xFF197447)
    DuoRulingTone.CATEGORY -> if (darkTheme) Color(0xFF94C3FF) else Color(0xFF245C9A)
    DuoRulingTone.NEUTRAL -> if (darkTheme) Color(0xFFE8EDF4) else Color(0xFF253144)
}
