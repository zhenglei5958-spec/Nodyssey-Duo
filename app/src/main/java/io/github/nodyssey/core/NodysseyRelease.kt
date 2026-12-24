package io.github.nodyssey.core

import io.github.nodyssey.data.update.AppUpdateRepository
import io.github.plaza.core.update.AppRelease
import io.github.plaza.core.update.AppUpdateState
import io.github.plaza.core.update.InstallOutcome
import io.github.plaza.core.update.ReleaseNote
import io.github.plaza.core.update.UpdateCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Release metadata for Nodyssey Duo.
 *
 * Upstream Air auto-updates (`weishiair/nodyssey`) are disabled by default so Duo never prompts to
 * install an upstream Air APK over itself. Point [REPOSITORY] and [UPDATES_BASE_URL] at your own
 * fork release channel and flip [AUTO_UPDATE_ENABLED] to enable in-app updates.
 */
object NodysseyRelease {
    const val AUTO_UPDATE_ENABLED = false
    const val REPOSITORY = "weishiair/nodyssey"
    const val ASSET_NAME_PREFIX = "nodyssey-duo-"
    const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
    const val UPDATES_BASE_URL = "https://weishiair.github.io/nodyssey/"
}

/** No-op update repository while [NodysseyRelease.AUTO_UPDATE_ENABLED] is false. */
object DisabledAppUpdateRepository : AppUpdateRepository {
    override val state: StateFlow<AppUpdateState> =
        MutableStateFlow(AppUpdateState(check = UpdateCheck.UpToDate)).asStateFlow()

    override val launchReminder: StateFlow<AppRelease?> =
        MutableStateFlow<AppRelease?>(null).asStateFlow()

    override fun check(force: Boolean) = Unit

    override fun checkOnLaunch() = Unit

    override fun acceptLaunchReminder() = Unit

    override fun postponeLaunchReminder() = Unit

    override fun download() = Unit

    override fun cancelDownload() = Unit

    override suspend fun releaseNotes(force: Boolean): List<ReleaseNote> = emptyList()

    override fun onInstallOutcome(outcome: InstallOutcome) = Unit
}
