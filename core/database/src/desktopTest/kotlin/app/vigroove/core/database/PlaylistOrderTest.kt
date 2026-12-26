package app.vigroove.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.vigroove.core.database.models.Playlist
import app.vigroove.core.database.models.Song
import app.vigroove.core.database.models.SongPlaylistMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Las playlists guardadas con temas repetidos tienen huecos en la numeración: 0, 2, 5… */
class PlaylistOrderTest {
    private val db = Room.inMemoryDatabaseBuilder<DatabaseInitializer>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
    private val dao = db.database

    @AfterTest
    fun close() = db.close()

    private suspend fun playlistWithGaps(): Long {
        val id = dao.insert(Playlist(name = "p"))
        listOf("a" to 0, "b" to 2, "c" to 5, "d" to 6).forEach { (song, position) ->
            dao.insert(Song(id = song, title = song, durationText = null, thumbnailUrl = null))
            dao.insert(SongPlaylistMap(song, id, position))
        }
        return id
    }

    private suspend fun order(id: Long) = dao.playlistSongs(id).first().map { it.id }

    private suspend fun positions(id: Long) = dao.playlistMaps(id).map { it.position }

    @Test
    fun `mover va por la fila que se ve y no por la posicion guardada`() = runBlocking {
        val id = playlistWithGaps()
        dao.movePlaylistSong(id, from = 1, to = 3)
        assertEquals(listOf("a", "c", "d", "b"), order(id))
        assertEquals(listOf(0, 1, 2, 3), positions(id))
        dao.movePlaylistSong(id, from = 3, to = 0)
        assertEquals(listOf("b", "a", "c", "d"), order(id))
    }

    @Test
    fun `mover fuera de rango no toca nada`() = runBlocking {
        val id = playlistWithGaps()
        dao.movePlaylistSong(id, from = 1, to = 4)
        assertEquals(listOf(0, 2, 5, 6), positions(id))
    }

    @Test
    fun `quitar borra ese tema y cierra los huecos`() = runBlocking {
        val id = playlistWithGaps()
        dao.removePlaylistSong(id, "b")
        assertEquals(listOf("a", "c", "d"), order(id))
        assertEquals(listOf(0, 1, 2), positions(id))
    }

    @Test
    fun `lo nuevo va detras de la ultima posicion`() = runBlocking {
        assertEquals(7, dao.nextPlaylistPosition(playlistWithGaps()))
        assertEquals(0, dao.nextPlaylistPosition(dao.insert(Playlist(name = "vacia"))))
    }
}
