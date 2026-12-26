package app.vigroove.android.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.work.ExistingPeriodicWorkPolicy
import app.vigroove.android.BuildConfig
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.ui.screens.settings.VersionCheckWorker
import app.vigroove.core.data.utils.version
import app.vigroove.providers.github.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "AppUpdater"

/** La versión instalada, sin el sufijo del tipo de compilación. */
val appVersion = BuildConfig.VERSION_NAME.substringBeforeLast("-")

/**
 * Actualiza la app con el APK de las releases de GitHub.
 *
 * Quien instala es Android: comprueba que el APK nuevo va firmado con la misma clave y le pide permiso al
 * usuario. La respuesta llega a [UpdateReceiver].
 */
@Suppress("InjectDispatcher")
object AppUpdater {
    private lateinit var context: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Solo la versión publicada: las de depuración y nightly tienen otro id, y se instalarían al lado. */
    @Suppress("KotlinConstantConditions")
    val canInstall = BuildConfig.BUILD_TYPE == "release"

    val updater = Updater(
        scope = scope,
        isNewer = { it.version > appVersion.version },
        matches = { it.endsWith(".apk") },
        destination = { File(context.cacheDir, "update.apk") },
        install = ::install
    )

    fun init(context: Context) {
        this.context = context.applicationContext

        scope.launch {
            runCatching { this@AppUpdater.context.publishShortcuts() }
                .onFailure { Log.w(TAG, "Couldn't publish the shortcuts", it) }

            if (canInstall) VersionCheckWorker.upsert(
                context = this@AppUpdater.context,
                period = DataPreferences.versionCheckPeriod.period,
                policy = ExistingPeriodicWorkPolicy.KEEP
            )
        }
    }

    private suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())

        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("ViGroove", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(statusIntent(sessionId).intentSender)
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        } finally {
            apk.delete()
        }
        Unit
    }

    // Mutable a propósito: Android escribe en él el resultado. Va a un receptor propio y sin exportar.
    private fun statusIntent(sessionId: Int) = PendingIntent.getBroadcast(
        context,
        sessionId,
        Intent(context, UpdateReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
    )
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        ) {
            PackageInstaller.STATUS_SUCCESS -> Unit

            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                runCatching {
                    context.startActivity(checkNotNull(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    Log.w(TAG, "Couldn't ask for confirmation", it)
                    AppUpdater.updater.onInstallRejected(cancelled = false)
                }
            }

            else -> {
                Log.w(TAG, "Not installed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                AppUpdater.updater.onInstallRejected(cancelled = status == PackageInstaller.STATUS_FAILURE_ABORTED)
            }
        }
    }
}
