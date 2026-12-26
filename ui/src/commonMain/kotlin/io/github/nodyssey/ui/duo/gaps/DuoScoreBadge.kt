package io.github.nodyssey.ui.duo.gaps

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nodyssey.duo.gaps.DuoAccountAssessment
import io.github.nodyssey.duo.gaps.DuoAnomalyBand
import io.github.nodyssey.duo.gaps.DuoLevelPalette
import io.github.nodyssey.duo.gaps.DuoScoreBand
import io.github.nodyssey.duo.gaps.DuoScoreWarning
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.duo_gap_anomaly_insufficient
import io.github.nodyssey.ui.resources.duo_gap_anomaly_marked
import io.github.nodyssey.ui.resources.duo_gap_anomaly_moderate
import io.github.nodyssey.ui.resources.duo_gap_anomaly_none
import io.github.nodyssey.ui.resources.duo_gap_anomaly_slight
import io.github.nodyssey.ui.resources.duo_gap_level_badge
import io.github.nodyssey.ui.resources.duo_gap_level_unknown
import io.github.nodyssey.ui.resources.duo_gap_score_anomaly_label
import io.github.nodyssey.ui.resources.duo_gap_score_badge_insufficient
import io.github.nodyssey.ui.resources.duo_gap_score_badge_value
import io.github.nodyssey.ui.resources.duo_gap_score_band_high
import io.github.nodyssey.ui.resources.duo_gap_score_band_insufficient
import io.github.nodyssey.ui.resources.duo_gap_score_band_low
import io.github.nodyssey.ui.resources.duo_gap_score_band_mild
import io.github.nodyssey.ui.resources.duo_gap_score_band_moderate
import io.github.nodyssey.ui.resources.duo_gap_score_band_near_zero
import io.github.nodyssey.ui.resources.duo_gap_score_band_very_high
import io.github.nodyssey.ui.resources.duo_gap_score_band_very_low
import io.github.nodyssey.ui.resources.duo_gap_score_combined_label
import io.github.nodyssey.ui.resources.duo_gap_score_days_value
import io.github.nodyssey.ui.resources.duo_gap_score_detail_age
import io.github.nodyssey.ui.resources.duo_gap_score_detail_age_factor
import io.github.nodyssey.ui.resources.duo_gap_score_detail_combo
import io.github.nodyssey.ui.resources.duo_gap_score_detail_daily_comments
import io.github.nodyssey.ui.resources.duo_gap_score_detail_daily_legs
import io.github.nodyssey.ui.resources.duo_gap_score_detail_daily_posts
import io.github.nodyssey.ui.resources.duo_gap_score_detail_level
import io.github.nodyssey.ui.resources.duo_gap_score_detail_milestones
import io.github.nodyssey.ui.resources.duo_gap_score_detail_stars
import io.github.nodyssey.ui.resources.duo_gap_score_detail_tenure
import io.github.nodyssey.ui.resources.duo_gap_score_disclaimer
import io.github.nodyssey.ui.resources.duo_gap_score_formula_note
import io.github.nodyssey.ui.resources.duo_gap_score_sheet_title
import io.github.nodyssey.ui.resources.duo_gap_score_sheet_title_user
import io.github.nodyssey.ui.resources.duo_gap_score_stability_label
import io.github.nodyssey.ui.resources.duo_gap_score_summary_high
import io.github.nodyssey.ui.resources.duo_gap_score_summary_insufficient
import io.github.nodyssey.ui.resources.duo_gap_score_summary_low
import io.github.nodyssey.ui.resources.duo_gap_score_summary_mild
import io.github.nodyssey.ui.resources.duo_gap_score_summary_moderate
import io.github.nodyssey.ui.resources.duo_gap_score_summary_near_zero
import io.github.nodyssey.ui.resources.duo_gap_score_summary_very_high
import io.github.nodyssey.ui.resources.duo_gap_score_summary_very_low
import io.github.nodyssey.ui.resources.duo_gap_score_warning_combo
import io.github.nodyssey.ui.resources.duo_gap_score_warning_high_legs
import io.github.nodyssey.ui.resources.duo_gap_score_warning_low_activity
import io.github.plaza.designsys.component.InlineBanner
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.TonalTagShape
import io.github.plaza.designsys.component.tonalTagTextStyle
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Compact dual-dimension heuristic reference score pill.
 * Tap opens [DuoScoreDetailSheet] when [showSheetOnTap] is true and [onClick] is null.
 */
@Composable
fun DuoScoreBadge(
    assessment: DuoAccountAssessment,
    modifier: Modifier = Modifier,
    showSheetOnTap: Boolean = true,
    username: String? = null,
    onClick: (() -> Unit)? = null,
) {
    var sheetVisible by rememberSaveable { mutableStateOf(false) }
    val eink = LocalEinkMode.current
    val band = assessment.scoreBand
    val bandLabel = duoScoreBandLabel(band)
    val badgeText = assessment.combinedScore?.let { score ->
        stringResource(Res.string.duo_gap_score_badge_value, score, bandLabel)
    } ?: stringResource(Res.string.duo_gap_score_badge_insufficient)

    val bandBrush = remember(band) {
        Brush.linearGradient(
            listOf(Color(band.startColorHex), Color(band.endColorHex)),
        )
    }
    val backgroundModifier = if (eink) {
        Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
    } else {
        Modifier.background(bandBrush)
    }
    val contentColor = if (eink) MaterialTheme.colorScheme.onSecondaryContainer else Color.White

    val clickableModifier = when {
        onClick != null -> Modifier.clickable(onClick = onClick)
        showSheetOnTap -> Modifier.clickable { sheetVisible = true }
        else -> Modifier
    }

    Row(
        modifier = modifier
            .clip(TonalTagShape)
            .then(backgroundModifier)
            .then(clickableModifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PlazaIcon(
            imageVector = PlazaIcons.Shield,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = badgeText,
            style = tonalTagTextStyle().copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
        )
    }

    if (sheetVisible) {
        DuoScoreDetailSheet(
            assessment = assessment,
            onDismiss = { sheetVisible = false },
            username = username,
        )
    }
}

/** Compact gradient badge for account rank levels 0..6+. */
@Composable
fun DuoLevelBadge(
    level: Int?,
    modifier: Modifier = Modifier,
) {
    val eink = LocalEinkMode.current
    val palette = DuoLevelPalette.forLevel(level)
    val label = if (level != null && level >= 0) {
        stringResource(Res.string.duo_gap_level_badge, level)
    } else {
        stringResource(Res.string.duo_gap_level_unknown)
    }
    val darkInk = level == 2 || level == 3 || level == 5
    val levelBrush = remember(palette) {
        Brush.linearGradient(
            listOf(Color(palette.startColorHex), Color(palette.endColorHex)),
        )
    }
    val bgModifier = if (eink) {
        Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
    } else {
        Modifier.background(levelBrush)
    }
    val contentColor = when {
        eink -> MaterialTheme.colorScheme.onSecondaryContainer
        darkInk -> Color(0xFF1F1606)
        else -> Color.White
    }
    Text(
        text = label,
        style = tonalTagTextStyle().copy(fontWeight = FontWeight.SemiBold),
        color = contentColor,
        modifier = modifier
            .clip(TonalTagShape)
            .then(bgModifier)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Modal detail sheet explaining the dual-dimension indicator breakdown and disclaimer. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DuoScoreDetailSheet(
    assessment: DuoAccountAssessment,
    onDismiss: () -> Unit,
    username: String? = null,
) {
    val title = if (!username.isNullOrBlank()) {
        stringResource(Res.string.duo_gap_score_sheet_title_user, username)
    } else {
        stringResource(Res.string.duo_gap_score_sheet_title)
    }
    val band = assessment.scoreBand
    val eink = LocalEinkMode.current

    PlazaSheet(
        onDismiss = onDismiss,
        title = title,
        fitNativeSheetContent = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = if (eink) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val headerBrush = remember(band) {
                    Brush.linearGradient(
                        listOf(Color(band.startColorHex), Color(band.endColorHex)),
                    )
                }
                val bg = if (eink) {
                    Modifier
                } else {
                    Modifier.background(headerBrush)
                }
                val fg = if (eink) MaterialTheme.colorScheme.onSurface else Color.White
                Column(
                    modifier = bg.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.duo_gap_score_combined_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = fg.copy(alpha = 0.9f),
                        )
                        DuoLevelBadge(level = assessment.level)
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            text = assessment.combinedScore?.toString() ?: "--",
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            color = fg,
                        )
                        Text(
                            text = duoScoreBandLabel(band),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = fg,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(
                        text = duoScoreBandSummary(band),
                        style = MaterialTheme.typography.bodySmall,
                        color = fg.copy(alpha = 0.9f),
                    )
                    Text(
                        text = stringResource(Res.string.duo_gap_score_formula_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg.copy(alpha = 0.75f),
                    )
                }
            }

            assessment.stabilityBreakdown?.let { stability ->
                LayerCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.duo_gap_score_stability_label),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = "${assessment.stabilityScore ?: "--"} / 100",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    assessment.effectiveDays?.let { days ->
                        Text(
                            text = stringResource(Res.string.duo_gap_score_days_value, formatOneDecimal(days)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        MetricLine(stringResource(Res.string.duo_gap_score_detail_age, stability.agePoints))
                        MetricLine(stringResource(Res.string.duo_gap_score_detail_level, stability.levelPoints))
                        MetricLine(stringResource(Res.string.duo_gap_score_detail_stars, stability.starPoints))
                        MetricLine(stringResource(Res.string.duo_gap_score_detail_milestones, stability.milestonePoints))
                        MetricLine(stringResource(Res.string.duo_gap_score_detail_tenure, stability.tenureBonus))
                    }
                }
            }

            assessment.anomalyBreakdown?.let { anomaly ->
                LayerCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.duo_gap_score_anomaly_label),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = "${assessment.anomalyScore ?: "--"} / 100",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if ((assessment.anomalyScore ?: 0) > 20) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    Text(
                        text = duoAnomalyBandLabel(assessment.anomalyBand),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        MetricLine(
                            stringResource(
                                Res.string.duo_gap_score_detail_daily_posts,
                                formatTwoDecimals(anomaly.dailyPosts),
                                anomaly.postPoints,
                            ),
                        )
                        MetricLine(
                            stringResource(
                                Res.string.duo_gap_score_detail_daily_comments,
                                formatTwoDecimals(anomaly.dailyComments),
                                anomaly.commentPoints,
                            ),
                        )
                        MetricLine(
                            stringResource(
                                Res.string.duo_gap_score_detail_daily_legs,
                                formatTwoDecimals(anomaly.dailyLegs),
                                anomaly.legPoints,
                            ),
                        )
                        MetricLine(
                            stringResource(
                                Res.string.duo_gap_score_detail_age_factor,
                                formatTwoDecimals(2.0 - anomaly.ageFactor),
                            ),
                        )
                        MetricLine(
                            stringResource(
                                Res.string.duo_gap_score_detail_combo,
                                anomaly.comboBasePoints,
                                anomaly.newAccountBonusPoints,
                            ),
                        )
                    }
                }
            }

            assessment.warnings.forEach { warning ->
                val message = when (warning) {
                    DuoScoreWarning.HIGH_DAILY_LEGS -> stringResource(Res.string.duo_gap_score_warning_high_legs)
                    DuoScoreWarning.LOW_ACTIVITY -> stringResource(Res.string.duo_gap_score_warning_low_activity)
                    DuoScoreWarning.COMBO_BURST -> stringResource(Res.string.duo_gap_score_warning_combo)
                }
                InlineBanner(
                    text = message,
                    icon = Icons.Default.Warning,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(Res.string.duo_gap_score_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = Spacing.lg),
            )
        }
    }
}

@Composable
private fun MetricLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun duoScoreBandLabel(band: DuoScoreBand): String = when (band) {
    DuoScoreBand.NEAR_ZERO -> stringResource(Res.string.duo_gap_score_band_near_zero)
    DuoScoreBand.VERY_LOW -> stringResource(Res.string.duo_gap_score_band_very_low)
    DuoScoreBand.LOW -> stringResource(Res.string.duo_gap_score_band_low)
    DuoScoreBand.MILD -> stringResource(Res.string.duo_gap_score_band_mild)
    DuoScoreBand.MODERATE -> stringResource(Res.string.duo_gap_score_band_moderate)
    DuoScoreBand.HIGH -> stringResource(Res.string.duo_gap_score_band_high)
    DuoScoreBand.VERY_HIGH -> stringResource(Res.string.duo_gap_score_band_very_high)
    DuoScoreBand.INSUFFICIENT_DATA -> stringResource(Res.string.duo_gap_score_band_insufficient)
}

@Composable
fun duoScoreBandSummary(band: DuoScoreBand): String = when (band) {
    DuoScoreBand.NEAR_ZERO -> stringResource(Res.string.duo_gap_score_summary_near_zero)
    DuoScoreBand.VERY_LOW -> stringResource(Res.string.duo_gap_score_summary_very_low)
    DuoScoreBand.LOW -> stringResource(Res.string.duo_gap_score_summary_low)
    DuoScoreBand.MILD -> stringResource(Res.string.duo_gap_score_summary_mild)
    DuoScoreBand.MODERATE -> stringResource(Res.string.duo_gap_score_summary_moderate)
    DuoScoreBand.HIGH -> stringResource(Res.string.duo_gap_score_summary_high)
    DuoScoreBand.VERY_HIGH -> stringResource(Res.string.duo_gap_score_summary_very_high)
    DuoScoreBand.INSUFFICIENT_DATA -> stringResource(Res.string.duo_gap_score_summary_insufficient)
}

@Composable
fun duoAnomalyBandLabel(band: DuoAnomalyBand): String = when (band) {
    DuoAnomalyBand.NONE -> stringResource(Res.string.duo_gap_anomaly_none)
    DuoAnomalyBand.SLIGHT -> stringResource(Res.string.duo_gap_anomaly_slight)
    DuoAnomalyBand.MODERATE -> stringResource(Res.string.duo_gap_anomaly_moderate)
    DuoAnomalyBand.MARKED -> stringResource(Res.string.duo_gap_anomaly_marked)
    DuoAnomalyBand.INSUFFICIENT_DATA -> stringResource(Res.string.duo_gap_anomaly_insufficient)
}

private fun formatOneDecimal(value: Double): String {
    val scaled = (value * 10.0).roundToLong()
    val sign = if (scaled < 0) "-" else ""
    val whole = abs(scaled) / 10L
    val frac = abs(scaled) % 10L
    return "$sign$whole.$frac"
}

private fun formatTwoDecimals(value: Double): String {
    val scaled = (value * 100.0).roundToLong()
    val sign = if (scaled < 0) "-" else ""
    val whole = abs(scaled) / 100L
    val frac = (abs(scaled) % 100L).toString().padStart(2, '0')
    return "$sign$whole.$frac"
}
