package io.github.nodyssey.duo

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Message
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nodyssey.core.Site
import io.github.nodyssey.ui.common.rememberShareText
import io.github.nodyssey.ui.duo.engine.UserscriptBrowserHost
import io.github.nodyssey.ui.login.LocalWebViewNetworkState
import io.github.nodyssey.ui.login.WebViewNetworkState
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_copy_link
import io.github.nodyssey.ui.resources.action_share
import io.github.nodyssey.ui.resources.duo_engine_browser_title
import io.github.nodyssey.ui.resources.duo_engine_cancel
import io.github.nodyssey.ui.resources.duo_engine_close
import io.github.nodyssey.ui.resources.duo_engine_confirm
import io.github.nodyssey.ui.resources.duo_engine_download_failed
import io.github.nodyssey.ui.resources.duo_engine_download_saved
import io.github.nodyssey.ui.resources.duo_engine_js_alert_title
import io.github.nodyssey.ui.resources.duo_engine_js_confirm_title
import io.github.nodyssey.ui.resources.duo_engine_js_prompt_title
import io.github.nodyssey.ui.resources.duo_engine_menu_empty
import io.github.nodyssey.ui.resources.duo_engine_menu_title
import io.github.nodyssey.ui.resources.duo_engine_open_external
import io.github.nodyssey.ui.resources.duo_engine_open_manager
import io.github.nodyssey.ui.resources.duo_engine_popup_title
import io.github.nodyssey.ui.resources.duo_engine_proxy_applying
import io.github.nodyssey.ui.resources.duo_engine_proxy_unavailable
import io.github.nodyssey.ui.resources.duo_engine_reload
import io.github.nodyssey.ui.resources.duo_engine_switch_site
import io.github.nodyssey.ui.resources.post_link_copied
import io.github.nodyssey.userscript.DefaultUserscriptDirectory
import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptBackend
import io.github.nodyssey.userscript.UserscriptBackupEnvelope
import io.github.nodyssey.userscript.UserscriptMatchMatcher
import io.github.nodyssey.userscript.UserscriptMenuCommand
import io.github.nodyssey.userscript.UserscriptSuggestedLink
import io.github.nodyssey.userscript.UserscriptUpdateResult
import io.github.plaza.core.net.WebViewRequestRoute
import io.github.plaza.designsys.component.PlazaBackHandler
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.rememberClipboardCopy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Android implementation of [UserscriptBackend], providing a clean, generic userscript manager
 * and embedded WebView engine with zero bundled proprietary scripts.
 */
class AndroidUserscriptBackend(
    private val context: Context,
    private val baseHttpClientProvider: () -> OkHttpClient,
    private val thirdPartyHttpClientProvider: () -> OkHttpClient,
    private val appScope: CoroutineScope,
) : UserscriptBackend {
    constructor(
        context: Context,
        baseHttpClient: OkHttpClient,
        thirdPartyHttpClient: OkHttpClient,
        appScope: CoroutineScope,
    ) : this(
        context = context,
        baseHttpClientProvider = { baseHttpClient },
        thirdPartyHttpClientProvider = { thirdPartyHttpClient },
        appScope = appScope,
    )

    private val isDebuggable: Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @Volatile
    private var storeInitialized = false

    @Volatile
    private var httpBridgeInitialized = false

    val store: UserscriptStore by lazy {
        storeInitialized = true
        UserscriptStore(
            rootDir = File(context.noBackupFilesDir, "userscripts"),
            scope = appScope,
        )
    }

    private val httpBridge: UserscriptGmHttpBridge by lazy {
        httpBridgeInitialized = true
        UserscriptGmHttpBridge(baseClient = baseHttpClientProvider())
    }

    private val installer: UserscriptInstaller by lazy {
        UserscriptInstaller(store = store, thirdPartyClient = thirdPartyHttpClientProvider())
    }

    init {
        appScope.launch(Dispatchers.IO) { store }
    }

    private val _activeMenuCommands = MutableStateFlow<List<UserscriptMenuCommand>>(emptyList())
    override val activeMenuCommands: StateFlow<List<UserscriptMenuCommand>> = _activeMenuCommands.asStateFlow()

    @Volatile
    private var activeBridge: UserscriptJsBridge? = null

    override val scripts: StateFlow<List<InstalledUserscript>>
        get() = store.scripts

    override val suggestedDirectoryLinks: List<UserscriptSuggestedLink>
        get() = DefaultUserscriptDirectory.links

    override suspend fun installFromUrl(url: String): Result<InstalledUserscript> = installer.installFromUrl(url)

    override suspend fun installFromSource(
        source: String,
        sourceUrl: String?,
    ): Result<InstalledUserscript> = installer.installFromSource(source, sourceUrl)

    override suspend fun setEnabled(
        scriptId: String,
        enabled: Boolean,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(store.setEnabled(scriptId, enabled)) { "Script not found: $scriptId" }
            }
        }

    override suspend fun remove(scriptId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(store.removeScript(scriptId)) { "Script not found: $scriptId" }
            }
        }

    override suspend fun checkUpdate(
        scriptId: String,
        autoInstall: Boolean,
    ): UserscriptUpdateResult = installer.checkUpdate(scriptId, autoInstall)

    override suspend fun checkAllUpdates(autoInstall: Boolean): List<UserscriptUpdateResult> =
        coroutineScope {
            store.scripts.value
                .map { script ->
                    async(Dispatchers.IO) {
                        installer.checkUpdate(script.id, autoInstall)
                    }
                }.awaitAll()
        }

    override suspend fun clearStorage(scriptId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                store.clearStorage(scriptId)
                activeBridge?.notifyStorageCleared(scriptId)
                Unit
            }
        }

    override suspend fun exportBackupJson(): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                UserscriptBackupEnvelope.encode(store.exportBackup())
            }
        }

    override suspend fun importBackupJson(
        json: String,
        overwrite: Boolean,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            UserscriptBackupEnvelope.decode(json).map { envelope ->
                store.importBackup(envelope, overwrite)
            }
        }

    override fun invokeMenuCommand(commandId: String) {
        activeBridge?.invokeMenuCommand(commandId)
    }

    fun flushStorage() {
        if (storeInitialized) store.flushAll()
    }

    fun close() {
        if (httpBridgeInitialized) httpBridge.shutdown()
        if (storeInitialized) store.flushAll()
        activeBridge = null
        _activeMenuCommands.value = emptyList()
    }

    val browserHost: UserscriptBrowserHost =
        object : UserscriptBrowserHost {
            @Composable
            override fun BrowserContent(
                initialUrl: String,
                siteOrigin: String,
                onOpenExternal: (String) -> Unit,
                onOpenManager: () -> Unit,
                onClose: () -> Unit,
                modifier: Modifier,
            ) {
                UserscriptBrowserContent(
                    initialUrl = initialUrl,
                    siteOrigin = siteOrigin,
                    onOpenExternal = onOpenExternal,
                    onOpenManager = onOpenManager,
                    onClose = onClose,
                    modifier = modifier,
                )
            }
        }

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun UserscriptBrowserContent(
        initialUrl: String,
        siteOrigin: String,
        onOpenExternal: (String) -> Unit,
        onOpenManager: () -> Unit,
        onClose: () -> Unit,
        modifier: Modifier,
    ) {
        val androidContext = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }
        val networkState = LocalWebViewNetworkState.current
        val currentOnOpenExternal by rememberUpdatedState(onOpenExternal)

        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var pageTitle by remember { mutableStateOf("") }
        var currentUrl by remember { mutableStateOf(initialUrl) }
        var progress by remember { mutableIntStateOf(0) }
        var errorText by remember { mutableStateOf<String?>(null) }
        var showMenuSheet by remember { mutableStateOf(false) }
        var showOverflow by remember { mutableStateOf(false) }
        var popupTransport by remember { mutableStateOf<Message?>(null) }
        var jsDialog by remember { mutableStateOf<UserscriptJsDialogRequest?>(null) }
        var pendingFileRequest by remember { mutableStateOf<UserscriptFileChooserRequest?>(null) }
        var rendererCrashed by remember { mutableStateOf(false) }

        val menuCommands by activeMenuCommands.collectAsState()

        val multiFilePicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                val req = pendingFileRequest
                pendingFileRequest = null
                req?.callback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
            }
        val singleFilePicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                val req = pendingFileRequest
                pendingFileRequest = null
                req?.callback?.onReceiveValue(if (uri == null) null else arrayOf(uri))
            }

        fun showToast(message: String) {
            scope.launch { snackbarHostState.showSnackbar(message) }
        }

        val bridgeCallbacks =
            remember {
                object : UserscriptBridgeCallbacks {
                    override fun onOpenTab(
                        url: String,
                        active: Boolean,
                    ) {
                        currentOnOpenExternal(url)
                    }

                    override fun onNotification(
                        title: String,
                        text: String,
                    ) {
                        val combined = if (title.isBlank()) text else "$title: $text"
                        showToast(combined)
                    }

                    override fun onBlobDownload(
                        filename: String,
                        mimeType: String,
                        bytes: ByteArray,
                    ) {
                        scope.launch {
                            val result =
                                withContext(Dispatchers.IO) {
                                    saveDownloadedBlob(androidContext, filename, mimeType, bytes)
                                }
                            result.fold(
                                onSuccess = { savedName ->
                                    showToast(getString(Res.string.duo_engine_download_saved, savedName))
                                },
                                onFailure = { err ->
                                    showToast(
                                        getString(Res.string.duo_engine_download_failed, err.message ?: "unknown"),
                                    )
                                },
                            )
                        }
                    }

                    override fun onLog(
                        scriptName: String,
                        level: String,
                        message: String,
                    ) {
                        val safe = UserscriptLogRedactor.redact(message)
                        when {
                            level == "error" && isDebuggable -> Log.e(TAG, "[$scriptName] $safe")
                            level == "error" -> Log.e(TAG, "[$scriptName] script error")
                            isDebuggable -> Log.d(TAG, "[$scriptName] $safe")
                        }
                    }
                }
            }

        val routeHolder = remember { arrayOfNulls<WebViewRequestRoute.Session>(1) }
        val urlHolder = remember { AtomicReference(initialUrl) }
        val jsBridge: UserscriptJsBridge =
            remember<UserscriptJsBridge> {
                UserscriptJsBridge(
                    store = store,
                    httpBridge = httpBridge,
                    callbacks = bridgeCallbacks,
                    mainFrameUrlProvider = { urlHolder.get() },
                    webViewProvider = { webViewRef },
                )
            }

        DisposableEffect(jsBridge) {
            activeBridge = jsBridge
            val menuJob =
                scope.launch {
                    jsBridge.menuCommands.collect { _activeMenuCommands.value = it }
                }
            onDispose {
                menuJob.cancel()
                pendingFileRequest?.callback?.onReceiveValue(null)
                pendingFileRequest = null
                when (val dlg = jsDialog) {
                    is UserscriptJsDialogRequest.Alert -> dlg.result.confirm()
                    is UserscriptJsDialogRequest.Confirm -> dlg.result.cancel()
                    is UserscriptJsDialogRequest.Prompt -> dlg.result.cancel()
                    null -> Unit
                }
                jsDialog = null
                httpBridge.cancelSession(jsBridge.sessionId)
                store.flushAll()
                routeHolder[0]?.release()
                routeHolder[0] = null
                if (activeBridge === jsBridge) {
                    activeBridge = null
                    _activeMenuCommands.value = emptyList()
                }
                webViewRef?.apply {
                    stopLoading()
                    removeJavascriptInterface(UserscriptJsBridge.BRIDGE_NAME)
                    destroy()
                }
                webViewRef = null
            }
        }

        DisposableEffect(lifecycleOwner, webViewRef) {
            val observer =
                LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> {
                            webViewRef?.onPause()
                            store.flushAll()
                            runCatching { CookieManager.getInstance().flush() }
                        }

                        Lifecycle.Event.ON_RESUME -> {
                            webViewRef?.onResume()
                        }

                        else -> Unit
                    }
                }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        PlazaBackHandler {
            when {
                popupTransport != null -> popupTransport = null
                webViewRef?.canGoBack() == true -> webViewRef?.goBack()
                else -> onClose()
            }
        }

        Scaffold(
            modifier = modifier.fillMaxSize().imePadding(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = pageTitle.ifBlank { stringResource(Res.string.duo_engine_browser_title) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = currentUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(Res.string.duo_engine_close),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showMenuSheet = true }) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = stringResource(Res.string.duo_engine_menu_title),
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(Res.string.duo_engine_reload),
                            )
                        }
                        val copy = rememberClipboardCopy()
                        val shareText = rememberShareText()
                        val linkCopied = stringResource(Res.string.post_link_copied)
                        val shareLabel = stringResource(Res.string.action_share)
                        Box {
                            IconButton(onClick = { showOverflow = true }) {
                                Icon(imageVector = Icons.Default.MoreVert, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = showOverflow,
                                onDismissRequest = { showOverflow = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.action_copy_link)) },
                                    leadingIcon = { PlazaIcon(PlazaIcons.Link, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        copy("url", currentUrl.ifBlank { siteOrigin }, linkCopied)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(shareLabel) },
                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        val targetUrl = currentUrl.ifBlank { siteOrigin }
                                        val payload = if (pageTitle.isNotBlank()) "$pageTitle\n$targetUrl" else targetUrl
                                        shareText(payload, pageTitle.ifBlank { shareLabel })
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.duo_engine_open_manager)) },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        onOpenManager()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.duo_engine_switch_site)) },
                                    onClick = {
                                        showOverflow = false
                                        val nextOrigin =
                                            if (UserscriptMatchMatcher.hostOf(currentUrl) in Site.DEEPFLOOD.hosts) {
                                                Site.NODESEEK.origin
                                            } else {
                                                Site.DEEPFLOOD.origin
                                            }
                                        webViewRef?.loadUrl(nextOrigin)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.duo_engine_open_external)) },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflow = false
                                        currentOnOpenExternal(currentUrl.ifBlank { siteOrigin })
                                    },
                                )
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                val bannerSpec = spring<IntSize>(dampingRatio = 0.94f, stiffness = 580f)
                AnimatedVisibility(
                    visible = networkState != WebViewNetworkState.Ready,
                    enter = expandVertically(animationSpec = bannerSpec) + fadeIn(),
                    exit = shrinkVertically(animationSpec = bannerSpec) + fadeOut(),
                ) {
                    when (networkState) {
                        WebViewNetworkState.Applying -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(Res.string.duo_engine_proxy_applying),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }

                        WebViewNetworkState.Unavailable -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = stringResource(Res.string.duo_engine_proxy_unavailable),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }

                        WebViewNetworkState.Ready -> Unit
                    }
                }

                AnimatedVisibility(
                    visible = errorText != null,
                    enter = expandVertically(animationSpec = bannerSpec) + fadeIn(),
                    exit = shrinkVertically(animationSpec = bannerSpec) + fadeOut(),
                ) {
                    errorText?.let { err ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                TextButton(
                                    onClick = {
                                        if (rendererCrashed) {
                                            errorText = null
                                            rendererCrashed = false
                                        } else {
                                            webViewRef?.reload()
                                        }
                                    },
                                ) {
                                    Text(stringResource(Res.string.duo_engine_reload))
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (networkState != WebViewNetworkState.Applying && !rendererCrashed) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val webView = WebView(ctx)
                                webView.apply {
                                    layoutParams =
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                    configureForumSettings(this)
                                    CookieManager.getInstance().apply {
                                        setAcceptCookie(true)
                                        setAcceptThirdPartyCookies(webView, true)
                                    }
                                    WebViewRequestRoute.hookServiceWorkers()
                                    routeHolder[0]?.release()
                                    val session = WebViewRequestRoute.prepare(this)
                                    routeHolder[0] = session

                                    attachJavascriptBridge(this, jsBridge)
                                    webViewClient =
                                        UserscriptWebViewClient(
                                            store = store,
                                            jsBridge = jsBridge,
                                            routeSession = session,
                                            onUrlChanged = { updated ->
                                                urlHolder.set(updated)
                                                currentUrl = updated
                                            },
                                            onOpenExternal = { external -> currentOnOpenExternal(external) },
                                            onMainFrameError = { err -> errorText = err },
                                            onRenderProcessGone = { didCrash ->
                                                routeHolder[0]?.release()
                                                routeHolder[0] = null
                                                webViewRef = null
                                                rendererCrashed = true
                                                errorText = if (didCrash) "Renderer crashed" else "Renderer stopped"
                                            },
                                            ownPackageName = ctx.packageName,
                                        )
                                    webChromeClient =
                                        UserscriptWebChromeClient(
                                            onProgress = { progress = it },
                                            onTitle = { pageTitle = it },
                                            onFileChooser = { req ->
                                                pendingFileRequest?.callback?.onReceiveValue(null)
                                                pendingFileRequest = req
                                                val mimeTypes = normalizeChooserMimeTypes(req.acceptTypes)
                                                try {
                                                    if (req.allowMultiple) {
                                                        multiFilePicker.launch(mimeTypes)
                                                    } else {
                                                        singleFilePicker.launch(mimeTypes)
                                                    }
                                                } catch (e: Exception) {
                                                    req.callback.onReceiveValue(null)
                                                    pendingFileRequest = null
                                                    if (isDebuggable) {
                                                        Log.w(TAG, "File chooser unavailable: ${e.message}")
                                                    }
                                                }
                                            },
                                            onCreatePopup = { msg ->
                                                if (popupTransport != null) {
                                                    false
                                                } else {
                                                    popupTransport = msg
                                                    true
                                                }
                                            },
                                            onJsDialog = { req -> jsDialog = req },
                                            onConsoleLog = { lvl, msg ->
                                                if (isDebuggable) {
                                                    val safe = UserscriptLogRedactor.redact(msg)
                                                    if (lvl == "ERROR") {
                                                        Log.e(TAG, "[console] $safe")
                                                    } else {
                                                        Log.d(TAG, "[console] $safe")
                                                    }
                                                }
                                            },
                                        )
                                    setDownloadListener { url, _, _, _, _ ->
                                        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                                            currentOnOpenExternal(url)
                                        }
                                    }
                                    webViewRef = this
                                    loadUrl(currentUrl.ifBlank { initialUrl })
                                }
                            },
                            onRelease = { released ->
                                routeHolder[0]?.release()
                                routeHolder[0] = null
                                if (webViewRef === released) webViewRef = null
                                released.stopLoading()
                                released.removeJavascriptInterface(UserscriptJsBridge.BRIDGE_NAME)
                                released.destroy()
                            },
                        )
                    }
                    // Overlaid progress bar avoids recomposing/resizing the WebView on every tick.
                    BrowserProgressOverlay(
                        progressProvider = { progress },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }

        if (showMenuSheet) {
            ModalBottomSheet(onDismissRequest = { showMenuSheet = false }) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    Text(
                        text = stringResource(Res.string.duo_engine_menu_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                    HorizontalDivider()
                    if (menuCommands.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.duo_engine_menu_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    } else {
                        LazyColumn {
                            items(items = menuCommands, key = { it.id }) { cmd ->
                                ListItem(
                                    headlineContent = { Text(cmd.title) },
                                    supportingContent = { Text(cmd.scriptName) },
                                    modifier = Modifier.clickable {
                                        showMenuSheet = false
                                        jsBridge.invokeMenuCommand(cmd.id)
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.duo_engine_open_manager)) },
                        leadingContent = { Icon(Icons.Default.Settings, contentDescription = null) },
                        modifier = Modifier.clickable {
                            showMenuSheet = false
                            onOpenManager()
                        },
                    )
                }
            }
        }

        popupTransport?.let { transportMsg ->
            PopupWebViewDialog(
                transportMessage = transportMsg,
                onOpenExternal = currentOnOpenExternal,
                onDismiss = { popupTransport = null },
            )
        }

        jsDialog?.let { dialog ->
            JsPromptAlertDialog(
                request = dialog,
                onDismiss = { jsDialog = null },
            )
        }
    }

    @Composable
    private fun BrowserProgressOverlay(
        progressProvider: () -> Int,
        modifier: Modifier = Modifier,
    ) {
        val currentProgress = progressProvider()
        if (currentProgress in 1..99) {
            LinearProgressIndicator(
                progress = { currentProgress / 100f },
                modifier = modifier.fillMaxWidth(),
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun PopupWebViewDialog(
        transportMessage: Message,
        onOpenExternal: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        var popupTitle by remember { mutableStateOf("") }
        var popupWebView by remember { mutableStateOf<WebView?>(null) }
        var transportDelivered by remember(transportMessage) { mutableStateOf(false) }
        DisposableEffect(transportMessage) {
            onDispose {
                popupWebView?.apply {
                    stopLoading()
                    destroy()
                }
                popupWebView = null
            }
        }
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(Res.string.duo_engine_close),
                            )
                        }
                        Text(
                            text = popupTitle.ifBlank { stringResource(Res.string.duo_engine_popup_title) },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { popupWebView?.url?.let(onOpenExternal) },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = stringResource(Res.string.duo_engine_open_external),
                            )
                        }
                    }
                    HorizontalDivider()
                    // Untrusted popup WebView: shares CookieManager (e.g. NodeImage login) but NEVER
                    // registers __NodysseyGM__ JavascriptInterface.
                    AndroidView(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        factory = { ctx ->
                            val popup = WebView(ctx)
                            popup.apply {
                                layoutParams =
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                configurePopupSettings(this)
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(popup, true)
                                }
                                webViewClient =
                                    object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: android.webkit.WebResourceRequest?,
                                        ): Boolean {
                                            val url = request?.url?.toString().orEmpty()
                                            return if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                                                false
                                            } else {
                                                onOpenExternal(url)
                                                true
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?,
                                        ): Boolean {
                                            onDismiss()
                                            return true
                                        }
                                    }
                                webChromeClient =
                                    object : WebChromeClient() {
                                        override fun onReceivedTitle(
                                            view: WebView?,
                                            title: String?,
                                        ) {
                                            popupTitle = title.orEmpty()
                                        }

                                        override fun onCloseWindow(window: WebView?) {
                                            onDismiss()
                                        }
                                    }
                                popupWebView = this
                                if (!transportDelivered) {
                                    transportDelivered = true
                                    val transport = transportMessage.obj as? WebView.WebViewTransport
                                    transport?.webView = this
                                    runCatching { transportMessage.sendToTarget() }
                                }
                            }
                        },
                        onRelease = { released ->
                            if (popupWebView === released) popupWebView = null
                            released.stopLoading()
                            released.destroy()
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun JsPromptAlertDialog(
        request: UserscriptJsDialogRequest,
        onDismiss: () -> Unit,
    ) {
        when (request) {
            is UserscriptJsDialogRequest.Alert -> {
                AlertDialog(
                    onDismissRequest = {
                        request.result.confirm()
                        onDismiss()
                    },
                    title = { Text(stringResource(Res.string.duo_engine_js_alert_title)) },
                    text = { Text(request.message) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                request.result.confirm()
                                onDismiss()
                            },
                        ) {
                            Text(stringResource(Res.string.duo_engine_confirm))
                        }
                    },
                )
            }

            is UserscriptJsDialogRequest.Confirm -> {
                AlertDialog(
                    onDismissRequest = {
                        request.result.cancel()
                        onDismiss()
                    },
                    title = { Text(stringResource(Res.string.duo_engine_js_confirm_title)) },
                    text = { Text(request.message) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                request.result.confirm()
                                onDismiss()
                            },
                        ) {
                            Text(stringResource(Res.string.duo_engine_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                request.result.cancel()
                                onDismiss()
                            },
                        ) {
                            Text(stringResource(Res.string.duo_engine_cancel))
                        }
                    },
                )
            }

            is UserscriptJsDialogRequest.Prompt -> {
                var value by remember(request) { mutableStateOf(request.defaultValue) }
                AlertDialog(
                    onDismissRequest = {
                        request.result.cancel()
                        onDismiss()
                    },
                    title = { Text(stringResource(Res.string.duo_engine_js_prompt_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(request.message)
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                request.result.confirm(value)
                                onDismiss()
                            },
                        ) {
                            Text(stringResource(Res.string.duo_engine_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                request.result.cancel()
                                onDismiss()
                            },
                        ) {
                            Text(stringResource(Res.string.duo_engine_cancel))
                        }
                    },
                )
            }
        }
    }

    // Concrete parameter type so Android Lint verifies @JavascriptInterface methods directly.
    private fun attachJavascriptBridge(
        view: WebView,
        bridge: UserscriptJsBridge,
    ) {
        view.addJavascriptInterface(bridge, UserscriptJsBridge.BRIDGE_NAME)
    }

    // JavaScript is required by the forum web app and user-installed userscripts; protected by
    // MIXED_CONTENT_NEVER_ALLOW, allowFileAccess = false, and closure-scoped secret verification.
    @SuppressLint("SetJavaScriptEnabled")
    private fun configureForumSettings(view: WebView) {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Never override userAgentString so Chromium client hints remain aligned with Cloudflare.
        }
    }

    // JavaScript is required for in-app login popups (e.g. NodeImage); isolated with no
    // @JavascriptInterface, allowFileAccess = false, and MIXED_CONTENT_NEVER_ALLOW.
    @SuppressLint("SetJavaScriptEnabled")
    private fun configurePopupSettings(view: WebView) {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
    }

    private fun saveDownloadedBlob(
        ctx: Context,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<String> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values =
                    ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, filename)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                val resolver = ctx.contentResolver
                val uri =
                    resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("MediaStore insert returned null")
                try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Unable to open output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
                filename
            } else {
                // Uses existing FileProvider cacheDir/share/ grant (share_paths.xml).
                val shareDir = File(ctx.cacheDir, "share").apply { mkdirs() }
                val target = File(shareDir, filename)
                target.writeBytes(bytes)
                val uri: Uri =
                    FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", target)
                val shareIntent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                ctx.startActivity(Intent.createChooser(shareIntent, filename).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                filename
            }
        }

    private fun normalizeChooserMimeTypes(rawAcceptTypes: List<String>): Array<String> {
        val mapped =
            rawAcceptTypes.map { raw ->
                val token = raw.trim().lowercase()
                when {
                    token.contains('/') -> token
                    token == ".json" -> "application/json"
                    token == ".js" || token == ".mjs" || token == ".cjs" -> "text/javascript"
                    token == ".txt" -> "text/plain"
                    token == ".png" -> "image/png"
                    token == ".jpg" || token == ".jpeg" -> "image/jpeg"
                    token == ".gif" -> "image/gif"
                    token == ".webp" -> "image/webp"
                    token == ".svg" -> "image/svg+xml"
                    token == ".avif" -> "image/avif"
                    else -> return arrayOf("*/*")
                }
            }.distinct()
        return if (mapped.isEmpty()) arrayOf("*/*") else mapped.toTypedArray()
    }

    companion object {
        private const val TAG = "UserscriptEngine"
    }
}

/** Strips sensitive query params and credential headers before any debug log emission. */
internal object UserscriptLogRedactor {
    private val QUERY_SECRET_REGEX =
        Regex(
            """(?i)([?&](?:api[_-]?key|token|access[_-]?token|secret|password|key)=)([^&\s]+)""",
        )
    private val HEADER_SECRET_REGEX =
        Regex(
            """(?i)\b(authorization|cookie|set-cookie|x-api-key)\s*[:=]\s*([^\r\n,;]+)""",
        )

    fun redact(message: String): String =
        message
            .replace(QUERY_SECRET_REGEX, "$1[REDACTED]")
            .replace(HEADER_SECRET_REGEX, "$1: [REDACTED]")
}
