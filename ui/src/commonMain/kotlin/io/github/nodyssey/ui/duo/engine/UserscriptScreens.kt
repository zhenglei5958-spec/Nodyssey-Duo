package io.github.nodyssey.ui.duo.engine

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.common.rememberTextFilePicker
import io.github.nodyssey.ui.common.rememberTextFileSaver
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.duo_engine_backup_section
import io.github.nodyssey.ui.resources.duo_engine_browser_title
import io.github.nodyssey.ui.resources.duo_engine_cancel
import io.github.nodyssey.ui.resources.duo_engine_check_all_updates
import io.github.nodyssey.ui.resources.duo_engine_check_update
import io.github.nodyssey.ui.resources.duo_engine_checking_updates
import io.github.nodyssey.ui.resources.duo_engine_clear_storage
import io.github.nodyssey.ui.resources.duo_engine_clear_storage_body
import io.github.nodyssey.ui.resources.duo_engine_clear_storage_title
import io.github.nodyssey.ui.resources.duo_engine_confirm
import io.github.nodyssey.ui.resources.duo_engine_empty_body
import io.github.nodyssey.ui.resources.duo_engine_empty_title
import io.github.nodyssey.ui.resources.duo_engine_export_backup
import io.github.nodyssey.ui.resources.duo_engine_export_failed
import io.github.nodyssey.ui.resources.duo_engine_export_success
import io.github.nodyssey.ui.resources.duo_engine_import_backup
import io.github.nodyssey.ui.resources.duo_engine_import_failed
import io.github.nodyssey.ui.resources.duo_engine_import_success
import io.github.nodyssey.ui.resources.duo_engine_install_confirm
import io.github.nodyssey.ui.resources.duo_engine_install_failed
import io.github.nodyssey.ui.resources.duo_engine_install_local_button
import io.github.nodyssey.ui.resources.duo_engine_install_paste_button
import io.github.nodyssey.ui.resources.duo_engine_install_paste_hint
import io.github.nodyssey.ui.resources.duo_engine_install_paste_title
import io.github.nodyssey.ui.resources.duo_engine_install_section
import io.github.nodyssey.ui.resources.duo_engine_install_success
import io.github.nodyssey.ui.resources.duo_engine_install_url_button
import io.github.nodyssey.ui.resources.duo_engine_install_url_label
import io.github.nodyssey.ui.resources.duo_engine_install_url_placeholder
import io.github.nodyssey.ui.resources.duo_engine_installed_section
import io.github.nodyssey.ui.resources.duo_engine_installing
import io.github.nodyssey.ui.resources.duo_engine_manager_title
import io.github.nodyssey.ui.resources.duo_engine_open_browser
import io.github.nodyssey.ui.resources.duo_engine_remove
import io.github.nodyssey.ui.resources.duo_engine_remove_body
import io.github.nodyssey.ui.resources.duo_engine_remove_title
import io.github.nodyssey.ui.resources.duo_engine_removed
import io.github.nodyssey.ui.resources.duo_engine_script_author
import io.github.nodyssey.ui.resources.duo_engine_script_meta
import io.github.nodyssey.ui.resources.duo_engine_storage_cleared
import io.github.nodyssey.ui.resources.duo_engine_suggested_author
import io.github.nodyssey.ui.resources.duo_engine_suggested_fill_install
import io.github.nodyssey.ui.resources.duo_engine_suggested_notice
import io.github.nodyssey.ui.resources.duo_engine_suggested_open_page
import io.github.nodyssey.ui.resources.duo_engine_suggested_section
import io.github.nodyssey.ui.resources.duo_engine_unsupported_platform
import io.github.nodyssey.ui.resources.duo_engine_update_done
import io.github.nodyssey.ui.resources.duo_engine_update_failed
import io.github.nodyssey.ui.resources.duo_engine_update_none
import io.github.nodyssey.ui.resources.duo_engine_update_summary
import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptBackend
import io.github.nodyssey.userscript.UserscriptSuggestedLink
import io.github.plaza.designsys.component.PlazaSpinner
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Platform bridge injected from `:app` so `:ui` never depends on OkHttp or `:app` internals.
 */
interface UserscriptBrowserHost {
    @Composable
    fun BrowserContent(
        initialUrl: String,
        siteOrigin: String,
        onOpenExternal: (String) -> Unit,
        onOpenManager: () -> Unit,
        onClose: () -> Unit,
        modifier: Modifier,
    )
}

/** Embedded browser screen that runs enabled user-installed userscripts on matching forum pages. */
@Composable
expect fun UserscriptBrowserScreen(
    host: UserscriptBrowserHost?,
    initialUrl: String,
    siteOrigin: String,
    onOpenExternal: (String) -> Unit,
    onOpenManager: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
)

/** Userscript management screen (install from URL/file/paste, toggle, update, clear, backup). */
@Composable
expect fun UserscriptManagerScreen(
    backend: UserscriptBackend?,
    onOpenBrowser: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserscriptUnsupportedBrowserScaffold(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.duo_engine_browser_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.duo_engine_unsupported_platform),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserscriptManagerContent(
    backend: UserscriptBackend?,
    onOpenBrowser: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    if (backend == null) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.duo_engine_manager_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                            )
                        }
                    },
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.duo_engine_unsupported_platform),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val scripts by backend.scripts.collectAsState()
    var urlInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var checkingUpdates by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteSource by remember { mutableStateOf("") }
    var clearConfirmTarget by remember { mutableStateOf<InstalledUserscript?>(null) }
    var removeConfirmTarget by remember { mutableStateOf<InstalledUserscript?>(null) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var lastExportEmpty by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun installUrl(rawUrl: String) {
        val target = rawUrl.trim()
        if (target.isEmpty() || busy) return
        busy = true
        scope.launch {
            val result = backend.installFromUrl(target)
            busy = false
            result.fold(
                onSuccess = { script ->
                    urlInput = ""
                    notify(getString(Res.string.duo_engine_install_success, script.meta.name, script.meta.version))
                },
                onFailure = { err ->
                    notify(getString(Res.string.duo_engine_install_failed, err.message ?: "unknown"))
                },
            )
        }
    }

    fun installSource(source: String) {
        if (source.isBlank() || busy) return
        busy = true
        scope.launch {
            val result = backend.installFromSource(source)
            busy = false
            result.fold(
                onSuccess = { script ->
                    pasteSource = ""
                    showPasteDialog = false
                    notify(getString(Res.string.duo_engine_install_success, script.meta.name, script.meta.version))
                },
                onFailure = { err ->
                    notify(getString(Res.string.duo_engine_install_failed, err.message ?: "unknown"))
                },
            )
        }
    }

    val pickLocalScript =
        rememberTextFilePicker { content ->
            if (content != null) installSource(content)
        }
    val importBackupPicker =
        rememberTextFilePicker { content ->
            if (content != null && !busy) {
                busy = true
                scope.launch {
                    val result = backend.importBackupJson(content, overwrite = true)
                    busy = false
                    result.fold(
                        onSuccess = { count ->
                            notify(getString(Res.string.duo_engine_import_success, count))
                        },
                        onFailure = { err ->
                            notify(getString(Res.string.duo_engine_import_failed, err.message ?: "unknown"))
                        },
                    )
                }
            }
        }
    val exportBackupSaver =
        rememberTextFileSaver(
            fileName = "nodyssey-duo-userscripts-backup.json",
            text = {
                val prepared = pendingExportJson
                pendingExportJson = null
                val content = prepared ?: backend.exportBackupJson().getOrNull()
                if (content.isNullOrBlank()) {
                    lastExportEmpty = true
                    ""
                } else {
                    lastExportEmpty = false
                    content
                }
            },
            onSaved = { ok ->
                val succeeded = ok && !lastExportEmpty
                lastExportEmpty = false
                pendingExportJson = null
                scope.launch {
                    notify(
                        getString(
                            if (succeeded) Res.string.duo_engine_export_success else Res.string.duo_engine_export_failed,
                        ),
                    )
                }
            },
        )

    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.duo_engine_manager_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenBrowser) {
                        Text(stringResource(Res.string.duo_engine_open_browser))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "install") {
                InstallSectionCard(
                    urlInput = urlInput,
                    onUrlChange = { urlInput = it },
                    busy = busy,
                    onInstallUrl = { installUrl(urlInput) },
                    onPickLocal = pickLocalScript,
                    onOpenPaste = { showPasteDialog = true },
                )
            }

            item(key = "suggested-header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(Res.string.duo_engine_suggested_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(Res.string.duo_engine_suggested_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(items = backend.suggestedDirectoryLinks, key = { "suggested-${it.id}" }) { link ->
                SuggestedScriptCard(
                    link = link,
                    busy = busy,
                    modifier = Modifier.animateItem(),
                    onFillAndInstall = { targetUrl ->
                        urlInput = targetUrl
                        installUrl(targetUrl)
                    },
                    onOpenPage = { onOpenExternal(link.pageUrl) },
                )
            }

            item(key = "installed-header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.duo_engine_installed_section, scripts.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (scripts.isNotEmpty()) {
                        TextButton(
                            enabled = !checkingUpdates && !busy,
                            onClick = {
                                checkingUpdates = true
                                scope.launch {
                                    val results = backend.checkAllUpdates(autoInstall = true)
                                    checkingUpdates = false
                                    val updated = results.count { it.updated }
                                    val failed = results.count { it.error != null }
                                    notify(getString(Res.string.duo_engine_update_summary, updated, failed))
                                }
                            },
                        ) {
                            if (checkingUpdates) {
                                PlazaSpinner(size = 14.dp, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.duo_engine_checking_updates))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(Res.string.duo_engine_check_all_updates))
                            }
                        }
                    }
                }
            }

            if (scripts.isEmpty()) {
                item(key = "empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.duo_engine_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(Res.string.duo_engine_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = scripts, key = { it.id }) { script ->
                    InstalledScriptCard(
                        script = script,
                        busy = busy || checkingUpdates,
                        modifier = Modifier.animateItem(),
                        onToggleEnabled = { enabled ->
                            scope.launch { backend.setEnabled(script.id, enabled) }
                        },
                        onCheckUpdate = {
                            checkingUpdates = true
                            scope.launch {
                                val res = backend.checkUpdate(script.id, autoInstall = true)
                                val error = res.error
                                val remoteVersion = res.remoteVersion
                                checkingUpdates = false
                                val msg =
                                    when {
                                        error != null ->
                                            getString(Res.string.duo_engine_update_failed, error)

                                        res.updated && remoteVersion != null ->
                                            getString(
                                                Res.string.duo_engine_update_done,
                                                res.scriptName,
                                                res.currentVersion,
                                                remoteVersion,
                                            )

                                        else ->
                                            getString(Res.string.duo_engine_update_none, res.currentVersion)
                                    }
                                notify(msg)
                            }
                        },
                        onRequestClearStorage = { clearConfirmTarget = script },
                        onRequestRemove = { removeConfirmTarget = script },
                    )
                }
            }

            item(key = "backup") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.duo_engine_backup_section),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = exportBackupSaver != null && scripts.isNotEmpty() && !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        val result = backend.exportBackupJson()
                                        busy = false
                                        result.fold(
                                            onSuccess = { json ->
                                                if (json.isBlank()) {
                                                    notify(getString(Res.string.duo_engine_export_failed))
                                                } else {
                                                    pendingExportJson = json
                                                    exportBackupSaver?.invoke()
                                                }
                                            },
                                            onFailure = {
                                                notify(getString(Res.string.duo_engine_export_failed))
                                            },
                                        )
                                    }
                                },
                            ) {
                                Text(stringResource(Res.string.duo_engine_export_backup))
                            }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = importBackupPicker != null && !busy,
                                onClick = { importBackupPicker?.invoke() },
                            ) {
                                Text(stringResource(Res.string.duo_engine_import_backup))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) showPasteDialog = false },
            title = { Text(stringResource(Res.string.duo_engine_install_paste_title)) },
            text = {
                OutlinedTextField(
                    value = pasteSource,
                    onValueChange = { pasteSource = it },
                    placeholder = { Text(stringResource(Res.string.duo_engine_install_paste_hint)) },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    minLines = 6,
                )
            },
            confirmButton = {
                Button(
                    enabled = pasteSource.isNotBlank() && !busy,
                    onClick = { installSource(pasteSource) },
                ) {
                    Text(stringResource(Res.string.duo_engine_install_confirm))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showPasteDialog = false }) {
                    Text(stringResource(Res.string.duo_engine_cancel))
                }
            },
        )
    }

    clearConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { clearConfirmTarget = null },
            title = { Text(stringResource(Res.string.duo_engine_clear_storage_title)) },
            text = { Text(stringResource(Res.string.duo_engine_clear_storage_body, target.meta.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        clearConfirmTarget = null
                        scope.launch {
                            backend.clearStorage(target.id)
                            notify(getString(Res.string.duo_engine_storage_cleared, target.meta.name))
                        }
                    },
                ) {
                    Text(stringResource(Res.string.duo_engine_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirmTarget = null }) {
                    Text(stringResource(Res.string.duo_engine_cancel))
                }
            },
        )
    }

    removeConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeConfirmTarget = null },
            title = { Text(stringResource(Res.string.duo_engine_remove_title)) },
            text = { Text(stringResource(Res.string.duo_engine_remove_body, target.meta.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        removeConfirmTarget = null
                        scope.launch {
                            backend.remove(target.id)
                            notify(getString(Res.string.duo_engine_removed, target.meta.name))
                        }
                    },
                ) {
                    Text(stringResource(Res.string.duo_engine_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { removeConfirmTarget = null }) {
                    Text(stringResource(Res.string.duo_engine_cancel))
                }
            },
        )
    }
}

@Composable
private fun InstallSectionCard(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    busy: Boolean,
    onInstallUrl: () -> Unit,
    onPickLocal: (() -> Unit)?,
    onOpenPaste: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.duo_engine_install_section),
                style = MaterialTheme.typography.titleSmall,
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChange,
                label = { Text(stringResource(Res.string.duo_engine_install_url_label)) },
                placeholder = { Text(stringResource(Res.string.duo_engine_install_url_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = urlInput.isNotBlank() && !busy,
                onClick = onInstallUrl,
            ) {
                if (busy) {
                    PlazaSpinner(size = 16.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.duo_engine_installing))
                } else {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.duo_engine_install_url_button))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = onPickLocal != null && !busy,
                    onClick = { onPickLocal?.invoke() },
                ) {
                    Text(
                        text = stringResource(Res.string.duo_engine_install_local_button),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    onClick = onOpenPaste,
                ) {
                    Text(
                        text = stringResource(Res.string.duo_engine_install_paste_button),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestedScriptCard(
    link: UserscriptSuggestedLink,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onFillAndInstall: (String) -> Unit,
    onOpenPage: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = link.title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(Res.string.duo_engine_suggested_author, link.author, link.licenseNote),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = link.description,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                link.installUrl?.let { installUrl ->
                    Button(enabled = !busy, onClick = { onFillAndInstall(installUrl) }) {
                        Text(stringResource(Res.string.duo_engine_suggested_fill_install))
                    }
                }
                OutlinedButton(onClick = onOpenPage) {
                    Text(stringResource(Res.string.duo_engine_suggested_open_page))
                }
            }
        }
    }
}

@Composable
private fun InstalledScriptCard(
    script: InstalledUserscript,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onToggleEnabled: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onRequestClearStorage: () -> Unit,
    onRequestRemove: () -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(dampingRatio = 0.92f, stiffness = 560f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = script.meta.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (script.meta.author.isNotBlank()) {
                        Text(
                            text = stringResource(Res.string.duo_engine_script_author, script.meta.author),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = script.enabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
            Text(
                text = stringResource(
                    Res.string.duo_engine_script_meta,
                    script.meta.version,
                    script.meta.match.size + script.meta.include.size,
                    script.cachedRequires.size,
                    script.storageEntryCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (script.meta.description.isNotBlank()) {
                Text(
                    text = script.meta.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(enabled = !busy, onClick = onCheckUpdate) {
                    Text(stringResource(Res.string.duo_engine_check_update))
                }
                TextButton(enabled = !busy, onClick = onRequestClearStorage) {
                    Text(stringResource(Res.string.duo_engine_clear_storage))
                }
                Spacer(Modifier.weight(1f))
                IconButton(enabled = !busy, onClick = onRequestRemove) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.duo_engine_remove),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
