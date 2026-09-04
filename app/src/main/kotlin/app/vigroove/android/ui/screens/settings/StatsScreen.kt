package app.vigroove.android.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.Database
import app.vigroove.android.LocalPlayerAwareWindowInsets
import app.vigroove.android.R
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.android.utils.thumbnail
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.deezer.requests.albumCover
import app.vigroove.providers.deezer.requests.artistImage
import app.vigroove.providers.deezer.requests.genreOf
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Year
import java.time.ZoneId

/**
 * **Grooveback** — el resumen de escucha del año: tiempo total, top canciones, artistas y álbumes. Todo sale
 * de la tabla `Event` acotada al año en curso — sin datos nuevos ni cambios de esquema.
 */
@Composable
fun StatsScreen() {
    val (colorPalette, typography) = LocalAppearance.current

    val year = remember { Year.now().value }
    val range = remember(year) {
        val zone = ZoneId.systemDefault()
        val from = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        from to to
    }
    val (from, to) = range

    val totalMs by remember(range) { Database.statsTotalPlayTime(from, to) }.collectAsState(0L)
    val playCount by remember(range) { Database.statsPlayCount(from, to) }.collectAsState(0)
    val distinctSongs by remember(range) { Database.statsDistinctSongs(from, to) }.collectAsState(0)
    val topSongs by remember(range) { Database.statsTopSongs(from, to, 10) }.collectAsState(emptyList())
    val topArtists by remember(range) { Database.statsTopArtists(from, to, 10) }.collectAsState(emptyList())
    val topAlbums by remember(range) { Database.statsTopAlbums(from, to, 10) }.collectAsState(emptyList())
    val byMonth by remember(range) { Database.statsPlayTimeByMonth(from, to) }.collectAsState(emptyList())
    val byDevice by remember(range) { Database.statsByDevice(from, to) }.collectAsState(emptyList())
    // Keys estables por ids: los Flows de Room re-emiten al sumar reproducciones (cambia playCount/playTimeMs),
    // dando una lista nueva aunque los temas sean los mismos. Si los efectos se keyaran a la lista entera, se
    // relanzarían y RESETEARÍAN las imágenes (parpadeo) en cada play con la pantalla abierta. Keyando a los ids
    // solo se relanzan cuando cambian los temas/orden del top, no al sumar plays.
    val topSongIds = topSongs.map { it.song.id }
    val topArtistIds = topArtists.map { it.artist.id }
    val topAlbumIds = topAlbums.map { it.album.id }

    // Géneros: YouTube no los da, así que se infieren por Deezer para las top canciones (2 peticiones/tema,
    // cacheadas). Aproximado y en segundo plano; hasta que resuelve algo, la sección no aparece.
    var genres by remember(topSongIds) { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    LaunchedEffect(topSongIds) {
        if (topSongs.isEmpty()) { genres = emptyList(); return@LaunchedEffect }
        val acc = linkedMapOf<String, Long>()
        topSongs.forEach { s ->
            val g = withContext(Dispatchers.IO) { Deezer.genreOf(s.song.artistsText, s.song.title) } ?: return@forEach
            acc[g] = (acc[g] ?: 0L) + s.playTimeMs
            // Se publica incrementalmente (como artistImages/albumImages): si no, un género lento (timeout)
            // escondía TODA la sección hasta terminar el bucle entero.
            genres = acc.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }
    }

    // Fotos de artista: YouTube no siempre las trae (los importados quedan sin `thumbnailUrl` → círculo
    // vacío), así que se buscan en Deezer por nombre para los que falten. Se publican según van llegando.
    var artistImages by remember(topArtistIds) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(topArtistIds) {
        if (topArtists.isEmpty()) { artistImages = emptyMap(); return@LaunchedEffect }
        val acc = mutableMapOf<String, String>()
        topArtists.forEach { a ->
            if (!a.artist.thumbnailUrl.isNullOrBlank()) return@forEach // ya tiene la suya
            val img = withContext(Dispatchers.IO) { Deezer.artistImage(a.artist.name) } ?: return@forEach
            acc[a.artist.id] = img
            artistImages = acc.toMap()
        }
    }

    // Carátulas de álbum: mismo caso, se buscan en Deezer por artista+título del álbum para los que falten.
    var albumImages by remember(topAlbumIds) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(topAlbumIds) {
        if (topAlbums.isEmpty()) { albumImages = emptyMap(); return@LaunchedEffect }
        val acc = mutableMapOf<String, String>()
        topAlbums.forEach { a ->
            if (!a.album.thumbnailUrl.isNullOrBlank()) return@forEach // ya tiene la suya
            val img = withContext(Dispatchers.IO) {
                Deezer.albumCover(a.album.authorsText, a.album.title)
            } ?: return@forEach
            acc[a.album.id] = img
            albumImages = acc.toMap()
        }
    }

    val byHour by remember(range) { Database.statsPlayTimeByHour(from, to) }.collectAsState(emptyList())
    val days by remember(range) { Database.statsDistinctDays(from, to) }.collectAsState(emptyList())
    // Franjas del día (madrugada/mañana/tarde/noche) a partir del tiempo por hora.
    val slots = remember(byHour) {
        val h = byHour.associate { it.hour to it.playTimeMs }
        fun sum(r: IntRange) = r.sumOf { h[it] ?: 0L }
        listOf(
            R.string.slot_late_night to sum(0..5),
            R.string.slot_morning to sum(6..11),
            R.string.slot_afternoon to sum(12..19),
            R.string.slot_evening to sum(20..23)
        )
    }
    // Racha más larga de días seguidos con alguna escucha.
    val streak = remember(days) {
        val dates = days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (dates.isEmpty()) 0 else {
            var best = 1
            var cur = 1
            for (i in 1 until dates.size) {
                if (dates[i] == dates[i - 1].plusDays(1)) cur++ else cur = 1
                if (cur > best) best = cur
            }
            best
        }
    }
    // Tiempo por estación (hemisferio norte). El invierno junta dic + ene + feb del año en curso.
    val seasons = remember(byMonth) {
        val m = byMonth.associate { it.month to it.playTimeMs }
        fun sum(vararg months: Int) = months.sumOf { m[it] ?: 0L }
        listOf(
            R.string.season_winter to sum(12, 1, 2),
            R.string.season_spring to sum(3, 4, 5),
            R.string.season_summer to sum(6, 7, 8),
            R.string.season_autumn to sum(9, 10, 11)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorPalette.background0),
        // Insets del sistema (barra de estado arriba, barra de navegación + mini-player abajo). Sin esto el
        // título "Grooveback" quedaba pegado a la barra de notificaciones en pantallas edge-to-edge.
        contentPadding = LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
            .asPaddingValues()
    ) {
        item(key = "header") {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp)) {
                BasicText(text = stringResource(R.string.stats_title), style = typography.l.semiBold.center)
                BasicText(text = year.toString(), style = typography.s.secondary.center)
            }
        }

        if (playCount == 0) {
            item(key = "empty") {
                BasicText(
                    text = stringResource(R.string.stats_empty),
                    style = typography.xs.secondary.center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)
                )
            }
        } else {
            item(key = "summary") {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    StatBubble(formatListenTime(totalMs), stringResource(R.string.stats_listened), Modifier.weight(1f))
                    StatBubble("$playCount", stringResource(R.string.stats_plays), Modifier.weight(1f))
                    StatBubble("$distinctSongs", stringResource(R.string.stats_unique_songs), Modifier.weight(1f))
                }
            }

            if (streak > 1) item(key = "streak") {
                BasicText(
                    text = stringResource(R.string.stats_streak, streak),
                    style = typography.xs.semiBold.center.copy(color = colorPalette.accent),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
            }

            item(key = "songs_h") { SectionTitle(stringResource(R.string.stats_top_songs)) }
            itemsIndexed(topSongs, key = { _, s -> "song_${s.song.id}" }) { i, s ->
                StatRow(
                    rank = i + 1,
                    artworkUri = s.song.thumbnailUrl?.thumbnail(128),
                    title = s.song.title,
                    subtitle = s.song.artistsText.orEmpty(),
                    trailing = "×${s.playCount}"
                )
            }

            item(key = "artists_h") { SectionTitle(stringResource(R.string.stats_top_artists)) }
            itemsIndexed(topArtists, key = { _, a -> "artist_${a.artist.id}" }) { i, a ->
                StatRow(
                    rank = i + 1,
                    artworkUri = a.artist.thumbnailUrl?.thumbnail(128) ?: artistImages[a.artist.id],
                    title = a.artist.name.orEmpty(),
                    subtitle = formatListenTime(a.playTimeMs),
                    trailing = "×${a.playCount}",
                    circular = true
                )
            }

            item(key = "albums_h") { SectionTitle(stringResource(R.string.stats_top_albums)) }
            itemsIndexed(topAlbums, key = { _, a -> "album_${a.album.id}" }) { i, a ->
                StatRow(
                    rank = i + 1,
                    artworkUri = a.album.thumbnailUrl?.thumbnail(128) ?: albumImages[a.album.id],
                    title = a.album.title.orEmpty(),
                    subtitle = a.album.authorsText.orEmpty(),
                    trailing = "×${a.playCount}"
                )
            }

            if (seasons.any { it.second > 0 }) {
                item(key = "seasons_h") { SectionTitle(stringResource(R.string.stats_by_season)) }
                item(key = "seasons") {
                    val max = seasons.maxOf { it.second }.coerceAtLeast(1L)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        seasons.forEach { (nameRes, ms) -> MeterBar(stringResource(nameRes), ms, max) }
                    }
                }
            }

            if (byDevice.isNotEmpty()) {
                item(key = "devices_h") { SectionTitle(stringResource(R.string.stats_by_device)) }
                item(key = "devices") {
                    val max = byDevice.maxOf { it.playTimeMs }.coerceAtLeast(1L)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        byDevice.forEach { d -> MeterBar(d.device, d.playTimeMs, max) }
                    }
                }
            }

            if (genres.isNotEmpty()) {
                item(key = "genres_h") { SectionTitle(stringResource(R.string.stats_top_genres)) }
                item(key = "genres") {
                    val max = genres.maxOf { it.second }.coerceAtLeast(1L)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        genres.forEach { (name, ms) -> MeterBar(name, ms, max) }
                    }
                }
            }

            if (slots.any { it.second > 0 }) {
                item(key = "slots_h") { SectionTitle(stringResource(R.string.stats_by_time)) }
                item(key = "slots") {
                    val max = slots.maxOf { it.second }.coerceAtLeast(1L)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        slots.forEach { (nameRes, ms) -> MeterBar(stringResource(nameRes), ms, max) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val (_, typography) = LocalAppearance.current
    BasicText(
        text = text,
        style = typography.xs.semiBold,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun StatBubble(value: String, label: String, modifier: Modifier = Modifier) {
    val (colorPalette, typography) = LocalAppearance.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(horizontal = 4.dp)) {
        BasicText(text = value, style = typography.m.semiBold.center.copy(color = colorPalette.accent), maxLines = 1)
        BasicText(text = label, style = typography.xxs.secondary.center)
    }
}

@Composable
private fun StatRow(
    rank: Int,
    artworkUri: String?,
    title: String,
    subtitle: String,
    trailing: String,
    circular: Boolean = false
) {
    val (colorPalette, typography) = LocalAppearance.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        BasicText(
            text = "$rank",
            style = typography.xs.semiBold.center.copy(color = colorPalette.textSecondary),
            modifier = Modifier.width(24.dp)
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(if (circular) CircleShape else 6.dp.roundedShape)
                .background(colorPalette.background1)
        ) {
            AsyncImage(model = artworkUri, contentDescription = null, modifier = Modifier.size(44.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            BasicText(text = title, style = typography.xs.semiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) BasicText(
                text = subtitle,
                style = typography.xxs.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicText(text = trailing, style = typography.xxs.secondary, maxLines = 1)
    }
}

@Composable
private fun MeterBar(name: String, ms: Long, max: Long) {
    val (colorPalette, typography) = LocalAppearance.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            BasicText(text = name, style = typography.xs.semiBold, modifier = Modifier.weight(1f))
            BasicText(text = formatListenTime(ms), style = typography.xxs.secondary)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(6.dp)
                .clip(3.dp.roundedShape)
                .background(colorPalette.background1)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = (ms.toFloat() / max).coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(3.dp.roundedShape)
                    .background(colorPalette.accent)
            )
        }
    }
}

private fun formatListenTime(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "$h h $m min" else "$m min"
}
