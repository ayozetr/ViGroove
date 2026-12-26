package app.vigroove.android.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.vigroove.android.MainActivity
import app.vigroove.android.R
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.service.ACTION_CHECK_UPDATE
import app.vigroove.android.service.AppUpdater
import app.vigroove.android.service.ServiceNotifications
import app.vigroove.android.service.appVersion
import app.vigroove.android.ui.components.themed.CircularProgressIndicator
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.screens.Route
import app.vigroove.android.utils.bold
import app.vigroove.android.utils.center
import app.vigroove.android.utils.hasPermission
import app.vigroove.android.utils.pendingIntent
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.isAtLeastAndroid13
import app.vigroove.core.ui.utils.isCompositionLaunched
import app.vigroove.providers.github.AppUpdate
import app.vigroove.providers.github.Updater
import kotlin.time.Duration
import kotlin.time.toJavaDuration

private const val REPO_OWNER = "ayozetr"
private const val REPO_NAME = "ViGroove"

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private val permission = Manifest.permission.POST_NOTIFICATIONS

class VersionCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    companion object {
        private const val WORK_TAG = "version_check_worker"

        fun upsert(
            context: Context,
            period: Duration?,
            policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        ) = runCatching {
            val workManager = WorkManager.getInstance(context)

            if (period == null) {
                workManager.cancelAllWorkByTag(WORK_TAG)
                return@runCatching
            }

            val request = PeriodicWorkRequestBuilder<VersionCheckWorker>(period.toJavaDuration())
                .addTag(WORK_TAG)
                .setConstraints(
                    Constraints(
                        requiredNetworkType = NetworkType.CONNECTED,
                        requiresBatteryNotLow = true
                    )
                )
                .build()

            workManager.enqueueUniquePeriodicWork(
                /* uniqueWorkName = */
                WORK_TAG,
                /* existingPeriodicWorkPolicy = */
                policy,
                /* periodicWork = */
                request
            )

            Unit
        }.also { it.exceptionOrNull()?.printStackTrace() }
    }

    override suspend fun doWork(): Result = with(applicationContext) {
        if (isAtLeastAndroid13 && !hasPermission(permission)) return Result.success()

        val result = AppUpdater.updater.find().onFailure { it.printStackTrace() }

        // Un aviso por versión, no uno al día.
        result.getOrNull()?.takeIf { it.version != DataPreferences.lastNotifiedVersion }?.let { update ->
            DataPreferences.lastNotifiedVersion = update.version
            ServiceNotifications.version.sendNotification(applicationContext) {
                this
                    .setSmallIcon(R.drawable.download)
                    .setContentTitle(getString(R.string.new_version_available))
                    .setContentText(getString(R.string.format_update_version, update.version))
                    .setContentIntent(
                        pendingIntent(
                            Intent(applicationContext, MainActivity::class.java).setAction(ACTION_CHECK_UPDATE)
                        )
                    )
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
            }
        }

        return if (result.isSuccess) Result.success() else Result.retry()
    }
}

@Route
@Composable
fun About(checkForUpdate: Boolean = false) = SettingsCategoryScreen(
    title = stringResource(R.string.about),
    description = stringResource(
        R.string.format_version_credits,
        appVersion
    )
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    var hasPermission by remember(isCompositionLaunched()) {
        mutableStateOf(
            if (isAtLeastAndroid13) {
                context.applicationContext.hasPermission(permission)
            } else {
                true
            }
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { hasPermission = it }
    )

    SettingsGroup(title = stringResource(R.string.social)) {
        SettingsEntry(
            title = stringResource(R.string.github),
            text = stringResource(R.string.view_source),
            onClick = {
                uriHandler.openUri("https://github.com/$REPO_OWNER/$REPO_NAME")
            }
        )
    }

    SettingsGroup(title = stringResource(R.string.contact)) {
        SettingsEntry(
            title = stringResource(R.string.report_bug),
            text = stringResource(R.string.report_bug_description),
            onClick = {
                uriHandler.openUri(
                    @Suppress("MaximumLineLength")
                    "https://github.com/$REPO_OWNER/$REPO_NAME/issues/new?assignees=&labels=bug&template=bug_report.yaml"
                )
            }
        )

        SettingsEntry(
            title = stringResource(R.string.request_feature),
            text = stringResource(R.string.redirect_github),
            onClick = {
                uriHandler.openUri(
                    @Suppress("MaximumLineLength")
                    "https://github.com/$REPO_OWNER/$REPO_NAME/issues/new?assignees=&labels=enhancement&template=feature_request.md"
                )
            }
        )
    }

    var newVersionDialogOpened by rememberSaveable { mutableStateOf(checkForUpdate) }
    LaunchedEffect(Unit) {
        if (newVersionDialogOpened && AppUpdater.updater.state.value == Updater.State.Idle) AppUpdater.updater.check()
    }

    SettingsGroup(title = stringResource(R.string.version)) {
        SettingsEntry(
            title = stringResource(R.string.check_new_version),
            text = stringResource(R.string.current_version, appVersion),
            onClick = {
                newVersionDialogOpened = true
                AppUpdater.updater.check()
            }
        )

        EnumValueSelectorSettingsEntry(
            title = stringResource(R.string.version_check),
            selectedValue = DataPreferences.versionCheckPeriod,
            onValueSelect = onSelect@{
                DataPreferences.versionCheckPeriod = it
                if (isAtLeastAndroid13 && it.period != null && !hasPermission) {
                    launcher.launch(permission)
                }

                VersionCheckWorker.upsert(context.applicationContext, it.period)
            },
            valueText = { it.displayName() }
        )
    }

    if (newVersionDialogOpened) DefaultDialog(onDismiss = { newVersionDialogOpened = false }) {
        val state by AppUpdater.updater.state.collectAsState()

        UpdateContent(
            state = state,
            onOpenPage = { uriHandler.openUri(it.pageUrl) },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun UpdateContent(
    state: Updater.State,
    onOpenPage: (AppUpdate) -> Unit,
    modifier: Modifier = Modifier
) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
    val typography = LocalAppearance.current.typography

    @Composable
    fun Message(text: String) = BasicText(text = text, style = typography.xs.semiBold.center)

    @Composable
    fun Actions(update: AppUpdate) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.height(16.dp))
        if (AppUpdater.canInstall) {
            SecondaryTextButton(
                text = stringResource(R.string.install_update),
                onClick = { AppUpdater.updater.downloadAndInstall(update) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        SecondaryTextButton(
            text = stringResource(R.string.more_information),
            onClick = { onOpenPage(update) }
        )
    }

    when (state) {
        Updater.State.Idle, Updater.State.Checking -> CircularProgressIndicator()

        Updater.State.UpToDate -> Message(stringResource(R.string.up_to_date))

        Updater.State.CheckFailed -> Message(stringResource(R.string.error_github))

        is Updater.State.Available -> {
            Message(stringResource(R.string.new_version_available))
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(
                text = stringResource(R.string.format_update_version, state.update.version),
                style = typography.m.bold.center
            )
            Actions(state.update)
        }

        is Updater.State.Downloading ->
            Message(stringResource(R.string.format_downloading_update, "${state.percent}%"))

        is Updater.State.Installed -> Message(stringResource(R.string.confirm_update))

        is Updater.State.InstallFailed -> {
            Message(stringResource(R.string.update_failed))
            Actions(state.update)
        }
    }
}
