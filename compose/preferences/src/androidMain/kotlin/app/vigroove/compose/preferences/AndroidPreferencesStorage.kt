package app.vigroove.compose.preferences

import android.content.Context
import android.content.SharedPreferences

/**
 * Backend de [PreferencesStorage] para Android respaldado por `SharedPreferences`.
 */
class AndroidPreferencesStorage(private val prefs: SharedPreferences) : PreferencesStorage {
    private val listeners =
        mutableMapOf<PreferencesChangeListener, SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getBoolean(key: String, default: Boolean) = prefs.getBoolean(key, default)
    override fun getString(key: String, default: String?): String? = prefs.getString(key, default)
    override fun getInt(key: String, default: Int) = prefs.getInt(key, default)
    override fun getFloat(key: String, default: Float) = prefs.getFloat(key, default)
    override fun getLong(key: String, default: Long) = prefs.getLong(key, default)
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? =
        prefs.getStringSet(key, default)

    override fun edit(commit: Boolean, block: PreferencesEditor.() -> Unit) {
        val editor = prefs.edit()
        val wrapper = object : PreferencesEditor {
            override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(key, value) }
            override fun putString(key: String, value: String?) { editor.putString(key, value) }
            override fun putInt(key: String, value: Int) { editor.putInt(key, value) }
            override fun putFloat(key: String, value: Float) { editor.putFloat(key, value) }
            override fun putLong(key: String, value: Long) { editor.putLong(key, value) }
            override fun putStringSet(key: String, value: Set<String>?) { editor.putStringSet(key, value) }
        }
        wrapper.block()
        if (commit) editor.commit() else editor.apply()
    }

    override fun registerOnChangeListener(listener: PreferencesChangeListener) {
        val androidListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            listener.onChange(this, key)
        }
        listeners[listener] = androidListener
        prefs.registerOnSharedPreferenceChangeListener(androidListener)
    }

    override fun unregisterOnChangeListener(listener: PreferencesChangeListener) {
        listeners.remove(listener)?.let { prefs.unregisterOnSharedPreferenceChangeListener(it) }
    }
}

fun Context.preferencesStorage(
    name: String,
    mode: Int = Context.MODE_PRIVATE
): PreferencesStorage = AndroidPreferencesStorage(getSharedPreferences(name, mode))
