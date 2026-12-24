package io.github.nodyssey.ui.duo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nodyssey.duo.gaps.DuoAccountAssessment
import io.github.nodyssey.duo.gaps.DuoAccountMetricsInput
import io.github.nodyssey.duo.gaps.DuoAccountScorer
import io.github.nodyssey.duo.gaps.DuoGapsStore
import io.github.nodyssey.duo.gaps.DuoRulingsRepository
import io.github.nodyssey.ui.duo.gaps.DuoBlacklistBadge
import io.github.nodyssey.ui.duo.gaps.DuoFriendBadge
import io.github.nodyssey.ui.duo.gaps.DuoRulingsCard
import io.github.nodyssey.ui.duo.gaps.DuoScoreBadge
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.duo_nav_blacklist_add
import io.github.nodyssey.ui.resources.duo_nav_blacklist_remove
import io.github.nodyssey.ui.resources.duo_nav_friend_add
import io.github.nodyssey.ui.resources.duo_nav_friend_remove
import io.github.nodyssey.ui.resources.duo_nav_score_failed
import io.github.nodyssey.ui.resources.duo_nav_score_loading
import io.github.nodyssey.ui.resources.duo_nav_user_relations_title
import io.github.plaza.core.AppClock
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Compact Duo badge row shown beside a username in feeds and thread floors.
 * Renders nothing when the user has neither a friend nor a blacklist entry.
 */
@Composable
fun DuoAuthorRelationBadges(
    store: DuoGapsStore?,
    username: String?,
    modifier: Modifier = Modifier,
) {
    if (store == null || username.isNullOrBlank()) return
    val relations by store.relations.collectAsState()
    val friend = if (relations.settings.friendsEnabled) relations.friends[username] else null
    val blacklist = if (relations.settings.blacklistEnabled) relations.blacklist[username] else null
    if (friend == null && blacklist == null) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (friend != null) {
            DuoFriendBadge(remark = friend.remark, highlightHex = relations.settings.friendsHighlightHex)
        }
        if (blacklist != null) {
            DuoBlacklistBadge(remark = blacklist.remark)
        }
    }
}

/**
 * Duo extras embedded on a user space page:
 * - Heuristic dual-dimension reference score badge (tappable for breakdown sheet)
 * - Quick Friend / Blacklist toggles (for other users)
 * - Public moderation / rulings card (`ns-ruling.z1rconium.com`)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuoUserSpacePanel(
    uid: Long,
    username: String,
    isSelf: Boolean,
    fallbackMetrics: DuoAccountMetricsInput,
    scoreFetcher: (suspend (Long) -> DuoAccountMetricsInput?)?,
    rulingsRepository: DuoRulingsRepository?,
    gapsStore: DuoGapsStore?,
    modifier: Modifier = Modifier,
) {
    if (username.isBlank()) return
    val scope = rememberCoroutineScope()
    var assessment by remember(uid, fallbackMetrics) {
        mutableStateOf<DuoAccountAssessment?>(null)
    }
    var scoreLoading by remember(uid) { mutableStateOf(scoreFetcher != null) }
    var scoreFailed by remember(uid) { mutableStateOf(false) }

    LaunchedEffect(uid, scoreFetcher, fallbackMetrics) {
        val now = AppClock.System.nowMillis()
        if (scoreFetcher != null) {
            scoreLoading = true
            scoreFailed = false
            val fetched = scoreFetcher(uid)
            val resolved = fetched ?: fallbackMetrics
            if (fetched == null && fallbackMetrics.stars == null) {
                scoreFailed = true
            }
            assessment = DuoAccountScorer.evaluate(resolved, now)
            scoreLoading = false
        } else {
            assessment = DuoAccountScorer.evaluate(fallbackMetrics, now)
        }
    }

    LaunchedEffect(gapsStore) {
        gapsStore?.load()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (scoreLoading && assessment == null) {
            Text(
                text = stringResource(Res.string.duo_nav_score_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            assessment?.let { evaluated ->
                DuoScoreBadge(
                    assessment = evaluated,
                    username = username,
                )
            }
            if (scoreFailed) {
                Text(
                    text = stringResource(Res.string.duo_nav_score_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!isSelf && gapsStore != null) {
            val relations by gapsStore.relations.collectAsState()
            val isFriend = relations.friends.containsKey(username)
            val isBlacklisted = relations.blacklist.containsKey(username)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(Res.string.duo_nav_user_relations_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = isFriend,
                        onClick = {
                            scope.launch {
                                if (isFriend) {
                                    gapsStore.removeFriend(username)
                                } else {
                                    gapsStore.addOrUpdateFriend(username = username, remark = "")
                                }
                            }
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (isFriend) Res.string.duo_nav_friend_remove else Res.string.duo_nav_friend_add,
                                ),
                            )
                        },
                    )
                    FilterChip(
                        selected = isBlacklisted,
                        onClick = {
                            scope.launch {
                                if (isBlacklisted) {
                                    gapsStore.removeBlacklist(username)
                                } else {
                                    gapsStore.addOrUpdateBlacklist(
                                        username = username,
                                        remark = "",
                                        userId = uid.toString(),
                                    )
                                }
                            }
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (isBlacklisted) Res.string.duo_nav_blacklist_remove else Res.string.duo_nav_blacklist_add,
                                ),
                            )
                        },
                    )
                }
            }
        }

        if (rulingsRepository != null) {
            DuoRulingsCard(
                username = username,
                repository = rulingsRepository,
            )
        }
    }
}
