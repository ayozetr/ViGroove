package app.vigroove.desktop.data

import java.io.File
import app.vigroove.core.data.AppDirs

/** Carpeta de descargas offline. La raíz la decide [AppDirs] (única para toda la app). */
val downloadsDir: File by lazy { File(AppDirs.data, "downloads").apply { mkdirs() } }
