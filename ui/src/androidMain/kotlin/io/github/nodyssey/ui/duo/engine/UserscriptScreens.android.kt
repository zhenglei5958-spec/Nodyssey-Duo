package io.github.nodyssey.ui.duo.engine

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.nodyssey.userscript.UserscriptBackend

@Composable
actual fun UserscriptBrowserScreen(
    host: UserscriptBrowserHost?,
    initialUrl: String,
    siteOrigin: String,
    onOpenExternal: (String) -> Unit,
    onOpenManager: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    if (host == null) {
        UserscriptUnsupportedBrowserScaffold(onClose = onClose, modifier = modifier)
        return
    }
    host.BrowserContent(
        initialUrl = initialUrl,
        siteOrigin = siteOrigin,
        onOpenExternal = onOpenExternal,
        onOpenManager = onOpenManager,
        onClose = onClose,
        modifier = modifier,
    )
}

@Composable
actual fun UserscriptManagerScreen(
    backend: UserscriptBackend?,
    onOpenBrowser: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    UserscriptManagerContent(
        backend = backend,
        onOpenBrowser = onOpenBrowser,
        onOpenExternal = onOpenExternal,
        onBack = onBack,
        modifier = modifier,
    )
}
