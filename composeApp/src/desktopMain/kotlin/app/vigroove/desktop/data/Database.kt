package app.vigroove.desktop.data

import app.vigroove.core.data.enums.AlbumSortBy
import app.vigroove.core.data.enums.ArtistSortBy
import app.vigroove.core.data.enums.PlaylistSortBy
import app.vigroove.core.data.enums.SongSortBy
import app.vigroove.core.data.enums.SortOrder
import app.vigroove.core.data.isRadio
import app.vigroove.core.database.DatabaseAccessor
import app.vigroove.core.database.buildDatabase
import app.vigroove.core.database.models.Album
import app.vigroove.core.database.models.Artist
import app.vigroove.core.database.models.Event
import app.vigroove.core.database.models.Info
import app.vigroove.core.database.models.Lyrics
import app.vigroove.core.database.models.Playlist
import app.vigroove.core.database.models.PlaylistPreview
import app.vigroove.core.database.models.SearchQuery
import app.vigroove.core.database.models.Song
import app.vigroove.core.database.models.SongAlbumMap
import app.vigroove.core.database.models.SongArtistMap
import app.vigroove.core.database.models.SongPlaylistMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fachada de la base de datos Room (KMP) para el escritorio. Las lecturas exponen los [Flow]
 * del DAO tal cual; las escrituras (que en Room-KMP son `suspend`) se lanzan en un scope IO.
 */
object Database {
    private val instance by lazy { buildDatabase() }
    private val dao: DatabaseAccessor get() = instance.database
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---- Lecturas (Flow) ----
    fun songs(sortBy: SongSortBy, sortOrder: SortOrder, isLocal: Boolean = false): Flow<List<Song>> =
        dao.songs(sortBy, sortOrder, isLocal)

    fun favorites(sortBy: SongSortBy, sortOrder: SortOrder): Flow<List<Song>> =
        dao.favorites(sortBy, sortOrder)

    /**
     * Temas de este artista que YA están en la biblioteca (los que se han reproducido o guardado).
     *
     * La consulta llevaba escrita desde el principio en el DAO y no la llamaba nadie. Da la sección
     * "Library" de la pantalla de artista, que además funciona sin conexión.
     */
    fun artistSongs(artistId: String): Flow<List<Song>> = dao.artistSongs(artistId)

    fun artists(sortBy: ArtistSortBy, sortOrder: SortOrder): Flow<List<Artist>> =
        dao.artists(sortBy, sortOrder)

    fun albums(sortBy: AlbumSortBy, sortOrder: SortOrder): Flow<List<Album>> =
        dao.albums(sortBy, sortOrder)

    fun playlistPreviews(sortBy: PlaylistSortBy, sortOrder: SortOrder): Flow<List<PlaylistPreview>> =
        dao.playlistPreviews(sortBy, sortOrder)

    fun playlist(id: Long): Flow<Playlist?> = dao.playlist(id)

    fun playlistSongs(id: Long): Flow<List<Song>> = dao.playlistSongs(id)

    /** Portadas de los 4 primeros temas de una playlist: alimentan el mosaico 2×2 de `PlaylistItem`. */
    fun playlistThumbnailUrls(id: Long): Flow<List<String>> = dao.playlistThumbnailUrls(id)

    fun trending(limit: Int = 3): Flow<List<Song>> = dao.trending(limit)

    // Playlists integradas: Top (por tiempo reproducido) e Historial. (Favoritos ya arriba; Offline se filtra
    // en la pantalla con DownloadManager sobre `songs`.)
    fun songsByPlayTime(limit: Int = 100): Flow<List<Song>> = dao.songsByPlayTimeDesc(limit)

    fun history(size: Int = 100): Flow<List<Song>> = dao.history(size)

    // Letras cacheadas en BD (evita re-descargar en cada reproducción).
    fun lyrics(songId: String): Flow<Lyrics?> = dao.lyrics(songId)

    fun upsertLyrics(lyrics: Lyrics) { scope.launch { dao.upsert(lyrics) } }

    fun clearLyrics() { scope.launch { dao.clearLyrics() } }

    /** Tira la letra cacheada de un tema (para re-descargarla). */
    fun clearLyricsFor(songId: String) { scope.launch { dao.clearLyricsFor(songId) } }

    fun song(id: String): Flow<Song?> = dao.song(id)

    fun likedAt(songId: String): Flow<Long?> = dao.likedAt(songId)

    // ---- Blacklist ("ocultar tema") ----
    //
    // La columna `Song.blacklisted` existía desde el principio con 5 métodos de DAO y **cero filas a true**:
    // no había forma de marcar nada ni consulta que lo mirara. Ahora se puede ocultar un tema desde su menú
    // y las recomendaciones (`trending` → Quick Picks) lo respetan, como en el original. NO desaparece de tu
    // biblioteca: ocultar significa "no me lo sugieras más", no "bórralo".
    fun blacklisted(songId: String): Flow<Boolean> = dao.blacklisted(songId)

    fun blacklistLength(): Flow<Int> = dao.blacklistLength()

    /** Oculta el tema (o lo devuelve). Se inserta la fila si no existía, como en `like`. */
    fun toggleBlacklist(song: Song) {
        if (song.id.isRadio()) return // una emisora no es un tema: ver `like`
        scope.launch {
            dao.insert(song)
            dao.toggleBlacklist(song.id)
        }
    }

    fun resetBlacklist() {
        scope.launch { dao.resetBlacklist() }
    }

    fun album(id: String): Flow<Album?> = dao.album(id)

    fun artist(id: String): Flow<Artist?> = dao.artist(id)

    /** Busca en la biblioteca por título o artista. [query] debe traer ya los `%` (`"%rosalia%"`). */
    fun search(query: String): Flow<List<Song>> = dao.search(query)

    // Historial de búsqueda.
    fun queries(query: String): Flow<List<SearchQuery>> = dao.queries(query)

    fun queriesCount(): Flow<Int> = dao.queriesCount()

    fun clearQueries() { scope.launch { dao.clearQueries() } }

    // Playlist remota guardada en la biblioteca (observa el estado por su browseId de YouTube).
    fun playlistByBrowseId(browseId: String): Flow<Playlist?> = dao.playlistByBrowseId(browseId)

    // ---- Escrituras (fire-and-forget en IO) ----
    fun insert(song: Song) { scope.launch { dao.insert(song) } }

    fun delete(song: Song) { scope.launch { dao.delete(song) } }

    /**
     * Marca/desmarca "me gusta".
     *
     * `dao.like` es un `UPDATE ... WHERE id=:songId` y la fila del tema **solo existe si se ha reproducido**
     * (la crea `insertPlayed`). Así que dar like a algo que no has escuchado afectaba a 0 filas y **se perdía
     * en silencio** (ni se marcaba el corazón). Si el UPDATE no toca nada, se crea la fila ya con el like —
     * es lo que hace el original (`if (Database.like(...) != 0) return; Database.insert(...)`).
     */
    fun like(song: Song, likedAt: Long?) {
        // Una RADIO no se marca como favorita: insertaría una fila `Song` con id `radio:…` que saldría en
        // Canciones y en Favoritos, y las consultas solo filtran `local:`. Para eso está su propia lista.
        // El guard va aquí y no solo en la interfaz porque al like se llega por cuatro sitios: el botón del
        // reproductor, el menú del tema, el de la cola y el atajo de teclado.
        if (song.id.isRadio()) return
        scope.launch {
            if (dao.like(song.id, likedAt) == 0) dao.insert(song.copy(likedAt = likedAt))
        }
    }

    /**
     * Invierte el "me gusta" de un tema leyendo primero su estado actual.
     *
     * Lo necesita quien no está observando ya el `likedAt` del tema —el atajo de teclado, por ejemplo—: sin
     * esto habría que montar un colector solo para saber si toca poner o quitar. La lectura y la escritura
     * van en la MISMA corrutina, así que no hay ventana entre consultar y decidir.
     */
    fun toggleLike(song: Song) {
        if (song.id.isRadio()) return
        scope.launch {
            val liked = dao.likedAt(song.id).first() != null
            val likedAt = if (liked) null else System.currentTimeMillis()
            if (dao.like(song.id, likedAt) == 0) dao.insert(song.copy(likedAt = likedAt))
        }
    }

    fun updateDurationText(songId: String, durationText: String) {
        scope.launch { dao.updateDurationText(songId, durationText) }
    }

    /**
     * Registra un LOTE de temas de la biblioteca local: crea los nuevos y, en los que ya estaban,
     * **refresca solo** los metadatos del fichero (título/artista/duración/carátula) sin tocar sus
     * "me gusta" ni su tiempo escuchado.
     *
     * Es `suspend` y va por lotes a propósito: antes se llamaba fichero a fichero y cada llamada lanzaba
     * SU PROPIA corrutina, así que escanear una carpeta grande soltaba miles de corrutinas compitiendo por
     * la BD y el escaneo terminaba "por su cuenta", sin que nadie supiera cuándo. Ahora el escáner espera
     * a cada lote y controla el ritmo.
     */
    suspend fun upsertScannedSongs(songs: List<Song>) = dao.upsertScannedSongs(songs)

    /** Ids guardados que empiezan EXACTAMENTE por [prefix]. */
    suspend fun songIdsWithPrefix(prefix: String): List<String> =
        // El LIKE trata los `_`/`%` del path como COMODINES (y no distingue mayúsculas), así que puede devolver
        // temas de una carpeta hermana: `/music/live_2020` casaría `/music/livex2020`. El startsWith lo acota.
        dao.songIdsLike("$prefix%").filter { it.startsWith(prefix) }

    /** Borra temas de la biblioteca, con sus "me gusta" y sus huecos en playlists. Ver `idsToPrune`. */
    suspend fun deleteSongs(ids: List<String>) = ids.forEach { dao.deleteSongById(it) }

    /** Guarda una búsqueda en el historial. No hace nada si el usuario lo tiene pausado en Ajustes. */
    fun insert(searchQuery: SearchQuery) {
        if (DataPreferences.pauseSearchHistory) return
        scope.launch { dao.insert(searchQuery) }
    }

    fun delete(searchQuery: SearchQuery) { scope.launch { dao.delete(searchQuery) } }

    // Bookmark/favorito de álbum y artista (upsert crea la fila si no existe; toggle vía bookmarkedAt).

    /**
     * Guarda (o actualiza) un álbum y, opcionalmente, **sus temas con la posición que ocupan en el disco**.
     *
     * El mapa se pasaba siempre vacío, así que `SongAlbumMap.position` estaba a NULL en las 32 filas de la
     * BD real. Eso no era solo un dato que faltara: `albumSongs()` filtra por `WHERE position IS NOT NULL`,
     * de modo que **devolvía 0 temas siempre** y la consulta no servía para nada. Marcar un álbum ahora
     * guarda su tracklist, con lo que además queda consultable sin conexión.
     *
     * Las canciones se insertan ANTES que el mapa: `SongAlbumMap.songId` es clave foránea de `Song`.
     */
    fun upsertAlbum(album: Album, songs: List<Song> = emptyList()) {
        scope.launch {
            songs.forEach { dao.insert(it) }
            dao.upsert(
                album,
                songs.mapIndexed { index, song ->
                    SongAlbumMap(songId = song.id, albumId = album.id, position = index)
                }
            )
        }
    }

    fun upsertArtist(artist: Artist) { scope.launch { dao.upsert(artist) } }

    /**
     * Registra un tema reproducido y (si se conocen) sus enlaces a artista/álbum, TODO en una sola
     * corrutina y en orden (Song → Artist+map → Album+map) para no violar las claves foráneas de los maps.
     */
    fun insertPlayed(song: Song, artistId: String?, artistName: String?, albumId: String?) {
        scope.launch {
            dao.insert(song)
            if (artistId != null) {
                dao.insert(listOf(Artist(id = artistId, name = artistName)), listOf(SongArtistMap(song.id, artistId)))
            }
            if (albumId != null) {
                dao.insert(Album(id = albumId), SongAlbumMap(song.id, albumId, position = null))
            }
        }
    }

    /**
     * Registra que [songId] sonó [playTimeMs] ms: incrementa su tiempo total (alimenta la playlist
     * **Top**) e inserta un evento (alimenta el **Historial**). `Event` tiene FK a `Song`, así que la fila
     * del tema debe existir — la crea [insertPlayed] al empezar a reproducirlo.
     *
     * Las dos escrituras son INDEPENDIENTES y cada una respeta su ajuste: se puede pausar el historial
     * y seguir acumulando tiempo escuchado, o al revés (es como lo separa el original).
     */
    fun recordPlayback(songId: String, playTimeMs: Long) {
        scope.launch { recordPlaybackNow(songId, playTimeMs) }
    }

    /**
     * Igual que [recordPlayback] pero **espera** a que la BD confirme.
     *
     * Lo usa el CIERRE de la app: `recordPlayback` lanza la escritura y no la espera, así que al salir la JVM
     * se moría antes de que llegara a disco y **el último tema escuchado se perdía siempre** (ni Historial ni
     * tiempo para el "Top").
     */
    suspend fun recordPlaybackNow(songId: String, playTimeMs: Long) {
        if (closed) return
        if (!DataPreferences.pausePlaytime) {
            runCatching { dao.incrementTotalPlayTimeMs(songId, playTimeMs) }
        }
        if (!DataPreferences.pauseHistory) {
            runCatching {
                dao.insert(
                    Event(songId = songId, timestamp = System.currentTimeMillis(), playTime = playTimeMs)
                )
            }
        }
    }

    /** Vacía el historial de reproducción (los `Event`); no toca los temas ni sus "me gusta". */
    fun clearEvents() { scope.launch { dao.clearEvents() } }

    fun eventsCount(): Flow<Int> = dao.eventsCount()

    /**
     * Vuelca el WAL al fichero principal (`PRAGMA wal_checkpoint(FULL)`).
     *
     * **Imprescindible antes de copiar `data.db`** (backup) y antes de sobrescribirlo (restaurar): la BD va
     * en modo WAL, así que los cambios recientes viven en `data.db-wal` y NO en `data.db`. Sin esto, un
     * backup sale incompleto y hasta resucita filas ya borradas.
     */
    suspend fun checkpoint() = dao.checkpoint()

    @Volatile private var closed = false

    /**
     * Espera a las escrituras en marcha, vuelca el WAL y **cierra** la base de datos. Hace falta antes de
     * sustituir `data.db`: Windows no deja reemplazar un fichero que sigue abierto.
     *
     * No tiene vuelta atrás: después de esto la app solo puede cerrarse. Bloquea; llamar desde IO.
     */
    fun close() {
        if (closed) return
        runBlocking {
            withTimeoutOrNull(CLOSE_TIMEOUT_MS) { scope.coroutineContext.job.children.toList().joinAll() }
            closed = true
            scope.cancel()
            dao.checkpoint()
        }
        instance.close()
    }

    private const val CLOSE_TIMEOUT_MS = 5_000L

    suspend fun songArtistInfo(songId: String): List<Info> = dao.songArtistInfo(songId)

    suspend fun songAlbumInfo(songId: String): Info? = dao.songAlbumInfo(songId)

    // ---- Playlists (escrituras) ----
    /** Crea una playlist local vacía. */
    fun createPlaylist(name: String) { scope.launch { dao.insert(Playlist(name = name)) } }

    /**
     * Guarda una playlist REMOTA (de YouTube) en la biblioteca: crea una playlist local con su [browseId]/
     * [thumbnail] y le copia todos los [songs]. Si ya estaba guardada (mismo browseId), no hace nada.
     */
    fun savePlaylist(name: String, browseId: String, thumbnail: String?, songs: List<Song>) {
        scope.launch {
            if (dao.findPlaylistByBrowseId(browseId) != null) return@launch
            val playlistId = dao.insert(Playlist(name = name, browseId = browseId, thumbnail = thumbnail))
            // Sin repetidos ANTES de numerar: la tabla no admite dos veces el mismo tema y el segundo se
            // descartaba dejando un hueco en las posiciones.
            songs.distinctBy { it.id }.forEachIndexed { index, song ->
                dao.insert(song)
                dao.insert(SongPlaylistMap(song.id, playlistId, index))
            }
        }
    }

    /**
     * Crea una playlist local a partir de un import de otra plataforma (Spotify/Deezer): sus temas ya
     * vienen emparejados con YouTube Music. Sin `browseId` (no es una playlist de YouTube), así que
     * importar dos veces crea dos playlists — es predecible y lo decide el usuario.
     */
    fun importPlaylist(name: String, thumbnail: String?, songs: List<Song>) {
        scope.launch {
            val playlistId = dao.insert(Playlist(name = name, thumbnail = thumbnail))
            songs.distinctBy { it.id }.forEachIndexed { index, song ->
                dao.insert(song)
                dao.insert(SongPlaylistMap(song.id, playlistId, index))
            }
        }
    }

    /** Renombra/actualiza una playlist. */
    fun update(playlist: Playlist) { scope.launch { dao.update(playlist) } }

    /** Borra una playlist (CASCADE elimina sus `SongPlaylistMap`). */
    fun delete(playlist: Playlist) { scope.launch { dao.delete(playlist) } }

    /**
     * Añade un tema a una playlist existente (garantiza la fila `Song`). Va al final: [position] suele ser el
     * número de temas, que en una playlist con huecos en la numeración ya puede estar ocupada.
     */
    fun addToPlaylist(song: Song, playlistId: Long, position: Int) {
        if (song.id.isRadio()) return
        scope.launch {
            dao.insert(song)
            dao.insert(SongPlaylistMap(song.id, playlistId, maxOf(position, dao.nextPlaylistPosition(playlistId))))
        }
    }

    /** Crea una playlist nueva llamada [name] y le añade [song] como primer tema. */
    fun addToNewPlaylist(song: Song, name: String) {
        if (song.id.isRadio()) return
        scope.launch {
            val playlistId = dao.insert(Playlist(name = name))
            dao.insert(song)
            dao.insert(SongPlaylistMap(song.id, playlistId, 0))
        }
    }

    /** Quita un tema de la playlist y renumera el resto. Se identifica por id: [position] puede no cuadrar. */
    @Suppress("UnusedParameter")
    fun removeFromPlaylist(songId: String, playlistId: Long, position: Int) {
        scope.launch { dao.removePlaylistSong(playlistId, songId) }
    }

    /** Reordena la playlist: el tema que se ve en la fila [fromPosition] pasa a la [toPosition]. */
    fun movePlaylistSong(playlistId: Long, fromPosition: Int, toPosition: Int) {
        scope.launch { dao.movePlaylistSong(playlistId, fromPosition, toPosition) }
    }
}
