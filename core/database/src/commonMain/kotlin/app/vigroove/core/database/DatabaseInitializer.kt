package app.vigroove.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.vigroove.core.database.models.Album
import app.vigroove.core.database.models.Artist
import app.vigroove.core.database.models.Event
import app.vigroove.core.database.models.Format
import app.vigroove.core.database.models.Lyrics
import app.vigroove.core.database.models.PipedSession
import app.vigroove.core.database.models.Playlist
import app.vigroove.core.database.models.QueuedMediaItem
import app.vigroove.core.database.models.SearchQuery
import app.vigroove.core.database.models.Song
import app.vigroove.core.database.models.SongAlbumMap
import app.vigroove.core.database.models.SongArtistMap
import app.vigroove.core.database.models.SongPlaylistMap
import app.vigroove.core.database.models.SortedSongPlaylistMap
import kotlinx.coroutines.Dispatchers

/**
 * Versión del esquema. Vive aquí, pegada a la anotación que la usa, porque **quien restaura un backup tiene
 * que poder compararla** (`SettingsScreenDesktop.validateDatabase`): SQLite la guarda en su `user_version`,
 * y aquí no hay migraciones declaradas, así que abrir una BD de otra versión revienta.
 *
 * Si algún día sube: **hacen falta migraciones**, no solo cambiar este número.
 */
const val DATABASE_VERSION = 1

@Database(
    entities = [
        Song::class,
        SongPlaylistMap::class,
        Playlist::class,
        Artist::class,
        SongArtistMap::class,
        Album::class,
        SongAlbumMap::class,
        SearchQuery::class,
        QueuedMediaItem::class,
        Format::class,
        Event::class,
        Lyrics::class,
        PipedSession::class
    ],
    views = [SortedSongPlaylistMap::class],
    version = DATABASE_VERSION,
    exportSchema = false
)
@TypeConverters(Converters::class)
@ConstructedBy(DatabaseCtor::class)
abstract class DatabaseInitializer : RoomDatabase() {
    abstract val database: DatabaseAccessor
}

@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object DatabaseCtor : RoomDatabaseConstructor<DatabaseInitializer> {
    override fun initialize(): DatabaseInitializer
}

internal expect fun databaseBuilder(): RoomDatabase.Builder<DatabaseInitializer>

fun buildDatabase(): DatabaseInitializer = databaseBuilder()
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .build()
