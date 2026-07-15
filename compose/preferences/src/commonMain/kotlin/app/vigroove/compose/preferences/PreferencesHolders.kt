package app.vigroove.compose.preferences

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

private val coroutineScope = CoroutineScope(Dispatchers.Default + CoroutineName("PreferencesHolders"))

private val canWriteState get() = !Snapshot.current.readOnly && !Snapshot.current.root.readOnly

/**
 * Abstracción multiplataforma del almacenamiento clave-valor (backend: `SharedPreferences` en
 * Android, fichero en desktop). Reemplaza la dependencia directa de `android.content.SharedPreferences`
 * manteniendo la misma superficie pública de [PreferencesHolder].
 */
interface PreferencesStorage {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String?): String?
    fun getInt(key: String, default: Int): Int
    fun getFloat(key: String, default: Float): Float
    fun getLong(key: String, default: Long): Long
    fun getStringSet(key: String, default: Set<String>?): Set<String>?

    fun edit(commit: Boolean, block: PreferencesEditor.() -> Unit)

    fun registerOnChangeListener(listener: PreferencesChangeListener)
    fun unregisterOnChangeListener(listener: PreferencesChangeListener)
}

interface PreferencesEditor {
    fun putBoolean(key: String, value: Boolean)
    fun putString(key: String, value: String?)
    fun putInt(key: String, value: Int)
    fun putFloat(key: String, value: Float)
    fun putLong(key: String, value: Long)
    fun putStringSet(key: String, value: Set<String>?)
}

fun interface PreferencesChangeListener {
    fun onChange(storage: PreferencesStorage, key: String?)
}

@Stable
data class SharedPreferencesProperty<T : Any>(
    private val name: String? = null,
    private val get: PreferencesStorage.(key: String) -> T,
    private val set: PreferencesEditor.(key: String, value: T) -> Unit,
    private val default: T
) : ReadWriteProperty<PreferencesHolder, T> {
    private val state = mutableStateOf(default)
    val stateFlow = MutableStateFlow(default)
    private var listener: PreferencesChangeListener? = null

    private fun setState(newValue: T) {
        state.value = newValue
        stateFlow.update { newValue }
    }

    private inline val KProperty<*>.key get() = this@SharedPreferencesProperty.name ?: name

    override fun getValue(thisRef: PreferencesHolder, property: KProperty<*>): T {
        val storage = thisRef.storage
        if (listener == null && canWriteState) {
            setState(storage.get(property.key))

            val newListener = PreferencesChangeListener { changed, key ->
                if (key != property.key || !canWriteState) return@PreferencesChangeListener

                changed.get(property.key).let {
                    if (it != state.value) setState(it)
                }
            }
            listener = newListener
            storage.registerOnChangeListener(newListener)
        }
        return state.value
    }

    override fun setValue(thisRef: PreferencesHolder, property: KProperty<*>, value: T) =
        coroutineScope.launch {
            thisRef.storage.edit(commit = true) {
                set(property.key, value)
            }
        }.let { }
}

/**
 * A snapshottable, thread-safe, compose-first, extensible key-value wrapper that supports
 * virtually all types, and if it doesn't, one could simply type
 * `fun myNewType(...) = SharedPreferencesProperty(...)` and start implementing. Starts off as given
 * defaultValue until we are allowed to subscribe to the storage. Caution: the type of the
 * preference has to be [Stable], otherwise UB will occur.
 */
@Suppress("unused")
open class PreferencesHolder(
    @PublishedApi internal val storage: PreferencesStorage
) {
    fun boolean(
        defaultValue: Boolean,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getBoolean(it, defaultValue) },
        set = { k, v -> putBoolean(k, v) },
        default = defaultValue,
        name = name
    )

    fun string(
        defaultValue: String,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getString(it, null) ?: defaultValue },
        set = { k, v -> putString(k, v) },
        default = defaultValue,
        name = name
    )

    fun int(
        defaultValue: Int,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getInt(it, defaultValue) },
        set = { k, v -> putInt(k, v) },
        default = defaultValue,
        name = name
    )

    fun float(
        defaultValue: Float,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getFloat(it, defaultValue) },
        set = { k, v -> putFloat(k, v) },
        default = defaultValue,
        name = name
    )

    fun long(
        defaultValue: Long,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getLong(it, defaultValue) },
        set = { k, v -> putLong(k, v) },
        default = defaultValue,
        name = name
    )

    inline fun <reified T : Enum<T>> enum(
        defaultValue: T,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { key ->
            getString(key, null)
                ?.let { runCatching { enumValueOf<T>(it) }.getOrNull() }
                ?: defaultValue
        },
        set = { k, v -> putString(k, v.name) },
        default = defaultValue,
        name = name
    )

    fun stringSet(
        defaultValue: Set<String>,
        name: String? = null
    ) = SharedPreferencesProperty(
        get = { getStringSet(it, null) ?: defaultValue },
        set = { k, v -> putStringSet(k, v) },
        default = defaultValue,
        name = name
    )

    @PublishedApi
    internal val defaultJson = Json {
        isLenient = true
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    inline fun <reified Serializable : Any> json(
        defaultValue: Serializable,
        name: String? = null,
        json: Json = defaultJson
    ): SharedPreferencesProperty<Serializable> = SharedPreferencesProperty(
        get = { k ->
            getString(k, json.encodeToString(defaultValue))?.let { json.decodeFromString(it) }
                ?: defaultValue
        },
        set = { k, v -> putString(k, json.encodeToString(v)) },
        default = defaultValue,
        name = name
    )
}
