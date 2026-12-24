package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Stable
import io.github.plaza.core.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import kotlin.time.Instant

@Serializable
private data class PersistedKeywordRules(
    val enabled: Boolean = true,
    val rules: Map<String, DuoKeywordRuleEntryJson> = emptyMap(),
)

/**
 * State coordinator for all clean-room Duo gap preferences and local rules.
 *
 * Persists JSON snapshots atomically through [DuoKeyValueStore] with debounced background writes
 * and explicit [flush] support for lifecycle shutdown and deterministic tests.
 */
@Stable
class DuoGapsStore(
    private val keyValueStore: DuoKeyValueStore,
    blockListSync: DuoBlockListSync = NoOpDuoBlockListSync,
    private val clock: AppClock = AppClock.System,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val persistDebounceMillis: Long = 120L,
    private val json: Json = DefaultJson,
) {
    val relationStore: DuoRelationStore = DuoRelationStore(
        blockListSync = blockListSync,
        clock = clock,
        json = json,
    )

    private val persistMutex = Mutex()
    private var rulesSaveJob: Job? = null
    private var lowLevelSaveJob: Job? = null
    private var relationsSaveJob: Job? = null

    @Volatile
    private var rulesDirty = false

    @Volatile
    private var lowLevelDirty = false

    @Volatile
    private var relationsDirty = false

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _keywordFilterEnabled = MutableStateFlow(true)
    val keywordFilterEnabled: StateFlow<Boolean> = _keywordFilterEnabled.asStateFlow()

    private val _keywordRules = MutableStateFlow<List<DuoKeywordRule>>(emptyList())
    val keywordRules: StateFlow<List<DuoKeywordRule>> = _keywordRules.asStateFlow()

    private val _compiledRules = MutableStateFlow(CompiledDuoRules.Empty)
    val compiledRules: StateFlow<CompiledDuoRules> = _compiledRules.asStateFlow()

    private val _lowLevelHideEnabled = MutableStateFlow(true)
    val lowLevelHideEnabled: StateFlow<Boolean> = _lowLevelHideEnabled.asStateFlow()

    val relations: StateFlow<DuoRelationSnapshot> = relationStore.snapshot

    suspend fun load(forceReload: Boolean = false) {
        persistMutex.withLock {
            if (_isLoaded.value && !forceReload) return@withLock

            if (!rulesDirty) {
                val rulesRaw = keyValueStore.read(KEY_RULES)
                if (!rulesDirty && !rulesRaw.isNullOrBlank()) {
                    val decoded = runCatching {
                        json.decodeFromString(PersistedKeywordRules.serializer(), rulesRaw)
                    }.getOrNull()
                    if (decoded != null && !rulesDirty) {
                        _keywordFilterEnabled.value = decoded.enabled
                        val list = decoded.rules.map { (pattern, entry) -> entry.toRule(pattern) }
                        _keywordRules.value = list
                        _compiledRules.value = DuoRuleMatcher.compile(list)
                    }
                }
            }
            if (!lowLevelDirty) {
                val lowLevelRaw = keyValueStore.read(KEY_LOW_LEVEL_HIDE)
                if (!lowLevelDirty && !lowLevelRaw.isNullOrBlank()) {
                    _lowLevelHideEnabled.value = lowLevelRaw.toBooleanStrictOrNull() ?: true
                }
            }
            if (!relationsDirty) {
                val relationsRaw = keyValueStore.read(KEY_RELATIONS)
                if (!relationsDirty && !relationsRaw.isNullOrBlank()) {
                    DuoRelationStore.decodeSnapshot(relationsRaw, json)?.let { snapshot ->
                        if (!relationsDirty) relationStore.replaceSnapshot(snapshot)
                    }
                }
            }
            _isLoaded.value = true
        }
    }

    fun setKeywordFilterEnabled(enabled: Boolean) {
        _keywordFilterEnabled.value = enabled
        scheduleRulesSave()
    }

    fun addOrUpdateRule(
        pattern: String,
        type: DuoKeywordRuleType,
        mode: DuoKeywordAction = DuoKeywordRule.defaultActionFor(type),
        color: String? = null,
    ) {
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return
        val normalizedAction = when (type) {
            DuoKeywordRuleType.HIGHLIGHT -> DuoKeywordAction.HIGHLIGHT
            DuoKeywordRuleType.BLOCK -> if (mode == DuoKeywordAction.HIDE) DuoKeywordAction.HIDE else DuoKeywordAction.FOLD
        }
        val rule = DuoKeywordRule(
            pattern = trimmed,
            type = type,
            mode = normalizedAction,
            color = color,
            time = formatNow(),
        )
        val updated = buildList {
            add(rule)
            addAll(_keywordRules.value.filterNot { it.pattern == trimmed })
        }
        replaceRules(updated)
    }

    fun removeRule(pattern: String) {
        replaceRules(_keywordRules.value.filterNot { it.pattern == pattern })
    }

    fun replaceRules(rules: List<DuoKeywordRule>) {
        _keywordRules.value = rules
        _compiledRules.value = DuoRuleMatcher.compile(rules)
        scheduleRulesSave()
    }

    fun setLowLevelHideEnabled(enabled: Boolean) {
        _lowLevelHideEnabled.value = enabled
        scheduleLowLevelSave()
    }

    fun addOrUpdateFriend(
        username: String,
        remark: String = "",
        userId: String? = null,
    ) {
        relationStore.addOrUpdateFriend(username = username, remark = remark, userId = userId)
        scheduleRelationsSave()
    }

    fun removeFriend(username: String) {
        relationStore.removeFriend(username)
        scheduleRelationsSave()
    }

    suspend fun addOrUpdateBlacklist(
        username: String,
        remark: String = "",
        userId: String? = null,
        mode: DuoBlacklistMode = relations.value.settings.defaultBlacklistMode,
    ): Result<Unit> {
        val result = relationStore.addOrUpdateBlacklist(
            username = username,
            remark = remark,
            userId = userId,
            mode = mode,
        )
        scheduleRelationsSave()
        return result
    }

    suspend fun setBlacklistMode(
        username: String,
        mode: DuoBlacklistMode,
    ): Result<Unit> {
        val result = relationStore.setBlacklistMode(username = username, mode = mode)
        scheduleRelationsSave()
        return result
    }

    suspend fun removeBlacklist(username: String): Result<Unit> {
        val result = relationStore.removeBlacklist(username)
        scheduleRelationsSave()
        return result
    }

    fun updateRelationSettings(transform: (DuoRelationSettings) -> DuoRelationSettings) {
        relationStore.updateSettings(transform)
        scheduleRelationsSave()
    }

    fun exportRelationsJson(): String = relationStore.exportJson()

    fun importRelationsJson(
        rawJson: String,
        merge: Boolean = true,
    ): Result<Int> {
        val result = relationStore.importJson(rawJson = rawJson, merge = merge)
        if (result.isSuccess) {
            scheduleRelationsSave()
        }
        return result
    }

    fun evaluateContent(
        text: String,
        scope: DuoRuleScope,
        authorUsername: String? = null,
    ): DuoKeywordMatchResult {
        if (!_keywordFilterEnabled.value) return DuoKeywordMatchResult.None
        return _compiledRules.value.match(
            text = text,
            scope = scope,
            isFriend = relationStore.isFriend(authorUsername),
        )
    }

    fun shouldHidePostByRank(
        needRank: Int?,
        myRank: Int?,
    ): Boolean = DuoRuleMatcher.shouldHideByRank(
        enabled = _lowLevelHideEnabled.value,
        needRank = needRank,
        myRank = myRank,
    )

    suspend fun flush() {
        rulesSaveJob?.cancel()
        lowLevelSaveJob?.cancel()
        relationsSaveJob?.cancel()
        rulesSaveJob = null
        lowLevelSaveJob = null
        relationsSaveJob = null
        persistMutex.withLock {
            if (!_isLoaded.value && !rulesDirty && !lowLevelDirty && !relationsDirty) return@withLock
            if (rulesDirty) writeRulesNow()
            if (lowLevelDirty) writeLowLevelNow()
            if (relationsDirty) writeRelationsNow()
        }
    }

    private fun scheduleRulesSave() {
        rulesDirty = true
        rulesSaveJob?.cancel()
        rulesSaveJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (rulesDirty) writeRulesNow()
            }
        }
    }

    private fun scheduleLowLevelSave() {
        lowLevelDirty = true
        lowLevelSaveJob?.cancel()
        lowLevelSaveJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (lowLevelDirty) writeLowLevelNow()
            }
        }
    }

    private fun scheduleRelationsSave() {
        relationsDirty = true
        relationsSaveJob?.cancel()
        relationsSaveJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (relationsDirty) writeRelationsNow()
            }
        }
    }

    private suspend fun writeRulesNow() {
        rulesDirty = false
        val map = linkedMapOf<String, DuoKeywordRuleEntryJson>()
        for (rule in _keywordRules.value) {
            map[rule.pattern] = DuoKeywordRuleEntryJson.fromRule(rule)
        }
        val payload = PersistedKeywordRules(
            enabled = _keywordFilterEnabled.value,
            rules = map,
        )
        keyValueStore.write(KEY_RULES, json.encodeToString(PersistedKeywordRules.serializer(), payload))
    }

    private suspend fun writeLowLevelNow() {
        lowLevelDirty = false
        keyValueStore.write(KEY_LOW_LEVEL_HIDE, _lowLevelHideEnabled.value.toString())
    }

    private suspend fun writeRelationsNow() {
        relationsDirty = false
        keyValueStore.write(KEY_RELATIONS, relationStore.exportJson())
    }

    private fun formatNow(): String {
        val dt = Instant.fromEpochMilliseconds(clock.nowMillis()).toLocalDateTime(SHANGHAI_ZONE)
        return "${dt.year}/${dt.month.number.pad()}/${dt.day.pad()} " +
            "${dt.hour.pad()}:${dt.minute.pad()}:${dt.second.pad()}"
    }

    private fun Int.pad(): String = toString().padStart(2, '0')

    companion object {
        const val KEY_RULES = "duo_gaps_keyword_rules_v1"
        const val KEY_LOW_LEVEL_HIDE = "duo_gaps_low_level_hide_v1"
        const val KEY_RELATIONS = "duo_gaps_relations_v1"

        private val SHANGHAI_ZONE = TimeZone.of("Asia/Shanghai")
        private val DefaultJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        }
    }
}
