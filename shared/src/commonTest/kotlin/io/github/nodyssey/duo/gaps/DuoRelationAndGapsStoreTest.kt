package io.github.nodyssey.duo.gaps

import io.github.plaza.core.AppClock
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemoryDuoKeyValueStore : DuoKeyValueStore {
    private val data = mutableMapOf<String, String>()

    override suspend fun read(key: String): String? = data[key]

    override suspend fun write(key: String, value: String) {
        data[key] = value
    }
}

private class RecordingBlockListSync : DuoBlockListSync {
    val blocked = mutableListOf<String>()
    val unblocked = mutableListOf<String>()

    override suspend fun blockUser(username: String): Result<Unit> {
        blocked += username
        return Result.success(Unit)
    }

    override suspend fun unblockUser(userId: String): Result<Unit> {
        unblocked += userId
        return Result.success(Unit)
    }
}

class DuoRelationAndGapsStoreTest {
    @Test
    fun `relation store handles mutual exclusion case sensitivity search and server sync`() = runTest {
        var now = 1_766_534_400_000L
        val sync = RecordingBlockListSync()
        val store = DuoRelationStore(blockListSync = sync, clock = AppClock { now })

        store.addOrUpdateFriend("Alice", remark = "Trusted Seller", userId = "101")
        assertTrue(store.isFriend("Alice"))
        assertFalse(store.isFriend("alice"))

        now += 1_000L
        store.addOrUpdateBlacklist("Alice", remark = "Changed mind", userId = "101", mode = DuoBlacklistMode.OFFICIAL)
        assertFalse(store.isFriend("Alice"))
        assertEquals(DuoBlacklistMode.OFFICIAL, store.activeBlacklistEntryFor("Alice")?.mode)
        assertEquals(listOf("Alice"), sync.blocked)

        store.addOrUpdateBlacklist("spammer", remark = "Flood", userId = null, mode = DuoBlacklistMode.FOLD)
        assertEquals(2, store.searchBlacklist("").size)
        assertEquals(listOf("spammer"), store.searchBlacklist("flood").map { it.first })

        store.removeBlacklist("spammer")
        assertTrue(sync.unblocked.isEmpty())

        store.removeBlacklist("Alice")
        assertEquals(listOf("101"), sync.unblocked)
    }

    @Test
    fun `importJson normalizes legacy hide mode to official and roundtrips cleanly`() = runTest {
        val store = DuoRelationStore()
        val legacyJson = """
            {
              "friends": {"goodUser": {"remark": "靠谱", "time": "2026/12/24 10:00:00", "userId": "11"}},
              "blacklist": {"badUser": {"remark": "水贴", "time": "2026/12/24 11:00:00", "userId": "22", "mode": "hide"}}
            }
        """.trimIndent()

        val count = store.importJson(legacyJson, merge = false).getOrThrow()
        assertEquals(2, count)
        assertEquals(DuoBlacklistMode.OFFICIAL, store.blacklistEntryFor("badUser")?.mode)

        val exported = store.exportJson()
        val copy = DuoRelationStore()
        copy.importJson(exported, merge = false).getOrThrow()
        assertNotNull(copy.friendEntryFor("goodUser"))
        assertEquals(DuoBlacklistMode.OFFICIAL, copy.blacklistEntryFor("badUser")?.mode)
        assertNull(copy.friendEntryFor("missing"))
    }

    @Test
    fun `gaps store persists rules low level toggle and relations across reload`() = runTest {
        val kv = InMemoryDuoKeyValueStore()
        val first = DuoGapsStore(
            keyValueStore = kv,
            clock = AppClock { 1_766_534_400_000L },
            persistDebounceMillis = 0L,
        )
        first.load()
        first.addOrUpdateRule("promo,ads", DuoKeywordRuleType.BLOCK, DuoKeywordAction.FOLD)
        first.addOrUpdateFriend("FriendOne", remark = "ok", userId = "77")
        first.setLowLevelHideEnabled(false)
        first.flush()

        val second = DuoGapsStore(
            keyValueStore = kv,
            clock = AppClock { 1_766_534_400_000L },
            persistDebounceMillis = 0L,
        )
        second.load()
        assertTrue(second.isLoaded.value)
        assertFalse(second.lowLevelHideEnabled.value)
        assertFalse(second.shouldHidePostByRank(needRank = 5, myRank = 0))
        assertEquals(
            DuoKeywordAction.FOLD,
            second.evaluateContent("best promo ever", DuoRuleScope.POST_LIST_TITLE, authorUsername = "stranger").action,
        )
        assertNull(
            second.evaluateContent("best promo ever", DuoRuleScope.POST_LIST_TITLE, authorUsername = "FriendOne").action,
        )
    }

    @Test
    fun `merge import preserves existing settings when omitted and blacklist wins conflicts`() = runTest {
        val store = DuoRelationStore()
        store.updateSettings {
            it.copy(
                defaultBlacklistMode = DuoBlacklistMode.MARK,
                friendsEnabled = false,
            )
        }
        val payloadWithoutSettings = """
            {
              "friends": {"conflictUser": {"remark": "f"}, "onlyFriend": {"remark": "ok"}},
              "blacklist": {"conflictUser": {"remark": "b", "mode": "fold"}}
            }
        """.trimIndent()
        store.importJson(payloadWithoutSettings, merge = true).getOrThrow()

        assertEquals(DuoBlacklistMode.MARK, store.snapshot.value.settings.defaultBlacklistMode)
        assertFalse(store.snapshot.value.settings.friendsEnabled)
        assertNull(store.friendEntryFor("conflictUser"))
        assertNotNull(store.blacklistEntryFor("conflictUser"))
        assertNotNull(store.friendEntryFor("onlyFriend"))
    }

    @Test
    fun `flush before load does not overwrite persisted values with defaults`() = runTest {
        val kv = InMemoryDuoKeyValueStore()
        kv.write(DuoGapsStore.KEY_LOW_LEVEL_HIDE, "false")
        val fresh = DuoGapsStore(keyValueStore = kv, persistDebounceMillis = 0L)
        fresh.flush()
        assertEquals("false", kv.read(DuoGapsStore.KEY_LOW_LEVEL_HIDE))
    }

    @Test
    fun `load before flush preserves dirty in-memory edits and persists them`() = runTest {
        val kv = InMemoryDuoKeyValueStore()
        val seed = DuoGapsStore(
            keyValueStore = kv,
            clock = AppClock { 1_766_534_400_000L },
            persistDebounceMillis = 0L,
        )
        seed.load()
        seed.addOrUpdateRule("old", DuoKeywordRuleType.BLOCK, DuoKeywordAction.FOLD)
        seed.setLowLevelHideEnabled(true)
        seed.addOrUpdateFriend("OldFriend", remark = "v1")
        seed.flush()

        val active = DuoGapsStore(
            keyValueStore = kv,
            clock = AppClock { 1_766_534_401_000L },
            persistDebounceMillis = 60_000L,
        )
        active.load()
        active.addOrUpdateRule("fresh", DuoKeywordRuleType.HIGHLIGHT)
        active.setLowLevelHideEnabled(false)
        active.addOrUpdateFriend("FreshFriend", remark = "v2")

        // Simulate rapid screen navigation calling load() (and even forceReload=true) before debounce fires.
        active.load()
        active.load(forceReload = true)

        assertTrue(active.keywordRules.value.any { it.pattern == "fresh" })
        assertFalse(active.lowLevelHideEnabled.value)
        assertNotNull(active.relationStore.friendEntryFor("FreshFriend"))

        active.flush()

        val reloaded = DuoGapsStore(
            keyValueStore = kv,
            clock = AppClock { 1_766_534_402_000L },
            persistDebounceMillis = 0L,
        )
        reloaded.load()
        assertTrue(reloaded.keywordRules.value.any { it.pattern == "fresh" })
        assertFalse(reloaded.lowLevelHideEnabled.value)
        assertNotNull(reloaded.relationStore.friendEntryFor("FreshFriend"))
    }
}
