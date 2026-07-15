package app.vigroove.compose.preferences

import java.io.File
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Backend de [PreferencesStorage] para desktop respaldado por un fichero `.properties`
 * en `$XDG_CONFIG_HOME/ViGroove/` (o `~/.config/ViGroove/`).
 */
class FilePreferencesStorage(name: String) : PreferencesStorage {
    private companion object {
        const val SET_DELIMITER = ""
    }

    private val file = File(
        System.getenv("XDG_CONFIG_HOME") ?: (System.getProperty("user.home") + "/.config"),
        "ViGroove/$name.properties"
    )
    private val props = Properties()
    private val listeners = CopyOnWriteArrayList<PreferencesChangeListener>()

    init {
        if (file.exists()) file.inputStream().use { props.load(it) }
    }

    @Synchronized
    private fun persist() {
        file.parentFile?.mkdirs()
        file.outputStream().use { props.store(it, "ViGroove preferences") }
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
