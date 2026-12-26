package app.vigroove.android.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.utils.openInBrowser
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.about
import app.vigroove.composeapp.generated.resources.appearance
import app.vigroove.composeapp.generated.resources.backup
import app.vigroove.composeapp.generated.resources.backup_action_description
import app.vigroove.composeapp.generated.resources.backup_description
import app.vigroove.composeapp.generated.resources.blacklist_empty
import app.vigroove.composeapp.generated.resources.built_in_playlists
import app.vigroove.composeapp.generated.resources.cache
import app.vigroove.composeapp.generated.resources.cache_description
import app.vigroove.composeapp.generated.resources.check_new_version
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.cleanup
import app.vigroove.composeapp.generated.resources.clear_cache
import app.vigroove.composeapp.generated.resources.clear_cache_description
import app.vigroove.composeapp.generated.resources.clear_search_history
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.color_mode
import app.vigroove.composeapp.generated.resources.color_palette
import app.vigroove.composeapp.generated.resources.color_source
import app.vigroove.composeapp.generated.resources.colors
import app.vigroove.composeapp.generated.resources.contact
import app.vigroove.composeapp.generated.resources.covers_and_lyrics
import app.vigroove.composeapp.generated.resources.covers_on_disk
import app.vigroove.composeapp.generated.resources.current_version
import app.vigroove.composeapp.generated.resources.darkness
import app.vigroove.composeapp.generated.resources.database
import app.vigroove.composeapp.generated.resources.discord
import app.vigroove.composeapp.generated.resources.discord_rich_presence
import app.vigroove.composeapp.generated.resources.discord_rich_presence_description
import app.vigroove.composeapp.generated.resources.empty_history
import app.vigroove.composeapp.generated.resources.equalizer
import app.vigroove.composeapp.generated.resources.equalizer_description
import app.vigroove.composeapp.generated.resources.error_message
import app.vigroove.composeapp.generated.resources.fade_between_tracks
import app.vigroove.composeapp.generated.resources.fade_off
import app.vigroove.composeapp.generated.resources.fetch_live_covers
import app.vigroove.composeapp.generated.resources.fetch_live_covers_description
import app.vigroove.composeapp.generated.resources.fetch_local_covers
import app.vigroove.composeapp.generated.resources.fetch_local_covers_description
import app.vigroove.composeapp.generated.resources.font
import app.vigroove.composeapp.generated.resources.format_clear_search_history_amount
import app.vigroove.composeapp.generated.resources.format_pause_playback_time_description
import app.vigroove.composeapp.generated.resources.format_reset_blacklist_description
import app.vigroove.composeapp.generated.resources.format_reset_quick_picks_amount
import app.vigroove.composeapp.generated.resources.format_restore_failed
import app.vigroove.composeapp.generated.resources.format_restore_not_a_file
import app.vigroove.composeapp.generated.resources.format_restore_not_sqlite
import app.vigroove.composeapp.generated.resources.format_restore_too_small
import app.vigroove.composeapp.generated.resources.format_restore_wrong_version
import app.vigroove.composeapp.generated.resources.format_version_credits
import app.vigroove.composeapp.generated.resources.github
import app.vigroove.composeapp.generated.resources.hide_explicit
import app.vigroove.composeapp.generated.resources.hide_explicit_description
import app.vigroove.composeapp.generated.resources.information
import app.vigroove.composeapp.generated.resources.interface_size
import app.vigroove.composeapp.generated.resources.library_untouched
import app.vigroove.composeapp.generated.resources.loudness_normalization
import app.vigroove.composeapp.generated.resources.loudness_normalization_description
import app.vigroove.composeapp.generated.resources.nothing_was_restored
import app.vigroove.composeapp.generated.resources.other
import app.vigroove.composeapp.generated.resources.pause_playback_history
import app.vigroove.composeapp.generated.resources.pause_playback_history_description
import app.vigroove.composeapp.generated.resources.pause_playback_time
import app.vigroove.composeapp.generated.resources.pause_search_history
import app.vigroove.composeapp.generated.resources.pause_search_history_description
import app.vigroove.composeapp.generated.resources.play
import app.vigroove.composeapp.generated.resources.player
import app.vigroove.composeapp.generated.resources.player_layout
import app.vigroove.composeapp.generated.resources.preamp
import app.vigroove.composeapp.generated.resources.preset
import app.vigroove.composeapp.generated.resources.preset_custom
import app.vigroove.composeapp.generated.resources.preset_default
import app.vigroove.composeapp.generated.resources.previous_button_while_collapsed
import app.vigroove.composeapp.generated.resources.previous_button_while_collapsed_description
import app.vigroove.composeapp.generated.resources.redirect_github
import app.vigroove.composeapp.generated.resources.report_bug
import app.vigroove.composeapp.generated.resources.report_bug_description
import app.vigroove.composeapp.generated.resources.request_feature
import app.vigroove.composeapp.generated.resources.reset
import app.vigroove.composeapp.generated.resources.reset_blacklist
import app.vigroove.composeapp.generated.resources.reset_equalizer_description
import app.vigroove.composeapp.generated.resources.reset_quick_picks
import app.vigroove.composeapp.generated.resources.restore
import app.vigroove.composeapp.generated.resources.restore_description
import app.vigroove.composeapp.generated.resources.restore_warning
import app.vigroove.composeapp.generated.resources.search_history
import app.vigroove.composeapp.generated.resources.seek_bar_style
import app.vigroove.composeapp.generated.resources.server
import app.vigroove.composeapp.generated.resources.shapes
import app.vigroove.composeapp.generated.resources.show_like_button
import app.vigroove.composeapp.generated.resources.show_like_button_description
import app.vigroove.composeapp.generated.resources.skip_on_error
import app.vigroove.composeapp.generated.resources.skip_on_error_description
import app.vigroove.composeapp.generated.resources.social
import app.vigroove.composeapp.generated.resources.songs
import app.vigroove.composeapp.generated.resources.sponsor_block
import app.vigroove.composeapp.generated.resources.sponsor_block_description
import app.vigroove.composeapp.generated.resources.text
import app.vigroove.composeapp.generated.resources.thumbnail_roundness
import app.vigroove.composeapp.generated.resources.top_list_length
import app.vigroove.composeapp.generated.resources.top_list_length_description
import app.vigroove.composeapp.generated.resources.ui_scale
import app.vigroove.composeapp.generated.resources.ui_scale_description
import app.vigroove.composeapp.generated.resources.use_system_font
import app.vigroove.composeapp.generated.resources.use_system_font_description
import app.vigroove.composeapp.generated.resources.version
import app.vigroove.composeapp.generated.resources.view_source
import app.vigroove.composeapp.generated.resources.volume
import app.vigroove.composeapp.generated.resources.wavy_seek_bar_description
import app.vigroove.core.database.DATABASE_VERSION
import app.vigroove.core.database.databaseFile
import app.vigroove.core.ui.BuiltInFontFamily
import app.vigroove.core.ui.ColorMode
import app.vigroove.core.ui.ColorSource
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.googleFontsAvailable
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.AppearancePreferences
import app.vigroove.desktop.data.CacheManager
import app.vigroove.desktop.data.DataPreferences
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.DiscordPreferences
import app.vigroove.desktop.data.LibraryPreferences
import app.vigroove.desktop.data.PlayerPreferences
import app.vigroove.desktop.data.RadioPreferences
import app.vigroove.desktop.data.UI_SCALE_RANGE
import app.vigroove.player.AudioEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.DataInputStream
import java.io.File
import java.net.URI
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.system.exitProcess

private const val REPO = "ayozetr/ViGroove"
// Debe coincidir con `packageVersion` de `composeApp/build.gradle.kts`, que es la fuente: es la versión
// con la que se firma el instalador y la que decide si una instalación posterior es una ACTUALIZACIÓN.
private const val VERSION_NAME = "1.0.0"

// SIN pestaña "Sync": la sincronización con Piped no está portada, y su pantalla era un
// `SettingsCategoryScreen(...) {}` — o sea, entrabas y encontrabas un título y NADA. Un callejón sin
// salida es peor que no ofrecer la opción. Cuando haya sync, se vuelve a añadir aquí y en el `when`.
private val SETTINGS_TABS = listOf(
    HomeTab(Res.string.appearance, Res.drawable.color_palette),
    HomeTab(Res.string.player, Res.drawable.play),
    HomeTab(Res.string.cache, Res.drawable.server),
    HomeTab(Res.string.database, Res.drawable.server),
    HomeTab(Res.string.other, Res.drawable.shapes),
    HomeTab(Res.string.about, Res.drawable.information)
)

@Composable
fun SettingsScreenDesktop(onBack: () -> Unit) {
    val (colorPalette) = LocalAppearance.current
    var tabIndex by remember { mutableStateOf(0) }

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onBack,
            tabIndex = tabIndex,
            onTabIndexChange = { tabIndex = it },
            tabs = SETTINGS_TABS
        )

        Box(modifier = Modifier.fillMaxSize()) {
            // Los índices siguen a SETTINGS_TABS: si se toca una lista, se toca la otra.
            when (tabIndex) {
                0 -> AppearanceSettingsSection()
                1 -> PlayerSettingsSection()
                2 -> CacheSettingsSection()
                3 -> DatabaseSettingsSection()
                4 -> OtherSettingsSection()
                5 -> AboutSettingsSection()
            }
        }
    }
}

/* ------------------------------- Appearance ------------------------------- */

@Composable
private fun AppearanceSettingsSection() = with(AppearancePreferences) {
    val (colorPalette) = LocalAppearance.current
    val isDark = isSystemInDarkTheme()

    SettingsCategoryScreen(title = stringResource(Res.string.appearance)) {
        SettingsGroup(title = stringResource(Res.string.colors)) {
            EnumValueSelectorSettingsEntry(
                title = stringResource(Res.string.color_source),
                selectedValue = colorSource,
                onValueSelect = { colorSource = it },
                // SIN `MaterialYou`: ese acento sale del sistema Android y aquí no hay de dónde. `App.kt`
                // pasa `materialAccentColor = null`, así que `ColorPalette` caía al acento por defecto —
                // o sea, la opción se ofrecía y daba exactamente lo mismo que `Default`.
                values = ColorSource.entries.filter { it != ColorSource.MaterialYou },
                valueText = { it.nameLocalized }
            )
            EnumValueSelectorSettingsEntry(
                title = stringResource(Res.string.color_mode),
                selectedValue = colorMode,
                onValueSelect = { colorMode = it },
                valueText = { it.nameLocalized }
            )
            AnimatedVisibility(
                visible = colorMode == ColorMode.Dark || (colorMode == ColorMode.System && isDark)
            ) {
                EnumValueSelectorSettingsEntry(
                    title = stringResource(Res.string.darkness),
                    selectedValue = darkness,
                    onValueSelect = { darkness = it },
                    valueText = { it.nameLocalized }
                )
            }
        }

        SettingsGroup(title = stringResource(Res.string.interface_size)) {
            // El escritorio NO hereda el escalado del sistema (ver `AppearancePreferences.uiScale`), así
            // que en un panel 4K la ventana se dibuja al 100% y todo sale minúsculo. Esto es la salida.
            //
            // Se aplica al SOLTAR: cambiar la densidad a media pulsación cancela el arrastre en curso.
            var pendingScale by remember(uiScale) { mutableFloatStateOf(uiScale) }
            SliderSettingsEntry(
                title = stringResource(Res.string.ui_scale),
                value = pendingScale,
                valueRange = UI_SCALE_RANGE,
                valueText = "${(pendingScale * 100).roundToInt()}%",
                // A pasos de 5%: el slider da valores continuos y un 113% no lo quiere nadie.
                onValueChange = { pendingScale = (it * 20).roundToInt() / 20f },
                onValueChangeFinished = { uiScale = pendingScale }
            )
            SettingsDescription(text = stringResource(Res.string.ui_scale_description))
        }

        SettingsGroup(title = stringResource(Res.string.shapes)) {
            EnumValueSelectorSettingsEntry(
                title = stringResource(Res.string.thumbnail_roundness),
                selectedValue = thumbnailRoundness,
                onValueSelect = { thumbnailRoundness = it },
                trailingContent = {
                    Spacer(
                        modifier = Modifier
                            .border(
                                width = 1.dp,
                                color = colorPalette.accent,
                                shape = thumbnailRoundness.shape
                            )
                            .background(
                                color = colorPalette.background1,
                                shape = thumbnailRoundness.shape
                            )
                            .size(36.dp)
                    )
                },
                valueText = { it.nameLocalized }
            )
        }

        SettingsGroup(title = stringResource(Res.string.text)) {
            // El selector de fuente SOLO donde hay fuentes que elegir.
            //
            // Antes se listaba el enum entero —Poppins, Roboto, Montserrat, Nunito, Rubik, System— y en
            // escritorio **cuatro de las seis eran mentira**: las de Google Fonts se descargan, y sin eso
            // `fontFamilyOf` (Platform.desktop.kt) devuelve Poppins para todas menos System. Elegías Rubik
            // y seguías viendo Poppins.
            //
            // Esta rama no es invento: es **la del propio original**, que ya distingue con
            // `googleFontsAvailable()` entre selector y switch. En escritorio devuelve `false` y el port
            // simplemente nunca la llamaba.
            if (googleFontsAvailable()) EnumValueSelectorSettingsEntry(
                title = stringResource(Res.string.font),
                selectedValue = fontFamily,
                onValueSelect = { fontFamily = it },
                valueText = {
                    if (it == BuiltInFontFamily.System) stringResource(Res.string.use_system_font)
                    else it.name
                }
            ) else SwitchSettingsEntry(
                title = stringResource(Res.string.use_system_font),
                text = stringResource(Res.string.use_system_font_description),
                isChecked = fontFamily == BuiltInFontFamily.System,
                onCheckedChange = {
                    fontFamily = if (it) BuiltInFontFamily.System else BuiltInFontFamily.Poppins
                }
            )

            // `applyFontPadding` NO se ofrece en escritorio: `includeFontPadding` es una rareza del
            // renderizado de texto de Android y aquí no existe — `platformTextStyleFor` devuelve `null` y
            // tira el parámetro. El switch se veía, se guardaba… y no cambiaba un píxel.
        }

        SettingsGroup(title = stringResource(Res.string.songs)) {
            SwitchSettingsEntry(
                title = stringResource(Res.string.hide_explicit),
                text = stringResource(Res.string.hide_explicit_description),
                isChecked = hideExplicit,
                onCheckedChange = { hideExplicit = it }
            )
            LocalCoversSwitch()
            LiveCoversSwitch()
        }
    }
}

/** Buscar portada online para los ficheros locales que NO traen carátula propia. */
@Composable
private fun LocalCoversSwitch() = SwitchSettingsEntry(
    title = stringResource(Res.string.fetch_local_covers),
    text = stringResource(Res.string.fetch_local_covers_description),
    isChecked = LibraryPreferences.fetchLocalCovers,
    onCheckedChange = { LibraryPreferences.fetchLocalCovers = it }
)

/**
 * Buscar la portada del tema que suena en una RADIO.
 *
 * Apagable por lo mismo que su vecino de arriba: pedirla implica contarle a Deezer lo que estás
 * escuchando, y aquí además en cada cambio de canción. Con esto apagado se sigue viendo el título —eso
 * sale del propio stream, no de terceros—; lo único que se pierde es la carátula.
 */
@Composable
private fun LiveCoversSwitch() = SwitchSettingsEntry(
    title = stringResource(Res.string.fetch_live_covers),
    text = stringResource(Res.string.fetch_live_covers_description),
    isChecked = RadioPreferences.fetchLiveCovers,
    onCheckedChange = { RadioPreferences.fetchLiveCovers = it }
)

/* --------------------------------- Player --------------------------------- */

@Composable
private fun PlayerSettingsSection() {
    SettingsCategoryScreen(title = stringResource(Res.string.player)) {
        SettingsGroup(title = stringResource(Res.string.player)) {
            with(PlayerPreferences) {
                // Los dos layouts son del original. Va aquí, y no en Apariencia como el original, porque el
                // port ya agrupa en Player sus vecinos (onda del seek, botón anterior).
                EnumValueSelectorSettingsEntry(
                    title = stringResource(Res.string.player_layout),
                    selectedValue = playerLayout,
                    onValueSelect = { playerLayout = it },
                    valueText = { it.nameLocalized }
                )
                AnimatedVisibility(visible = playerLayout == PlayerPreferences.PlayerLayout.New) {
                    SwitchSettingsEntry(
                        title = stringResource(Res.string.show_like_button),
                        text = stringResource(Res.string.show_like_button_description),
                        isChecked = showLike,
                        onCheckedChange = { showLike = it }
                    )
                }
                SwitchSettingsEntry(
                    // Estaban al revés: título "Wavy" y descripción "Seek bar style" — o sea, un switch
                    // llamado como un valor y descrito con un título que no describe nada.
                    title = stringResource(Res.string.seek_bar_style),
                    text = stringResource(Res.string.wavy_seek_bar_description),
                    isChecked = wavySeekBar,
                    onCheckedChange = { wavySeekBar = it }
                )
                SwitchSettingsEntry(
                    title = stringResource(Res.string.previous_button_while_collapsed),
                    text = stringResource(Res.string.previous_button_while_collapsed_description),
                    isChecked = showPreviousButtonInMiniPlayer,
                    onCheckedChange = { showPreviousButtonInMiniPlayer = it }
                )
                SliderSettingsEntry(
                    title = stringResource(Res.string.fade_between_tracks),
                    value = fadeSeconds,
                    valueRange = 0f..12f,
                    valueText = if (fadeSeconds <= 0f) stringResource(Res.string.fade_off)
                    else "${fadeSeconds.roundToInt()} s",
                    onValueChange = { fadeSeconds = it.roundToInt().toFloat() }
                )
                SwitchSettingsEntry(
                    title = stringResource(Res.string.skip_on_error),
                    text = stringResource(Res.string.skip_on_error_description),
                    isChecked = skipOnError,
                    onCheckedChange = { skipOnError = it }
                )
                SwitchSettingsEntry(
                    title = stringResource(Res.string.sponsor_block),
                    text = stringResource(Res.string.sponsor_block_description),
                    isChecked = sponsorBlock,
                    onCheckedChange = { sponsorBlock = it }
                )
            }
            NormalizationSwitch()
        }
        EqualizerSettingsGroup()
        DiscordSettingsGroup()
    }
}

/** Normalización dinámica de volumen (filtro `normvol` de libVLC): mantiene los temas al mismo nivel. */
@Composable
private fun NormalizationSwitch() {
    val normalize by AudioEffects.normalize.collectAsState()
    SwitchSettingsEntry(
        title = stringResource(Res.string.loudness_normalization),
        text = stringResource(Res.string.loudness_normalization_description),
        isChecked = normalize,
        onCheckedChange = { AudioEffects.setNormalize(it) }
    )
}

/** Discord Rich Presence: toggle de activación (el Client ID de la app "ViGroove" es fijo). Propio de escritorio. */
@Composable
private fun DiscordSettingsGroup() {
    SettingsGroup(title = stringResource(Res.string.discord)) {
        SwitchSettingsEntry(
            title = stringResource(Res.string.discord_rich_presence),
            text = stringResource(Res.string.discord_rich_presence_description),
            isChecked = DiscordPreferences.enabled,
            onCheckedChange = { DiscordPreferences.enabled = it }
        )
    }
}

/**
 * Ecualizador + volumen (libVLC). Volumen siempre disponible; al activar el ecualizador se muestran
 * el selector de preset, el preamp y una banda por cada frecuencia de libVLC. Propio de escritorio.
 */
@Composable
private fun EqualizerSettingsGroup() {
    val volume by AudioEffects.volume.collectAsState()
    val enabled by AudioEffects.enabled.collectAsState()
    val preamp by AudioEffects.preamp.collectAsState()
    val bands by AudioEffects.bands.collectAsState()
    val selectedPreset by AudioEffects.selectedPreset.collectAsState()
    val frequencies = remember { AudioEffects.bandFrequencies }
    val presets = remember { AudioEffects.presetNames }

    SettingsGroup(title = stringResource(Res.string.equalizer)) {
        SliderSettingsEntry(
            title = stringResource(Res.string.volume),
            value = volume.toFloat(),
            valueRange = 0f..100f,
            valueText = "$volume%",
            onValueChange = { AudioEffects.setVolume(it.roundToInt()) }
        )

        SwitchSettingsEntry(
            title = stringResource(Res.string.equalizer),
            text = stringResource(Res.string.equalizer_description),
            isChecked = enabled,
            onCheckedChange = { AudioEffects.setEnabled(it) }
        )

        if (enabled) {
            if (presets.isNotEmpty()) ValueSelectorSettingsEntry(
                title = stringResource(Res.string.preset),
                selectedValue = selectedPreset,
                values = presets,
                onValueSelect = { AudioEffects.applyPreset(it) },
                // Solo se traduce la ETIQUETA de los dos centinelas; el valor guardado sigue siendo el
                // crudo. Los demás son nombres de preset de libVLC ("Rock", "Jazz"…) y se muestran tal
                // cual: vienen de la librería, no son nuestros.
                valueText = {
                    when (it) {
                        AudioEffects.PRESET_DEFAULT -> stringResource(Res.string.preset_default)
                        AudioEffects.PRESET_CUSTOM -> stringResource(Res.string.preset_custom)
                        else -> it
                    }
                }
            )

            EqualizerBandsRow(preamp = preamp, bands = bands, frequencies = frequencies)

            SettingsEntry(
                title = stringResource(Res.string.reset),
                // Aquí iba `equalizer_description`, copiada del switch de arriba: describía el ecualizador
                // en vez de decir qué hace el botón.
                text = stringResource(Res.string.reset_equalizer_description),
                onClick = { AudioEffects.reset() }
            )
        }
    }
}

/** Entrada de ajustes con un slider (título + valor a la derecha + slider). */
@Composable
private fun SliderSettingsEntry(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val (colorPalette, typography) = LocalAppearance.current
    Column(modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BasicText(text = title, style = typography.xs.semiBold)
            BasicText(text = valueText, style = typography.xs.secondary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colorPalette.accent,
                activeTrackColor = colorPalette.accent,
                inactiveTrackColor = colorPalette.background2
            ),
            modifier = Modifier.fillMaxWidth().height(28.dp)
        )
    }
}

private fun formatFrequency(hz: Float): String {
    val i = hz.roundToInt()
    return if (i >= 1000) "${i / 1000} kHz" else "$i Hz"
}

/** Fila de barras verticales del ecualizador (preamp + una por frecuencia), estilo mezclador. */
@Composable
private fun EqualizerBandsRow(preamp: Float, bands: List<Float>, frequencies: List<Float>) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VerticalBand(label = "Pre", value = preamp) { AudioEffects.setPreamp(it) }
        frequencies.forEachIndexed { i, freq ->
            VerticalBand(label = formatFrequency(freq), value = bands.getOrElse(i) { 0f }) {
                AudioEffects.setBand(i, it)
            }
        }
    }
}

/** Una barra vertical (-20..+20 dB): valor arriba, slider vertical, etiqueta de frecuencia abajo. */
@Composable
private fun VerticalBand(label: String, value: Float, onChange: (Float) -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BasicText(text = "${value.roundToInt()}", style = typography.xxs.secondary)
        BoxWithConstraints(
            modifier = Modifier.width(28.dp).height(120.dp)
                .pointerInput(Unit) {
                    detectTapGestures { o -> onChange(yToDb(o.y, size.height)) }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { c, _ -> onChange(yToDb(c.position.y, size.height)) }
                }
        ) {
            val h = maxHeight
            val frac = ((value + 20f) / 40f).coerceIn(0f, 1f)
            Box(
                Modifier.align(Alignment.Center).width(4.dp).fillMaxHeight()
                    .clip(2.dp.roundedShape).background(colorPalette.background2)
            )
            Box(
                Modifier.align(Alignment.BottomCenter).width(4.dp).fillMaxHeight(frac)
                    .clip(2.dp.roundedShape).background(colorPalette.accent)
            )
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = (h - 12.dp) * (1f - frac))
                    .size(12.dp).clip(CircleShape).background(colorPalette.accent)
            )
        }
        BasicText(text = label, style = typography.xxs.secondary, maxLines = 1)
    }
}

/** Convierte la coordenada Y del gesto (0 arriba) en dB (-20..+20). */
private fun yToDb(y: Float, height: Int): Float =
    ((1f - (y / height).coerceIn(0f, 1f)) * 40f - 20f)

/* --------------------------------- Cache ---------------------------------- */

@Composable
private fun CacheSettingsSection() {
    val scope = rememberCoroutineScope()
    var sizeBytes by remember { mutableStateOf(-1L) }
    fun refresh() { scope.launch { sizeBytes = withContext(Dispatchers.IO) { CacheManager.sizeBytes() } } }
    LaunchedEffect(Unit) { refresh() }

    SettingsCategoryScreen(
        title = stringResource(Res.string.cache),
        description = stringResource(Res.string.cache_description)
    ) {
        // El grupo se titulaba `image_cache` ("Image cache") pero el botón de abajo llama a
        // `CacheManager.clear()`, que además vacía la tabla `Lyrics`. Y el tamaño de al lado mide SOLO las
        // portadas. O sea: se anunciaba una cosa, se medía esa cosa, y se borraba esa cosa MÁS otra.
        // Ahora el título abarca lo que de verdad hay debajo.
        SettingsGroup(title = stringResource(Res.string.covers_and_lyrics)) {
            SettingsEntry(
                title = stringResource(Res.string.covers_on_disk),
                // SIN `onClick`: era una entrada clicable idéntica a "Clear cache" cuya única acción era
                // refrescar el número. Nada lo insinuaba, y estaba pegada a un botón destructivo.
                // Se refresca sola al entrar y después de borrar, que es cuando cambia.
                text = if (sizeBytes < 0) "…" else formatBytes(sizeBytes)
            )
            SettingsEntry(
                title = stringResource(Res.string.clear_cache),
                // En IO, no en el hilo de UI: esto borra hasta 512 MB de ficheros uno a uno y congelaba la
                // ventana entera mientras tanto (el tamaño de al lado ya se medía fuera del hilo de UI).
                // El refresco espera a que termine el borrado, si no enseñaría el tamaño de antes.
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { CacheManager.clear() }
                        refresh()
                    }
                },
                text = stringResource(Res.string.clear_cache_description)
            )
        }
    }
}

/** Bytes → "X MB" / "X GB" (locale US para evitar comas decimales). */
private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    else String.format(java.util.Locale.US, "%.1f MB", mb)
}

/* -------------------------------- Database -------------------------------- */

@Composable
private fun DatabaseSettingsSection() {
    val (_, typography) = LocalAppearance.current
    val scope = rememberCoroutineScope()
    val backupTitle = stringResource(Res.string.backup)
    val restoreTitle = stringResource(Res.string.restore)
    // Mismo motivo que en `OtherSettingsSection`: sin `remember`, el Flow se recrea en cada recomposición.
    val events by remember { Database.eventsCount().distinctUntilChanged() }.collectAsState(initial = 0)
    val blacklisted by remember { Database.blacklistLength().distinctUntilChanged() }.collectAsState(initial = 0)

    SettingsCategoryScreen(title = stringResource(Res.string.database)) {
        // Control sobre lo que la app registra de ti. Sin esto, el historial y el tiempo escuchado se
        // escribían SIEMPRE y no había forma ni de pararlos ni de borrarlos.
        SettingsGroup(title = stringResource(Res.string.cleanup)) {
            with(DataPreferences) {
                SwitchSettingsEntry(
                    title = stringResource(Res.string.pause_playback_history),
                    text = stringResource(Res.string.pause_playback_history_description),
                    isChecked = pauseHistory,
                    onCheckedChange = { pauseHistory = it }
                )

                SwitchSettingsEntry(
                    title = stringResource(Res.string.pause_playback_time),
                    // El parámetro es la LONGITUD de la lista, no la palabra: la cadena es
                    // "…the 'My Top %1$s' playlist!". Aquí iba `"Top"` y salía "the 'My Top Top' playlist!".
                    text = stringResource(
                        Res.string.format_pause_playback_time_description,
                        topListLength.toString()
                    ),
                    isChecked = pausePlaytime,
                    onCheckedChange = { pausePlaytime = it }
                )

                SwitchSettingsEntry(
                    title = stringResource(Res.string.pause_search_history),
                    text = stringResource(Res.string.pause_search_history_description),
                    isChecked = pauseSearchHistory,
                    onCheckedChange = { pauseSearchHistory = it }
                )
            }

            // Borrar el historial de escucha. Faltaba: se podía PAUSAR el registro pero no deshacerlo, así
            // que lo ya guardado no había forma de quitarlo desde la app. Y no faltaba la fontanería —
            // `Database.clearEvents()` y `eventsCount()` ya existían y **no las llamaba nadie**.
            //
            // Borra `Event`, que es de donde salen "Historial" y "Mi top": por eso el aviso dice qué se
            // lleva por delante. No se toca `Song.totalPlayTimeMs` (ese es de siempre, no por año).
            SettingsEntry(
                title = stringResource(Res.string.reset_quick_picks),
                // `pluralStringResource`, no `stringResource`: este recurso es un <plurals> (un evento /
                // N eventos), a diferencia del contador de búsquedas de al lado, que sí es un <string>.
                text = if (events > 0)
                    pluralStringResource(Res.plurals.format_reset_quick_picks_amount, events, events.toString())
                else stringResource(Res.string.empty_history),
                isEnabled = events > 0,
                onClick = { Database.clearEvents() }
            )

            // Devolver a las sugerencias todo lo que hubieras ocultado. El original lo tiene; aquí faltaba
            // porque la propia función de ocultar no existía (ver `Database.toggleBlacklist`).
            SettingsEntry(
                title = stringResource(Res.string.reset_blacklist),
                text = if (blacklisted > 0)
                    pluralStringResource(
                        Res.plurals.format_reset_blacklist_description,
                        blacklisted,
                        blacklisted.toString()
                    )
                else stringResource(Res.string.blacklist_empty),
                isEnabled = blacklisted > 0,
                onClick = { Database.resetBlacklist() }
            )
        }

        SettingsGroup(title = stringResource(Res.string.built_in_playlists)) {
            // "Mi top N": antes estaba clavado a 100 en tres sitios (dos títulos y la query).
            IntSettingsEntry(
                title = stringResource(Res.string.top_list_length),
                text = stringResource(Res.string.top_list_length_description),
                currentValue = DataPreferences.topListLength,
                setValue = { DataPreferences.topListLength = it },
                range = 1..500
            )
        }

        // Sin esto, una copia fallida (disco lleno, sin permisos) parecía hecha.
        var backupError by remember { mutableStateOf<String?>(null) }

        backupError?.let { reason ->
            DefaultDialog(onDismiss = { backupError = null }) {
                BasicText(
                    text = stringResource(Res.string.error_message),
                    style = typography.s.semiBold,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp)
                )
                BasicText(
                    text = reason,
                    style = typography.xs.secondary,
                    modifier = Modifier.padding(bottom = 8.dp, start = 16.dp, end = 16.dp)
                )
                DialogTextButton(text = stringResource(Res.string.close), onClick = { backupError = null })
            }
        }

        SettingsGroup(
            title = stringResource(Res.string.backup),
            description = stringResource(Res.string.backup_description)
        ) {
            SettingsEntry(
                title = stringResource(Res.string.backup),
                text = stringResource(Res.string.backup_action_description),
                onClick = {
                    // El diálogo, en el hilo de UI (es modal nativo); la copia y el volcado del WAL, fuera.
                    chooseBackupTarget(backupTitle)?.let { target ->
                        scope.launch { backupError = exportDatabaseTo(target) }
                    }
                }
            )
        }

        // El motivo por el que NO se restauró. Restaurar es lo más destructivo que hace la app, así que
        // fallar en silencio no vale: si se rechaza el fichero, hay que decir por qué.
        var restoreError by remember { mutableStateOf<RestoreError?>(null) }

        restoreError?.let { error ->
            val dismiss = {
                if (error is RestoreError.Failed && error.mustExit) exitProcess(0)
                restoreError = null
            }
            DefaultDialog(onDismiss = dismiss) {
                BasicText(
                    text = stringResource(Res.string.nothing_was_restored),
                    style = typography.s.semiBold,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp)
                )
                BasicText(
                    text = when (error) {
                        is RestoreError.NotAFile ->
                            stringResource(Res.string.format_restore_not_a_file, error.name)
                        is RestoreError.TooSmall ->
                            stringResource(Res.string.format_restore_too_small, error.name)
                        is RestoreError.NotSqlite ->
                            stringResource(Res.string.format_restore_not_sqlite, error.name)
                        is RestoreError.WrongVersion -> stringResource(
                            Res.string.format_restore_wrong_version,
                            error.found.toString(),
                            DATABASE_VERSION.toString()
                        )
                        // El motivo técnico de una excepción NO se traduce: hay que poder buscarlo tal cual
                        // y pegarlo en un issue.
                        is RestoreError.Failed -> stringResource(Res.string.format_restore_failed, error.reason)
                    } + "\n\n" + stringResource(Res.string.library_untouched),
                    style = typography.xs.secondary,
                    modifier = Modifier.padding(bottom = 8.dp, start = 16.dp, end = 16.dp)
                )
                DialogTextButton(text = stringResource(Res.string.close), onClick = dismiss)
            }
        }

        SettingsGroup(
            title = stringResource(Res.string.restore),
            description = stringResource(Res.string.restore_warning),
            important = true
        ) {
            SettingsEntry(
                title = stringResource(Res.string.restore),
                text = stringResource(Res.string.restore_description),
                onClick = { scope.launch { restoreError = importDatabase(restoreTitle) } }
            )
        }
    }
}

/* --------------------------------- Other ---------------------------------- */

@Composable
private fun OtherSettingsSection() {
    // `remember`: `queriesCount()` devuelve una instancia NUEVA de Flow en cada llamada, y `collectAsState`
    // usa el flow como clave — sin esto, cada recomposición cancelaba y relanzaba la colecta, el contador
    // volvía a 0 en el intervalo y la entrada parpadeaba a deshabilitada (`isEnabled = count > 0`).
    // Es lo mismo que hace el original.
    val queries by remember { Database.queriesCount().distinctUntilChanged() }.collectAsState(initial = 0)

    SettingsCategoryScreen(title = stringResource(Res.string.other)) {
        SettingsGroup(title = stringResource(Res.string.search_history)) {
            SettingsEntry(
                title = stringResource(Res.string.clear_search_history),
                text = if (queries > 0)
                    stringResource(Res.string.format_clear_search_history_amount, queries.toString())
                else stringResource(Res.string.empty_history),
                isEnabled = queries > 0,
                onClick = { Database.clearQueries() }
            )
        }
    }
}

/* --------------------------------- About ---------------------------------- */

// TODO: la comprobación de versión (GitHub releases) queda diferida; el enlace abre la última release.
@Composable
private fun AboutSettingsSection() = SettingsCategoryScreen(
    title = stringResource(Res.string.about),
    description = stringResource(Res.string.format_version_credits, VERSION_NAME)
) {
    SettingsGroup(title = stringResource(Res.string.social)) {
        SettingsEntry(
            title = stringResource(Res.string.github),
            text = stringResource(Res.string.view_source),
            onClick = { openUri("https://github.com/$REPO") }
        )
    }

    YtDlpGroup()

    // Obligatorio, no decorativo: el AppImage embebe libVLC (LGPL-2.1) y su §6 exige este aviso + el texto.
    LicensesGroup()

    SettingsGroup(title = stringResource(Res.string.contact)) {
        SettingsEntry(
            title = stringResource(Res.string.report_bug),
            text = stringResource(Res.string.report_bug_description),
            onClick = { openUri("https://github.com/$REPO/issues/new?labels=bug") }
        )
        SettingsEntry(
            title = stringResource(Res.string.request_feature),
            text = stringResource(Res.string.redirect_github),
            onClick = { openUri("https://github.com/$REPO/issues/new?labels=enhancement") }
        )
    }

    SettingsGroup(title = stringResource(Res.string.version)) {
        SettingsEntry(
            title = stringResource(Res.string.check_new_version),
            text = stringResource(Res.string.current_version, VERSION_NAME),
            onClick = { openUri("https://github.com/$REPO/releases/latest") }
        )
    }
}

/* ------------------------------ Infra escritorio ------------------------------ */

// La ruta de la BD la expone `core:database` (quien la abre). Antes se reconstruía aquí a mano: dos
// definiciones de la misma ruta, y tocar una sola habría hecho que el backup usara un fichero distinto.

/** Exporta (copia) la BD a un destino elegido con un diálogo nativo AWT. */
private fun chooseBackupTarget(dialogTitle: String): File? {
    val dialog = FileDialog(null as Frame?, dialogTitle, FileDialog.SAVE)
    val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault()).format(Date())
    dialog.file = "ViGroove_backup_$timestamp.db"
    dialog.isVisible = true

    val dir = dialog.directory ?: return null
    val name = dialog.file ?: return null
    return File(dir, name)
}

/**
 * Copia la BD al destino elegido. **`suspend`**: el `checkpoint` era un `runBlocking` colgado del `onClick`
 * y con una biblioteca grande congelaba la ventana entera mientras SQLite volcaba el WAL. El diálogo de
 * fichero se queda donde estaba (es modal nativo de AWT y tiene que abrirse en el hilo de UI); lo que se va
 * fuera es el trabajo: volcar el WAL y copiar el fichero.
 *
 * Devuelve el motivo si no se pudo, o `null` si la copia está hecha.
 */
private suspend fun exportDatabaseTo(target: File): String? = withContext(Dispatchers.IO) {
    runCatching {
        // La BD va en modo WAL: lo reciente vive en `data.db-wal`, no en `data.db`. Sin volcar el WAL
        // antes, el backup sale INCOMPLETO (y hasta con filas ya borradas). Es lo que hace el original.
        Database.checkpoint()
        Files.copy(
            databaseFile.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
    }.exceptionOrNull()?.let { it.message ?: it::class.simpleName.orEmpty() }
}

/**
 * Por qué NO se restauró. Es un tipo y no un `String` porque `validateDatabase` e [importDatabase] son
 * funciones normales (abren un diálogo AWT), y `stringResource` solo existe dentro de un @Composable:
 * devolviendo el motivo, la pantalla lo traduce. Antes salía el texto clavado en inglés.
 */
private sealed interface RestoreError {
    data class NotAFile(val name: String) : RestoreError
    data class TooSmall(val name: String) : RestoreError
    data class NotSqlite(val name: String) : RestoreError
    data class WrongVersion(val found: Int) : RestoreError

    /** [mustExit]: falló con la BD ya cerrada. La biblioteca sigue intacta, pero hay que reabrir la app. */
    data class Failed(val reason: String, val mustExit: Boolean) : RestoreError
}

/**
 * Cabecera magica de todo fichero SQLite: 15 caracteres MAS un NUL, 16 bytes exactos.
 *
 * El NUL va escapado y no crudo: escrito a pelo convierte este .kt en un fichero BINARIO para grep,
 * diff y el resto de herramientas, y encima no se ve al leerlo. (Lo comprobe metiendolo.)
 */
private const val SQLITE_HEADER = "SQLite format 3\u0000"

/**
 * ¿Es esto una BD de ViGroove? Se comprueba **ANTES de tocar nada**, y devuelve el motivo si no lo es.
 *
 * Antes no se comprobaba: se copiaba el fichero elegido encima de `data.db` y se cerraba la app. Como
 * copiar un fichero "funciona" aunque sea un JPEG, equivocarse en el diálogo **se llevaba la biblioteca
 * por delante**, sin aviso y sin vuelta atrás.
 *
 * Se miran dos cosas y las dos hacen falta:
 *  - La **cabecera mágica** de SQLite: descarta cualquier cosa que no sea una BD.
 *  - El **`user_version`** (offset 60, big-endian), donde Room guarda la versión del esquema. Aquí no hay
 *    migraciones declaradas, así que una BD de otra versión reventaría al abrir — y para entonces la buena
 *    ya estaría machacada. Mejor rechazarla ahora y decir por qué.
 */
private fun validateDatabase(file: File): RestoreError? {
    val header = ByteArray(100)   // la cabecera de SQLite mide 100 bytes; una BD real nunca es menor
    runCatching { file.inputStream().use { DataInputStream(it).readFully(header) } }
        .onFailure { return RestoreError.TooSmall(file.name) }

    if (String(header, 0, SQLITE_HEADER.length, Charsets.US_ASCII) != SQLITE_HEADER)
        return RestoreError.NotSqlite(file.name)

    // `ByteBuffer` ya es big-endian por defecto, que es justo lo que usa SQLite en su cabecera.
    val version = ByteBuffer.wrap(header, 60, 4).int
    if (version != DATABASE_VERSION) return RestoreError.WrongVersion(version)

    return null
}

/**
 * Importa (restaura) la BD desde un origen elegido y cierra la app para que se abra la nueva al reiniciar.
 *
 * Devuelve `null` si fue bien (no vuelve: cierra el proceso) o si el usuario canceló; si no, el error a
 * enseñarle. Antes era `runCatching { … }.onSuccess { exitProcess(0) }`: **un fallo no se reportaba**, así
 * que restaurar podía no hacer nada y la app se quedaba tan normal, sin decir ni pío.
 */
private suspend fun importDatabase(dialogTitle: String): RestoreError? {
    val dialog = FileDialog(null as Frame?, dialogTitle, FileDialog.LOAD)
    dialog.isVisible = true

    val dir = dialog.directory ?: return null   // canceló el diálogo
    val name = dialog.file ?: return null
    val source = File(dir, name)
    if (!source.isFile) return RestoreError.NotAFile(name)

    validateDatabase(source)?.let { return it }

    // El diálogo y la validación (100 bytes) van en el hilo de UI; el volcado del WAL y las dos copias
    // del fichero, no: con una biblioteca grande el `runBlocking { checkpoint() }` que había aquí dejaba
    // la ventana congelada sin ninguna señal de que estuviera trabajando.
    // `NonCancellable`: salir de Ajustes a mitad no puede dejar la BD cerrada y a medio sustituir.
    return withContext(NonCancellable + Dispatchers.IO) { restoreFrom(source) }
}

private suspend fun restoreFrom(source: File): RestoreError? {
    val target = databaseFile
    val incoming = File(target.parentFile, "${target.name}.restoring")
    var isClosed = false

    return runCatching {
        // Lo que más falla (disco lleno, origen ilegible) se hace a un lado y con la BD todavía abierta.
        Files.copy(source.toPath(), incoming.toPath(), StandardCopyOption.REPLACE_EXISTING)
        // Cerrarla ANTES de sobrescribir: vuelca el WAL, que si no podría escribirse encima de la BD recién
        // restaurada, y suelta el fichero, que en Windows no se puede sustituir mientras esté abierto.
        isClosed = true
        Database.close()
        // Red de seguridad: el fichero puede ser una BD válida y aun así no ser la que el usuario creía.
        // Restaurar no se puede deshacer, así que lo que había se guarda al lado en vez de evaporarse.
        if (target.isFile) Files.copy(
            target.toPath(),
            File(target.parentFile, "${target.name}.before-restore").toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
        Files.move(incoming.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        // Descartar WAL/SHM antiguos para que SQLite abra la BD recién restaurada al arrancar.
        File(target.parentFile, "${target.name}-wal").delete()
        File(target.parentFile, "${target.name}-shm").delete()
    }.fold(
        onSuccess = { exitProcess(0) },
        onFailure = {
            incoming.delete()
            RestoreError.Failed(it.message ?: it::class.simpleName.orEmpty(), mustExit = isClosed)
        }
    )
}

/** Todos los enlaces de Ajustes (GitHub, contacto…) pasan por aquí: AWT + respaldo a `xdg-open`. */
private fun openUri(uri: String) = openInBrowser(uri)
