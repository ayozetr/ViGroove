package app.vigroove.android.utils

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import app.vigroove.android.Database
import app.vigroove.android.DatabaseDependency
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

private const val HEADER_SIZE = 100
private const val USER_VERSION_OFFSET = 60
private const val WAL_SUFFIX = "-wal"

private val sqliteMagic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
private val requiredTables = listOf("Song", "Playlist")

/** El `user_version` que declara la cabecera de un fichero SQLite, o null si no es uno. */
internal fun sqliteUserVersion(header: ByteArray): Int? {
    if (header.size < HEADER_SIZE) return null
    if (!header.copyOf(sqliteMagic.size).contentEquals(sqliteMagic)) return null

    return ByteBuffer.wrap(header, USER_VERSION_OFFSET, Int.SIZE_BYTES).int
}

/**
 * Pone [restored] en el sitio de [live]. El `-wal` viejo se borra ANTES: si sobreviviera, SQLite aplicaría
 * las páginas de la base anterior sobre la nueva.
 */
internal fun replaceDatabase(restored: File, live: File) {
    listOf(WAL_SUFFIX, "-shm", "-journal").forEach { File(live.path + it).delete() }
    check(restored.renameTo(live)) { "Could not move the restored database into place" }
}

/**
 * Sustituye la base de datos por la copia de [input]. Bloqueante.
 *
 * Todo lo que puede fallar ocurre sobre un fichero aparte y con la base actual abierta: si la copia no vale,
 * se lanza una excepción y no se ha tocado nada. La base anterior se guarda como `data.db.previous`.
 *
 * Al volver, Room está cerrado: hay que terminar el proceso.
 */
fun Context.restoreDatabase(input: InputStream) {
    val live = getDatabasePath(DatabaseDependency.NAME)
    val incoming = File("${live.path}.restore")
    // Fuera de las copias de seguridad del sistema: lleva dentro las sesiones de Piped.
    val previous = File(noBackupFilesDir, "${live.name}.previous")
    val current = DatabaseDependency.instance

    runCatching {
        SQLiteDatabase.deleteDatabase(incoming)
        incoming.outputStream().use { input.copyTo(it) }

        validate(incoming, supportedVersion = current.openHelper.readableDatabase.version)
        migrate(incoming.name)

        Database.checkpoint()
        // Dentro de una transacción para que nadie escriba mientras se copia.
        current.runInTransaction(
            Runnable {
                SQLiteDatabase.deleteDatabase(previous)
                live.copyTo(previous, overwrite = true)
                File(live.path + WAL_SUFFIX)
                    .takeIf { it.exists() }
                    ?.copyTo(File(previous.path + WAL_SUFFIX), overwrite = true)
            }
        )
    }.onFailure { SQLiteDatabase.deleteDatabase(incoming) }.getOrThrow()

    current.close()
    replaceDatabase(restored = incoming, live = live)
}

private fun validate(file: File, supportedVersion: Int) {
    val header = ByteArray(HEADER_SIZE)
    DataInputStream(file.inputStream()).use { it.readFully(header) }

    val version = requireNotNull(sqliteUserVersion(header)) { "Not a SQLite database" }
    require(version in 1..supportedVersion) { "Unsupported database version $version" }

    SQLiteDatabase.openDatabase(
        file.path,
        null,
        SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        DatabaseErrorHandler { }
    ).use { db ->
        db.rawQuery("PRAGMA integrity_check", null).use {
            require(it.moveToFirst() && it.getString(0) == "ok") { "The database is corrupted" }
        }

        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        require(tables.containsAll(requiredTables)) { "Not a ViGroove database" }
    }
}

// Room comprueba el esquema entero al abrir. Haciéndolo aquí, una copia que no encaja se rechaza ahora y no
// en el siguiente arranque, que ya no tendría arreglo desde la app.
private fun migrate(name: String) {
    val room = DatabaseDependency
        .builder(name)
        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .build()

    try {
        check(room.openHelper.writableDatabase.isOpen)
    } finally {
        room.close()
    }
}
