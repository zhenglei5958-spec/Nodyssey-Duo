package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import io.github.plaza.core.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Instant

/** Enforcement mode for a blacklisted username. Legacy `"hide"` normalizes to [OFFICIAL]. */
@Serializable
enum class DuoBlacklistMode {
    FOLD,
    OFFICIAL,
    MARK,
    ;

    fun toWire(): String = when (this) {
        FOLD -> "fold"
        OFFICIAL -> "official"
        MARK -> "mark"
    }

    companion object {
        fun fromWire(raw: String?): DuoBlacklistMode = when (raw?.trim()?.lowercase()) {
            "official", "hide" -> OFFICIAL
            "mark" -> MARK
            "fold" -> FOLD
            else -> FOLD
        }
    }
}

@Immutable
@Serializable
data class DuoFriendEntry(
    val remark: String = "",
    val time: String = "",
    val userId: String? = null,
)

@Immutable
@Serializable
data class DuoBlacklistEntry(
    val remark: String = "",
    val time: String = "",
    val userId: String? = null,
    val mode: DuoBlacklistMode = DuoBlacklistMode.FOLD,
)

@Immutable
@Serializable
data class DuoRelationSettings(
    val showFriendButton: Boolean = true,
    val friendButtonColorHex: String = "#30a46c",
    val showBlockButton: Boolean = true,
    val blockButtonColorHex: String = "#e5484d",
    val blacklistEnabled: Boolean = true,
    val defaultBlacklistMode: DuoBlacklistMode = DuoBlacklistMode.FOLD,
    val friendsEnabled: Boolean = true,
    val friendsHighlightHex: String = "#e08a1e",
)

@Immutable
@Serializable
data class DuoRelationSnapshot(
    val friends: Map<String, DuoFriendEntry> = emptyMap(),
    val blacklist: Map<String, DuoBlacklistEntry> = emptyMap(),
    val settings: DuoRelationSettings = DuoRelationSettings(),
)

/**
 * Local friends and blacklist store keyed by exact case-sensitive username.
 *
 * When a user is added to or switched to [DuoBlacklistMode.OFFICIAL], or removed with a known
 * `userId`, optional server sync is triggered via [blockListSync].
 */
@Stable
class DuoRelationStore(
    private val blockListSync: DuoBlockListSync = NoOpDuoBlockListSync,
    private val clock: AppClock = AppClock.System,
    private val json: Json = DefaultJson,
) {
    private val _snapshot = MutableStateFlow(DuoRelationSnapshot())
    val snapshot: StateFlow<DuoRelationSnapshot> = _snapshot.asStateFlow()

    fun replaceSnapshot(snapshot: DuoRelationSnapshot) {
        _snapshot.value = snapshot
    }

    fun isFriend(username: String?): Boolean {
        if (username.isNullOrEmpty()) return false
        val current = _snapshot.value
        return current.settings.friendsEnabled && username in current.friends
    }

    fun friendEntryFor(username: String?): DuoFriendEntry? {
        if (username.isNullOrEmpty()) return null
        return _snapshot.value.friends[username]
    }

    fun blacklistEntryFor(username: String?): DuoBlacklistEntry? {
        if (username.isNullOrEmpty()) return null
        return _snapshot.value.blacklist[username]
    }

    fun activeBlacklistEntryFor(username: String?): DuoBlacklistEntry? {
        if (username.isNullOrEmpty()) return null
        val current = _snapshot.value
        if (!current.settings.blacklistEnabled) return null
        return current.blacklist[username]
    }

    fun addOrUpdateFriend(
        username: String,
        remark: String = "",
        userId: String? = null,
    ) {
        val exactName = username.trim()
        if (exactName.isEmpty()) return
        val timestamp = formatNow()
        _snapshot.update { current ->
            val existing = current.friends[exactName]
            val entry = DuoFriendEntry(
                remark = remark.trim(),
                time = timestamp,
                userId = userId?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.userId,
            )
            current.copy(
                friends = current.friends + (exactName to entry),
                blacklist = if (exactName in current.blacklist) current.blacklist - exactName else current.blacklist,
            )
        }
    }

    fun removeFriend(username: String): Boolean {
        var removed = false
        _snapshot.update { current ->
            if (username !in current.friends) return@update current
            removed = true
            current.copy(friends = current.friends - username)
        }
        return removed
    }

    suspend fun addOrUpdateBlacklist(
        username: String,
        remark: String = "",
        userId: String? = null,
        mode: DuoBlacklistMode = _snapshot.value.settings.defaultBlacklistMode,
    ): Result<Unit> {
        val exactName = username.trim()
        if (exactName.isEmpty()) return Result.success(Unit)
        val timestamp = formatNow()
        _snapshot.update { current ->
            val existing = current.blacklist[exactName]
            val entry = DuoBlacklistEntry(
                remark = remark.trim(),
                time = timestamp,
                userId = userId?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.userId,
                mode = mode,
            )
            current.copy(
                blacklist = current.blacklist + (exactName to entry),
                friends = if (exactName in current.friends) current.friends - exactName else current.friends,
            )
        }
        return if (mode == DuoBlacklistMode.OFFICIAL) {
            blockListSync.blockUser(exactName)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun setBlacklistMode(
        username: String,
        mode: DuoBlacklistMode,
    ): Result<Unit> {
        var exists = false
        _snapshot.update { current ->
            val existing = current.blacklist[username] ?: return@update current
            exists = true
            current.copy(
                blacklist = current.blacklist + (username to existing.copy(mode = mode)),
            )
        }
        if (!exists) return Result.success(Unit)
        return if (mode == DuoBlacklistMode.OFFICIAL) {
            blockListSync.blockUser(username)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun removeBlacklist(username: String): Result<Unit> {
        var removedUserId: String? = null
        _snapshot.update { current ->
            val existing = current.blacklist[username] ?: return@update current
            removedUserId = existing.userId
            current.copy(blacklist = current.blacklist - username)
        }
        val uid = removedUserId?.trim()?.takeIf { it.isNotEmpty() }
        return if (uid != null) {
            blockListSync.unblockUser(uid)
        } else {
            Result.success(Unit)
        }
    }

    fun updateSettings(transform: (DuoRelationSettings) -> DuoRelationSettings) {
        _snapshot.update { current ->
            val updated = transform(current.settings)
            if (updated == current.settings) current else current.copy(settings = updated)
        }
    }

    fun searchFriends(query: String): List<Pair<String, DuoFriendEntry>> {
        val needle = query.trim()
        return _snapshot.value.friends.entries
            .asSequence()
            .filter { (name, entry) ->
                needle.isEmpty() ||
                    name.contains(needle, ignoreCase = true) ||
                    entry.remark.contains(needle, ignoreCase = true)
            }
            .sortedByDescending { it.value.time }
            .map { it.key to it.value }
            .toList()
    }

    fun searchBlacklist(query: String): List<Pair<String, DuoBlacklistEntry>> {
        val needle = query.trim()
        return _snapshot.value.blacklist.entries
            .asSequence()
            .filter { (name, entry) ->
                needle.isEmpty() ||
                    name.contains(needle, ignoreCase = true) ||
                    entry.remark.contains(needle, ignoreCase = true)
            }
            .sortedByDescending { it.value.time }
            .map { it.key to it.value }
            .toList()
    }

    fun exportJson(): String = encodeSnapshot(_snapshot.value, json)

    /**
     * Imports a relation JSON document (supporting both `DuoRelationSnapshot` payloads and raw
     * `friends`/`blacklist` maps where legacy `"hide"` is normalized to [DuoBlacklistMode.OFFICIAL]).
     * Returns the count of imported friend + blacklist entries.
     */
    fun importJson(
        rawJson: String,
        merge: Boolean = true,
    ): Result<Int> = runCatching {
        val decoded = decodePayload(rawJson, json)
            ?: throw IllegalArgumentException("Invalid relation JSON")
        val parsed = decoded.snapshot
        val importedCount = parsed.friends.size + parsed.blacklist.size
        _snapshot.update { current ->
            if (merge) {
                val mergedBlacklist = buildMap(current.blacklist.size + parsed.blacklist.size) {
                    for ((k, v) in current.blacklist) {
                        if (k !in parsed.friends) put(k, v)
                    }
                    putAll(parsed.blacklist)
                }
                // Blacklist wins consistently if a username appears in both imported maps.
                val cleanedFriends = buildMap(current.friends.size + parsed.friends.size) {
                    for ((k, v) in current.friends) {
                        if (k !in mergedBlacklist) put(k, v)
                    }
                    for ((k, v) in parsed.friends) {
                        if (k !in mergedBlacklist) put(k, v)
                    }
                }
                current.copy(
                    friends = cleanedFriends,
                    blacklist = mergedBlacklist,
                    settings = if (decoded.hasSettings) parsed.settings else current.settings,
                )
            } else {
                val cleaned =
                    if (parsed.blacklist.isEmpty()) {
                        parsed.friends
                    } else {
                        buildMap(parsed.friends.size) {
                            for ((k, v) in parsed.friends) {
                                if (k !in parsed.blacklist) put(k, v)
                            }
                        }
                    }
                parsed.copy(friends = cleaned)
            }
        }
        importedCount
    }

    private fun formatNow(): String {
        val dt = Instant.fromEpochMilliseconds(clock.nowMillis()).toLocalDateTime(SHANGHAI_ZONE)
        return "${dt.year}/${dt.month.number.pad()}/${dt.day.pad()} " +
            "${dt.hour.pad()}:${dt.minute.pad()}:${dt.second.pad()}"
    }

    private fun Int.pad(): String = toString().padStart(2, '0')

    companion object {
        private val SHANGHAI_ZONE = TimeZone.of("Asia/Shanghai")
        private val DefaultJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        }

        fun encodeSnapshot(
            snapshot: DuoRelationSnapshot,
            json: Json = DefaultJson,
        ): String = json.encodeToString(DuoRelationSnapshot.serializer(), snapshot)

        private data class DecodedPayload(
            val snapshot: DuoRelationSnapshot,
            val hasSettings: Boolean,
        )

        /**
         * Forgiving decoder that normalizes legacy `"mode": "hide"` to [DuoBlacklistMode.OFFICIAL].
         */
        fun decodeSnapshot(
            rawJson: String,
            json: Json = DefaultJson,
        ): DuoRelationSnapshot? = decodePayload(rawJson, json)?.snapshot

        private fun decodePayload(
            rawJson: String,
            json: Json,
        ): DecodedPayload? {
            val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
            val friends = decodeFriends(root["friends"] as? JsonObject)
            val blacklist = decodeBlacklist(root["blacklist"] as? JsonObject)
            val settingsObj = root["settings"] as? JsonObject
            val settings = decodeSettings(settingsObj)
            return DecodedPayload(
                snapshot = DuoRelationSnapshot(
                    friends = friends,
                    blacklist = blacklist,
                    settings = settings,
                ),
                hasSettings = settingsObj != null,
            )
        }

        private fun decodeFriends(obj: JsonObject?): Map<String, DuoFriendEntry> {
            if (obj == null) return emptyMap()
            return buildMap {
                for ((name, value) in obj) {
                    val entryObj = value as? JsonObject ?: continue
                    put(
                        name,
                        DuoFriendEntry(
                            remark = (entryObj["remark"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            time = (entryObj["time"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            userId = (entryObj["userId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }

        private fun decodeBlacklist(obj: JsonObject?): Map<String, DuoBlacklistEntry> {
            if (obj == null) return emptyMap()
            return buildMap {
                for ((name, value) in obj) {
                    val entryObj = value as? JsonObject ?: continue
                    val modeRaw = (entryObj["mode"] as? JsonPrimitive)?.contentOrNull
                    put(
                        name,
                        DuoBlacklistEntry(
                            remark = (entryObj["remark"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            time = (entryObj["time"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            userId = (entryObj["userId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() },
                            mode = DuoBlacklistMode.fromWire(modeRaw),
                        ),
                    )
                }
            }
        }

        private fun decodeSettings(obj: JsonObject?): DuoRelationSettings {
            if (obj == null) return DuoRelationSettings()
            val defaults = DuoRelationSettings()
            return DuoRelationSettings(
                showFriendButton = (obj["showFriendButton"] as? JsonPrimitive)?.booleanOrNull ?: defaults.showFriendButton,
                friendButtonColorHex = (obj["friendButtonColorHex"] as? JsonPrimitive)?.contentOrNull ?: defaults.friendButtonColorHex,
                showBlockButton = (obj["showBlockButton"] as? JsonPrimitive)?.booleanOrNull ?: defaults.showBlockButton,
                blockButtonColorHex = (obj["blockButtonColorHex"] as? JsonPrimitive)?.contentOrNull ?: defaults.blockButtonColorHex,
                blacklistEnabled = (obj["blacklistEnabled"] as? JsonPrimitive)?.booleanOrNull ?: defaults.blacklistEnabled,
                defaultBlacklistMode = (obj["defaultBlacklistMode"] as? JsonPrimitive)?.contentOrNull
                    ?.let(DuoBlacklistMode::fromWire)
                    ?: defaults.defaultBlacklistMode,
                friendsEnabled = (obj["friendsEnabled"] as? JsonPrimitive)?.booleanOrNull ?: defaults.friendsEnabled,
                friendsHighlightHex = (obj["friendsHighlightHex"] as? JsonPrimitive)?.contentOrNull ?: defaults.friendsHighlightHex,
            )
        }
    }
}
