package app.vigroove.core.database

import androidx.room.Room
import androidx.room.RoomDatabase
import app.vigroove.core.data.AppDirs
import java.io.File

/**
 * Fichero de la BD. **Lo expone quien la abre**, y el backup/restore de Ajustes lee de aquí en vez de
 * reconstruir la ruta por su cuenta: antes estaba escrita en DOS sitios, así que cambiar una y olvidar la
 * otra habría hecho que el backup leyera/escribiera un fichero distinto al real, sin avisar.
 */
val databaseFile: File get() = File(AppDirs.data, "data.db")

internal actual fun databaseBuilder(): RoomDatabase.Builder<DatabaseInitializer> =
    Room.databaseBuilder<DatabaseInitializer>(name = databaseFile.absolutePath)
