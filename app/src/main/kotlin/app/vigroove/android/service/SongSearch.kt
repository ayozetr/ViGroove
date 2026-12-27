package app.vigroove.android.service

import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.SearchBody
import app.vigroove.providers.innertube.requests.searchPage
import app.vigroove.providers.innertube.utils.from

/** Las canciones que da YouTube Music para [query], o ninguna si no contesta. */
internal suspend fun searchSongs(query: String): List<Innertube.SongItem> = Innertube.searchPage(
    body = SearchBody(query = query, params = Innertube.SearchFilter.Song.value),
    fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
)
    ?.getOrNull()
    ?.items
    .orEmpty()
