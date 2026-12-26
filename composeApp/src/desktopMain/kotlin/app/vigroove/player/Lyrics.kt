package app.vigroove.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.align
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.synchronized_lyrics_not_available
import app.vigroove.core.data.isRadio
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.PlayerPreferences
import app.vigroove.providers.kugou.KuGou
import app.vigroove.providers.lrclib.LrcLib
import app.vigroove.providers.lrclib.LrcParser
import app.vigroove.providers.lrclib.toLrcFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private sealed interface LyricsState {
    data object Loading : LyricsState
    data object NotFound : LyricsState

    /** Se guardan LAS DOS versiones (cualquiera puede faltar) para poder alternar entre ellas. */
    data class Loaded(
        val synced: String?,
        val plain: String?,
        val fromFile: Boolean = false
    ) : LyricsState
}

/**
 * Lo que el menú ⋯ de letras necesita saber y poder hacer. `Lyrics` lo publica hacia arriba porque el
 * menú vive en la barra superior de `FullPlayer`, no dentro del panel de la letra.
 */
data class LyricsControl(
    val songId: String,
    val artist: String,
    val title: String,
    val synced: String?,
    val plain: String?,
    val showSynced: Boolean,
    val startTime: Long,
    /** En una radio no: la letra guardada iría a la emisora, no a la canción que suena. */
    val canSave: Boolean,
    /** La letra sale del disco: mandaría sobre cualquier texto que se guardase en la BD. */
    val fromFile: Boolean,
    val onRedownload: () -> Unit,
    val onSave: (synced: String?, plain: String?, startTime: Long) -> Unit
) {
    val isSyncedShown get() = if (showSynced) synced != null else plain == null && synced != null
    val currentText get() = if (isSyncedShown) synced else plain
}

/**
 * Las dos versiones (sincronizada, plana) tras editar a mano la que se estaba viendo. La otra se conserva,
 * salvo que el texto haya cambiado de tipo: entonces la vieja taparía lo que se acaba de escribir.
 */
internal fun editedLyrics(
    text: String,
    isSynced: Boolean,
    wasSynced: Boolean,
    synced: String?,
    plain: String?
): Pair<String?, String?> {
    val edited = text.takeIf { it.isNotBlank() }
    return when {
        isSynced -> edited to plain.takeIf { wasSynced }
        else -> synced.takeUnless { wasSynced } to edited
    }
}

/** "m:ss" o "h:mm:ss" -> Duration (mejor esfuerzo para el matching de LrcLib/KuGou). */
private fun parseDurationText(text: String?): Duration {
    if (text.isNullOrBlank()) return Duration.ZERO
    val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
    return when (parts.size) {
        2 -> parts[0].minutes + parts[1].seconds
        3 -> parts[0].hours + parts[1].minutes + parts[2].seconds
        else -> Duration.ZERO
    }
}

/**
 * Baja **las dos** versiones (sincronizada y plana) en vez de solo la primera que aparezca.
 *
 * Antes se devolvía una sola: por eso el toggle "ver sincronizada / ver plana" del original no se podía
 * ni portar — no había con qué alternar. Cada proveedor lleva timeout para que un cuelgue de red no
 * bloquee al siguiente. KuGou solo sirve de último recurso, y su letra puede venir de cualquiera de los
 * dos tipos: se clasifica mirando si parsea como LRC.
 */
private suspend fun fetchLyrics(artist: String, title: String, duration: Duration): Pair<String?, String?> =
    withContext(Dispatchers.IO) {
        suspend fun lrcLib(synced: Boolean) = withTimeoutOrNull(6_000) {
            runCatching {
                LrcLib.bestLyrics(artist = artist, title = title, duration = duration, synced = synced)
                    ?.getOrNull()?.text
            }.getOrNull()
        }?.takeIf { it.isNotBlank() }

        val synced = lrcLib(synced = true)
        val plain = lrcLib(synced = false)
        if (synced != null || plain != null) return@withContext synced to plain

        val kugou = withTimeoutOrNull(6_000) {
            runCatching {
                KuGou.lyrics(artist = artist, title = title, duration = duration.inWholeSeconds)?.getOrNull()?.value
            }.getOrNull()
        }?.takeIf { it.isNotBlank() }

        if (kugou != null && syncedLines(kugou) != null) kugou to null else null to kugou
    }

private fun syncedLines(raw: String): List<Pair<Long, String>>? =
    LrcParser.parse(raw)?.toLrcFile()?.lines
        ?.filterValues { it.isNotBlank() }
        ?.toList()
        ?.sortedBy { it.first }
        ?.takeIf { it.isNotEmpty() }

/**
 * Vista de letra sobre el player: sincronizada (resalta la línea actual y hace autoscroll) o plana.
 * Las letras salen del propio fichero (temas locales), de la caché en BD, o de LrcLib/KuGou.
 *
 * [onMenu] recibe el estado necesario para montar el menú ⋯ de letras (que vive en `FullPlayer`, junto
 * al resto de la barra superior).
 */
@Composable
fun Lyrics(
    modifier: Modifier = Modifier,
    onStateChange: (LyricsControl) -> Unit = {}
) {
    val controller = LocalPlayerController.current ?: return
    val (colorPalette, typography) = LocalAppearance.current

    val item by controller.currentItem.collectAsState()
    val current = item ?: return
    val position by controller.positionMs.collectAsState()

    // En una radio la búsqueda va con lo que SUENA, no con el nombre de la emisora: pedirle a LRCLIB la
    // letra de "Rock FM" no devuelve nada nunca. El texto ICY viene como "Artista - Título", así que se
    // parte por el primer " - "; sin guion se manda entero como título, que es peor pista pero mejor que
    // repartir por donde no toca.
    val liveTitle by RadioNowPlaying.title.collectAsState()
    val live = if (current.id.isRadio()) liveTitle?.trim()?.takeIf { it.isNotEmpty() } else null
    val liveParts = live?.split(" - ", limit = 2)
    val searchArtist = liveParts?.getOrNull(0)?.trim()?.takeIf { liveParts.size > 1 } ?: current.artist
    val searchTitle = liveParts?.let { if (it.size > 1) it[1] else it[0] }?.trim() ?: current.title

    // La clave incluye el título en vivo: el id de una radio NO cambia al cambiar de canción, así que sin
    // esto la letra se quedaba clavada en el primer tema durante toda la emisión.
    val lyricsKey = current.id + (live?.let { "|$it" } ?: "")

    var state by remember(lyricsKey) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    // Fuerza una re-descarga ignorando la caché (lo dispara "Re-descargar").
    var redownloadToken by remember(lyricsKey) { mutableStateOf(0) }
    val cached by remember(current.id) { Database.lyrics(current.id) }.collectAsState(initial = null)
    val showSynced = PlayerPreferences.isShowingSynchronizedLyrics

    LaunchedEffect(lyricsKey, redownloadToken) {
        state = LyricsState.Loading
        // 0) Tema local: la letra del propio disco manda (`.lrc` hermano o incrustada en el tag). No se
        //    cachea en BD a propósito: el fichero es la fuente de verdad y así se recoge al editarlo.
        val fromFile = withContext(Dispatchers.IO) { LocalLyrics.forSong(current.id) }
        if (fromFile != null) {
            state = LyricsState.Loaded(
                synced = fromFile.takeIf { syncedLines(it) != null },
                plain = fromFile.takeIf { syncedLines(it) == null },
                fromFile = true
            )
            return@LaunchedEffect
        }
        // 1) Caché en BD, SOLO si tiene contenido real (una letra en blanco no cuenta como cacheada).
        val row = Database.lyrics(current.id).first().takeIf { redownloadToken == 0 }
        val cachedSynced = row?.synced?.takeIf { it.isNotBlank() }
        val cachedPlain = row?.fixed?.takeIf { it.isNotBlank() }
        if (cachedSynced != null || cachedPlain != null) {
            state = LyricsState.Loaded(synced = cachedSynced, plain = cachedPlain)
            return@LaunchedEffect
        }
        // 2) Si no hay caché válida, se descarga. IMPORTANTE: una letra "no encontrada" (null/blanco) NO se
        //    guarda, así que la próxima reproducción la vuelve a buscar (si la publican después, aparecerá).
        val (synced, plain) = runCatching {
            fetchLyrics(
                artist = searchArtist.orEmpty(),
                title = searchTitle.orEmpty(),
                // Un directo no trae `durationText`, así que esto da `ZERO` y LRCLIB elige por parecido de
                // título en vez de por duración exacta (ver `bestMatchingFor`). Es justo lo que hace falta:
                // no sabemos cuánto dura el tema que está sonando.
                duration = parseDurationText(current.durationText)
            )
        }.getOrNull() ?: (null to null)
        ensureActive()
        // Si mientras tanto se ha escrito o elegido una letra a mano, manda esa.
        if (state != LyricsState.Loading) return@LaunchedEffect

        if (synced != null || plain != null) {
            // Igual que en el móvil: la de una RADIO no se guarda. Su id es el de la emisora y no cambia
            // de canción a canción, así que la letra de un tema se quedaría pegada a "Rock FM" y saldría
            // encima de todo lo que sonara después.
            if (current.id.isRadio()) {
                state = LyricsState.Loaded(synced = synced, plain = plain)
                return@LaunchedEffect
            }
            Database.upsertLyrics(
                app.vigroove.core.database.models.Lyrics(
                    songId = current.id,
                    fixed = plain,
                    synced = synced,
                    startTime = row?.startTime
                )
            )
            state = LyricsState.Loaded(synced = synced, plain = plain)
        } else state = LyricsState.NotFound
    }

    // Publica hacia arriba lo que el menú necesita saber/hacer sobre la letra actual.
    val loaded = state as? LyricsState.Loaded
    LaunchedEffect(lyricsKey, state, cached?.startTime, showSynced) {
        onStateChange(
            LyricsControl(
                songId = current.id,
                artist = searchArtist.orEmpty(),
                title = searchTitle.orEmpty(),
                synced = loaded?.synced,
                plain = loaded?.plain,
                showSynced = showSynced,
                startTime = cached?.startTime ?: 0L,
                canSave = !current.id.isRadio(),
                fromFile = loaded?.fromFile == true,
                onRedownload = {
                    Database.clearLyricsFor(current.id)
                    redownloadToken++
                },
                onSave = { synced, plain, startTime ->
                    Database.upsertLyrics(
                        app.vigroove.core.database.models.Lyrics(
                            songId = current.id,
                            fixed = plain,
                            synced = synced,
                            startTime = startTime
                        )
                    )
                    // Se enseña lo guardado sin releer la BD: la escritura es asíncrona.
                    state = if (synced == null && plain == null) LyricsState.NotFound
                    else LyricsState.Loaded(synced, plain, fromFile = loaded?.fromFile == true)
                }
            )
        )
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (val s = state) {
            LyricsState.Loading -> BasicText(
                text = "…",
                style = typography.s.align(TextAlign.Center).copy(color = Color.White.copy(alpha = 0.4f))
            )

            LyricsState.NotFound -> BasicText(
                text = "No lyrics found",
                style = typography.s.align(TextAlign.Center).copy(color = Color.White.copy(alpha = 0.4f))
            )

            is LyricsState.Loaded -> {
                // El toggle manda, pero si la versión pedida no existe se usa la otra (mejor enseñar algo).
                // En una radio NUNCA se sincroniza. La posición del reproductor en un directo es el tiempo
                // que llevas conectado, no el punto de la canción, así que las marcas de tiempo señalan
                // cualquier cosa; y peor: pulsando una línea se saltaba en el stream, lo que te saca de la
                // emisión y ya no hay forma de volver al directo. Se enseña el texto plano, que sí sirve.
                val live = current.id.isRadio()
                val syncedLines = remember(s.synced, showSynced, live) {
                    if (showSynced && !live) s.synced?.let { syncedLines(it) } else null
                }
                val plainText = remember(s, showSynced, syncedLines) {
                    if (syncedLines != null) null else s.plain ?: s.synced
                }

                when {
                    syncedLines != null -> SyncedLyrics(
                        lines = syncedLines,
                        // `startTime` corre la letra entera: positivo = la letra va por delante del audio.
                        position = position - (cached?.startTime ?: 0L),
                        typography = typography,
                        onSeek = controller::seekTo
                    )

                    plainText != null -> BasicText(
                        text = plainText,
                        style = typography.m.align(TextAlign.Center).copy(color = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 8.dp)
                    )

                    else -> BasicText(
                        text = stringResource(Res.string.synchronized_lyrics_not_available),
                        style = typography.s.align(TextAlign.Center).copy(color = Color.White.copy(alpha = 0.4f))
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<Pair<Long, String>>,
    position: Long,
    typography: app.vigroove.core.ui.Typography,
    onSeek: (Long) -> Unit
) {
    val activeIndex = remember(position, lines) {
        lines.indexOfLast { it.first <= position }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()

    // TODO lo de aquí se dimensiona sobre el ALTO REAL del panel, no con números fijos: el mismo composable
    // sirve para el cuadrado pequeño (~245px) y para pantalla completa (~810px).
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val halfHeight = maxHeight / 2

        // En el panel pequeño el texto de pantalla completa (18sp) se parte en dos líneas y solo caben ~5:
        // acaba cortado por los bordes y no se distingue cuál está sonando. Se encoge para que quepan más
        // enteras y el contraste de la activa se vea.
        val compact = maxHeight < 400.dp
        val baseStyle = if (compact) typography.xs else typography.m
        val linePadding = if (compact) 3.dp else 6.dp

        // Autoscroll para mantener CENTRADA la línea que suena.
        //
        // Antes se hacía con `animateScrollToItem(index, scrollOffset = -X)` dando por hecho que un offset
        // negativo baja el item. NO lo hace: `scrollOffset` es el desplazamiento DENTRO del primer item
        // visible y Compose lo capa a 0 → la lista se quedaba clavada en la posición 0 y **el autoscroll
        // nunca funcionó**. Solo parecía ir cuando la línea activa aún caía entre las primeras visibles.
        //
        // Ahora: se trae el item a la vista si hace falta y se centra con un desplazamiento RELATIVO
        // (`animateScrollBy`), que no depende de esa semántica.
        LaunchedEffect(activeIndex, lines) {
            val target = activeIndex.coerceIn(0, lines.lastIndex)

            if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                runCatching { listState.scrollToItem(target) }
            }

            // runCatching: bajo densidad fraccionaria, animateScroll* lanza un ClassCastException espurio
            // (Float→Unit) al resumir; se atrapa para no romper la recomposición.
            runCatching {
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return@runCatching
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                val itemCenter = item.offset + item.size / 2f
                listState.animateScrollBy(itemCenter - viewportCenter)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            // Medio panel arriba y abajo: así la primera y la última línea también pueden quedar centradas.
            contentPadding = PaddingValues(vertical = halfHeight, horizontal = if (compact) 12.dp else 24.dp)
        ) {
            itemsIndexed(lines) { i, line ->
                val active = i == activeIndex
                // Sobre la portada difuminada: línea activa en blanco, resto atenuado.
                BasicText(
                    text = line.second,
                    style = (if (active) baseStyle.semiBold else baseStyle)
                        .copy(color = if (active) Color.White else Color.White.copy(alpha = 0.4f))
                        .align(TextAlign.Center),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSeek(line.first) }
                        .padding(vertical = linePadding)
                )
            }
        }
    }
}
