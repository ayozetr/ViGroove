package app.vigroove.android.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.vigroove.android.utils.openInBrowser
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.check_new_version
import app.vigroove.composeapp.generated.resources.checking
import app.vigroove.composeapp.generated.resources.current_version
import app.vigroove.composeapp.generated.resources.error_github
import app.vigroove.composeapp.generated.resources.format_downloading_update
import app.vigroove.composeapp.generated.resources.format_update_version
import app.vigroove.composeapp.generated.resources.install_update
import app.vigroove.composeapp.generated.resources.more_information
import app.vigroove.composeapp.generated.resources.new_version_available
import app.vigroove.composeapp.generated.resources.redirect_github
import app.vigroove.composeapp.generated.resources.restart_to_update
import app.vigroove.composeapp.generated.resources.up_to_date
import app.vigroove.composeapp.generated.resources.update_failed
import app.vigroove.composeapp.generated.resources.version
import app.vigroove.desktop.AppUpdater
import app.vigroove.desktop.appVersion
import app.vigroove.providers.github.AppUpdate
import app.vigroove.providers.github.Updater
import org.jetbrains.compose.resources.stringResource

/** Ajustes → About → Versión: buscar una versión nueva e instalarla sin salir de la app. */
@Composable
fun AppVersionGroup() {
    val state by AppUpdater.updater.state.collectAsState()
    val current = stringResource(Res.string.current_version, appVersion)

    SettingsGroup(title = stringResource(Res.string.version)) {
        when (val state = state) {
            is Updater.State.Available -> UpdateEntries(
                update = state.update,
                text = stringResource(Res.string.format_update_version, state.update.version)
            )

            is Updater.State.InstallFailed -> UpdateEntries(
                update = state.update,
                text = stringResource(Res.string.update_failed)
            )

            is Updater.State.Downloading -> SettingsEntry(
                title = stringResource(Res.string.format_downloading_update, "${state.percent}%"),
                text = stringResource(Res.string.format_update_version, state.update.version),
                isEnabled = false,
                onClick = { }
            )

            is Updater.State.Installed -> SettingsEntry(
                title = stringResource(Res.string.restart_to_update),
                text = stringResource(Res.string.format_update_version, state.update.version),
                onClick = AppUpdater::restart
            )

            Updater.State.Idle, Updater.State.Checking, Updater.State.UpToDate, Updater.State.CheckFailed ->
                SettingsEntry(
                    title = stringResource(
                        if (state is Updater.State.Checking) Res.string.checking else Res.string.check_new_version
                    ),
                    text = when (state) {
                        Updater.State.UpToDate -> stringResource(Res.string.up_to_date)
                        Updater.State.CheckFailed -> stringResource(Res.string.error_github)
                        else -> current
                    },
                    isEnabled = state !is Updater.State.Checking,
                    onClick = AppUpdater.updater::check
                )
        }
    }
}

@Composable
private fun UpdateEntries(update: AppUpdate, text: String) {
    if (AppUpdater.canInstall) SettingsEntry(
        title = stringResource(Res.string.install_update),
        text = text,
        onClick = { AppUpdater.updater.downloadAndInstall(update) }
    )

    SettingsEntry(
        title = stringResource(
            if (AppUpdater.canInstall) Res.string.more_information else Res.string.new_version_available
        ),
        text = if (AppUpdater.canInstall) stringResource(Res.string.redirect_github) else text,
        onClick = { openInBrowser(update.pageUrl) }
    )
}
