package io.github.nodyssey.userscript

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Portable backup envelope for installed userscripts, cached `@require` files, and GM storage. */
@Serializable
data class UserscriptBackupEnvelope(
    val format: String = FORMAT,
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtMillis: Long,
    val scripts: List<UserscriptBackupEntry> = emptyList(),
) {
    companion object {
        const val FORMAT = "nodyssey-duo-userscripts"
        const val SCHEMA_VERSION = 1

        private val jsonCodec =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                prettyPrint = true
            }

        fun encode(envelope: UserscriptBackupEnvelope): String = jsonCodec.encodeToString(serializer(), envelope)

        fun decode(raw: String): Result<UserscriptBackupEnvelope> =
            runCatching {
                val parsed = jsonCodec.decodeFromString(serializer(), raw)
                require(parsed.format == FORMAT) { "Unsupported backup format: ${parsed.format}" }
                require(parsed.schemaVersion in 1..SCHEMA_VERSION) {
                    "Unsupported backup schemaVersion: ${parsed.schemaVersion}"
                }
                for (entry in parsed.scripts) {
                    require(entry.script.id.isNotBlank()) { "Backup entry has blank script id" }
                    require(entry.source.isNotBlank()) { "Backup entry ${entry.script.id} has blank source" }
                }
                parsed
            }
    }
}

/** One script snapshot inside a [UserscriptBackupEnvelope]. */
@Serializable
data class UserscriptBackupEntry(
    val script: InstalledUserscript,
    val source: String,
    val requires: Map<String, String> = emptyMap(),
    val storage: Map<String, String> = emptyMap(),
)
