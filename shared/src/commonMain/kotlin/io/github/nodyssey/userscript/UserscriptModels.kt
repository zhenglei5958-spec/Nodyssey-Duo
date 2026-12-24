package io.github.nodyssey.userscript

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** When a userscript asks to run relative to the document lifecycle. */
@Serializable
enum class UserscriptRunAt(val headerValue: String) {
    DOCUMENT_START("document-start"),
    DOCUMENT_END("document-end"),
    DOCUMENT_IDLE("document-idle"),
    ;

    companion object {
        fun fromHeader(raw: String?): UserscriptRunAt =
            when (raw?.trim()?.lowercase()) {
                "document-start" -> DOCUMENT_START
                "document-idle" -> DOCUMENT_IDLE
                else -> DOCUMENT_END
            }
    }
}

/** Parsed metadata from a `==UserScript==` header block. */
@Immutable
@Serializable
data class UserscriptMeta(
    val name: String,
    val namespace: String = "",
    val version: String = "0.0.0",
    val author: String = "",
    val description: String = "",
    val match: List<String> = emptyList(),
    val exclude: List<String> = emptyList(),
    val include: List<String> = emptyList(),
    val require: List<String> = emptyList(),
    val grant: List<String> = emptyList(),
    val connect: List<String> = emptyList(),
    val runAt: UserscriptRunAt = UserscriptRunAt.DOCUMENT_END,
    val updateUrl: String? = null,
    val downloadUrl: String? = null,
    val icon: String? = null,
    val homepageUrl: String? = null,
    val rawHeader: String = "",
)

/** Metadata for a userscript installed by the user on this device. */
@Immutable
@Serializable
data class InstalledUserscript(
    val id: String,
    val meta: UserscriptMeta,
    val enabled: Boolean = true,
    val sourceUrl: String? = null,
    val sha256: String,
    val cachedRequires: Map<String, String> = emptyMap(),
    val installedAtMillis: Long,
    val updatedAtMillis: Long,
    val storageEntryCount: Int = 0,
)

/** Menu command registered dynamically by a running userscript via `GM_registerMenuCommand`. */
@Immutable
@Serializable
data class UserscriptMenuCommand(
    val id: String,
    val scriptId: String,
    val scriptName: String,
    val title: String,
    val accessKey: String? = null,
)

/** Directory pointer to a third-party script — URL metadata only, zero bundled script source. */
@Immutable
data class UserscriptSuggestedLink(
    val id: String,
    val title: String,
    val author: String,
    val licenseNote: String,
    val pageUrl: String,
    val installUrl: String? = null,
    val description: String,
)

/** Outcome of checking/installing an update for one script. */
@Immutable
data class UserscriptUpdateResult(
    val scriptId: String,
    val scriptName: String,
    val currentVersion: String,
    val remoteVersion: String? = null,
    val updated: Boolean = false,
    val error: String? = null,
)

/**
 * Pure Kotlin contract for the on-device userscript manager.
 *
 * No proprietary userscript code is bundled with Nodyssey Duo; users install scripts themselves
 * from a direct `.user.js` URL, pasted source, or a local file.
 */
interface UserscriptBackend {
    val scripts: StateFlow<List<InstalledUserscript>>
    val activeMenuCommands: StateFlow<List<UserscriptMenuCommand>>
    val suggestedDirectoryLinks: List<UserscriptSuggestedLink>

    suspend fun installFromUrl(url: String): Result<InstalledUserscript>

    suspend fun installFromSource(
        source: String,
        sourceUrl: String? = null,
    ): Result<InstalledUserscript>

    suspend fun setEnabled(
        scriptId: String,
        enabled: Boolean,
    ): Result<Unit>

    suspend fun remove(scriptId: String): Result<Unit>

    suspend fun checkUpdate(
        scriptId: String,
        autoInstall: Boolean = true,
    ): UserscriptUpdateResult

    suspend fun checkAllUpdates(autoInstall: Boolean = true): List<UserscriptUpdateResult>

    suspend fun clearStorage(scriptId: String): Result<Unit>

    suspend fun exportBackupJson(): Result<String>

    suspend fun importBackupJson(
        json: String,
        overwrite: Boolean = true,
    ): Result<Int>

    fun invokeMenuCommand(commandId: String)
}

/** Curated external script links (metadata only — never bundled). */
object DefaultUserscriptDirectory {
    val links: List<UserscriptSuggestedLink> =
        listOf(
            UserscriptSuggestedLink(
                id = "greasyfork-605053",
                title = "NodeSeek Duo",
                author = "用蚊香买榄菊",
                licenseNote = "All Rights Reserved (GreasyFork #605053)",
                pageUrl = "https://greasyfork.org/scripts/605053-nodeseek-duo",
                installUrl = "https://update.greasyfork.org/scripts/605053/NodeSeek%20Duo.user.js",
                description = "NodeSeek / DeepFlood enhancement script",
            ),
            UserscriptSuggestedLink(
                id = "greasyfork-567109",
                title = "Nodeseek Pro",
                author = "Woodll",
                licenseNote = "GPL-3.0 (GreasyFork #567109)",
                pageUrl = "https://greasyfork.org/zh-CN/scripts/567109-nodeseek-pro",
                installUrl = null,
                description = "Lightweight NodeSeek enhancement script",
            ),
        )
}
