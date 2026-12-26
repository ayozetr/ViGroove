package app.vigroove.player

import app.vigroove.desktop.data.EqualizerPreferences
import app.vigroove.desktop.data.PlayerPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.Equalizer
import uk.co.caprica.vlcj.player.base.MediaPlayer

/**
 * Efectos de audio de escritorio: **volumen** + **ecualizador** de libVLC. Se enlaza al `MediaPlayer`
 * del [VlcjPlayerController] en su init. El estado se persiste en Preferences y se expone como
 * [StateFlow] para que la UI (Ajustes / reproductor) reaccione. Es funcionalidad propia de escritorio
 * (en Android el original delega en el ecualizador del sistema).
 */
object AudioEffects {
    @Volatile private var player: MediaPlayer? = null

    @Volatile private var factory: MediaPlayerFactory? = null

    private val _volume = MutableStateFlow(PlayerPreferences.volume)
    val volume: StateFlow<Int> = _volume.asStateFlow()

    private val _enabled = MutableStateFlow(EqualizerPreferences.enabled)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _preamp = MutableStateFlow(EqualizerPreferences.preamp)
    val preamp: StateFlow<Float> = _preamp.asStateFlow()

    private val _bands = MutableStateFlow(parseBands(EqualizerPreferences.bands))
    val bands: StateFlow<List<Float>> = _bands.asStateFlow()

    private val _selectedPreset = MutableStateFlow(EqualizerPreferences.selectedPreset)
    /** Último preset aplicado (cadena vacía = ajuste manual/personalizado). */
    val selectedPreset: StateFlow<String> = _selectedPreset.asStateFlow()

    private val _normalize = MutableStateFlow(PlayerPreferences.normalizeVolume)
    /** Normalizador dinámico de volumen (filtro `normvol` de libVLC). Se aplica al cargar el medio. */
    val normalize: StateFlow<Boolean> = _normalize.asStateFlow()

    /** El controlador registra aquí cómo recargar el medio (los filtros de audio se fijan al cargar, no en vivo). */
    var onAudioFilterChanged: (() -> Unit)? = null

    @Volatile private var lastAudible = 100

    /** Frecuencias centrales de las bandas de libVLC (para etiquetar los sliders). */
    val bandFrequencies: List<Float> get() = factory?.equalizer()?.bands().orEmpty()

    /** Nombres de presets de libVLC (Flat, Rock, Pop, Classical, …). */
    val presetNames: List<String> get() = factory?.equalizer()?.presets().orEmpty()

    /** Enlaza el reproductor/fábrica de VLC y aplica el estado persistido. Llamado desde el controlador. */
    fun attach(player: MediaPlayer, factory: MediaPlayerFactory) {
        this.player = player
        this.factory = factory
        // Sin bandas guardadas aún → inicializa a plano según el nº de bandas de libVLC.
        if (_bands.value.isEmpty()) {
            _bands.value = List(factory.equalizer().bands().size) { 0f }
        }
        runCatching { player.audio().setVolume(_volume.value.coerceIn(0, 100)) }
        applyEqualizer()
    }

    /** Suelta el reproductor antes de liberarlo: a partir de aquí los ajustes solo tocan la preferencia. */
    fun detach() {
        player = null
        factory = null
    }

    // ---------- Volumen ----------
    fun setVolume(percent: Int) {
        val v = percent.coerceIn(0, 100)
        _volume.value = v
        PlayerPreferences.volume = v
        runCatching { player?.audio()?.setVolume(v) }
    }

    /**
     * Aplica un volumen TEMPORAL a libVLC sin tocar la preferencia ni el estado publicado.
     *
     * Lo usa el fundido entre temas: durante un par de segundos el volumen real baja y sube, pero el
     * volumen "del usuario" no cambia — si se guardara, un fundido a 0 dejaría la app muda al reiniciar, y
     * el deslizador de la interfaz iría dando saltos durante cada transición.
     *
     * [factor] es 0f..1f sobre el volumen configurado.
     */
    fun applyFadeFactor(factor: Float) {
        val target = (_volume.value * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 100)
        runCatching { player?.audio()?.setVolume(target) }
    }

    /** Devuelve el volumen real al valor configurado (fin del fundido). */
    fun clearFade() {
        runCatching { player?.audio()?.setVolume(_volume.value.coerceIn(0, 100)) }
    }

    fun toggleMute() {
        if (_volume.value > 0) {
            lastAudible = _volume.value
            setVolume(0)
        } else {
            setVolume(if (lastAudible > 0) lastAudible else 100)
        }
    }

    // ---------- Normalización de volumen ----------
    /** Activa/desactiva el normalizador dinámico (`normvol`). Requiere recargar el medio (filtro de carga). */
    fun setNormalize(enabled: Boolean) {
        _normalize.value = enabled
        PlayerPreferences.normalizeVolume = enabled
        onAudioFilterChanged?.invoke()
    }

    // ---------- Ecualizador ----------
    fun setEnabled(enabled: Boolean) {
        _enabled.value = enabled
        EqualizerPreferences.enabled = enabled
        applyEqualizer()
    }

    fun setBand(index: Int, gain: Float) {
        val list = _bands.value.toMutableList()
        while (list.size <= index) list.add(0f)
        list[index] = gain
        _bands.value = list
        EqualizerPreferences.bands = list.joinToString(",")
        markCustom()
        if (_enabled.value) applyEqualizer()
    }

    fun setPreamp(gain: Float) {
        _preamp.value = gain
        EqualizerPreferences.preamp = gain
        markCustom()
        if (_enabled.value) applyEqualizer()
    }

    /** Aplica un preset de libVLC por nombre (rellena preamp + bandas) y recuerda su nombre. */
    fun applyPreset(name: String) {
        val eq = factory?.equalizer()?.newEqualizer(name) ?: return
        _preamp.value = eq.preamp()
        _bands.value = (0 until eq.bandCount()).map { eq.amp(it) }
        _selectedPreset.value = name
        EqualizerPreferences.preamp = _preamp.value
        EqualizerPreferences.bands = _bands.value.joinToString(",")
        EqualizerPreferences.selectedPreset = name
        if (_enabled.value) applyEqualizer()
    }

    /** Restablece el ecualizador a plano (todas las bandas a 0 dB, preamp por defecto). Preset = "Default". */
    fun reset() {
        _preamp.value = 12f
        _bands.value = _bands.value.map { 0f }
        _selectedPreset.value = ""
        EqualizerPreferences.preamp = 12f
        EqualizerPreferences.bands = _bands.value.joinToString(",")
        EqualizerPreferences.selectedPreset = ""
        if (_enabled.value) applyEqualizer()
    }

    /**
     * Marca la configuración como personalizada (el usuario movió bandas/preamp a mano).
     *
     * [PRESET_CUSTOM] y `""` son **centinelas**: van al lado de los nombres reales de preset de libVLC
     * ("Rock", "Jazz"…) en la misma lista. Se guardan TAL CUAL y **no se traducen** — lo que se traduce es
     * su etiqueta, en la pantalla. Si se guardara traducido, cambiar de idioma dejaría de reconocerlos.
     */
    private fun markCustom() {
        if (_selectedPreset.value != PRESET_CUSTOM) {
            _selectedPreset.value = PRESET_CUSTOM
            EqualizerPreferences.selectedPreset = PRESET_CUSTOM
        }
    }

    /** Ajuste hecho a mano, no un preset de libVLC. Centinela persistido: ver [markCustom]. */
    const val PRESET_CUSTOM = "Custom"

    /** Ecualizador plano, el de fábrica. El otro centinela. */
    const val PRESET_DEFAULT = ""

    private fun applyEqualizer() {
        val p = player ?: return
        val f = factory ?: return
        if (!_enabled.value) {
            runCatching { p.audio().setEqualizer(null) }
            return
        }
        runCatching {
            val eq: Equalizer = f.equalizer().newEqualizer()
            eq.setPreamp(_preamp.value)
            val gains = _bands.value
            for (i in 0 until eq.bandCount()) eq.setAmp(i, gains.getOrElse(i) { 0f })
            p.audio().setEqualizer(eq)
        }
    }

    private fun parseBands(csv: String): List<Float> =
        csv.split(",").mapNotNull { it.trim().toFloatOrNull() }
}
