package app.vigroove.android.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.PendingIntentCompat
import androidx.core.graphics.scale
import app.vigroove.android.MainActivity
import app.vigroove.android.R
import app.vigroove.android.utils.intent
import app.vigroove.core.ui.isAtLeastAndroid8

/** El widget de la pantalla de inicio: qué suena, y los botones. */
class PlayerWidget : AppWidgetProvider() {
    data class State(
        val title: String? = null,
        val artist: String? = null,
        val isPlaying: Boolean = false,
        val cover: Bitmap? = null
    )

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        manager.updateAppWidget(ids, views(context, shown))

    companion object {
        /** Lado de la portada. Lo que se manda a la pantalla de inicio tiene un tamaño máximo. */
        private const val COVER_SIZE = 256

        @Volatile private var shown = State()

        fun show(context: Context, state: State) {
            if (state == shown) return
            shown = state

            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, state))
        }

        /** Se ha cerrado el reproductor: queda la canción, lista para seguir. */
        fun onPlayerGone(context: Context) = show(context, shown.copy(isPlaying = false))

        private fun views(context: Context, state: State) =
            RemoteViews(context.packageName, R.layout.widget_player).apply {
                val buttons = if (state.title == null) View.GONE else View.VISIBLE

                setTextViewText(R.id.title, state.title ?: context.applicationInfo.loadLabel(context.packageManager))
                setTextViewText(R.id.artist, state.artist)
                setViewVisibility(R.id.artist, if (state.artist.isNullOrBlank()) View.GONE else View.VISIBLE)
                if (state.cover == null) setImageViewResource(R.id.cover, R.mipmap.ic_launcher)
                else setImageViewBitmap(R.id.cover, state.cover.scale(COVER_SIZE, COVER_SIZE))

                setImageViewResource(R.id.play_pause, if (state.isPlaying) R.drawable.pause else R.drawable.play)
                setContentDescription(
                    R.id.play_pause,
                    context.getString(if (state.isPlaying) R.string.pause else R.string.play)
                )
                setViewVisibility(R.id.previous, buttons)
                setViewVisibility(R.id.next, buttons)

                setOnClickPendingIntent(R.id.previous, context.mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                setOnClickPendingIntent(R.id.play_pause, context.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                setOnClickPendingIntent(R.id.next, context.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT))
                setOnClickPendingIntent(
                    android.R.id.background,
                    PendingIntentCompat.getActivity(context, 0, Intent(context, MainActivity::class.java), 0, false)
                )
            }

        /** Como la tecla de unos cascos: funciona también con la app cerrada. */
        private fun Context.mediaKey(key: Int): PendingIntent? {
            val press = intent<PlayerService>()
                .setAction(Intent.ACTION_MEDIA_BUTTON)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, key))
            val flags = PendingIntent.FLAG_UPDATE_CURRENT

            return if (isAtLeastAndroid8) PendingIntentCompat.getForegroundService(this, key, press, flags, false)
            else PendingIntentCompat.getService(this, key, press, flags, false)
        }
    }
}
