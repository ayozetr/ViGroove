package app.vigroove.android.service

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.vigroove.android.MainActivity
import app.vigroove.android.R

const val ACTION_SEARCH_MUSIC = "app.vigroove.android.action.SEARCH_MUSIC"
const val ACTION_PLAY_FAVORITES = "app.vigroove.android.action.PLAY_FAVORITES"
const val ACTION_SHUFFLE = "app.vigroove.android.action.SHUFFLE"

/** Abre la pantalla de la versión y busca una nueva. */
const val ACTION_CHECK_UPDATE = "app.vigroove.android.action.CHECK_UPDATE"

/**
 * Los accesos que salen al mantener pulsado el icono.
 *
 * Desde código y no en un XML: ahí hay que escribir el id de la aplicación, que cambia en las versiones de
 * depuración. De paso, se retraducen al cambiar el idioma del móvil.
 */
fun Context.publishShortcuts() {
    fun shortcut(action: String, @StringRes label: Int, @DrawableRes icon: Int) = ShortcutInfoCompat
        .Builder(this, action)
        .setShortLabel(getString(label))
        .setIcon(IconCompat.createWithResource(this, icon))
        .setIntent(Intent(this, MainActivity::class.java).setAction(action))
        .build()

    ShortcutManagerCompat.setDynamicShortcuts(
        this,
        listOf(
            shortcut(ACTION_SEARCH_MUSIC, R.string.search, R.drawable.shortcut_search),
            shortcut(ACTION_PLAY_FAVORITES, R.string.favorites, R.drawable.shortcut_favorites),
            shortcut(ACTION_SHUFFLE, R.string.shuffle, R.drawable.shortcut_shuffle)
        )
    )
}
