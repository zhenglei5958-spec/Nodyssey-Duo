package io.github.nodyssey.duo

import android.graphics.Bitmap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.nodyssey.userscript.UserscriptMatchMatcher
import io.github.nodyssey.userscript.UserscriptRunAt
import io.github.plaza.core.net.WebViewRequestRoute
import java.util.concurrent.ConcurrentHashMap

/**
 * [WebViewClient] for the userscript browser:
 * - Routes trusted forum GETs through Nodyssey's existing [WebViewRequestRoute.Session] (DoH/ECH)
 *   without widening `NodeSeekSite.isTrustedWebViewUrl`.
 * - Blocks `content://` probing of this app's own internal `ContentProvider`s while allowing SAF
 *   document picker URIs for `<input type="file">`.
 * - Rotates the closure-scoped GM bridge secret on every new document navigation.
 * - Injects matching enabled userscripts (with cached `@require` dependencies) at `document-start`
 *   and `document-end` / `document-idle`, skipping redundant multi-MB JNI evaluations on in-page
 *   `#hash` anchor jumps.
 */
class UserscriptWebViewClient(
    private val store: UserscriptStore,
    private val jsBridge: UserscriptJsBridge,
    private val routeSession: WebViewRequestRoute.Session,
    private val onUrlChanged: (String) -> Unit,
    private val onOpenExternal: (String) -> Unit,
    private val onMainFrameError: (String?) -> Unit,
    private val onRenderProcessGone: (Boolean) -> Unit = {},
    private val ownPackageName: String = "",
) : WebViewClient() {
    @Volatile
    var currentMainFrameUrl: String = ""
        private set

    private var lastSecretUrl: String? = null
    private val injectedForCurrentDocument = ConcurrentHashMap.newKeySet<String>()

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val uri = request?.url
        if (ownPackageName.isNotEmpty() && uri?.scheme.equals("content", ignoreCase = true)) {
            val authority = uri?.authority.orEmpty()
            if (authority.equals(ownPackageName, ignoreCase = true) ||
                authority.startsWith("$ownPackageName.", ignoreCase = true)
            ) {
                return WebResourceResponse(
                    "text/plain",
                    "UTF-8",
                    403,
                    "Forbidden",
                    emptyMap(),
                    ByteArray(0).inputStream(),
                )
            }
        }
        return routeSession.intercept(request)
    }

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
    ): Boolean {
        val url = request?.url?.toString().orEmpty()
        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
            return false
        }
        onOpenExternal(url)
        return true
    }

    override fun onPageStarted(
        view: WebView?,
        url: String?,
        favicon: Bitmap?,
    ) {
        super.onPageStarted(view, url, favicon)
        val safeUrl = url.orEmpty()
        currentMainFrameUrl = safeUrl
        lastSecretUrl = safeUrl
        onUrlChanged(safeUrl)
        onMainFrameError(null)
        injectedForCurrentDocument.clear()
        val secret = jsBridge.resetForNewDocument()
        if (view != null && safeUrl.startsWith("http")) {
            injectPhase(view, safeUrl, setOf(UserscriptRunAt.DOCUMENT_START), secret)
        }
    }

    override fun doUpdateVisitedHistory(
        view: WebView?,
        url: String?,
        isReload: Boolean,
    ) {
        super.doUpdateVisitedHistory(view, url, isReload)
        if (!url.isNullOrBlank()) {
            currentMainFrameUrl = url
            onUrlChanged(url)
        }
    }

    override fun onPageFinished(
        view: WebView?,
        url: String?,
    ) {
        super.onPageFinished(view, url)
        val safeUrl = url.orEmpty()
        currentMainFrameUrl = safeUrl
        onUrlChanged(safeUrl)
        if (view != null && safeUrl.startsWith("http")) {
            val secret =
                if (lastSecretUrl != null) {
                    jsBridge.activeSecret()
                } else {
                    injectedForCurrentDocument.clear()
                    jsBridge.resetForNewDocument()
                }
            injectPhase(
                view = view,
                url = safeUrl,
                phases = setOf(UserscriptRunAt.DOCUMENT_END, UserscriptRunAt.DOCUMENT_IDLE),
                secret = secret,
            )
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: android.webkit.WebResourceError?,
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            onMainFrameError(error?.description?.toString())
        }
    }

    override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?,
    ): Boolean {
        onRenderProcessGone(detail?.didCrash() == true)
        return true
    }

    private fun injectPhase(
        view: WebView,
        url: String,
        phases: Set<UserscriptRunAt>,
        secret: String,
    ) {
        val matching =
            store.scripts.value.filter { script ->
                script.enabled &&
                    script.meta.runAt in phases &&
                    UserscriptMatchMatcher.matchesScript(script.meta, url)
            }
        for (script in matching) {
            if (!injectedForCurrentDocument.add(script.id)) continue
            val source = store.readSource(script.id) ?: continue
            val requires =
                script.meta.require.mapNotNull { reqUrl ->
                    val hash = script.cachedRequires[reqUrl] ?: return@mapNotNull null
                    store.readRequire(hash)
                }
            val payload = jsBridge.buildInjectionScript(script, source, requires, secret)
            view.evaluateJavascript(payload, null)
        }
    }
}
