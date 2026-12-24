package io.github.nodyssey.ui.duo.gaps

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.duo.gaps.DuoBlacklistEntry
import io.github.nodyssey.duo.gaps.DuoBlacklistMode
import io.github.nodyssey.duo.gaps.DuoFriendEntry
import io.github.nodyssey.duo.gaps.DuoGapsStore
import io.github.nodyssey.duo.gaps.DuoKeywordAction
import io.github.nodyssey.duo.gaps.DuoKeywordRule
import io.github.nodyssey.duo.gaps.DuoKeywordRuleType
import io.github.nodyssey.duo.gaps.DuoRuleMatcher
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_copy
import io.github.nodyssey.ui.resources.action_delete
import io.github.nodyssey.ui.resources.action_save
import io.github.nodyssey.ui.resources.duo_gap_keywords_add_btn
import io.github.nodyssey.ui.resources.duo_gap_keywords_empty
import io.github.nodyssey.ui.resources.duo_gap_keywords_enable_desc
import io.github.nodyssey.ui.resources.duo_gap_keywords_enable_title
import io.github.nodyssey.ui.resources.duo_gap_keywords_input_hint
import io.github.nodyssey.ui.resources.duo_gap_keywords_input_label
import io.github.nodyssey.ui.resources.duo_gap_keywords_invalid_regex
import io.github.nodyssey.ui.resources.duo_gap_keywords_label_fold
import io.github.nodyssey.ui.resources.duo_gap_keywords_label_hide
import io.github.nodyssey.ui.resources.duo_gap_keywords_label_highlight
import io.github.nodyssey.ui.resources.duo_gap_keywords_mode_fold
import io.github.nodyssey.ui.resources.duo_gap_keywords_mode_hide
import io.github.nodyssey.ui.resources.duo_gap_keywords_removed
import io.github.nodyssey.ui.resources.duo_gap_keywords_saved
import io.github.nodyssey.ui.resources.duo_gap_keywords_type_block
import io.github.nodyssey.ui.resources.duo_gap_keywords_type_highlight
import io.github.nodyssey.ui.resources.duo_gap_keywords_update_btn
import io.github.nodyssey.ui.resources.duo_gap_low_level_desc
import io.github.nodyssey.ui.resources.duo_gap_low_level_title
import io.github.nodyssey.ui.resources.duo_gap_mode_fold
import io.github.nodyssey.ui.resources.duo_gap_mode_mark
import io.github.nodyssey.ui.resources.duo_gap_mode_official
import io.github.nodyssey.ui.resources.duo_gap_rel_add_blacklist
import io.github.nodyssey.ui.resources.duo_gap_rel_add_friend
import io.github.nodyssey.ui.resources.duo_gap_rel_blacklist_default_mode
import io.github.nodyssey.ui.resources.duo_gap_rel_blacklist_empty
import io.github.nodyssey.ui.resources.duo_gap_rel_blacklist_enable
import io.github.nodyssey.ui.resources.duo_gap_rel_blacklist_header
import io.github.nodyssey.ui.resources.duo_gap_rel_dialog_blacklist_title
import io.github.nodyssey.ui.resources.duo_gap_rel_dialog_friend_title
import io.github.nodyssey.ui.resources.duo_gap_rel_edit
import io.github.nodyssey.ui.resources.duo_gap_rel_export_json
import io.github.nodyssey.ui.resources.duo_gap_rel_exported
import io.github.nodyssey.ui.resources.duo_gap_rel_friends_empty
import io.github.nodyssey.ui.resources.duo_gap_rel_friends_enable
import io.github.nodyssey.ui.resources.duo_gap_rel_friends_enable_desc
import io.github.nodyssey.ui.resources.duo_gap_rel_friends_header
import io.github.nodyssey.ui.resources.duo_gap_rel_import_confirm
import io.github.nodyssey.ui.resources.duo_gap_rel_import_failed
import io.github.nodyssey.ui.resources.duo_gap_rel_import_hint
import io.github.nodyssey.ui.resources.duo_gap_rel_import_json
import io.github.nodyssey.ui.resources.duo_gap_rel_import_merge
import io.github.nodyssey.ui.resources.duo_gap_rel_import_success
import io.github.nodyssey.ui.resources.duo_gap_rel_import_title
import io.github.nodyssey.ui.resources.duo_gap_rel_no_remark
import io.github.nodyssey.ui.resources.duo_gap_rel_remark_label
import io.github.nodyssey.ui.resources.duo_gap_rel_search_hint
import io.github.nodyssey.ui.resources.duo_gap_rel_section_behavior
import io.github.nodyssey.ui.resources.duo_gap_rel_show_block_btn
import io.github.nodyssey.ui.resources.duo_gap_rel_show_friend_btn
import io.github.nodyssey.ui.resources.duo_gap_rel_sync_failed
import io.github.nodyssey.ui.resources.duo_gap_rel_uid_tag
import io.github.nodyssey.ui.resources.duo_gap_rel_userid_label
import io.github.nodyssey.ui.resources.duo_gap_rel_username_label
import io.github.nodyssey.ui.resources.duo_gap_rules_title
import io.github.nodyssey.ui.resources.duo_gap_tab_filter
import io.github.nodyssey.ui.resources.duo_gap_tab_keywords
import io.github.nodyssey.ui.resources.duo_gap_tab_relations
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.ChoiceSegments
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.PillTabRow
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.component.SectionNote
import io.github.plaza.designsys.component.TabLabel
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.component.rememberClipboardCopy
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.readableWidth
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Management screen for Duo gap features: keyword rules (hide/fold/highlight), low-level rank gate,
 * and local friends/blacklist with JSON import/export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuoRulesScreen(
    store: DuoGapsStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appBarState = rememberOneHandAppBarState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val eink = LocalEinkMode.current
    val loaded by store.isLoaded.collectAsStateWithLifecycle()
    LaunchedEffect(store, loaded) {
        if (!loaded) store.load()
    }

    val tabs = listOf(
        TabLabel(stringResource(Res.string.duo_gap_tab_keywords)),
        TabLabel(stringResource(Res.string.duo_gap_tab_filter)),
        TabLabel(stringResource(Res.string.duo_gap_tab_relations)),
    )

    Scaffold(
        modifier = modifier.nestedScroll(appBarState.nestedScrollConnection),
        topBar = {
            AdaptiveTopBar(
                title = stringResource(Res.string.duo_gap_rules_title),
                state = appBarState,
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .readableWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LayerPageGutter, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            PillTabRow(
                selectedTabIndex = selectedTab,
                tabs = tabs,
                onSelect = { selectedTab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    if (eink) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        val direction = if (targetState > initialState) 1 else -1
                        val slideSpec = spring<IntOffset>(dampingRatio = 0.92f, stiffness = 560f)
                        val fadeSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 560f)
                        (slideInHorizontally(slideSpec) { (it / 8) * direction } + fadeIn(fadeSpec)) togetherWith
                            (slideOutHorizontally(slideSpec) { -(it / 8) * direction } + fadeOut(fadeSpec))
                    }
                },
                label = "duo-rules-tab",
            ) { tab ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    when (tab) {
                        0 -> KeywordRulesTab(
                            store = store,
                            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        )

                        1 -> FilterSettingsTab(store = store)

                        else -> RelationsTab(
                            store = store,
                            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeywordRulesTab(
    store: DuoGapsStore,
    onMessage: (String) -> Unit,
) {
    val enabled by store.keywordFilterEnabled.collectAsStateWithLifecycle()
    val rules by store.keywordRules.collectAsStateWithLifecycle()

    var patternInput by rememberSaveable { mutableStateOf("") }
    var ruleTypeIndex by rememberSaveable { mutableIntStateOf(0) } // 0=BLOCK, 1=HIGHLIGHT
    var blockModeIndex by rememberSaveable { mutableIntStateOf(0) } // 0=FOLD, 1=HIDE

    val trimmed = patternInput.trim()
    val looksLikeRegex = DuoRuleMatcher.looksLikeRegexRule(trimmed)
    val invalidRegex = looksLikeRegex && !DuoRuleMatcher.isValidRegexRule(trimmed)
    val isEditingExisting = rules.any { it.pattern == trimmed }
    val savedMsg = stringResource(Res.string.duo_gap_keywords_saved)
    val removedMsg = stringResource(Res.string.duo_gap_keywords_removed)

    GroupedListItem(
        first = true,
        last = true,
        headlineContent = { Text(stringResource(Res.string.duo_gap_keywords_enable_title)) },
        supportingContent = { Text(stringResource(Res.string.duo_gap_keywords_enable_desc)) },
        checked = enabled,
        onCheckedChange = store::setKeywordFilterEnabled,
    )

    LayerCard {
        OutlinedTextField(
            value = patternInput,
            onValueChange = { patternInput = it },
            label = { Text(stringResource(Res.string.duo_gap_keywords_input_label)) },
            placeholder = { Text(stringResource(Res.string.duo_gap_keywords_input_hint)) },
            singleLine = true,
            isError = invalidRegex,
            supportingText = if (invalidRegex) {
                { Text(stringResource(Res.string.duo_gap_keywords_invalid_regex)) }
            } else {
                null
            },
            shape = PlazaFieldDefaults.shape,
            colors = PlazaFieldDefaults.colors(),
            modifier = Modifier.fillMaxWidth(),
        )
        ChoiceSegments(
            labels = listOf(
                stringResource(Res.string.duo_gap_keywords_type_block),
                stringResource(Res.string.duo_gap_keywords_type_highlight),
            ),
            selectedIndex = ruleTypeIndex,
            onSelect = { ruleTypeIndex = it },
        )
        if (ruleTypeIndex == 0) {
            ChoiceSegments(
                labels = listOf(
                    stringResource(Res.string.duo_gap_keywords_mode_fold),
                    stringResource(Res.string.duo_gap_keywords_mode_hide),
                ),
                selectedIndex = blockModeIndex,
                onSelect = { blockModeIndex = it },
            )
        }
        Button(
            onClick = {
                val type = if (ruleTypeIndex == 1) DuoKeywordRuleType.HIGHLIGHT else DuoKeywordRuleType.BLOCK
                val mode = when {
                    type == DuoKeywordRuleType.HIGHLIGHT -> DuoKeywordAction.HIGHLIGHT
                    blockModeIndex == 1 -> DuoKeywordAction.HIDE
                    else -> DuoKeywordAction.FOLD
                }
                store.addOrUpdateRule(pattern = trimmed, type = type, mode = mode)
                patternInput = ""
                onMessage(savedMsg)
            },
            enabled = trimmed.isNotEmpty() && !invalidRegex,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (isEditingExisting) Res.string.duo_gap_keywords_update_btn else Res.string.duo_gap_keywords_add_btn,
                ),
            )
        }
    }

    if (rules.isEmpty()) {
        SectionNote(stringResource(Res.string.duo_gap_keywords_empty))
    } else {
        Column {
            rules.forEachIndexed { index, rule ->
                KeywordRuleRow(
                    rule = rule,
                    first = index == 0,
                    last = index == rules.lastIndex,
                    onEdit = {
                        patternInput = rule.pattern
                        if (rule.type == DuoKeywordRuleType.HIGHLIGHT) {
                            ruleTypeIndex = 1
                        } else {
                            ruleTypeIndex = 0
                            blockModeIndex = if (rule.normalizedAction() == DuoKeywordAction.HIDE) 1 else 0
                        }
                    },
                    onDelete = {
                        store.removeRule(rule.pattern)
                        onMessage(removedMsg)
                    },
                )
            }
        }
    }
}

@Composable
private fun KeywordRuleRow(
    rule: DuoKeywordRule,
    first: Boolean,
    last: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val action = rule.normalizedAction()
    val (tagText, container, content) = when (action) {
        DuoKeywordAction.HIGHLIGHT -> Triple(
            stringResource(Res.string.duo_gap_keywords_label_highlight),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )

        DuoKeywordAction.FOLD -> Triple(
            stringResource(Res.string.duo_gap_keywords_label_fold),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )

        DuoKeywordAction.HIDE -> Triple(
            stringResource(Res.string.duo_gap_keywords_label_hide),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    GroupedListItem(
        first = first,
        last = last,
        onClick = onEdit,
        headlineContent = {
            Text(
                text = rule.pattern,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TonalTag(text = tagText, containerColor = container, contentColor = content)
                if (rule.time.isNotBlank()) {
                    Text(
                        text = rule.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                PlazaIcon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(Res.string.action_delete),
                )
            }
        },
    )
}

@Composable
private fun FilterSettingsTab(store: DuoGapsStore) {
    val lowLevelHide by store.lowLevelHideEnabled.collectAsStateWithLifecycle()
    val relations by store.relations.collectAsStateWithLifecycle()
    val settings = relations.settings

    GroupedListItem(
        first = true,
        last = true,
        headlineContent = { Text(stringResource(Res.string.duo_gap_low_level_title)) },
        supportingContent = { Text(stringResource(Res.string.duo_gap_low_level_desc)) },
        checked = lowLevelHide,
        onCheckedChange = store::setLowLevelHideEnabled,
    )

    SectionLabel(stringResource(Res.string.duo_gap_rel_section_behavior))
    Column {
        GroupedListItem(
            first = true,
            last = false,
            headlineContent = { Text(stringResource(Res.string.duo_gap_rel_friends_enable)) },
            supportingContent = { Text(stringResource(Res.string.duo_gap_rel_friends_enable_desc)) },
            checked = settings.friendsEnabled,
            onCheckedChange = { checked -> store.updateRelationSettings { it.copy(friendsEnabled = checked) } },
        )
        GroupedListItem(
            first = false,
            last = false,
            headlineContent = { Text(stringResource(Res.string.duo_gap_rel_blacklist_enable)) },
            checked = settings.blacklistEnabled,
            onCheckedChange = { checked -> store.updateRelationSettings { it.copy(blacklistEnabled = checked) } },
        )
        GroupedListItem(
            first = false,
            last = false,
            headlineContent = { Text(stringResource(Res.string.duo_gap_rel_show_friend_btn)) },
            checked = settings.showFriendButton,
            onCheckedChange = { checked -> store.updateRelationSettings { it.copy(showFriendButton = checked) } },
        )
        GroupedListItem(
            first = false,
            last = true,
            headlineContent = { Text(stringResource(Res.string.duo_gap_rel_show_block_btn)) },
            checked = settings.showBlockButton,
            onCheckedChange = { checked -> store.updateRelationSettings { it.copy(showBlockButton = checked) } },
        )
    }

    LayerCard {
        Text(
            text = stringResource(Res.string.duo_gap_rel_blacklist_default_mode),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        )
        val modes = listOf(DuoBlacklistMode.FOLD, DuoBlacklistMode.OFFICIAL, DuoBlacklistMode.MARK)
        val selected = modes.indexOf(settings.defaultBlacklistMode).coerceAtLeast(0)
        ChoiceSegments(
            labels = listOf(
                stringResource(Res.string.duo_gap_mode_fold),
                stringResource(Res.string.duo_gap_mode_official),
                stringResource(Res.string.duo_gap_mode_mark),
            ),
            selectedIndex = selected,
            onSelect = { idx ->
                store.updateRelationSettings { it.copy(defaultBlacklistMode = modes[idx]) }
            },
        )
    }
}

private data class FriendEditorState(
    val username: String = "",
    val remark: String = "",
    val userId: String = "",
)

private data class BlacklistEditorState(
    val username: String = "",
    val remark: String = "",
    val userId: String = "",
    val mode: DuoBlacklistMode = DuoBlacklistMode.FOLD,
)

@Composable
private fun RelationsTab(
    store: DuoGapsStore,
    onMessage: (String) -> Unit,
) {
    val snapshot by store.relations.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboardCopy = rememberClipboardCopy()
    var query by rememberSaveable { mutableStateOf("") }
    var editingFriend by remember { mutableStateOf<FriendEditorState?>(null) }
    var editingBlacklist by remember { mutableStateOf<BlacklistEditorState?>(null) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }

    val exportedMsg = stringResource(Res.string.duo_gap_rel_exported)
    val copyLabel = stringResource(Res.string.action_copy)
    val syncFailedFormat = stringResource(Res.string.duo_gap_rel_sync_failed)

    val filteredFriends = remember(snapshot.friends, query) {
        store.relationStore.searchFriends(query)
    }
    val filteredBlacklist = remember(snapshot.blacklist, query) {
        store.relationStore.searchBlacklist(query)
    }

    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        leadingIcon = { PlazaIcon(Icons.Default.Search, contentDescription = null) },
        placeholder = { Text(stringResource(Res.string.duo_gap_rel_search_hint)) },
        singleLine = true,
        shape = PlazaFieldDefaults.shape,
        colors = PlazaFieldDefaults.colors(),
        modifier = Modifier.fillMaxWidth(),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        OutlinedButton(
            onClick = { editingFriend = FriendEditorState() },
            modifier = Modifier.weight(1f),
        ) {
            PlazaIcon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = Spacing.xs))
            Text(stringResource(Res.string.duo_gap_rel_add_friend), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = {
                editingBlacklist = BlacklistEditorState(mode = snapshot.settings.defaultBlacklistMode)
            },
            modifier = Modifier.weight(1f),
        ) {
            PlazaIcon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = Spacing.xs))
            Text(stringResource(Res.string.duo_gap_rel_add_blacklist), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        OutlinedButton(
            onClick = {
                clipboardCopy(copyLabel, store.exportRelationsJson(), exportedMsg)
            },
            modifier = Modifier.weight(1f),
        ) {
            PlazaIcon(PlazaIcons.ContentCopy, contentDescription = null, modifier = Modifier.padding(end = Spacing.xs))
            Text(stringResource(Res.string.duo_gap_rel_export_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { showImportDialog = true },
            modifier = Modifier.weight(1f),
        ) {
            PlazaIcon(PlazaIcons.ContentPaste, contentDescription = null, modifier = Modifier.padding(end = Spacing.xs))
            Text(stringResource(Res.string.duo_gap_rel_import_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    SectionLabel(stringResource(Res.string.duo_gap_rel_friends_header, filteredFriends.size))
    if (filteredFriends.isEmpty()) {
        SectionNote(stringResource(Res.string.duo_gap_rel_friends_empty))
    } else {
        Column {
            filteredFriends.forEachIndexed { index, (username, entry) ->
                FriendRow(
                    username = username,
                    entry = entry,
                    first = index == 0,
                    last = index == filteredFriends.lastIndex,
                    onEdit = {
                        editingFriend = FriendEditorState(
                            username = username,
                            remark = entry.remark,
                            userId = entry.userId.orEmpty(),
                        )
                    },
                    onDelete = { store.removeFriend(username) },
                )
            }
        }
    }

    SectionLabel(stringResource(Res.string.duo_gap_rel_blacklist_header, filteredBlacklist.size))
    if (filteredBlacklist.isEmpty()) {
        SectionNote(stringResource(Res.string.duo_gap_rel_blacklist_empty))
    } else {
        Column {
            filteredBlacklist.forEachIndexed { index, (username, entry) ->
                BlacklistRow(
                    username = username,
                    entry = entry,
                    first = index == 0,
                    last = index == filteredBlacklist.lastIndex,
                    onModeChange = { mode ->
                        scope.launch {
                            val result = store.setBlacklistMode(username, mode)
                            result.exceptionOrNull()?.let { err ->
                                onMessage(syncFailedFormat.replace("%1\$s", err.message.orEmpty()))
                            }
                        }
                    },
                    onEdit = {
                        editingBlacklist = BlacklistEditorState(
                            username = username,
                            remark = entry.remark,
                            userId = entry.userId.orEmpty(),
                            mode = entry.mode,
                        )
                    },
                    onDelete = {
                        scope.launch {
                            val result = store.removeBlacklist(username)
                            result.exceptionOrNull()?.let { err ->
                                onMessage(syncFailedFormat.replace("%1\$s", err.message.orEmpty()))
                            }
                        }
                    },
                )
            }
        }
    }

    editingFriend?.let { draft ->
        FriendEditorDialog(
            initial = draft,
            onSave = { name, remark, uid ->
                store.addOrUpdateFriend(username = name, remark = remark, userId = uid.ifBlank { null })
                editingFriend = null
            },
            onDismiss = { editingFriend = null },
        )
    }

    editingBlacklist?.let { draft ->
        BlacklistEditorDialog(
            initial = draft,
            onSave = { name, remark, uid, mode ->
                editingBlacklist = null
                scope.launch {
                    val result = store.addOrUpdateBlacklist(
                        username = name,
                        remark = remark,
                        userId = uid.ifBlank { null },
                        mode = mode,
                    )
                    result.exceptionOrNull()?.let { err ->
                        onMessage(syncFailedFormat.replace("%1\$s", err.message.orEmpty()))
                    }
                }
            },
            onDismiss = { editingBlacklist = null },
        )
    }

    if (showImportDialog) {
        ImportRelationsDialog(
            onImport = { raw, merge ->
                val result = store.importRelationsJson(raw, merge = merge)
                showImportDialog = false
                result
            },
            onResultMessage = onMessage,
            onDismiss = { showImportDialog = false },
        )
    }
}

@Composable
private fun FriendRow(
    username: String,
    entry: DuoFriendEntry,
    first: Boolean,
    last: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val remarkText = entry.remark.ifBlank { stringResource(Res.string.duo_gap_rel_no_remark) }
    val supportText = buildString {
        append(remarkText)
        entry.userId?.let {
            append(" · ")
            append(stringResource(Res.string.duo_gap_rel_uid_tag, it))
        }
        if (entry.time.isNotBlank()) {
            append(" · ")
            append(entry.time)
        }
    }
    GroupedListItem(
        first = first,
        last = last,
        leadingContent = { UserAvatar(url = null, name = username, size = 36.dp) },
        headlineContent = { Text(username, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(supportText, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row {
                IconButton(onClick = onEdit) {
                    PlazaIcon(Icons.Default.Edit, contentDescription = stringResource(Res.string.duo_gap_rel_edit))
                }
                IconButton(onClick = onDelete) {
                    PlazaIcon(Icons.Default.Delete, contentDescription = stringResource(Res.string.action_delete))
                }
            }
        },
    )
}

@Composable
private fun BlacklistRow(
    username: String,
    entry: DuoBlacklistEntry,
    first: Boolean,
    last: Boolean,
    onModeChange: (DuoBlacklistMode) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val remarkText = entry.remark.ifBlank { stringResource(Res.string.duo_gap_rel_no_remark) }
    GroupedListItem(
        first = first,
        last = last,
        leadingContent = { UserAvatar(url = null, name = username, size = 36.dp) },
        headlineContent = { Text(username, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(remarkText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FilterChip(
                        selected = entry.mode == DuoBlacklistMode.FOLD,
                        onClick = { onModeChange(DuoBlacklistMode.FOLD) },
                        label = { Text(stringResource(Res.string.duo_gap_mode_fold)) },
                    )
                    FilterChip(
                        selected = entry.mode == DuoBlacklistMode.OFFICIAL,
                        onClick = { onModeChange(DuoBlacklistMode.OFFICIAL) },
                        label = { Text(stringResource(Res.string.duo_gap_mode_official)) },
                    )
                    FilterChip(
                        selected = entry.mode == DuoBlacklistMode.MARK,
                        onClick = { onModeChange(DuoBlacklistMode.MARK) },
                        label = { Text(stringResource(Res.string.duo_gap_mode_mark)) },
                    )
                }
            }
        },
        trailingContent = {
            Row {
                IconButton(onClick = onEdit) {
                    PlazaIcon(Icons.Default.Edit, contentDescription = stringResource(Res.string.duo_gap_rel_edit))
                }
                IconButton(onClick = onDelete) {
                    PlazaIcon(Icons.Default.Delete, contentDescription = stringResource(Res.string.action_delete))
                }
            }
        },
    )
}

@Composable
private fun FriendEditorDialog(
    initial: FriendEditorState,
    onSave: (username: String, remark: String, userId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember(initial) { mutableStateOf(initial.username) }
    var remark by remember(initial) { mutableStateOf(initial.remark) }
    var userId by remember(initial) { mutableStateOf(initial.userId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.duo_gap_rel_dialog_friend_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_username_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_remark_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_userid_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(username, remark, userId) },
                enabled = username.trim().isNotEmpty(),
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
private fun BlacklistEditorDialog(
    initial: BlacklistEditorState,
    onSave: (username: String, remark: String, userId: String, mode: DuoBlacklistMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember(initial) { mutableStateOf(initial.username) }
    var remark by remember(initial) { mutableStateOf(initial.remark) }
    var userId by remember(initial) { mutableStateOf(initial.userId) }
    val modes = listOf(DuoBlacklistMode.FOLD, DuoBlacklistMode.OFFICIAL, DuoBlacklistMode.MARK)
    var modeIndex by remember(initial) { mutableIntStateOf(modes.indexOf(initial.mode).coerceAtLeast(0)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.duo_gap_rel_dialog_blacklist_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_username_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_remark_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text(stringResource(Res.string.duo_gap_rel_userid_label)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                ChoiceSegments(
                    labels = listOf(
                        stringResource(Res.string.duo_gap_mode_fold),
                        stringResource(Res.string.duo_gap_mode_official),
                        stringResource(Res.string.duo_gap_mode_mark),
                    ),
                    selectedIndex = modeIndex,
                    onSelect = { modeIndex = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(username, remark, userId, modes[modeIndex]) },
                enabled = username.trim().isNotEmpty(),
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ImportRelationsDialog(
    onImport: (rawJson: String, merge: Boolean) -> Result<Int>,
    onResultMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var rawJson by remember { mutableStateOf("") }
    var merge by remember { mutableStateOf(true) }
    val successFormat = stringResource(Res.string.duo_gap_rel_import_success)
    val failedMsg = stringResource(Res.string.duo_gap_rel_import_failed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.duo_gap_rel_import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    placeholder = { Text(stringResource(Res.string.duo_gap_rel_import_hint)) },
                    minLines = 4,
                    maxLines = 8,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.duo_gap_rel_import_merge),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = merge, onCheckedChange = { merge = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val result = onImport(rawJson, merge)
                    result.fold(
                        onSuccess = { count -> onResultMessage(successFormat.replace("%1\$d", count.toString())) },
                        onFailure = { onResultMessage(failedMsg) },
                    )
                },
                enabled = rawJson.isNotBlank(),
            ) {
                Text(stringResource(Res.string.duo_gap_rel_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
