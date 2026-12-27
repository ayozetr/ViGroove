package app.vigroove.player

import app.vigroove.core.data.RADIO_KEY_PREFIX
import app.vigroove.core.data.isRadio
import app.vigroove.core.data.utils.fadeFactor
import app.vigroove.desktop.data.RadioLibrary
import app.vigroove.desktop.data.toPlayable
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.NextBody
import app.vigroove.providers.innertube.requests.relatedPage
import app.vigroove.providers.radiobrowser.RadioBrowser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.AudioPlayerComponent
import java.util.concurrent.atomic.AtomicInteger

private const val POLL_TICK_MS = 500L
private const val FADE_TICK_MS = 100L

/**
 * Reproductor de escritorio con libVLC (vlcj). Las canciones de YouTube le llegan por
 * [SongStream]; lo demás lo abre VLC. Publica el estado como StateFlow para la UI.
 */
@Suppress("LargeClass") // Todo su estado va bajo un mismo candado: partirlo obligaría a compartirlo.
class VlcjPlayerController(private val scope: CoroutineScope) : PlayerController {
    private val _currentItem = MutableStateFlow<PlayableItem?>(null)
    private val _queue = MutableStateFlow<List<PlayableItem>>(emptyList())
    private val _currentIndex = MutableStateFlow(-1)
    private val _isPlaying = MutableStateFlow(false)
    private val _positionMs = MutableStateFlow(0L)
    private val _durationMs = MutableStateFlow(0L)
    // Se restaura el guardado: el modo repetición sobrevive al cierre, como en el original. Si el valor del
    // fichero no cuadra (edición a mano, un enum que cambió), se cae a OFF en vez de reventar.
    private val _repeatMode = MutableStateFlow(
        runCatching { RepeatMode.valueOf(app.vigroove.desktop.data.PlayerPreferences.repeatMode) }
            .getOrDefault(RepeatMode.OFF)
    )
    private val _error = MutableStateFlow<Throwable?>(null)
    private val _isLoadingRadio = MutableStateFlow(false)
    private val _sleepTimerMillisLeft = MutableStateFlow<Long?>(null)

    override val currentItem = _currentItem.asStateFlow()
    override val queue = _queue.asStateFlow()
    override val currentIndex = _currentIndex.asStateFlow()
    override val isPlaying = _isPlaying.asStateFlow()
    override val positionMs = _positionMs.asStateFlow()
    override val durationMs = _durationMs.asStateFlow()
    override val repeatMode = _repeatMode.asStateFlow()
    override val error = _error.asStateFlow()
    override val isLoadingRadio = _isLoadingRadio.asStateFlow()
    override val sleepTimerMillisLeft = _sleepTimerMillisLeft.asStateFlow()

    private val component: AudioPlayerComponent
    private val player: MediaPlayer

    private val released = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Protege la cola, el tema en curso y las órdenes a libVLC. Aquí entran la interfaz, D-Bus, el
     * temporizador y las corrutinas de carga: sin él se perdían cambios en la cola y se podía mandar
     * reproducir sobre un reproductor ya liberado.
     *
     * **Los eventos nativos NO lo pueden tomar**: `stop()` espera al hilo de VLC con el candado cogido.
     */
    private val lock = Any()

    /**
     * Número de la carga vigente. Cada una se queda con el suyo y, si al volver ya no coincide, es que el
     * usuario ha pedido otra cosa: ni reproduce ni cuenta como fallo del tema que suena AHORA.
     */
    @Volatile private var loadToken = 0L

    /** Hay una carga en marcha (resolviendo la URL o esperando a reintentar). */
    @Volatile private var pendingLoad = false

    /** Lo que quiere el usuario. Una pausa mientras se resuelve la URL no tiene medio que pausar. */
    @Volatile private var playWhenReady = false

    /** El audio de la carga vigente, para soltarlo si se pide otro tema. */
    private var loading: SongStream? = null

    /** El audio de la canción que quedó a medias, que se pide al abrir la app sin esperar al play. */
    private var restored: Pair<String, SongStream>? = null

    /** El que está leyendo VLC, si no es un archivo ni una radio. */
    private var playing: SongStream? = null

    /** Para que no se lo lleve el recolector: el código nativo lo usa sin que la JVM lo sepa. */
    private var playingMedia: SongMedia? = null

    /** A qué carga pertenece el medio que tiene VLC, y por tanto sus avisos de final y de error. */
    @Volatile private var playingToken = 0L

    /** Cuándo se le dio el medio a libVLC (reloj monotónico, ms). */
    private var loadedAt = 0L
    private var radioAttempts = 0
    private var instantEnds = 0

    // Reintentos por tema: las URLs de stream de YouTube caducan/fallan a veces; re-resolvemos y reintentamos.
    private val retryCount = AtomicInteger(0)
    private var sleepTimerJob: kotlinx.coroutines.Job? = null
    private var radioJob: kotlinx.coroutines.Job? = null
    private val maxRetries = 2

    // Para no reescribir la duración en la BD varias veces por el mismo tema.
    @Volatile private var lastDurationId: String? = null

    /**
     * Reanudación pendiente tras restaurar la cola: **`null` = nada pendiente** (el medio ya está cargado en
     * libVLC), un valor = segundos donde arrancar. Es NULABLE a propósito: cuando esto era un `Long` con 0
     * como "nada pendiente", un `seekTo(0)` (que hace `previous()` al pulsarlo, o arrastrar la barra al
     * inicio) borraba el flag y el botón de play dejaba de funcionar en silencio, porque se le pedía a
     * libVLC reproducir sin haberle cargado ningún medio.
     */
    @Volatile private var resumeSeconds: Long? = null

    // Tramos SponsorBlock ("music_offtopic") del tema actual, a saltar durante la reproducción.
    @Volatile private var sbSegments: List<SponsorBlock.Segment> = emptyList()

    // ¿Hay un fundido aplicado ahora mismo? Evita machacar el volumen de libVLC en cada tick cuando no hay
    // nada que atenuar, y garantiza que se restaure al salir de la ventana de fundido.
    @Volatile private var fadeApplied = false

    // Tiempo REALMENTE sonado del tema en curso (sin contar pausas). Alimenta el Historial y "Top".
    // Se mutan desde el hilo nativo de VLC (playing/paused/stopped) Y desde corrutinas (finished→statsFlush,
    // playIndex): son read-modify-write compuestos, así que @Volatile no basta → lock reentrante.
    private val statsLock = Any()
    @Volatile private var statsSongId: String? = null
    @Volatile private var statsAccumulatedMs: Long = 0
    @Volatile private var statsResumedAt: Long = 0 // 0 = ahora mismo no está sonando

    init {
        // El resultado SÍ se mira: antes se descartaba y se construía el componente igual, así que sin
        // libVLC la app moría con un `UnsatisfiedLinkError` en el `init` y **ni llegaba a pintar ventana**.
        // Aquí al menos el fallo dice qué pasa. Ver `VlcDiscovery` (busca primero el libVLC empaquetado).
        if (!VlcDiscovery.discover()) {
            System.err.println("[ViGroove] libVLC no encontrado: no se pudo inicializar el audio.")
        }
        component = AudioPlayerComponent()
        player = component.mediaPlayer()
        // Volumen + ecualizador de escritorio: aplica el estado persistido al arrancar.
        // Envuelto: un fallo de la API de audio de libVLC no debe impedir arrancar la app.
        runCatching { AudioEffects.attach(player, component.mediaPlayerFactory()) }
        // Al cambiar la normalización, hay que recargar el medio (los filtros de audio de libVLC se fijan al cargar).
        AudioEffects.onAudioFilterChanged = { reloadAudioFilters() }
        player.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            // `applySpeed` va aquí porque libVLC resetea el ritmo a 1.0 con cada medio nuevo: si solo se
            // fijara al tocar el ajuste, el tema siguiente volvería a velocidad normal.
            // applySpeed() reentra en libVLC (setRate); NO se puede llamar desde el hilo de eventos nativo
            // (deadlock si VLC sostiene el lock de despacho), así que se difiere igual que finished/error.
            override fun playing(mp: MediaPlayer) { _isPlaying.value = true; statsResume(); scope.launch { applySpeed() } }
            override fun paused(mp: MediaPlayer) { _isPlaying.value = false; statsPause() }
            override fun stopped(mp: MediaPlayer) { _isPlaying.value = false; statsPause() }
            override fun timeChanged(mp: MediaPlayer, newTime: Long) {
                if (newTime > 0) _positionMs.value = newTime
            }
            override fun lengthChanged(mp: MediaPlayer, newLength: Long) {
                _durationMs.value = newLength
                // Guarda la duración REAL en la BD (rellena la de temas que se guardaron sin ella).
                val item = _currentItem.value
                if (newLength > 0 && item != null && !item.id.startsWith("local:") && lastDurationId != item.id) {
                    lastDurationId = item.id
                    app.vigroove.desktop.data.Database.updateDurationText(item.id, formatDuration(newLength))
                }
            }
            // No llamar de vuelta al player desde el hilo nativo: diferir con una corrutina.
            // El número de carga se lee AQUÍ y no dentro de la corrutina: para cuando corra puede haber otro tema.
            override fun finished(mp: MediaPlayer) {
                val token = playingToken
                scope.launch { onFinished(token) }
            }
            override fun error(mp: MediaPlayer) {
                val token = playingToken
                _isPlaying.value = false
                statsPause()
                scope.launch { onPlaybackFailure(PLAYBACK_ERROR, token) }
            }
        })
        // Polling de posición como respaldo de los eventos (+ salto de tramos SponsorBlock).
        //
        // El bucle se SUSPENDE mientras no suena nada (`first { it }`) en vez de despertar dos veces por
        // segundo durante toda la vida del proceso para no hacer nada: con la app abierta en pausa o sin
        // cola, eran ~7.200 despertares por hora que impedían al planificador dejar la CPU en reposo.
        scope.launch {
            while (isActive) {
                if (!_isPlaying.value) _isPlaying.first { it }
                // Durante un fundido se refresca más a menudo: a 2 Hz la rampa de volumen se oiría a
                // escalones. Fuera del fundido vuelve a 500 ms, que es de sobra para la barra de posición.
                delay(if (fadeApplied) FADE_TICK_MS else POLL_TICK_MS)
                if (_isPlaying.value) pollPosition()
            }
        }

        // Restaura la cola persistida (sin reproducir; se reanuda al pulsar play).
        QueuePersistence.load()?.let { saved ->
            _queue.value = saved.items
            _currentIndex.value = saved.index
            _currentItem.value = saved.items.getOrNull(saved.index)
            _positionMs.value = saved.positionMs
            _durationMs.value = parseDurationText(saved.items.getOrNull(saved.index)?.durationText)
            // Una emisora no tiene posición que recuperar: se reanuda "en 0", que aquí significa
            // simplemente "hay que cargar el medio al dar a play".
            resumeSeconds = if (saved.items.getOrNull(saved.index)?.id?.isRadio() == true) 0L
            else saved.positionMs / 1000
            _currentItem.value?.let(::prepareRestored)
        }
        // Persiste la cola (temas + índice + posición) al cambiar, para reanudar al reabrir la app.
        scope.launch {
            combine(_queue, _currentIndex) { q, i -> q to i }.collect { (q, i) ->
                QueuePersistence.save(q, i, _positionMs.value)
            }
        }
    }

    private fun pollPosition(): Unit = synchronized(lock) {
        // Se vuelve a mirar ya con el candado: si acaban de cambiar de tema, la posición es del anterior.
        if (released.get() || !_isPlaying.value) return@synchronized
        val t = player.status().time()
        // Al empezar por la mitad, VLC dice 0 mientras llega el audio: la barra se iba al principio, y un fallo en
        // ese momento habría reanudado desde ahí.
        if (t <= 0) return@synchronized
        _positionMs.value = t
        val len = player.status().length()
        if (len > 0) _durationMs.value = len
        // SponsorBlock: si la posición cae en un tramo "music_offtopic", salta a su final.
        if (app.vigroove.desktop.data.PlayerPreferences.sponsorBlock && sbSegments.isNotEmpty()) {
            val seg = sbSegments.firstOrNull { t >= it.startMs && t < it.endMs - 300 }
            if (seg != null) {
                player.controls().setTime(seg.endMs)
                _positionMs.value = seg.endMs
            }
        }
        applyFade(position = t, duration = len)
    }

    // ---- Estadísticas de escucha (Historial + "Top") ----

    /**
     * Fundido de entrada y de salida del tema, según `PlayerPreferences.fadeSeconds` (0 = desactivado).
     *
     * Es un fundido, **no un crossfade solapado**: con un único reproductor de libVLC no puede sonar el
     * final de un tema a la vez que el principio del siguiente. Solapar de verdad exigiría un segundo
     * `MediaPlayer` y repartir la cola entre los dos, que es rehacer el controlador. Esto quita el corte
     * seco, que es lo que de verdad se nota al escuchar.
     *
     * El volumen se aplica de forma TRANSITORIA (`applyFadeFactor`): la preferencia del usuario no se toca,
     * así que el deslizador no da saltos y un cierre a mitad de fundido no deja la app muda.
     */
    private fun applyFade(position: Long, duration: Long) {
        val seconds = app.vigroove.desktop.data.PlayerPreferences.fadeSeconds
        // En un DIRECTO no hay final al que ir bajando: `duration` es 0 o -1, así que sin este guard el
        // cálculo de la rampa de entrada atenuaría el volumen los primeros segundos de cada emisora.
        if (seconds <= 0f || _currentItem.value?.id?.isRadio() == true) {
            // Al desactivarlo hay que devolver el volumen UNA vez; si no, se quedaría a mitad de fundido.
            if (fadeApplied) {
                AudioEffects.clearFade()
                fadeApplied = false
            }
            return
        }

        val factor = fadeFactor(position, duration, windowMs = (seconds * 1000).toLong())

        if (factor >= 1f && !fadeApplied) return
        AudioEffects.applyFadeFactor(factor)
        fadeApplied = factor < 1f
    }

    /** Empieza/reanuda el cronómetro del tema en curso. */
    private fun statsResume() = synchronized(statsLock) {
        if (statsResumedAt == 0L) statsResumedAt = System.currentTimeMillis()
    }

    /** Detiene el cronómetro y acumula lo sonado (una pausa no debe contar como escucha). */
    private fun statsPause() = synchronized(statsLock) {
        if (statsResumedAt != 0L) {
            statsAccumulatedMs += System.currentTimeMillis() - statsResumedAt
            statsResumedAt = 0
        }
    }

    /**
     * Vuelca a la BD lo que sonó del tema anterior. Como en el original, **por debajo de 5 s no cuenta**:
     * así saltar temas no ensucia el historial ni infla el "Top".
     *
     * [awaitWrite] espera a que la escritura llegue a disco. Solo lo usa [release] (cierre de la app): en
     * marcha no hace falta y bloquearía, pero al salir la JVM se moría antes de que la corrutina escribiera
     * y **el último tema se perdía siempre**.
     */
    private fun statsFlush(awaitWrite: Boolean = false) {
        // Las radios no cuentan: no hay fila `Song` que actualizar (ver `playIndex`) y, sobre todo, una
        // emisora puesta de fondo dos horas arrasaría "Mi top" frente a canciones de tres minutos.
        if (statsSongId?.isRadio() == true) {
            synchronized(statsLock) {
                statsPause()
                statsSongId = null
                statsAccumulatedMs = 0
            }
            return
        }
        // El read-modify-write va bajo el lock; la escritura a BD, fuera (no bloquear el lock con IO).
        val (id, played) = synchronized(statsLock) {
            statsPause()
            val snapshot = statsSongId to statsAccumulatedMs
            statsSongId = null
            statsAccumulatedMs = 0
            snapshot
        }
        if (id == null || played < 5000) return

        val db = app.vigroove.desktop.data.Database
        if (awaitWrite) runBlocking { db.recordPlaybackNow(id, played) } else db.recordPlayback(id, played)
    }

    private fun onFinished(token: Long): Unit = synchronized(lock) {
        if (released.get() || token != loadToken) return@synchronized
        if (playing?.failed == true) {
            _isPlaying.value = false
            statsPause()
            onPlaybackFailure(PLAYBACK_ERROR, token)
            return@synchronized
        }
        val playedMs = nowMs() - loadedAt
        if (_currentItem.value?.id?.isRadio() == true) {
            onRadioDropped(playedMs)
            return@synchronized
        }
        instantEnds = nextInstantEnds(instantEnds, playedMs)
        val loopSize = if (_repeatMode.value == RepeatMode.ONE) 1 else _queue.value.size
        if (_repeatMode.value != RepeatMode.OFF && isEndlessLoop(instantEnds, loopSize)) {
            instantEnds = 0
            _isPlaying.value = false
            statsFlush()
            _error.value = RuntimeException(PLAYBACK_ERROR)
            return@synchronized
        }
        when (_repeatMode.value) {
            RepeatMode.ONE -> playIndex(_currentIndex.value, autoplay = false)

            else -> {
                val next = _currentIndex.value + 1
                when {
                    next < _queue.value.size -> playIndex(next, autoplay = false)

                    _repeatMode.value == RepeatMode.ALL && _queue.value.isNotEmpty() -> playIndex(0, autoplay = false)

                    // Se acabó la cola: no habrá otro playIndex que vuelque las estadísticas, así que aquí.
                    else -> {
                        _isPlaying.value = false
                        statsFlush()
                    }
                }
            }
        }
    }

    /**
     * Un directo no termina: si libVLC dice que ha acabado es que el servidor ha cortado. Se reconecta a la
     * MISMA emisora, cada vez con más espera, en vez de pasar a la siguiente como si fuera una canción.
     */
    private fun onRadioDropped(playedMs: Long) {
        _isPlaying.value = false
        statsPause()
        val item = _currentItem.value ?: return
        radioAttempts = nextRadioAttempt(radioAttempts, playedMs)
        val wait = radioReconnectDelayMs(radioAttempts)
        if (wait == null) giveUp(PLAYBACK_ERROR) else reloadAfter(wait, item)
    }

    private fun nowMs() = System.nanoTime() / 1_000_000

    /**
     * Reproduce el tema [index] de la cola. [startSeconds] arranca en ese punto: lo usa la REANUDACIÓN, que
     * antes llamaba a `attemptPlay` por su cuenta y por eso NO registraba el tema (ni Historial, ni tiempo
     * para "Top", ni SponsorBlock) — el primer tema de cada sesión se perdía.
     *
     * [autoplay] = lo ha pedido el usuario y tiene que sonar. En los avances automáticos va a `false`: se
     * respeta la pausa que hubiera (p. ej. la del temporizador, si saltó mientras se cargaba el tema).
     */
    private fun playIndex(
        index: Int,
        startSeconds: Long = 0,
        step: Int = 1,
        skipExplicit: Boolean = true,
        autoplay: Boolean = true
    ): Unit = synchronized(lock) {
        if (released.get()) return@synchronized
        val queue = _queue.value
        // "Ocultar explícitos": el reproductor también los salta. Se busca el primero apto EN EL SENTIDO DE
        // LA MARCHA ([step]); si no queda ninguno, se para (guarda anti-bucle: con una cola entera de
        // explícitos giraría sin fin).
        //
        // El sentido importa: buscando siempre hacia delante, en `[A, B(explícito), C]` sonando C, pulsar
        // "anterior" iba a B, lo esquivaba hacia delante y **volvía a C** — A era inalcanzable y el botón
        // parecía roto. Con `step = -1` se retrocede hasta A, que es lo que el usuario pidió.
        var target = index
        if (skipExplicit && app.vigroove.desktop.data.AppearancePreferences.hideExplicit) {
            while (target in queue.indices && queue[target].explicit) target += step
            if (target !in queue.indices) {
                // Hacia ATRÁS no hay nada apto: no se toca nada. Pulsar "anterior" al principio de la cola no
                // puede APAGAR la música — lo natural es que siga sonando lo que sonaba.
                if (step < 0) return@synchronized
                // Hacia delante sí se acabó la cola: hay que PARAR de verdad, no solo decir que se ha parado.
                // Antes solo se ponía `_isPlaying = false` y el audio seguía sonando: el botón mostraba
                // "play" con música, la barra se congelaba (`SmoothPosition` cancela su interpolación al ver
                // `isPlaying=false`) y el polling dejaba de refrescar la posición.
                stopPlayer()
                supersedeLoad()
                _isPlaying.value = false
                statsFlush()
                return@synchronized
            }
        }
        val item = queue.getOrNull(target) ?: return@synchronized
        if (autoplay) playWhenReady = true
        // **Se para el medio anterior YA**, antes de resolver el nuevo. `attemptPlay` lanza yt-dlp en una
        // corrutina y no llama a `play()` hasta que responde (hasta 30 s), así que sin este stop el tema
        // ANTERIOR seguía sonando mientras la pantalla ya mostraba el nuevo: título, artista y carátula de
        // B, sonando A. Y como `_isPlaying` seguía en `true`, el polling pisaba la barra con la posición y
        // la duración de A bajo el nombre de B.
        //
        // Peor: si la resolución fallaba, `play()` no llegaba a llamarse nunca y A terminaba solo → el
        // evento `finished` leía `_currentIndex`, que ya era el de B → saltaba a **B+1**. Pedías B y sonaba
        // el siguiente.
        //
        // El precio es el silencio mientras se resuelve, que es lo correcto: has pedido otro tema.
        stopPlayer()
        _isPlaying.value = false
        supersedeLoad()
        radioAttempts = 0
        if (autoplay) instantEnds = 0
        statsFlush() // cierra la escucha del tema anterior ANTES de cambiar de tema
        statsSongId = item.id
        resumeSeconds = null // ya se carga el medio aquí: no queda reanudación pendiente
        _currentIndex.value = target
        _currentItem.value = item
        _positionMs.value = startSeconds * 1000
        // La duración TAMBIÉN se resetea: la del tema anterior seguía publicada hasta que VLC emitiera
        // `lengthChanged` del nuevo, y en esa ventana cualquiera que hiciera `duration - position` (la barra,
        // "hasta que acabe el tema"…) calculaba con la duración equivocada.
        _durationMs.value = 0L
        _error.value = null
        retryCount.set(0)
        // Radio: empieza (o corta) el sondeo de "qué suena ahora". Se llama SIEMPRE, también al pasar a una
        // canción normal, porque es lo que limpia el último título en directo — si no, se quedaría pegado.
        RadioNowPlaying.track(item.id) { _isPlaying.value }
        sbSegments = emptyList()
        if (!playWhenReady) {
            // En pausa se cambia de tema pero no se carga: queda pendiente para el siguiente play.
            resumeSeconds = startSeconds
            return@synchronized
        }
        loadSponsorBlock(item)
        registerPlayed(item)
        attemptPlay(item)
    }

    private fun loadSponsorBlock(item: PlayableItem) {
        // SponsorBlock: descarga los tramos a saltar del tema (solo remotos) en segundo plano.
        //
        // **Se mira el ajuste ANTES de pedir nada**, y no solo al saltar. Antes se descargaba siempre y el
        // toggle solo decidía si se hacía caso: apagarlo NO cortaba el tráfico, así que la app seguía
        // hablando con sponsor.ajay.app en cada tema aunque el usuario lo hubiera desactivado. El original
        // corta en el mismo sitio (`PlayerService.maybeSponsorBlock`: `if (!enabled) { cancel; return }`).
        if (!item.id.startsWith("local:") && !item.id.isRadio() &&
            app.vigroove.desktop.data.PlayerPreferences.sponsorBlock
        ) {
            scope.launch(Dispatchers.IO) {
                val segs = SponsorBlock.segmentsFor(item.id)
                if (_currentItem.value?.id == item.id) sbSegments = segs
            }
        }
    }

    private fun registerPlayed(item: PlayableItem) {
        // Registra el tema (alimenta "Songs") + sus enlaces artista/álbum en orden (FKs de los maps).
        //
        // Las RADIOS se quedan fuera: una emisora no es una canción. Si entrara aquí, aparecería en
        // "Canciones", en el Historial y en "Mi top" compitiendo con temas de verdad — y con el tiempo
        // acumulado de horas de radio ganaría siempre. Su sitio es su propia pestaña.
        if (!item.id.isRadio()) app.vigroove.desktop.data.Database.insertPlayed(
            song = app.vigroove.core.database.models.Song(
                id = item.id,
                title = item.title ?: "",
                artistsText = item.artist,
                durationText = item.durationText,
                thumbnailUrl = item.artworkUrl,
                explicit = item.explicit
            ),
            artistId = item.artistId,
            artistName = item.artist,
            albumId = item.albumId
        )
    }

    private fun formatDuration(ms: Long): String {
        val s = ms / 1000
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** Convierte un texto de duración ("m:ss" / "h:mm:ss") en milisegundos (para la barra al restaurar). */
    private fun parseDurationText(text: String?): Long {
        if (text.isNullOrBlank()) return 0
        val parts = text.split(':').mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0
        }
    }

    private fun isLocal(item: PlayableItem) =
        item.id.startsWith("local:") || DownloadManager.localPath(item.id) != null

    /**
     * Para VLC. El audio se suelta ANTES: `stop()` espera a que VLC termine de leer, y podría estar esperando a la red.
     */
    private fun stopPlayer() {
        playing?.close()
        runCatching { player.controls().stop() }
        playing = null
        playingMedia = null
    }

    /** Deja sin efecto la carga en curso, si la hay. Devuelve el número de la siguiente. */
    private fun supersedeLoad(): Long = synchronized(lock) {
        pendingLoad = false
        loading?.close()
        loading = null
        ++loadToken
    }

    /**
     * Resuelve el MRL (fichero local o URL de stream) y lo reproduce desde [_positionMs]. El punto de
     * arranque se mira al ir a sonar y no al empezar a cargar, así un salto hecho mientras tanto se respeta.
     */
    private fun attemptPlay(item: PlayableItem) {
        val token = synchronized(lock) { supersedeLoad().also { pendingLoad = true } }
        scope.launch(Dispatchers.IO) {
            // Ficheros locales: se pasa la RUTA PELADA, no un URI. `File.toURI()` de Java devuelve
            // `file:/ruta` (con UNA sola barra) y libVLC lo rechaza con un error de reproducción; con la
            // ruta tal cual, VLC la abre sin problema. (Afectaba a la pestaña Local y a las descargas.)
            // Radio: la URL del stream ES el id, así que va tal cual a libVLC — reproduce ICY/HTTP sin
            // ayuda y yt-dlp aquí solo añadiría un proceso y una espera. Solo HTTP: la URL puede venir de un
            // directorio público y libVLC abriría igual un `file:` o un `smb:`.
            var stream: SongStream? = null
            val mrl: String? = when {
                item.id.startsWith("local:") -> item.id.removePrefix("local:")
                item.id.isRadio() -> item.id.removePrefix(RADIO_KEY_PREFIX).takeIf { isHttpUrl(it) }
                else -> DownloadManager.localPath(item.id).also { if (it == null) stream = openStream(item.id, token) }
            }
            if (mrl == null && stream == null) {
                // MISMA política que un error de VLC: reintenta y respeta "skip on error". Antes esta rama
                // ponía el error a pelo, así que un vídeo caído ATASCABA la cola aunque el ajuste estuviera activo.
                onPlaybackFailure("Couldn't load this track. Check your connection, or update yt-dlp.", token)
                return@launch
            }
            startMedia(item, mrl, stream, token)
        }
    }

    /** El audio de una canción de YouTube con su principio ya listo, o `null` si no se consigue. */
    private fun openStream(videoId: String, token: Long): SongStream? {
        val stream = synchronized(lock) {
            if (released.get() || token != loadToken) return null
            (takeRestored(videoId) ?: newStream(videoId)).also { loading = it }
        }
        if (runCatching { stream.open() }.isSuccess) return stream
        stream.close()
        return null
    }

    private fun newStream(videoId: String) = SongStream(
        // Si ya ha fallado, se va directo a la dirección que da la canción entera.
        findStart = { YtDlpServer.findStart(videoId) }.takeIf { retryCount.get() == 0 },
        findWhole = { YtDlpServer.findWhole(videoId) }
    )

    /** Seguir por la mitad necesita la dirección de la canción entera, que tarda varios segundos: se pide ya. */
    private fun prepareRestored(item: PlayableItem) = scope.launch(Dispatchers.IO) {
        if (item.id.isRadio() || isLocal(item)) return@launch
        val stream = synchronized(lock) {
            if (released.get() || resumeSeconds == null) return@launch
            newStream(item.id).also { restored = item.id to it }
        }
        runCatching {
            stream.open()
            if (_durationMs.value > 0) stream.preload(_positionMs.value.toDouble() / _durationMs.value)
        }
    }

    /** Lo preparado por [prepareRestored], si es de esta canción y sirve. Si no, se suelta. */
    private fun takeRestored(videoId: String): SongStream? {
        val (id, stream) = restored ?: return null
        restored = null
        if (id == videoId && stream.isUsable()) return stream
        stream.close()
        return null
    }

    /** Reproduce [stream] o, si no hay, [mrl]. */
    private fun startMedia(
        item: PlayableItem,
        mrl: String?,
        stream: SongStream?,
        token: Long
    ): Unit = synchronized(lock) {
        // Solo la carga vigente: evita pisar una reproducción más reciente si el resolver tardó, y no tocar
        // libVLC si la app se ha cerrado mientras tanto.
        if (released.get() || token != loadToken) return@synchronized
        val startSeconds = _positionMs.value / 1000
        if (!playWhenReady) {
            pendingLoad = false
            resumeSeconds = startSeconds
            return@synchronized
        }
        try {
            val options = buildList {
                // `:start-time` (segundos) arranca directamente en la posición de reanudación.
                //
                // En un DIRECTO no se pide: no hay a dónde saltar. Hoy libVLC lo ignora y suena igual
                // (comprobado con `:start-time=3600` sobre LOS40), pero depender de que lo ignore es
                // frágil — con otro formato podría intentar buscar y retrasar el arranque.
                if (startSeconds > 0 && !item.id.isRadio()) add(":start-time=$startSeconds")
                // Normalización dinámica de volumen (filtro `normvol` de libVLC): temas al mismo nivel.
                if (app.vigroove.desktop.data.PlayerPreferences.normalizeVolume) {
                    add(":audio-filter=normvol")
                    add(":norm-max-level=2.0")
                }
            }
            // El fundido de entrada se aplica ANTES de sonar: el sondeo tarda hasta medio segundo en dar su
            // primera vuelta, y ese rato se oía a todo volumen.
            applyFade(position = startSeconds * 1000, duration = 0)
            loadedAt = nowMs()
            // Hasta que `stop` no vuelve pueden llegar avisos del medio anterior: el número se cambia después.
            stopPlayer()
            playingToken = token
            loading = null
            if (stream == null) player.media().play(mrl, *options.toTypedArray())
            else {
                playing = stream
                playingMedia = SongMedia(stream).also { player.media().play(it, *options.toTypedArray()) }
            }
            pendingLoad = false
            audioFiltersDirty = false
        } catch (e: Throwable) {
            // Por `onPlaybackFailure`, no `_error.value = e` a pelo: es la política ÚNICA ante un fallo
            // (reintentos + "saltar si falla"). Poniendo el error a mano, esta rama se saltaba las dos
            // — justo lo contrario de lo que prometen los comentarios de arriba, y el mismo despiste que
            // ya se arregló en la rama de `mrl == null`.
            _isPlaying.value = false
            onPlaybackFailure(e.message ?: PLAYBACK_ERROR, token)
        }
    }

    private fun isHttpUrl(url: String) =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /** Vuelve a cargar [item] dentro de [waitMs], salvo que entretanto se pida otra cosa. */
    private fun reloadAfter(waitMs: Long, item: PlayableItem) {
        // Número nuevo: libVLC puede avisar de error Y de final por el mismo corte, y el segundo aviso saltaría
        // de tema con el reintento ya en marcha.
        val token = supersedeLoad()
        pendingLoad = true
        scope.launch {
            delay(waitMs)
            synchronized(lock) { if (!released.get() && token == loadToken) attemptPlay(item) }
        }
    }

    /**
     * Emisoras a las que ya se les pidió una URL fresca en esta sesión. Una vez por emisora: si el
     * directorio da la misma URL que ya falla, insistir solo alarga el fallo.
     */
    private val refreshedStations = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Una emisora del directorio que falla puede haberse **mudado de servidor**, no estar caída.
     *
     * Pasó de verdad: la Cadena SER guardada apuntaba a `21493.live.streamtheworld.com`, un nodo que ya ni
     * resuelve en DNS, mientras el directorio daba otra dirección que funcionaba perfectamente. Sin esto la
     * emisora se queda muerta en la lista para siempre y el usuario no tiene forma de saber por qué.
     *
     * Devuelve `true` si se ha hecho cargo del fallo (hay una petición en marcha); `false` para que siga la
     * política normal de reintentos. Solo aplica a emisoras que vinieron del directorio: de una URL pegada
     * a mano no hay a quién preguntar.
     */
    private fun tryRefreshFromDirectory(item: PlayableItem): Boolean {
        if (!item.id.isRadio()) return false
        val station = RadioLibrary.byPlayableId(item.id) ?: return false
        val uuid = station.directoryId?.takeIf { it.isNotBlank() } ?: return false
        if (!refreshedStations.add(station.id)) return false

        val token = supersedeLoad()
        pendingLoad = true
        scope.launch {
            val fresh = runCatching { RadioBrowser.byUuid(uuid)?.url }.getOrNull()
            val updated = fresh?.takeIf { isHttpUrl(it) && it != station.streamUrl }
                ?.let { RadioLibrary.updateStreamUrl(station.id, from = station.streamUrl, to = it) }
            if (updated == null) {
                // El directorio no sabe más que nosotros: se sigue por donde se habría ido igualmente.
                onPlaybackFailure(PLAYBACK_ERROR, token)
                return@launch
            }
            // La cola guarda el item con la URL vieja dentro de su id, así que se sustituye ahí también:
            // si no, "siguiente" y "anterior" seguirían volviendo a la dirección muerta.
            val nuevo = updated.toPlayable()
            synchronized(lock) {
                _queue.value = _queue.value.map { if (it.id == item.id) nuevo else it }
                if (released.get() || token != loadToken) return@synchronized
                // El tema en curso también: la interfaz y el sondeo de títulos van por su id.
                _currentItem.value = nuevo
                statsSongId = nuevo.id
                RadioNowPlaying.track(nuevo.id) { _isPlaying.value }
                attemptPlay(nuevo)
            }
        }
        return true
    }

    /**
     * Política ÚNICA ante un fallo de reproducción (da igual si no se pudo resolver la URL o si petó VLC):
     * 1) si el tema es remoto y quedan reintentos, re-resuelve una URL FRESCA **y reanuda donde iba** (las URLs
     *    firmadas de YouTube caducan y fallan de forma intermitente);
     * 2) si no, y "skip on error" está activo, salta al siguiente;
     * 3) si no, muestra el error.
     */
    private fun onPlaybackFailure(message: String, token: Long): Unit = synchronized(lock) {
        if (released.get() || token != loadToken) return@synchronized
        pendingLoad = false
        // Sigue sonando: lo que ha fallado es la recarga para aplicar un filtro. No se corta la música por
        // eso; el ajuste queda apuntado para la próxima carga.
        if (_isPlaying.value) {
            audioFiltersDirty = true
            return@synchronized
        }
        val item = _currentItem.value
        // Antes que nada: si es una emisora del directorio, puede que solo se haya mudado de servidor.
        if (item != null && tryRefreshFromDirectory(item)) return@synchronized
        // Emisora que ya estaba reconectando: el servidor puede tardar en volver, sigue con las esperas largas.
        if (item?.id?.isRadio() == true && radioAttempts > 0) {
            onRadioDropped(playedMs = 0)
            return@synchronized
        }
        // Se reanuda donde iba: un corte de red a los 2:30 no reinicia el tema desde el principio.
        if (item != null && !isLocal(item) && retryCount.incrementAndGet() <= maxRetries)
            reloadAfter(RETRY_DELAY_MS, item)
        else giveUp(message)
    }

    /** Sin más intentos: salta al siguiente si el ajuste está activo o, si no, enseña el error. */
    private fun giveUp(message: String) {
        supersedeLoad()
        if (app.vigroove.desktop.data.PlayerPreferences.skipOnError && _currentIndex.value + 1 < _queue.value.size)
            onFinishedManual(forward = true, autoplay = false)
        else _error.value = RuntimeException(message)
    }

    /** Hay un cambio de filtro pendiente de aplicar porque se tocó el ajuste en pausa. Ver [reloadAudioFilters]. */
    @Volatile private var audioFiltersDirty = false

    /**
     * Recarga el medio actual en su posición para aplicar un cambio de filtro de audio (normalización), que en
     * libVLC solo surte efecto al cargar. Si está en pausa NO recarga —eso arrancaría la música sola al tocar
     * un switch— pero lo **apunta** para aplicarlo en el siguiente play.
     *
     * Ese apunte es el arreglo: antes se salía sin más "porque ya se aplicará en el próximo play/tema", y era
     * falso — `play()` solo reanuda el medio ya cargado, sin recargarlo. Tocabas el normalizador en pausa,
     * dabas a play y no pasaba nada; había que esperar a cambiar de tema. Parecía un ajuste roto.
     */
    private fun reloadAudioFilters(): Unit = synchronized(lock) {
        val item = _currentItem.value ?: return@synchronized
        if (!_isPlaying.value) {
            audioFiltersDirty = true
            return@synchronized
        }
        attemptPlay(item)
    }

    override fun play(): Unit = synchronized(lock) {
        if (released.get()) return@synchronized
        playWhenReady = true
        val rs = resumeSeconds
        if (rs != null && _currentIndex.value in _queue.value.indices) {
            // Cola restaurada y medio aún sin cargar: se reproduce por `playIndex` (NO por `attemptPlay` a
            // secas) para que la reanudación registre el tema en el Historial/"Top" y baje SponsorBlock.
            playIndex(_currentIndex.value, startSeconds = rs, skipExplicit = false)
            return@synchronized
        }
        // Tras un fallo, el medio NO está cargado: `controls().play()` no haría nada y el error se quedaría
        // en pantalla para siempre — el botón de play muerto, sin más salida que cambiar de tema. Darle a
        // play después de un error es, literalmente, pedir un reintento: se recarga.
        if (_error.value != null && _currentIndex.value in _queue.value.indices) {
            playIndex(_currentIndex.value, startSeconds = _positionMs.value / 1000)
            return@synchronized
        }
        // Ya se está cargando: sonará al terminar, que para eso se ha marcado `playWhenReady`.
        if (pendingLoad) return@synchronized
        // Se tocó un filtro de audio estando en pausa: hay que RECARGAR el medio, porque libVLC solo aplica
        // los filtros al cargar. Reanudar a secas dejaría el ajuste sin efecto hasta el siguiente tema.
        val item = _currentItem.value
        if (audioFiltersDirty && item != null) {
            attemptPlay(item)
            return@synchronized
        }
        player.controls().play()
    }
    override fun pause() {
        synchronized(lock) {
            if (released.get()) return
            playWhenReady = false
            // setPause(true), NO controls().pause() (que es un TOGGLE): pause() se llama desde el sleep timer,
            // MPRIS Pause() y Stop(); con el toggle, pausar algo ya pausado lo REANUDABA (música sola tras el timer).
            player.controls().setPause(true)
        }
        QueuePersistence.save(_queue.value, _currentIndex.value, _positionMs.value)
    }
    override fun playPause() {
        // Delega en `play()` al reanudar (no `controls().play()` a pelo) para que también recargue si hay un
        // filtro pendiente. Si no, tocar el normalizador en pausa y darle al Espacio se lo saltaba.
        if (resumeSeconds == null && _isPlaying.value) pause() else play()
    }
    override fun seekTo(ms: Long): Unit = synchronized(lock) {
        // En un DIRECTO no se salta, y da igual de dónde venga la orden: la barra, una línea de la letra,
        // las flechas del teclado o MPRIS. La posición de una radio es el tiempo que llevas conectado, no
        // el punto de la canción, así que `setTime` te saca del buffer en vivo y libVLC ya no vuelve solo:
        // la emisión se queda desincronizada y no hay forma de recuperar el directo sin reconectar.
        //
        // Se corta aquí y no en cada sitio que llama porque las vías son cuatro y siempre aparece una más.
        if (released.get() || _currentItem.value?.id?.isRadio() == true) return@synchronized

        if (resumeSeconds != null) {
            // Medio aún no cargado (cola restaurada): ajusta el punto de reanudación, SIN borrarlo — buscar
            // el segundo 0 sigue siendo una reanudación pendiente, no "ya no hay nada que reanudar".
            resumeSeconds = (ms / 1000).coerceAtLeast(0)
            _positionMs.value = ms.coerceAtLeast(0)
            return@synchronized
        }
        player.controls().setTime(ms)
        // La posición se apunta AQUÍ, sin esperar a que libVLC avise. En pausa **nadie avisa**: el evento
        // `timeChanged` no se emite, y el polling de respaldo se salta con `if (_isPlaying.value)`. Así que
        // saltar estando pausado movía el medio de verdad pero la barra se quedaba clavada y volvía a su
        // sitio — parecía que la app no dejaba adelantar.
        //
        // Y es seguro apuntarlo antes de tiempo: **verificado con libVLC** que `setTime` en pausa se aplica
        // (la posición cambia y al reanudar suena desde ahí), así que esto no adelanta una mentira. Cuando
        // vuelva a sonar, el primer `timeChanged` manda igualmente.
        _positionMs.value = ms.coerceAtLeast(0)
        // MPRIS exige avisar del salto: `Position` no emite PropertiesChanged, así que sin esto el widget
        // del panel se queda contando desde donde estaba. No-op si no hay bus.
        MprisService.emitSeeked(_positionMs.value)
    }
    override fun next() = onFinishedManual(forward = true)
    override fun previous() {
        // Con una radio, "anterior" es la emisora anterior y punto: no hay principio de canción al que
        // volver, y el `seekTo(0)` de abajo ahora es un no-op que dejaría el botón muerto.
        if (_currentItem.value?.id?.isRadio() == true) {
            onFinishedManual(forward = false)
            return
        }
        if (_positionMs.value > 3000) { seekTo(0) } else onFinishedManual(forward = false)
    }
    private fun onFinishedManual(forward: Boolean, autoplay: Boolean = true): Unit = synchronized(lock) {
        val step = if (forward) 1 else -1
        val target = _currentIndex.value + step
        // El sentido se propaga: al saltar explícitos hay que seguir buscando hacia donde iba la marcha.
        if (target in _queue.value.indices) playIndex(target, step = step, autoplay = autoplay)
        else if (forward && _repeatMode.value == RepeatMode.ALL) playIndex(0, autoplay = autoplay)
    }
    override fun setRepeatMode(mode: RepeatMode) {
        _repeatMode.value = mode
        app.vigroove.desktop.data.PlayerPreferences.repeatMode = mode.name
    }
    /**
     * Baraja la cola conservando el tema que suena.
     *
     * Se saca el actual POR ÍNDICE y se vuelve a insertar donde estaba, en vez de barajar entero y buscarlo
     * con `indexOf`: esa búsqueda va por igualdad de valor, así que con el mismo tema repetido en la cola
     * (algo normal — encolar dos veces, una radio que repite) devolvía la posición de la OTRA copia y la
     * reproducción saltaba de tema al barajar.
     */
    override fun shuffleQueue(): Unit = synchronized(lock) {
        val queue = _queue.value
        if (queue.isEmpty()) return@synchronized
        val index = _currentIndex.value
        if (index !in queue.indices) {
            _queue.value = queue.shuffled()
            _currentIndex.value = 0
            return@synchronized
        }
        val rest = queue.toMutableList().apply { removeAt(index) }.shuffled().toMutableList()
        rest.add(index, queue[index])
        _queue.value = rest
    }
    override fun forcePlay(item: PlayableItem) = forcePlayAtIndex(listOf(item), 0)
    override fun forcePlayAtIndex(items: List<PlayableItem>, index: Int): Unit = synchronized(lock) {
        _queue.value = items
        playIndex(index)
    }
    override fun startRadio(seed: PlayableItem) {
        // Reproduce el tema semilla al instante; los relacionados se encolan cuando llegan.
        forcePlay(seed)
        // Se cancela la radio anterior. Sin esto, lanzar dos seguidas dejaba viva la primera: su
        // `_isLoadingRadio = false` apagaba el indicador mientras la segunda seguía cargando, y el usuario
        // veía "listo" con la cola aún a medias. El resto del controlador ya cancela así sus jobs.
        radioJob?.cancel()
        radioJob = scope.launch {
            _isLoadingRadio.value = true
            val related = withContext(Dispatchers.IO) {
                runCatching {
                    Innertube.relatedPage(NextBody(videoId = seed.id))?.getOrNull()?.songs
                }.getOrNull()
            }
            val items = related
                ?.mapNotNull { it.toPlayableItem() }
                ?.filter { it.id != seed.id }
                .orEmpty()
            // Solo si seguimos en esta radio (el usuario no ha cambiado de reproducción mientras cargaba).
            synchronized(lock) {
                if (items.isNotEmpty() && _currentItem.value?.id == seed.id) {
                    _queue.value = _queue.value + items
                }
            }
            _isLoadingRadio.value = false
        }
    }
    override fun addNext(item: PlayableItem): Unit = synchronized(lock) {
        if (_currentItem.value == null) {
            forcePlay(item)
            return@synchronized
        }
        val list = _queue.value.toMutableList()
        list.add((_currentIndex.value + 1).coerceIn(0, list.size), item)
        _queue.value = list
    }

    // Sin nada en curso, encolar es empezar a escuchar (como el original): añadirlo a secas dejaba la cola sin
    // tema actual, el mini-player escondido y el botón de play sin nada que reproducir.
    override fun enqueue(item: PlayableItem): Unit = synchronized(lock) {
        if (_currentItem.value == null) forcePlay(item) else { _queue.value = _queue.value + item }
    }
    /**
     * Quita un tema de la cola **manteniendo el índice apuntando al mismo tema** (igual que hace `moveItem`).
     * Sin este reajuste, quitar un tema anterior al actual descuadraba todo: se resaltaba la fila equivocada,
     * "siguiente" no hacía nada y al acabar el tema la reproducción PARABA en vez de seguir.
     */
    override fun removeAt(index: Int): Unit = synchronized(lock) {
        val queue = _queue.value
        if (released.get() || index !in queue.indices) return@synchronized
        val cur = _currentIndex.value
        val updated = queue.toMutableList().also { it.removeAt(index) }
        _queue.value = updated
        when {
            // Se quitó uno ANTERIOR: el que suena se ha desplazado una posición hacia atrás.
            index < cur -> _currentIndex.value = cur - 1

            // Se quitó el que SONABA: pasa al que ocupa ahora su hueco; si la cola queda vacía, se para.
            index == cur -> if (updated.isEmpty()) {
                stopPlayer()
                supersedeLoad()
                statsFlush()
                resumeSeconds = null
                _currentIndex.value = -1
                _currentItem.value = null
                RadioNowPlaying.track(null)
            } else playIndex(index.coerceAtMost(updated.lastIndex), autoplay = false)

            // Se quitó uno POSTERIOR: el índice actual no cambia.
            else -> Unit
        }
    }
    override fun moveItem(from: Int, to: Int): Unit = synchronized(lock) {
        val list = _queue.value.toMutableList()
        if (from !in list.indices || to !in list.indices) return@synchronized
        val cur = _currentIndex.value
        list.add(to, list.removeAt(from))
        _queue.value = list
        // El índice actual debe seguir apuntando al MISMO tema en reproducción tras reordenar.
        _currentIndex.value = when {
            cur == from -> to
            from < to && cur in (from + 1)..to -> cur - 1
            from > to && cur in to..(from - 1) -> cur + 1
            else -> cur
        }
    }
    /**
     * Salto MANUAL a una fila de la cola. No salta explícitos: la cola los pinta todos, así que si el
     * usuario pulsa uno es que lo quiere — antes sonaba otro tema distinto del que había pulsado. El filtro
     * de "ocultar explícitos" sigue actuando donde toca: en el avance automático y en las listas.
     */
    override fun seekToItem(index: Int) {
        if (index in _queue.value.indices) playIndex(index, skipExplicit = false)
    }

    /**
     * Temporizador de apagado: cuenta atrás visible (tick de 1s) y **pausa** al llegar a 0 (no cierra la app;
     * es lo que hace el original). El instante final se calcula UNA vez y se compara con el reloj, así un tick
     * que se retrase no acumula deriva.
     */
    override fun startSleepTimer(millis: Long) {
        sleepTimerJob?.cancel()
        if (millis <= 0) { _sleepTimerMillisLeft.value = null; return }
        sleepTimerJob = scope.launch {
            val endsAt = System.currentTimeMillis() + millis
            while (isActive) {
                val left = endsAt - System.currentTimeMillis()
                if (left <= 0) break
                _sleepTimerMillisLeft.value = left
                delay(1000)
            }
            _sleepTimerMillisLeft.value = null
            pause()
        }
    }

    override fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMillisLeft.value = null
    }

    /**
     * libVLC mantiene el TONO al cambiar el ritmo (aplica scaletempo), así que no hace falta un control de
     * tono aparte como el del original. Se persiste para reaplicarla en cada tema (ver [applySpeed]).
     */
    override fun setSpeed(speed: Float) {
        // Se GUARDA el valor crudo (el slider llega a 0 y enseña "velocidad mínima": eso es del diseño del
        // original) pero se APLICA acotado. `setRate(0f)` deja la reproducción parada, y como la velocidad
        // se persiste y `applySpeed` la reaplica en cada tema, un cero dejaba la app muda para siempre.
        // El `coerceAtLeast(0.01f)` es exactamente lo que hace el original al aplicarla.
        app.vigroove.desktop.data.PlayerPreferences.speed = speed
        setRate(speed)
    }

    /**
     * Reaplica la velocidad guardada: libVLC la resetea a 1.0 con cada medio nuevo.
     *
     * Mismo acotado que [setSpeed] — si no, este era el camino por el que un 0 guardado dejaba mudo cada
     * tema nuevo aunque `setSpeed` sí lo hubiera acotado.
     */
    private fun applySpeed() {
        val speed = app.vigroove.desktop.data.PlayerPreferences.speed
        if (speed != 1f) setRate(speed)
    }

    private fun setRate(speed: Float) {
        synchronized(lock) {
            if (!released.get()) runCatching { player.controls().setRate(speed.coerceAtLeast(MIN_SPEED)) }
        }
    }

    /**
     * Suelta VLC y guarda lo que hay que guardar. **Se puede llamar más de una vez, y se llama**: por la X
     * de la ventana y por el shutdown hook de la JVM (que cubre SIGTERM: apagar, cerrar sesión, `kill`).
     *
     * El candado es por `component.release()`, de vlcj: liberar dos veces un objeto nativo no es algo sobre
     * lo que convenga apostar. Lo demás ya aguantaba solo — `statsFlush` se anula el `statsSongId` antes de
     * volver, así que la segunda pasada no cuenta la escucha dos veces, y `save` sobrescribe.
     */
    override fun release() {
        if (!released.compareAndSet(false, true)) return
        // `awaitWrite`: al cerrar hay que ESPERAR a la escritura o la JVM se muere antes y se pierde.
        statsFlush(awaitWrite = true)
        QueuePersistence.save(_queue.value, _currentIndex.value, _positionMs.value)
        synchronized(lock) {
            supersedeLoad()
            restored?.second?.close()
            AudioEffects.detach()
            stopPlayer()
            component.release()
        }
    }

    private companion object {
        const val PLAYBACK_ERROR = "Playback error — couldn't play this track."

        const val RETRY_DELAY_MS = 400L

        /** Velocidad mínima que se le pasa a libVLC. El mismo valor que usa el original al aplicarla. */
        const val MIN_SPEED = 0.01f
    }
}
