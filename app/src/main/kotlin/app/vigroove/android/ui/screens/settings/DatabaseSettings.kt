package app.vigroove.android.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.vigroove.android.Database
import app.vigroove.android.DatabaseDependency
import app.vigroove.android.R
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.query
import app.vigroove.android.service.PlayerService
import app.vigroove.android.sync.HistorySync
import app.vigroove.android.transaction
import app.vigroove.android.ui.screens.Route
import app.vigroove.android.utils.restoreDatabase
import app.vigroove.android.utils.toast
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

@Route
@Composable
fun DatabaseSettings() = with(DataPreferences) {
    val context = LocalContext.current

    val eventsCount by remember { Database.eventsCount().distinctUntilChanged() }
        .collectAsState(initial = 0)

    val blacklistLength by remember { Database.blacklistLength().distinctUntilChanged() }
        .collectAsState(initial = 0)

    fun toastError() = Handler(Looper.getMainLooper()).post { context.toast(R.string.error_message) }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(mimeType = "application/vnd.sqlite3")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        query {
            runCatching {
                Database.checkpoint()

                checkNotNull(context.applicationContext.contentResolver.openOutputStream(uri)).use { output ->
                    context.getDatabasePath(DatabaseDependency.NAME).inputStream().use { it.copyTo(output) }
                }
            }.onFailure {
                it.printStackTrace()
                toastError()
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        query {
            runCatching {
                checkNotNull(context.applicationContext.contentResolver.openInputStream(uri)).use {
                    context.applicationContext.restoreDatabase(it)
                }
            }.onSuccess {
                context.stopService(Intent(context, PlayerService::class.java))
                exitProcess(0)
            }.onFailure {
                it.printStackTrace()
                toastError()
            }
        }
    }

    // Sync de historial: export/merge fusionable (unión de Events, dedup por songId+timestamp). A diferencia
    // del restore de arriba —que sobrescribe la BD entera— esto solo añade lo que falta y no borra nada.
    val exportHistoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(mimeType = "application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        query {
            // runCatching: un fallo de IO (almacenamiento lleno, stream cerrado) no debe subir sin capturar
            // por el executor de queries y tumbar la app.
            runCatching {
                checkNotNull(context.applicationContext.contentResolver.openOutputStream(uri)).use { output ->
                    HistorySync.export(output)
                }
            }.onFailure {
                it.printStackTrace()
                toastError()
            }
        }
    }

    val mergeHistoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        query {
            val message = runCatching {
                context.applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                    HistorySync.merge(input)
                }
            }.getOrNull()?.let { result ->
                if (result.newEvents > 0)
                    context.getString(R.string.history_merge_done, result.newEvents)
                else context.getString(R.string.history_merge_up_to_date)
            } ?: context.getString(R.string.history_merge_failed)

            Handler(Looper.getMainLooper()).post { context.toast(message) }
        }
    }

    SettingsCategoryScreen(title = stringResource(R.string.database)) {
        SettingsGroup(title = stringResource(R.string.cleanup)) {
            SwitchSettingsEntry(
                title = stringResource(R.string.pause_playback_history),
                text = stringResource(R.string.pause_playback_history_description),
                isChecked = pauseHistory,
                onCheckedChange = { pauseHistory = !pauseHistory }
            )

            AnimatedVisibility(visible = pauseHistory) {
                SettingsDescription(
                    text = stringResource(R.string.pause_playback_history_warning),
                    important = true
                )
            }

            AnimatedVisibility(visible = !(pauseHistory && eventsCount == 0)) {
                SettingsEntry(
                    title = stringResource(R.string.reset_quick_picks),
                    text = if (eventsCount > 0) pluralStringResource(
                        R.plurals.format_reset_quick_picks_amount,
                        eventsCount,
                        eventsCount
                    )
                    else stringResource(R.string.quick_picks_empty),
                    onClick = { query(Database::clearEvents) },
                    isEnabled = eventsCount > 0
                )
            }

            SwitchSettingsEntry(
                title = stringResource(R.string.pause_playback_time),
                text = stringResource(
                    R.string.format_pause_playback_time_description,
                    topListLength
                ),
                isChecked = pausePlaytime,
                onCheckedChange = { pausePlaytime = !pausePlaytime }
            )

            SettingsEntry(
                title = stringResource(R.string.reset_blacklist),
                text = if (blacklistLength > 0) pluralStringResource(
                    R.plurals.format_reset_blacklist_description,
                    blacklistLength,
                    blacklistLength
                ) else stringResource(R.string.blacklist_empty),
                isEnabled = blacklistLength > 0,
                onClick = {
                    transaction {
                        Database.resetBlacklist()
                    }
                }
            )
        }
        SettingsGroup(
            title = stringResource(R.string.backup),
            description = stringResource(R.string.backup_description)
        ) {
            val errorMsg = stringResource(R.string.no_file_chooser_installed)

            SettingsEntry(
                title = stringResource(R.string.backup),
                text = stringResource(R.string.backup_action_description),
                onClick = {
                    val dateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault())

                    try {
                        backupLauncher.launch("ViGroove_backup_${dateFormat.format(Date())}.db")
                    } catch (_: ActivityNotFoundException) {
                        context.toast(errorMsg)
                    }
                }
            )
        }
        SettingsGroup(
            title = stringResource(R.string.restore),
            description = stringResource(R.string.restore_warning),
            important = true
        ) {
            val errorMsg = stringResource(R.string.no_file_chooser_installed)

            SettingsEntry(
                title = stringResource(R.string.restore),
                text = stringResource(R.string.restore_description),
                onClick = {
                    try {
                        restoreLauncher.launch(
                            arrayOf(
                                "application/vnd.sqlite3",
                                "application/x-sqlite3",
                                "application/octet-stream"
                            )
                        )
                    } catch (_: ActivityNotFoundException) {
                        context.toast(errorMsg)
                    }
                }
            )
        }
        SettingsGroup(
            title = stringResource(R.string.history_sync),
            description = stringResource(R.string.history_sync_description)
        ) {
            val errorMsg = stringResource(R.string.no_file_chooser_installed)

            SettingsEntry(
                title = stringResource(R.string.history_export),
                text = stringResource(R.string.history_export_description),
                onClick = {
                    val dateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault())

                    try {
                        exportHistoryLauncher.launch("ViGroove_history_${dateFormat.format(Date())}.json")
                    } catch (_: ActivityNotFoundException) {
                        context.toast(errorMsg)
                    }
                }
            )

            SettingsEntry(
                title = stringResource(R.string.history_merge),
                text = stringResource(R.string.history_merge_description),
                onClick = {
                    try {
                        mergeHistoryLauncher.launch(
                            arrayOf("application/json", "application/octet-stream")
                        )
                    } catch (_: ActivityNotFoundException) {
                        context.toast(errorMsg)
                    }
                }
            )
        }
    }
}
