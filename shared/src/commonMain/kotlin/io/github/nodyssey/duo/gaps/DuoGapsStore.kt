package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Stable
import io.github.plaza.core.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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

    private data class SaveJobs(
        val rules: Job? = null,
        val lowLevel: Job? = null,
        val relations: Job? = null,
    )

    private val persistMutex = Mutex()
    private val jobState = MutableStateFlow(SaveJobs())

    private val rulesMutationGen = MutableStateFlow(0L)
    private var rulesPersistedGen = 0L

    private val lowLevelMutationGen = MutableStateFlow(0L)
    private var lowLevelPersistedGen = 0L

    private val relationsMutationGen = MutableStateFlow(0L)
    private var relationsPersistedGen = 0L

    private val isRulesDirty: Boolean get() = rulesMutationGen.value > rulesPersistedGen
    private val isLowLevelDirty: Boolean get() = lowLevelMutationGen.value > lowLevelPersistedGen
    private val isRelationsDirty: Boolean get() = relationsMutationGen.value > relationsPersistedGen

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
        if (_isLoaded.value && !forceReload) return

        persistMutex.withLock {
            if (_isLoaded.value && !forceReload) return@withLock

            val needRules = !isRulesDirty
            val needLowLevel = !isLowLevelDirty
            val needRelations = !isRelationsDirty

            val (rulesRaw, lowLevelRaw, relationsRaw) = coroutineScope {
                val r1 = async { if (needRules) keyValueStore.read(KEY_RULES) else null }
                val r2 = async { if (needLowLevel) keyValueStore.read(KEY_LOW_LEVEL_HIDE) else null }
                val r3 = async { if (needRelations) keyValueStore.read(KEY_RELATIONS) else null }
                Triple(r1.await(), r2.await(), r3.await())
            }

            val (parsedRules, parsedCompiled, parsedRelations) = withContext(Dispatchers.Default) {
                val decodedRules =
                    if (!isRulesDirty && !rulesRaw.isNullOrBlank()) {
                        runCatching {
                            json.decodeFromString(PersistedKeywordRules.serializer(), rulesRaw)
                        }.getOrNull()
                    } else {
                        null
                    }
                val ruleList = decodedRules?.rules?.map { (pattern, entry) -> entry.toRule(pattern) }
                val compiled = ruleList?.let(DuoRuleMatcher::compile)
                val relSnapshot =
                    if (!isRelationsDirty && !relationsRaw.isNullOrBlank()) {
                        DuoRelationStore.decodeSnapshot(relationsRaw, json)
                    } else {
                        null
                    }
                Triple(decodedRules?.let { it.enabled to ruleList!! }, compiled, relSnapshot)
            }

            if (!isRulesDirty && parsedRules != null && parsedCompiled != null) {
                _keywordFilterEnabled.value = parsedRules.first
                _keywordRules.value = parsedRules.second
                _compiledRules.value = parsedCompiled
            }
            if (!isLowLevelDirty && !lowLevelRaw.isNullOrBlank()) {
                _lowLevelHideEnabled.value = lowLevelRaw.toBooleanStrictOrNull() ?: true
            }
            if (!isRelationsDirty && parsedRelations != null) {
                relationStore.replaceSnapshot(parsedRelations)
            }
            _isLoaded.value = true
        }
    }

    fun setKeywordFilterEnabled(enabled: Boolean) {
        if (_keywordFilterEnabled.value == enabled) return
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
        val current = _keywordRules.value
        if (current.none { it.pattern == pattern }) return
        replaceRules(current.filterNot { it.pattern == pattern })
    }

    fun replaceRules(rules: List<DuoKeywordRule>) {
        if (_keywordRules.value == rules && _isLoaded.value) return
        _keywordRules.value = rules
        _compiledRules.value = DuoRuleMatcher.compile(rules)
        scheduleRulesSave()
    }

    fun setLowLevelHideEnabled(enabled: Boolean) {
        if (_lowLevelHideEnabled.value == enabled) return
        _lowLevelHideEnabled.value = enabled
        scheduleLowLevelSave()
    }

    fun addOrUpdateFriend(
        username: String,
        remark: String = "",
        userId: String? = null,
    ) {
        val before = relationStore.snapshot.value
        relationStore.addOrUpdateFriend(username = username, remark = remark, userId = userId)
        if (relationStore.snapshot.value !== before) {
            scheduleRelationsSave()
        }
    }

    fun removeFriend(username: String) {
        if (relationStore.removeFriend(username)) {
            scheduleRelationsSave()
        }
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
        val before = relationStore.snapshot.value
        relationStore.updateSettings(transform)
        if (relationStore.snapshot.value != before) {
            scheduleRelationsSave()
        }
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
        val prev = jobState.getAndUpdate { SaveJobs() }
        prev.rules?.cancel()
        prev.lowLevel?.cancel()
        prev.relations?.cancel()
        persistMutex.withLock {
            if (!_isLoaded.value && !isRulesDirty && !isLowLevelDirty && !isRelationsDirty) return@withLock
            if (isRulesDirty) writeRulesNow()
            if (isLowLevelDirty) writeLowLevelNow()
            if (isRelationsDirty) writeRelationsNow()
        }
    }

    private fun scheduleRulesSave() {
        rulesMutationGen.update { it + 1L }
        val nextJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (isRulesDirty) writeRulesNow()
            }
        }
        jobState.getAndUpdate { it.copy(rules = nextJob) }.rules?.cancel()
    }

    private fun scheduleLowLevelSave() {
        lowLevelMutationGen.update { it + 1L }
        val nextJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (isLowLevelDirty) writeLowLevelNow()
            }
        }
        jobState.getAndUpdate { it.copy(lowLevel = nextJob) }.lowLevel?.cancel()
    }

    private fun scheduleRelationsSave() {
        relationsMutationGen.update { it + 1L }
        val nextJob = scope.launch {
            if (persistDebounceMillis > 0L) delay(persistDebounceMillis)
            persistMutex.withLock {
                if (isRelationsDirty) writeRelationsNow()
            }
        }
        jobState.getAndUpdate { it.copy(relations = nextJob) }.relations?.cancel()
    }

    private suspend fun writeRulesNow() {
        val targetGen = rulesMutationGen.value
        val enabled = _keywordFilterEnabled.value
        val rulesSnapshot = _keywordRules.value
        val map = LinkedHashMap<String, DuoKeywordRuleEntryJson>(rulesSnapshot.size)
        for (rule in rulesSnapshot) {
            map[rule.pattern] = DuoKeywordRuleEntryJson.fromRule(rule)
        }
        val payload = PersistedKeywordRules(
            enabled = enabled,
            rules = map,
        )
        val encoded = json.encodeToString(PersistedKeywordRules.serializer(), payload)
        withContext(NonCancellable) {
            keyValueStore.write(KEY_RULES, encoded)
            if (rulesPersistedGen < targetGen) rulesPersistedGen = targetGen
        }
    }

    private suspend fun writeLowLevelNow() {
        val targetGen = lowLevelMutationGen.value
        val encoded = _lowLevelHideEnabled.value.toString()
        withContext(NonCancellable) {
            keyValueStore.write(KEY_LOW_LEVEL_HIDE, encoded)
            if (lowLevelPersistedGen < targetGen) lowLevelPersistedGen = targetGen
        }
    }

    private suspend fun writeRelationsNow() {
        val targetGen = relationsMutationGen.value
        val encoded = relationStore.exportJson()
        withContext(NonCancellable) {
            keyValueStore.write(KEY_RELATIONS, encoded)
            if (relationsPersistedGen < targetGen) relationsPersistedGen = targetGen
        }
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
