package io.github.nodyssey.duo

import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptBackupEntry
import io.github.nodyssey.userscript.UserscriptBackupEnvelope
import io.github.nodyssey.userscript.UserscriptMetadataParser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * File-backed storage for installed userscripts, cached `@require` dependencies, and fast
 * synchronous `GM_getValue` / `GM_setValue` / `GM_deleteValue` / `GM_listValues` state.
 *
 * All files live under `context.noBackupFilesDir/userscripts/` so third-party script storage is
 * excluded from Android cloud backup and device transfer.
 */
class UserscriptStore(
    private val rootDir: File,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val registryFile = File(rootDir, "registry.json")
    private val scriptsDir = File(rootDir, "scripts")
    private val requiresDir = File(rootDir, "requires")
    private val storageDir = File(rootDir, "storage")

    private val jsonCodec =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val registryLock = Any()
    private val textCacheLock = Any()
    private val sourceCache = LinkedHashMap<String, String>(8, 0.75f, true)
    private val requireCache = LinkedHashMap<String, String>(8, 0.75f, true)
    private var cachedTextBytes = 0
    private val storageCaches = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val storageByteTotals = ConcurrentHashMap<String, Long>()
    private val storageLocks = ConcurrentHashMap<String, Any>()
    private val dirtyScripts = ConcurrentHashMap.newKeySet<String>()
    private val flushJobs = ConcurrentHashMap<String, Job>()

    private val _scripts = MutableStateFlow<List<InstalledUserscript>>(emptyList())
    val scripts: StateFlow<List<InstalledUserscript>> = _scripts.asStateFlow()

    init {
        scriptsDir.mkdirs()
        requiresDir.mkdirs()
        storageDir.mkdirs()
        _scripts.value = loadRegistry()
        prewarmEnabledScripts()
    }

    fun getScript(scriptId: String): InstalledUserscript? = _scripts.value.firstOrNull { it.id == scriptId }

    fun readSource(scriptId: String): String? {
        if (!isSafeId(scriptId)) return null
        synchronized(textCacheLock) {
            sourceCache[scriptId]?.let { return it }
        }
        val file = scriptFile(scriptId)
        val loaded = if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
        if (loaded != null) {
            putSourceCache(scriptId, loaded)
        }
        return loaded
    }

    fun readRequire(hash: String): String? {
        val safeHash = sanitizeHash(hash) ?: return null
        synchronized(textCacheLock) {
            requireCache[safeHash]?.let { return it }
        }
        val file = File(requiresDir, "$safeHash.js")
        val loaded = if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
        if (loaded != null) {
            putRequireCache(safeHash, loaded)
        }
        return loaded
    }

    fun saveRequire(content: String): String {
        val hash = sha256Hex(content.toByteArray(Charsets.UTF_8))
        val file = File(requiresDir, "$hash.js")
        if (!file.isFile) {
            atomicWriteText(file, content)
        }
        putRequireCache(hash, content)
        return hash
    }

    fun upsertScript(
        entry: InstalledUserscript,
        source: String,
    ): InstalledUserscript {
        require(isSafeId(entry.id)) { "Invalid script id: ${entry.id}" }
        atomicWriteText(scriptFile(entry.id), source)
        if (entry.enabled) {
            putSourceCache(entry.id, source)
        } else {
            evictSourceCache(entry.id)
        }
        val count = loadStorageMap(entry.id).size
        val finalized = entry.copy(storageEntryCount = count)
        synchronized(registryLock) {
            val next = _scripts.value.toMutableList()
            val idx = next.indexOfFirst { it.id == finalized.id }
            if (idx >= 0) next[idx] = finalized else next.add(finalized)
            next.sortBy { it.meta.name.lowercase() }
            persistRegistry(next)
            _scripts.value = next
        }
        return finalized
    }

    fun setEnabled(
        scriptId: String,
        enabled: Boolean,
    ): Boolean {
        val updated =
            synchronized(registryLock) {
                val current = _scripts.value
                val idx = current.indexOfFirst { it.id == scriptId }
                if (idx < 0) return false
                val next = current.toMutableList()
                val nextEntry = next[idx].copy(enabled = enabled)
                next[idx] = nextEntry
                persistRegistry(next)
                _scripts.value = next
                nextEntry
            }
        if (enabled) {
            scope.launch(ioDispatcher) {
                readSource(updated.id)
                updated.cachedRequires.values.distinct().forEach(::readRequire)
            }
        } else {
            evictSourceCache(scriptId)
        }
        return true
    }

    fun removeScript(scriptId: String): Boolean {
        val removed =
            synchronized(registryLock) {
                val current = _scripts.value
                val idx = current.indexOfFirst { it.id == scriptId }
                if (idx < 0) return false
                val next = current.toMutableList()
                next.removeAt(idx)
                persistRegistry(next)
                _scripts.value = next
                true
            }
        if (removed) {
            evictSourceCache(scriptId)
            val lock = storageLocks.getOrPut(scriptId) { Any() }
            synchronized(lock) {
                flushJobs.remove(scriptId)?.cancel()
                dirtyScripts.remove(scriptId)
                storageCaches.remove(scriptId)
                storageByteTotals.remove(scriptId)
                runCatching { scriptFile(scriptId).delete() }
                runCatching { storageFile(scriptId).delete() }
            }
            pruneUnreferencedRequires()
        }
        return removed
    }

    // ---- Fast synchronous GM_* storage backed by in-memory map + debounced async flush ----

    fun gmGetValue(
        scriptId: String,
        key: String,
    ): String? {
        if (!isSafeId(scriptId)) return null
        return loadStorageMap(scriptId)[key]
    }

    fun gmSetValue(
        scriptId: String,
        key: String,
        jsonValue: String,
    ): Boolean {
        if (!isSafeId(scriptId) || key.length > MAX_KEY_LENGTH) return false
        val valueBytes = utf8ByteLength(jsonValue)
        if (valueBytes > MAX_VALUE_BYTES) return false
        val keyBytes = utf8ByteLength(key)
        val newEntryBytes = (keyBytes + valueBytes).toLong()

        val lock = storageLocks.getOrPut(scriptId) { Any() }
        synchronized(lock) {
            if (getScript(scriptId) == null) return false
            val map = loadStorageMap(scriptId)
            val oldValue = map[key]
            if (oldValue == jsonValue) return true
            val oldEntryBytes = if (oldValue != null) (keyBytes + utf8ByteLength(oldValue)).toLong() else 0L
            val currentTotal = storageByteTotals[scriptId] ?: computeMapBytes(map)
            val nextTotal = currentTotal - oldEntryBytes + newEntryBytes
            if (nextTotal > MAX_SCRIPT_STORAGE_BYTES) return false
            map[key] = jsonValue
            storageByteTotals[scriptId] = nextTotal
        }
        // storageEntryCount is batched inside flushScript() to avoid registry churn on bursts.
        scheduleFlush(scriptId)
        return true
    }

    fun gmDeleteValue(
        scriptId: String,
        key: String,
    ) {
        if (!isSafeId(scriptId)) return
        val lock = storageLocks.getOrPut(scriptId) { Any() }
        var removed = false
        synchronized(lock) {
            val map = loadStorageMap(scriptId)
            val oldValue = map.remove(key)
            if (oldValue != null) {
                removed = true
                val delta = (utf8ByteLength(key) + utf8ByteLength(oldValue)).toLong()
                val currentTotal = storageByteTotals[scriptId]
                if (currentTotal != null) {
                    storageByteTotals[scriptId] = (currentTotal - delta).coerceAtLeast(0L)
                }
            }
        }
        if (removed) {
            scheduleFlush(scriptId)
        }
    }

    fun gmListValues(scriptId: String): List<String> {
        if (!isSafeId(scriptId)) return emptyList()
        return loadStorageMap(scriptId).keys.toList().sorted()
    }

    fun snapshotStorageJson(scriptId: String): String {
        if (!isSafeId(scriptId)) return "{}"
        val lock = storageLocks.getOrPut(scriptId) { Any() }
        val snapshot = synchronized(lock) { loadStorageMap(scriptId).toMap() }
        if (snapshot.isEmpty()) return "{}"
        return jsonCodec.encodeToString(snapshot)
    }

    fun clearStorage(scriptId: String) {
        if (!isSafeId(scriptId)) return
        val lock = storageLocks.getOrPut(scriptId) { Any() }
        synchronized(lock) {
            flushJobs.remove(scriptId)?.cancel()
            dirtyScripts.remove(scriptId)
            loadStorageMap(scriptId).clear()
            storageByteTotals[scriptId] = 0L
            runCatching { storageFile(scriptId).delete() }
        }
        updateStorageCount(scriptId, 0)
    }

    fun flushScript(scriptId: String) {
        if (!isSafeId(scriptId)) return
        val flushedCount: Int
        val lock = storageLocks.getOrPut(scriptId) { Any() }
        synchronized(lock) {
            flushJobs.remove(scriptId)?.cancel()
            if (!dirtyScripts.remove(scriptId)) return
            if (getScript(scriptId) == null) return
            val snapshot = loadStorageMap(scriptId).toMap()
            flushedCount = snapshot.size
            val encoded = jsonCodec.encodeToString(snapshot)
            atomicWriteText(storageFile(scriptId), encoded)
        }
        updateStorageCount(scriptId, flushedCount)
    }

    fun flushAll() {
        for (id in dirtyScripts.toList()) {
            flushScript(id)
        }
    }

    // ---- Portable backup export / import ----

    fun exportBackup(nowMillis: Long = System.currentTimeMillis()): UserscriptBackupEnvelope {
        flushAll()
        val entries =
            _scripts.value.mapNotNull { script ->
                val source = readSource(script.id) ?: return@mapNotNull null
                val requires =
                    script.cachedRequires.values
                        .distinct()
                        .mapNotNull { hash -> readRequire(hash)?.let { hash to it } }
                        .toMap()
                val storage = loadStorageMap(script.id).toMap()
                UserscriptBackupEntry(
                    script = script.copy(storageEntryCount = storage.size),
                    source = source,
                    requires = requires,
                    storage = storage,
                )
            }
        return UserscriptBackupEnvelope(
            exportedAtMillis = nowMillis,
            scripts = entries,
        )
    }

    fun importBackup(
        envelope: UserscriptBackupEnvelope,
        overwrite: Boolean,
    ): Int {
        var imported = 0
        for (entry in envelope.scripts) {
            val parsedMeta = UserscriptMetadataParser.parse(entry.source) ?: continue
            val safeId =
                if (isSafeId(entry.script.id)) {
                    entry.script.id
                } else {
                    UserscriptMetadataParser.stableId(parsedMeta)
                }
            if (!overwrite && getScript(safeId) != null) continue

            val reqHashes = mutableMapOf<String, String>()
            for ((url, hash) in entry.script.cachedRequires) {
                val content = entry.requires[hash] ?: continue
                reqHashes[url] = saveRequire(content)
            }

            val updatedScript =
                entry.script.copy(
                    id = safeId,
                    meta = parsedMeta,
                    sha256 = sha256Hex(entry.source.toByteArray(Charsets.UTF_8)),
                    cachedRequires = reqHashes,
                    storageEntryCount = entry.storage.size,
                )
            val lock = storageLocks.getOrPut(safeId) { Any() }
            synchronized(lock) {
                val map = loadStorageMap(safeId)
                map.clear()
                var totalBytes = 0L
                for ((k, v) in entry.storage) {
                    if (k.length > MAX_KEY_LENGTH) continue
                    val valBytes = utf8ByteLength(v)
                    if (valBytes > MAX_VALUE_BYTES) continue
                    val pairBytes = (utf8ByteLength(k) + valBytes).toLong()
                    if (totalBytes + pairBytes > MAX_SCRIPT_STORAGE_BYTES) break
                    map[k] = v
                    totalBytes += pairBytes
                }
                storageByteTotals[safeId] = totalBytes
            }
            dirtyScripts.add(safeId)
            flushScript(safeId)
            upsertScript(updatedScript, entry.source)
            imported++
        }
        return imported
    }

    private fun loadStorageMap(scriptId: String): ConcurrentHashMap<String, String> =
        storageCaches.computeIfAbsent(scriptId) {
            val map = ConcurrentHashMap<String, String>()
            val file = storageFile(scriptId)
            if (file.isFile) {
                runCatching {
                    val decoded = jsonCodec.decodeFromString<Map<String, String>>(file.readText(Charsets.UTF_8))
                    map.putAll(decoded)
                }
            }
            storageByteTotals[scriptId] = computeMapBytes(map)
            map
        }

    private fun computeMapBytes(map: Map<String, String>): Long {
        var total = 0L
        for ((k, v) in map) {
            total += utf8ByteLength(k).toLong() + utf8ByteLength(v).toLong()
        }
        return total
    }

    private fun scheduleFlush(scriptId: String) {
        dirtyScripts.add(scriptId)
        flushJobs.remove(scriptId)?.cancel()
        val job =
            scope.launch(ioDispatcher) {
                delay(FLUSH_DEBOUNCE_MS)
                flushScript(scriptId)
            }
        flushJobs[scriptId] = job
    }

    private fun prewarmEnabledScripts() {
        val enabled = _scripts.value.filter { it.enabled }
        if (enabled.isEmpty()) return
        scope.launch(ioDispatcher) {
            for (script in enabled) {
                readSource(script.id)
                loadStorageMap(script.id)
                script.cachedRequires.values.distinct().forEach(::readRequire)
            }
        }
    }

    private fun putSourceCache(
        scriptId: String,
        content: String,
    ) {
        val bytes = content.length * 2
        if (bytes > MAX_TEXT_CACHE_BYTES) return
        synchronized(textCacheLock) {
            sourceCache.remove(scriptId)?.let { cachedTextBytes -= it.length * 2 }
            sourceCache[scriptId] = content
            cachedTextBytes += bytes
            trimTextCachesLocked()
        }
    }

    private fun evictSourceCache(scriptId: String) {
        synchronized(textCacheLock) {
            sourceCache.remove(scriptId)?.let { cachedTextBytes -= it.length * 2 }
        }
    }

    private fun putRequireCache(
        hash: String,
        content: String,
    ) {
        val bytes = content.length * 2
        if (bytes > MAX_TEXT_CACHE_BYTES) return
        synchronized(textCacheLock) {
            requireCache.remove(hash)?.let { cachedTextBytes -= it.length * 2 }
            requireCache[hash] = content
            cachedTextBytes += bytes
            trimTextCachesLocked()
        }
    }

    private fun trimTextCachesLocked() {
        while (cachedTextBytes > MAX_TEXT_CACHE_BYTES && (sourceCache.isNotEmpty() || requireCache.isNotEmpty())) {
            val reqIt = requireCache.entries.iterator()
            if (reqIt.hasNext()) {
                val entry = reqIt.next()
                cachedTextBytes -= entry.value.length * 2
                reqIt.remove()
            } else {
                val srcIt = sourceCache.entries.iterator()
                if (srcIt.hasNext()) {
                    val entry = srcIt.next()
                    cachedTextBytes -= entry.value.length * 2
                    srcIt.remove()
                }
            }
        }
    }

    private fun updateStorageCount(
        scriptId: String,
        count: Int,
    ) {
        synchronized(registryLock) {
            val current = _scripts.value
            val idx = current.indexOfFirst { it.id == scriptId }
            if (idx < 0 || current[idx].storageEntryCount == count) return
            val next = current.toMutableList()
            next[idx] = next[idx].copy(storageEntryCount = count)
            persistRegistry(next)
            _scripts.value = next
        }
    }

    private fun loadRegistry(): List<InstalledUserscript> {
        if (!registryFile.isFile) return emptyList()
        return runCatching {
            jsonCodec
                .decodeFromString<List<InstalledUserscript>>(registryFile.readText(Charsets.UTF_8))
                .filter { isSafeId(it.id) && scriptFile(it.id).isFile }
                .sortedBy { it.meta.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun persistRegistry(scripts: List<InstalledUserscript>) {
        atomicWriteText(registryFile, jsonCodec.encodeToString(scripts))
    }

    private fun pruneUnreferencedRequires() {
        val referenced =
            _scripts.value
                .flatMap { it.cachedRequires.values }
                .toSet()
        requiresDir.listFiles()?.forEach { file ->
            if (file.extension == "js" && file.nameWithoutExtension !in referenced) {
                synchronized(textCacheLock) {
                    requireCache.remove(file.nameWithoutExtension)?.let { cachedTextBytes -= it.length * 2 }
                }
                runCatching { file.delete() }
            }
        }
    }

    private fun scriptFile(scriptId: String): File = File(scriptsDir, "${requireSafeId(scriptId)}.user.js")

    private fun storageFile(scriptId: String): File = File(storageDir, "${requireSafeId(scriptId)}.json")

    private fun requireSafeId(id: String): String {
        require(isSafeId(id)) { "Unsafe script id: $id" }
        return id
    }

    companion object {
        private const val FLUSH_DEBOUNCE_MS = 250L
        private const val MAX_TEXT_CACHE_BYTES = 12 * 1024 * 1024
        private const val MAX_KEY_LENGTH = 512
        private const val MAX_VALUE_BYTES = 2 * 1024 * 1024
        private const val MAX_SCRIPT_STORAGE_BYTES = 16 * 1024 * 1024
        private val SAFE_ID_REGEX = Regex("""^[a-zA-Z0-9][a-zA-Z0-9_-]{0,80}$""")
        private val HEX_HASH_REGEX = Regex("""^[a-f0-9]{64}$""")

        fun isSafeId(id: String): Boolean = SAFE_ID_REGEX.matches(id)

        internal fun utf8ByteLength(cs: CharSequence): Int {
            var count = 0
            var i = 0
            val len = cs.length
            while (i < len) {
                val c = cs[i]
                when {
                    c.code <= 0x7F -> count += 1

                    c.code <= 0x7FF -> count += 2

                    c.isHighSurrogate() -> {
                        if (i + 1 < len && cs[i + 1].isLowSurrogate()) {
                            count += 4
                            i++
                        } else {
                            count += 3
                        }
                    }

                    else -> count += 3
                }
                i++
            }
            return count
        }

        private fun sanitizeHash(hash: String): String? = hash.lowercase().takeIf { HEX_HASH_REGEX.matches(it) }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val hex = (b.toInt() and 0xff).toString(16)
                if (hex.length == 1) sb.append('0')
                sb.append(hex)
            }
            return sb.toString()
        }

        private fun atomicWriteText(
            target: File,
            content: String,
        ) {
            val parent = target.parentFile ?: File(".")
            parent.mkdirs()
            val tmp = File(parent, "${target.name}.${Thread.currentThread().id}.${System.nanoTime()}.tmp")
            try {
                tmp.writeText(content, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    if (target.exists()) target.delete()
                    check(tmp.renameTo(target)) { "Failed to rename ${tmp.path} to ${target.path}" }
                }
            } finally {
                if (tmp.exists()) runCatching { tmp.delete() }
            }
        }
    }
}
