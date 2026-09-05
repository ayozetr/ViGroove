package app.vigroove.compose.preferences

import app.vigroove.core.data.AppDirs
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Backend de [PreferencesStorage] para desktop respaldado por un fichero `.properties`
 * en `$XDG_CONFIG_HOME/ViGroove/` (o `~/.config/ViGroove/`).
 */
class FilePreferencesStorage(name: String) : PreferencesStorage {
    private companion object {
        const val SET_DELIMITER = ""

        /** Cuánto se espera a que amaine la ráfaga antes de escribir de verdad. Ver [persist]. */
        const val WRITE_DELAY_MS = 300L

        /** Un solo hilo para todos los ficheros: esto escribe muy de tarde en tarde. */
        val writer = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "preferences-writer").apply { isDaemon = true }
        }

        /**
         * Todas las instancias, para poder volcarlas al salir.
         *
         * Hace falta **porque** las escrituras van diferidas: sin esto, cerrar la app dentro de la ventana
         * de espera perdería el último ajuste tocado — justo el que el usuario acaba de cambiar.
         */
        val instances = CopyOnWriteArrayList<FilePreferencesStorage>()

        init {
            Runtime.getRuntime().addShutdownHook(Thread { instances.forEach { it.flush() } })
        }
    }

    /**
     * La carpeta la decide [AppDirs], como el resto de la app.
     *
     * Antes se resolvía aquí a mano y **sin** el `takeIf { isNotBlank() }` que sí tenían las demás rutas:
     * con `XDG_CONFIG_HOME` definida pero vacía (habitual en contenedores y en algunas sesiones gráficas)
     * el fichero acababa en `/ViGroove/$name.properties`, y como [flush] no llevaba `runCatching`,
     * **cada cambio de ajuste lanzaba una excepción**.
     */
    private val file = File(AppDirs.config, "$name.properties")
    private val props = Properties()
    private val listeners = CopyOnWriteArrayList<PreferencesChangeListener>()

    init {
        if (file.exists()) file.inputStream().use { props.load(it) }
        instances += this
    }

    private var pending: ScheduledFuture<*>? = null

    /**
     * Agenda la escritura, **agrupando las ráfagas**.
     *
     * Cada `set` de una preferencia acaba aquí, y escribir reescribe el `.properties` ENTERO. Con un
     * slider eso son 60+ reescrituras por segundo mientras arrastras (y hasta el doble en el ecualizador,
     * que además marca el preset como personalizado). No bloqueaba la interfaz —los `set` van por
     * `Dispatchers.Default`, no por el hilo de UI— pero es tirar trabajo y E/S a la basura para guardar
     * valores intermedios que nadie va a leer nunca.
     *
     * Con la espera, arrastrar un slider entero deja **una** escritura. Lo que sí importa: el valor vive
     * en memoria desde el `set`, así que leerlo justo después ya devuelve el nuevo — el retraso es solo
     * del disco. Y el volcado al salir cubre el cierre a medias.
     */
    private fun persist() {
        synchronized(this) {
            pending?.cancel(false)
            pending = writer.schedule({ flush() }, WRITE_DELAY_MS, TimeUnit.MILLISECONDS)
        }
    }

    /**
     * Escribe YA lo que haya pendiente. Lo llama el hook de cierre.
     *
     * La escritura es ATÓMICA: a un temporal en la misma carpeta y luego `move`. Escribiendo encima del
     * fichero bueno (`outputStream()` trunca y después rellena) un corte de luz o un `kill -9` en ese
     * instante dejaba un `.properties` **truncado**, y como `props.load` no falla con un fichero a medias,
     * el usuario se encontraba los ajustes a medio borrar sin ningún aviso.
     */
    @Synchronized
    fun flush() {
        pending?.cancel(false)
        pending = null
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = Files.createTempFile(file.parentFile.toPath(), file.name, ".tmp")
            try {
                Files.newOutputStream(tmp).use { props.store(it, "ViGroove preferences") }
                runCatching {
                    Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                }.getOrElse {
                    // Algunos sistemas de ficheros no soportan ATOMIC_MOVE con REPLACE: move normal.
                    Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
    }

    override fun getBoolean(key: String, default: Boolean) =
        props.getProperty(key)?.toBooleanStrictOrNull() ?: default

    override fun getString(key: String, default: String?): String? = props.getProperty(key) ?: default

    override fun getInt(key: String, default: Int) = props.getProperty(key)?.toIntOrNull() ?: default

    override fun getFloat(key: String, default: Float) = props.getProperty(key)?.toFloatOrNull() ?: default

    override fun getLong(key: String, default: Long) = props.getProperty(key)?.toLongOrNull() ?: default

    override fun getStringSet(key: String, default: Set<String>?): Set<String>? {
        val raw = props.getProperty(key) ?: return default
        return if (raw.isEmpty()) emptySet() else raw.split(SET_DELIMITER).toSet()
    }

    override fun edit(commit: Boolean, block: PreferencesEditor.() -> Unit) {
        val changed = mutableListOf<String>()
        val editor = object : PreferencesEditor {
            override fun putBoolean(key: String, value: Boolean) = put(key, value.toString())
            override fun putString(key: String, value: String?) =
                if (value == null) remove(key) else put(key, value)
            override fun putInt(key: String, value: Int) = put(key, value.toString())
            override fun putFloat(key: String, value: Float) = put(key, value.toString())
            override fun putLong(key: String, value: Long) = put(key, value.toString())
            override fun putStringSet(key: String, value: Set<String>?) =
                if (value == null) remove(key) else put(key, value.joinToString(SET_DELIMITER))

            private fun put(key: String, value: String) {
                props.setProperty(key, value)
                changed += key
            }

            private fun remove(key: String) {
                props.remove(key)
                changed += key
            }
        }
        editor.block()
        persist()
        changed.forEach { key -> listeners.forEach { it.onChange(this, key) } }
    }

    override fun registerOnChangeListener(listener: PreferencesChangeListener) {
        listeners.add(listener)
    }

    override fun unregisterOnChangeListener(listener: PreferencesChangeListener) {
        listeners.remove(listener)
    }
}
