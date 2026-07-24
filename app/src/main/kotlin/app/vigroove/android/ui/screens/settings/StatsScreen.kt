package app.vigroove.android.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.android.utils.thumbnail
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import coil3.compose.AsyncImage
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
        contentPadding = PaddingValues(bottom = 16.dp)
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
                    artworkUri = a.artist.thumbnailUrl?.thumbnail(128),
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
                    artworkUri = a.album.thumbnailUrl?.thumbnail(128),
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
