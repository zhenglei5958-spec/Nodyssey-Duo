package io.github.nodyssey.duo

import android.webkit.JavascriptInterface
import android.webkit.WebView
import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptMatchMatcher
import io.github.nodyssey.userscript.UserscriptMenuCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Callbacks invoked on the main thread when a running userscript interacts with the host app.
 */
interface UserscriptBridgeCallbacks {
    fun onOpenTab(
        url: String,
        active: Boolean,
    )

    fun onNotification(
        title: String,
        text: String,
    )

    fun onBlobDownload(
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    )

    fun onLog(
        scriptName: String,
        level: String,
        message: String,
    )
}

/**
 * `@JavascriptInterface` bridge (`__NodysseyGM__`) exposing synchronous `GM_*` storage,
 * `GM_xmlhttpRequest`, menu commands, tab opening, notifications, and `blob:` downloads.
 *
 * Security model:
 * - Every call requires a per-document random [bridgeSecret] held exclusively inside the injected
 *   bootstrap closure (never assigned to `window`), blocking arbitrary page scripts from calling
 *   privileged native methods.
 * - Every call verifies that [mainFrameUrlProvider] matches the target [scriptId]'s `@match`
 *   rules and that the script is enabled.
 * - `GM_xmlhttpRequest` enforces `@connect` allowlists inside [UserscriptGmHttpBridge].
 */
class UserscriptJsBridge(
    private val store: UserscriptStore,
    private val httpBridge: UserscriptGmHttpBridge,
    private val callbacks: UserscriptBridgeCallbacks,
    private val mainFrameUrlProvider: () -> String,
    private val webViewProvider: () -> WebView?,
) {
    private val jsonCodec = Json { encodeDefaults = true }
    private val menuSeq = AtomicLong(1L)
    private val menuCommandsMap = ConcurrentHashMap<String, UserscriptMenuCommand>()
    private val _menuCommands = MutableStateFlow<List<UserscriptMenuCommand>>(emptyList())
    val menuCommands: StateFlow<List<UserscriptMenuCommand>> = _menuCommands.asStateFlow()

    val sessionId: String = newSecret()

    @Volatile
    private var currentSecret: String = newSecret()

    @Volatile
    private var currentDispatchSecret: String = newSecret()

    @Volatile
    private var currentDispatchName: String = newDispatchName()

    private class CachedScript(val script: InstalledUserscript?)

    private class AuthCache(
        val secret: String,
        val pageUrl: String,
        val scriptsRef: List<InstalledUserscript>,
        val entries: ConcurrentHashMap<String, CachedScript> = ConcurrentHashMap(),
    )

    @Volatile
    private var authCache: AuthCache? = null

    private data class ScriptTailKey(
        val id: String,
        val sha256: String,
        val updatedAtMillis: Long,
        val cachedRequires: Map<String, String>,
    )

    private val scriptTailLock = Any()
    private val scriptTailCache = LinkedHashMap<ScriptTailKey, String>(4, 0.75f, true)
    private var scriptTailBytes = 0

    /** Rotates document secrets and clears menu commands registered by the previous page. */
    fun resetForNewDocument(): String {
        httpBridge.cancelSession(sessionId)
        menuCommandsMap.clear()
        _menuCommands.value = emptyList()
        authCache = null
        val secret = newSecret()
        currentSecret = secret
        currentDispatchSecret = newSecret()
        currentDispatchName = newDispatchName()
        return secret
    }

    fun activeSecret(): String = currentSecret

    /** Invokes a previously registered `GM_registerMenuCommand` callback inside the WebView. */
    fun invokeMenuCommand(commandId: String) {
        val cmd = menuCommandsMap[commandId] ?: return
        val wv = webViewProvider() ?: return
        val dispatchName = currentDispatchName
        val dispatchSecret = currentDispatchSecret
        wv.post {
            val js =
                "var __d=window[${jsString(dispatchName)}];" +
                    "__d&&__d.menu&&__d.menu(${jsString(dispatchSecret)},${jsString(cmd.scriptId)},${jsString(cmd.id)});"
            wv.evaluateJavascript(js, null)
        }
    }

    /** Clears the in-memory V8 `GM_*` mirror if [scriptId] is currently running in the live WebView. */
    fun notifyStorageCleared(scriptId: String) {
        val wv = webViewProvider() ?: return
        val dispatchName = currentDispatchName
        val dispatchSecret = currentDispatchSecret
        wv.post {
            val js =
                "var __d=window[${jsString(dispatchName)}];" +
                    "__d&&__d.clear&&__d.clear(${jsString(dispatchSecret)},${jsString(scriptId)});"
            wv.evaluateJavascript(js, null)
        }
    }

    private fun authorize(
        secret: String?,
        scriptId: String?,
    ): InstalledUserscript? {
        val active = currentSecret
        if (secret.isNullOrEmpty() || secret != active) return null
        if (scriptId.isNullOrEmpty()) return null
        val pageUrl = mainFrameUrlProvider()
        val scriptsSnapshot = store.scripts.value
        var cache = authCache
        if (cache == null ||
            cache.secret != active ||
            cache.pageUrl != pageUrl ||
            cache.scriptsRef !== scriptsSnapshot
        ) {
            cache = AuthCache(secret = active, pageUrl = pageUrl, scriptsRef = scriptsSnapshot)
            authCache = cache
        }
        cache.entries[scriptId]?.let { return it.script }
        val resolved =
            scriptsSnapshot
                .firstOrNull { it.id == scriptId }
                ?.takeIf { it.enabled && UserscriptMatchMatcher.matchesScript(it.meta, pageUrl) }
        cache.entries[scriptId] = CachedScript(resolved)
        return resolved
    }

    @JavascriptInterface
    fun gmGetValue(
        secret: String,
        scriptId: String,
        key: String,
    ): String {
        if (authorize(secret, scriptId) == null) return UNDEFINED_SENTINEL
        return store.gmGetValue(scriptId, key) ?: UNDEFINED_SENTINEL
    }

    @JavascriptInterface
    fun gmSetValue(
        secret: String,
        scriptId: String,
        key: String,
        valueJson: String,
    ): Boolean {
        if (authorize(secret, scriptId) == null) return false
        return store.gmSetValue(scriptId, key, valueJson)
    }

    @JavascriptInterface
    fun gmDeleteValue(
        secret: String,
        scriptId: String,
        key: String,
    ) {
        if (authorize(secret, scriptId) == null) return
        store.gmDeleteValue(scriptId, key)
    }

    @JavascriptInterface
    fun gmListValues(
        secret: String,
        scriptId: String,
    ): String {
        if (authorize(secret, scriptId) == null) return "[]"
        val arr = JsonArray(store.gmListValues(scriptId).map(::JsonPrimitive))
        return jsonCodec.encodeToString(JsonArray.serializer(), arr)
    }

    @JavascriptInterface
    fun gmRegisterMenuCommand(
        secret: String,
        scriptId: String,
        title: String,
        accessKey: String?,
    ): String {
        val script = authorize(secret, scriptId) ?: return ""
        val id = "cmd-${menuSeq.getAndIncrement()}"
        val cmd =
            UserscriptMenuCommand(
                id = id,
                scriptId = script.id,
                scriptName = script.meta.name,
                title = title.ifBlank { script.meta.name },
                accessKey = accessKey?.takeIf { it.isNotBlank() },
            )
        menuCommandsMap[id] = cmd
        publishMenuCommands()
        return id
    }

    @JavascriptInterface
    fun gmUnregisterMenuCommand(
        secret: String,
        scriptId: String,
        commandId: String,
    ) {
        if (authorize(secret, scriptId) == null) return
        val existing = menuCommandsMap[commandId] ?: return
        if (existing.scriptId == scriptId) {
            menuCommandsMap.remove(commandId)
            publishMenuCommands()
        }
    }

    @JavascriptInterface
    fun gmOpenInTab(
        secret: String,
        scriptId: String,
        url: String,
        active: Boolean,
    ): Boolean {
        if (authorize(secret, scriptId) == null) return false
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) && !trimmed.startsWith("http://", ignoreCase = true)) {
            return false
        }
        val wv = webViewProvider() ?: return false
        wv.post { callbacks.onOpenTab(trimmed, active) }
        return true
    }

    @JavascriptInterface
    fun gmNotification(
        secret: String,
        scriptId: String,
        title: String,
        text: String,
    ) {
        val script = authorize(secret, scriptId) ?: return
        val wv = webViewProvider() ?: return
        wv.post { callbacks.onNotification(title.ifBlank { script.meta.name }, text) }
    }

    @JavascriptInterface
    fun gmIsActive(
        secret: String,
        scriptId: String,
    ): Boolean = authorize(secret, scriptId) != null

    @JavascriptInterface
    fun gmXhrStart(
        secret: String,
        scriptId: String,
        requestId: String,
        requestJson: String,
    ): Boolean {
        val script = authorize(secret, scriptId) ?: return false
        val pageHost = UserscriptMatchMatcher.hostOf(mainFrameUrlProvider())
        val dispatchName = currentDispatchName
        val dispatchSecret = currentDispatchSecret
        return httpBridge.start(requestId, script.meta, pageHost, requestJson, sessionId = sessionId) { payload ->
            val wv = webViewProvider() ?: return@start
            if (secret != currentSecret) return@start
            val encoded = jsonCodec.encodeToString(GmXhrResponsePayload.serializer(), payload)
            wv.post {
                val js =
                    "var __d=window[${jsString(dispatchName)}];" +
                        "__d&&__d.xhr&&__d.xhr(${jsString(dispatchSecret)},${jsString(script.id)},${jsString(requestId)},${jsString(encoded)});"
                wv.evaluateJavascript(js, null)
            }
        }
    }

    @JavascriptInterface
    fun gmXhrAbort(
        secret: String,
        scriptId: String,
        requestId: String,
    ) {
        if (authorize(secret, scriptId) == null) return
        httpBridge.abort(requestId)
    }

    @JavascriptInterface
    fun gmBlobDownload(
        secret: String,
        scriptId: String,
        filename: String,
        mimeType: String,
        base64Data: String,
    ): Boolean {
        if (authorize(secret, scriptId) == null) return false
        val bytes =
            runCatching { Base64.getDecoder().decode(base64Data) }.getOrNull() ?: return false
        if (bytes.size > MAX_BLOB_DOWNLOAD_BYTES) return false
        val safeName = sanitizeFilename(filename)
        val wv = webViewProvider() ?: return false
        wv.post { callbacks.onBlobDownload(safeName, mimeType.ifBlank { "application/octet-stream" }, bytes) }
        return true
    }

    @JavascriptInterface
    fun gmLog(
        secret: String,
        scriptId: String,
        level: String,
        message: String,
    ) {
        val script = authorize(secret, scriptId) ?: return
        callbacks.onLog(script.meta.name, level, message.take(1_000))
    }

    /**
     * Generates the self-contained main-world injection script for one [InstalledUserscript]
     * (including cached `@require` code executed ahead of the script body and an in-memory V8
     * mirror of `GM_*` storage so `GM_getValue` / `GM_listValues` run with zero JNI IPC).
     */
    fun buildInjectionScript(
        script: InstalledUserscript,
        source: String,
        requireSources: List<String>,
        secret: String,
        dispatchName: String = currentDispatchName,
        dispatchSecret: String = currentDispatchSecret,
        initialStorageJson: String = store.snapshotStorageJson(script.id),
    ): String {
        val staticTail = getOrBuildScriptTail(script, source, requireSources)
        val safeStorageJson =
            initialStorageJson
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
        val storeInitLine =
            if (safeStorageJson == "{}" || safeStorageJson.isBlank()) {
                "var __ndStore = Object.create(null);"
            } else {
                "var __ndStore = Object.assign(Object.create(null), $safeStorageJson);"
            }

        return buildString(staticTail.length + safeStorageJson.length + GM_RUNTIME_PRELUDE.length + 768) {
            appendLine("(function(){")
            appendLine("'use strict';")
            appendLine("if (window.self !== window.top) return;")
            appendLine("var __ndNative = window.$BRIDGE_NAME;")
            appendLine("if (!__ndNative) return;")
            appendLine("var __ndSecret = ${jsString(secret)};")
            appendLine("var __ndDispatchName = ${jsString(dispatchName)};")
            appendLine("var __ndDispatchSecret = ${jsString(dispatchSecret)};")
            appendLine("var __ndScriptId = ${jsString(script.id)};")
            appendLine("var __ndDoneSym = Symbol.for('nodyssey.duo.executed');")
            appendLine("var __ndDone = window[__ndDoneSym];")
            appendLine("if (!__ndDone) { __ndDone = Object.create(null); Object.defineProperty(window, __ndDoneSym, { value: __ndDone, enumerable: false, configurable: false }); }")
            appendLine("if (__ndDone[__ndScriptId]) return;")
            appendLine("__ndDone[__ndScriptId] = true;")
            appendLine("var __ndHas = Object.prototype.hasOwnProperty;")
            appendLine(storeInitLine)
            appendLine("var __ndLog = function(lvl, msg){ try { __ndNative.gmLog(__ndSecret, __ndScriptId, String(lvl), String(msg)); } catch(_) {} };")
            appendLine(GM_RUNTIME_PRELUDE)
            append(staticTail)
        }
    }

    private fun getOrBuildScriptTail(
        script: InstalledUserscript,
        source: String,
        requireSources: List<String>,
    ): String {
        val key =
            ScriptTailKey(
                id = script.id,
                sha256 = script.sha256,
                updatedAtMillis = script.updatedAtMillis,
                cachedRequires = script.cachedRequires,
            )
        synchronized(scriptTailLock) {
            scriptTailCache[key]?.let { return it }
        }
        val infoJson =
            JSONObject()
                .put(
                    "script",
                    JSONObject()
                        .put("name", script.meta.name)
                        .put("namespace", script.meta.namespace)
                        .put("version", script.meta.version)
                        .put("author", script.meta.author)
                        .put("description", script.meta.description)
                        .put("runAt", script.meta.runAt.headerValue),
                ).put("scriptMetaStr", script.meta.rawHeader)
                .put("scriptHandler", "NodysseyDuo")
                .put("version", ENGINE_VERSION)
                .toString()
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")

        val requiresBlock =
            if (requireSources.isEmpty()) {
                ""
            } else {
                requireSources.joinToString("\n;\n") { code ->
                    "try {\n$code\n} catch (__ndReqErr) { __ndLog('error', 'require failed: ' + (__ndReqErr && __ndReqErr.message || __ndReqErr)); }"
                }
            }

        val built =
            buildString(source.length + requiresBlock.length + GM_RUNTIME_API.length + infoJson.length + 256) {
                append("var GM_info = ")
                append(infoJson)
                appendLine(";")
                appendLine(GM_RUNTIME_API)
                if (requiresBlock.isNotBlank()) {
                    appendLine(requiresBlock)
                }
                appendLine("try {")
                appendLine(source)
                appendLine("\n} catch (__ndErr) { __ndLog('error', (__ndErr && __ndErr.stack) || String(__ndErr)); }")
                appendLine("})();")
            }

        val estimatedBytes = built.length * 2
        if (estimatedBytes <= MAX_TAIL_CACHE_BYTES) {
            synchronized(scriptTailLock) {
                scriptTailCache.remove(key)?.let { scriptTailBytes -= it.length * 2 }
                scriptTailCache[key] = built
                scriptTailBytes += estimatedBytes
                while (scriptTailBytes > MAX_TAIL_CACHE_BYTES && scriptTailCache.isNotEmpty()) {
                    val eldest = scriptTailCache.entries.iterator()
                    val removed = eldest.next()
                    scriptTailBytes -= removed.value.length * 2
                    eldest.remove()
                }
            }
        }
        return built
    }

    private fun publishMenuCommands() {
        _menuCommands.value =
            menuCommandsMap.values
                .sortedWith(compareBy({ it.scriptName.lowercase() }, { it.title.lowercase() }))
    }

    companion object {
        const val BRIDGE_NAME = "__NodysseyGM__"
        private const val ENGINE_VERSION = "1.0.0"
        private const val UNDEFINED_SENTINEL = "__ND_UNDEF__"
        private const val MAX_BLOB_DOWNLOAD_BYTES = 20 * 1024 * 1024
        private const val MAX_TAIL_CACHE_BYTES = 8 * 1024 * 1024
        private val FILENAME_UNSAFE_REGEX = Regex("""[<>:"/\\|?*\u0000-\u001F]""")

        private val GM_RUNTIME_PRELUDE =
            """
            // Bridge secret stays strictly in this lexical closure — NEVER stored on window or Symbol.for().
            var __ndMenus = Object.create(null);
            var __ndXhrs = Object.create(null);
            var __ndSeq = 0;
            var __ndDispatcher = window[__ndDispatchName];
            if (!__ndDispatcher) {
              var __ndSinks = Object.create(null);
              __ndDispatcher = {
                register: function(dsec, sid, sink) {
                  if (dsec !== __ndDispatchSecret) return;
                  __ndSinks[sid] = sink;
                },
                menu: function(dsec, sid, cid) {
                  if (dsec !== __ndDispatchSecret) return;
                  var s = __ndSinks[sid];
                  if (s && s.menu) s.menu(cid);
                },
                xhr: function(dsec, sid, rid, raw) {
                  if (dsec !== __ndDispatchSecret) return;
                  var s = __ndSinks[sid];
                  if (s && s.xhr) s.xhr(rid, raw);
                },
                clear: function(dsec, sid) {
                  if (dsec !== __ndDispatchSecret) return;
                  var s = __ndSinks[sid];
                  if (s && s.clear) s.clear();
                }
              };
              Object.defineProperty(window, __ndDispatchName, { value: __ndDispatcher, enumerable: false, configurable: true });
            }
            __ndDispatcher.register(__ndDispatchSecret, __ndScriptId, {
              menu: function(cid) {
                var fn = __ndMenus[cid];
                if (typeof fn === 'function') { try { fn(); } catch(e) { __ndLog('error', 'menu cmd error: ' + e); } }
              },
              xhr: function(rid, raw) {
                var cb = __ndXhrs[rid];
                if (!cb) return;
                var p;
                try { p = JSON.parse(raw); } catch(e) { return; }
                if (p.event !== 'progress') delete __ndXhrs[rid];
                cb(p);
              },
              clear: function() {
                __ndStore = Object.create(null);
              }
            });
            // Intercept blob: <a download> clicks so backup JSON / PNG exports save on Android.
            var __ndBlobSym = Symbol.for('nodyssey.duo.blobHandled');
            document.addEventListener('click', function(ev) {
              if (ev[__ndBlobSym]) return;
              var a = ev.target && ev.target.closest ? ev.target.closest('a[download][href^="blob:"]') : null;
              if (!a) return;
              if (!__ndNative.gmIsActive(__ndSecret, __ndScriptId)) return;
              ev[__ndBlobSym] = true;
              var href = a.href;
              var fname = a.getAttribute('download') || 'download.bin';
              ev.preventDefault();
              fetch(href).then(function(r){ return r.blob(); }).then(function(blob) {
                var fr = new FileReader();
                fr.onload = function() {
                  var res = String(fr.result || '');
                  var idx = res.indexOf(',');
                  var b64 = idx >= 0 ? res.slice(idx + 1) : '';
                  __ndNative.gmBlobDownload(__ndSecret, __ndScriptId, fname, blob.type || 'application/octet-stream', b64);
                };
                fr.readAsDataURL(blob);
              }).catch(function(e){ __ndLog('error', 'blob download failed: ' + e); });
            }, true);
            // Android WebView backdrop-filter + soft keyboard blank repaint nudge (gated to open modals).
            var __ndViewportSym = Symbol.for('nodyssey.duo.viewportHooked');
            if (window.visualViewport && !window[__ndViewportSym]) {
              Object.defineProperty(window, __ndViewportSym, { value: true, enumerable: false, configurable: false });
              var __ndRepaintTimer = 0;
              window.visualViewport.addEventListener('resize', function() {
                clearTimeout(__ndRepaintTimer);
                __ndRepaintTimer = setTimeout(function() {
                  var el = document.documentElement;
                  if (!el) return;
                  var hasModal = el.classList.contains('nsx-modal-open') || !!document.querySelector('dialog[open]');
                  if (!hasModal) return;
                  el.style.willChange = 'transform';
                  requestAnimationFrame(function(){ requestAnimationFrame(function(){ el.style.removeProperty('will-change'); }); });
                }, 150);
              });
            }
            var __ndB64ToBytes = function(b64) {
              var bin = atob(b64 || '');
              var bytes = new Uint8Array(bin.length);
              for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
              return bytes;
            };
            var __ndBlobToB64 = function(blob) {
              return new Promise(function(resolve, reject) {
                var fr = new FileReader();
                fr.onload = function() {
                  var s = String(fr.result || '');
                  var i = s.indexOf(',');
                  resolve(i >= 0 ? s.slice(i + 1) : '');
                };
                fr.onerror = function() { reject(fr.error || new Error('FileReader failed')); };
                fr.readAsDataURL(blob);
              });
            };
            var __ndBytesToB64 = function(ab) {
              var bytes = ab instanceof Uint8Array ? ab : new Uint8Array(ab);
              var chunks = [];
              for (var i = 0; i < bytes.length; i += 0x8000) {
                chunks.push(String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000)));
              }
              return btoa(chunks.join(''));
            };
            """.trimIndent()

        private val GM_RUNTIME_API =
            """
            var unsafeWindow = window;
            var GM_getValue = function(k, def) {
              var key = String(k);
              if (!__ndHas.call(__ndStore, key)) return def;
              var raw = __ndStore[key];
              try { return JSON.parse(raw); } catch(_) { return raw; }
            };
            var GM_deleteValue = function(k) {
              var key = String(k);
              if (!__ndHas.call(__ndStore, key)) return;
              delete __ndStore[key];
              __ndNative.gmDeleteValue(__ndSecret, __ndScriptId, key);
            };
            var GM_setValue = function(k, v) {
              var key = String(k);
              if (v === undefined) {
                GM_deleteValue(key);
                return;
              }
              try {
                var encoded = JSON.stringify(v);
                if (encoded === undefined) {
                  GM_deleteValue(key);
                  return;
                }
                if (__ndHas.call(__ndStore, key) && __ndStore[key] === encoded) return;
                if (__ndNative.gmSetValue(__ndSecret, __ndScriptId, key, encoded)) {
                  __ndStore[key] = encoded;
                }
              } catch(e) { __ndLog('error', 'setValue failed: ' + e); }
            };
            var GM_listValues = function() {
              return Object.keys(__ndStore).sort();
            };
            var GM_registerMenuCommand = function(title, fn, accessKey) {
              var cid = __ndNative.gmRegisterMenuCommand(__ndSecret, __ndScriptId, String(title || ''), accessKey ? String(accessKey) : null);
              if (cid && typeof fn === 'function') __ndMenus[cid] = fn;
              return cid;
            };
            var GM_unregisterMenuCommand = function(cid) {
              if (!cid) return;
              delete __ndMenus[cid];
              __ndNative.gmUnregisterMenuCommand(__ndSecret, __ndScriptId, String(cid));
            };
            var GM_openInTab = function(url, opts) {
              var active = typeof opts === 'boolean' ? !opts : !(opts && opts.active === false);
              __ndNative.gmOpenInTab(__ndSecret, __ndScriptId, String(url || ''), active);
            };
            var GM_notification = function(a, b) {
              var text = typeof a === 'object' && a ? String(a.text || '') : String(a || '');
              var title = typeof a === 'object' && a ? String(a.title || '') : String(b || '');
              __ndNative.gmNotification(__ndSecret, __ndScriptId, title, text);
            };
            var GM_addStyle = function(css) {
              var s = document.createElement('style');
              s.textContent = String(css || '');
              (document.head || document.documentElement).appendChild(s);
              return s;
            };
            var GM_addElement = function(parentOrTag, tagOrAttrs, maybeAttrs) {
              var parent = typeof parentOrTag === 'string' ? (document.head || document.documentElement) : parentOrTag;
              var tag = typeof parentOrTag === 'string' ? parentOrTag : tagOrAttrs;
              var attrs = typeof parentOrTag === 'string' ? (tagOrAttrs || {}) : (maybeAttrs || {});
              var el = document.createElement(tag);
              Object.keys(attrs).forEach(function(k) {
                if (k === 'textContent') el.textContent = attrs[k];
                else if (k === 'innerHTML') el.innerHTML = attrs[k];
                else el.setAttribute(k, attrs[k]);
              });
              if (parent && parent.appendChild) parent.appendChild(el);
              return el;
            };
            var GM_xmlhttpRequest = function(details) {
              if (!details || !details.url) return { abort: function(){} };
              var rid = 'xhr-' + (++__ndSeq) + '-' + Date.now();
              var aborted = false;
              var rt = String(details.responseType || '').toLowerCase();
              var finish = function(p) {
                var resp = p.responseText || '';
                if (rt === 'arraybuffer') {
                  resp = p.responseBase64 != null ? __ndB64ToBytes(p.responseBase64).buffer : new ArrayBuffer(0);
                } else if (rt === 'blob') {
                  resp = p.responseBase64 != null ? new Blob([__ndB64ToBytes(p.responseBase64)], { type: p.responseMimeType || 'application/octet-stream' }) : new Blob([]);
                } else if (rt === 'json') {
                  try { resp = p.responseText ? JSON.parse(p.responseText) : null; } catch(_) { resp = null; }
                }
                var resObj = {
                  status: p.status || 0,
                  statusText: p.statusText || '',
                  responseHeaders: p.responseHeaders || '',
                  responseText: (rt === 'arraybuffer' || rt === 'blob') ? '' : (p.responseText || ''),
                  response: resp,
                  finalUrl: p.finalUrl || details.url,
                  readyState: p.event === 'progress' ? 3 : 4,
                  loaded: p.loaded || 0,
                  total: p.total == null ? -1 : p.total,
                  lengthComputable: !!p.lengthComputable,
                  error: p.error || ''
                };
                if (p.event === 'progress' && typeof details.onprogress === 'function') details.onprogress(resObj);
                else if (p.event === 'load' && typeof details.onload === 'function') details.onload(resObj);
                else if (p.event === 'timeout' && typeof details.ontimeout === 'function') details.ontimeout(resObj);
                else if (p.event === 'abort' && typeof details.onabort === 'function') details.onabort(resObj);
                else if (p.event === 'error' && typeof details.onerror === 'function') details.onerror(resObj);
              };
              __ndXhrs[rid] = finish;
              var sendSpec = function(spec) {
                if (aborted) return;
                spec.url = String(details.url);
                spec.method = String(details.method || 'GET').toUpperCase();
                spec.headers = details.headers || {};
                spec.timeoutMs = Number(details.timeout) > 0 ? Number(details.timeout) : 30000;
                spec.anonymous = !!details.anonymous;
                spec.withCredentials = !!details.withCredentials;
                spec.overrideMimeType = details.overrideMimeType || null;
                spec.responseType = rt;
                var ok = __ndNative.gmXhrStart(__ndSecret, __ndScriptId, rid, JSON.stringify(spec));
                if (!ok) {
                  delete __ndXhrs[rid];
                  if (typeof details.onerror === 'function') details.onerror({ status: 0, statusText: '', responseText: '', response: null, finalUrl: details.url, readyState: 4, error: 'Bridge rejected request' });
                }
              };
              var d = details.data;
              if (typeof FormData !== 'undefined' && d instanceof FormData) {
                var tasks = [];
                d.forEach(function(val, name) {
                  if (typeof Blob !== 'undefined' && val instanceof Blob) {
                    tasks.push(__ndBlobToB64(val).then(function(b64) {
                      return { name: String(name), kind: 'file', filename: val.name || 'blob', contentType: val.type || 'application/octet-stream', base64: b64 };
                    }));
                  } else {
                    tasks.push(Promise.resolve({ name: String(name), kind: 'text', value: String(val) }));
                  }
                });
                Promise.all(tasks).then(function(parts) {
                  sendSpec({ dataType: 'formdata', formParts: parts });
                }).catch(function(err) {
                  delete __ndXhrs[rid];
                  if (typeof details.onerror === 'function') details.onerror({ status: 0, error: String(err) });
                });
              } else if (typeof Blob !== 'undefined' && d instanceof Blob) {
                __ndBlobToB64(d).then(function(b64) {
                  sendSpec({ dataType: 'base64', data: b64, contentType: d.type || 'application/octet-stream' });
                }).catch(function(err) {
                  delete __ndXhrs[rid];
                  if (typeof details.onerror === 'function') details.onerror({ status: 0, error: String(err) });
                });
              } else if (d instanceof ArrayBuffer || ArrayBuffer.isView(d)) {
                var view = d instanceof ArrayBuffer ? new Uint8Array(d) : new Uint8Array(d.buffer, d.byteOffset, d.byteLength);
                sendSpec({ dataType: 'base64', data: __ndBytesToB64(view) });
              } else if (d !== undefined && d !== null) {
                sendSpec({ dataType: 'text', data: String(d) });
              } else {
                sendSpec({ dataType: 'none' });
              }
              return {
                abort: function() {
                  aborted = true;
                  delete __ndXhrs[rid];
                  __ndNative.gmXhrAbort(__ndSecret, __ndScriptId, rid);
                }
              };
            };
            var GM = {
              info: GM_info,
              getValue: function(k, def) { return Promise.resolve(GM_getValue(k, def)); },
              setValue: function(k, v) { GM_setValue(k, v); return Promise.resolve(); },
              deleteValue: function(k) { GM_deleteValue(k); return Promise.resolve(); },
              listValues: function() { return Promise.resolve(GM_listValues()); },
              openInTab: function(url, opts) { GM_openInTab(url, opts); return Promise.resolve(); },
              registerMenuCommand: function(t, fn, a) { return Promise.resolve(GM_registerMenuCommand(t, fn, a)); },
              notification: function(a, b) { GM_notification(a, b); return Promise.resolve(); },
              xmlHttpRequest: function(details) { return GM_xmlhttpRequest(details); }
            };
            """.trimIndent()

        private fun newSecret(): String = UUID.randomUUID().toString().replace("-", "")

        private fun newDispatchName(): String = "__ndD_${newSecret()}"

        private fun jsString(value: String): String =
            JSONObject
                .quote(value)
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")

        private fun sanitizeFilename(raw: String): String {
            val cleaned =
                raw
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .replace(FILENAME_UNSAFE_REGEX, "_")
                    .trim()
                    .trim('.')
            return cleaned.take(120).ifEmpty { "download.bin" }
        }
    }
}
