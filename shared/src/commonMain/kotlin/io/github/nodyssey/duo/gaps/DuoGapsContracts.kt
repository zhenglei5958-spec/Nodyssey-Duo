package io.github.nodyssey.duo.gaps

/**
 * Outcome of an anonymous HTTP GET issued through [DuoHttpFetcher].
 */
sealed interface DuoHttpResult {
    data class Response(
        val statusCode: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap(),
    ) : DuoHttpResult

    data class Failure(
        val message: String,
        val isTimeout: Boolean = false,
    ) : DuoHttpResult
}

/**
 * Platform-supplied HTTP GET contract for clean-room Duo lookup features.
 * Callers must execute requests anonymously (without forum session cookies).
 */
fun interface DuoHttpFetcher {
    suspend fun get(
        url: String,
        timeoutMs: Int = 10_000,
    ): DuoHttpResult
}

/**
 * Lightweight string key-value persistence abstraction backed by DataStore or preferences.
 */
interface DuoKeyValueStore {
    suspend fun read(key: String): String?

    suspend fun write(
        key: String,
        value: String,
    )
}

/**
 * Optional bridge to the forum's server-side block list (`/api/block-list/{add,del}`).
 */
interface DuoBlockListSync {
    suspend fun blockUser(username: String): Result<Unit>

    suspend fun unblockUser(userId: String): Result<Unit>
}

/** Default no-op implementation used when server sync is unavailable or in previews/tests. */
data object NoOpDuoBlockListSync : DuoBlockListSync {
    override suspend fun blockUser(username: String): Result<Unit> = Result.success(Unit)

    override suspend fun unblockUser(userId: String): Result<Unit> = Result.success(Unit)
}
