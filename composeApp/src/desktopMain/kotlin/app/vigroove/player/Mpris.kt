package app.vigroove.player

import app.vigroove.desktop.data.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.Variant

/*
 * Integración MPRIS (D-Bus) para escritorio Linux: expone `org.mpris.MediaPlayer2[.Player]` para que
 * las teclas multimedia y los widgets del panel (KDE/GNOME) controlen ViGroove y muestren el tema actual.
 * Todo va envuelto en runCatching: si no hay bus de sesión (o falla D-Bus) la app sigue sin problema.
 */

private const val MPRIS_PATH = "/org/mpris/MediaPlayer2"
private const val MPRIS_BUS_NAME = "org.mpris.MediaPlayer2.vigroove"
private const val IFACE_ROOT = "org.mpris.MediaPlayer2"
private const val IFACE_PLAYER = "org.mpris.MediaPlayer2.Player"

/** Rango de velocidad que se anuncia por MPRIS. Coincide con el que acepta `AudioEffects`/libVLC. */
private const val MIN_RATE = 0.5
private const val MAX_RATE = 2.0

/** `RepeatMode` de la app -> `LoopStatus` de la spec MPRIS. */
private fun RepeatMode.toLoopStatus() = when (this) {
    RepeatMode.OFF -> "None"
    RepeatMode.ONE -> "Track"
    RepeatMode.ALL -> "Playlist"
}

/** `LoopStatus` de la spec MPRIS -> `RepeatMode` de la app. Lo desconocido se trata como "sin repetición". */
private fun String.toRepeatMode() = when (this) {
    "Track" -> RepeatMode.ONE
    "Playlist" -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

@DBusInterfaceName(IFACE_ROOT)
interface MprisRoot : DBusInterface {
    fun Raise()
    fun Quit()
}

@DBusInterfaceName(IFACE_PLAYER)
interface MprisPlayerIface : DBusInterface {
    fun Next()
    fun Previous()
    fun Pause()
    fun PlayPause()
    fun Stop()
    fun Play()
    fun Seek(offset: Long)
    fun SetPosition(trackId: DBusPath, position: Long)
    fun OpenUri(uri: String)
}

/**
 * Objeto D-Bus que implementa las interfaces MPRIS + [Properties]. Los métodos delegan en el
 * [PlayerController]; el estado (metadatos/estado de reproducción/posición) se actualiza desde fuera.
 */
private class MprisObject(
    private val controller: PlayerController,
    private val onRaise: () -> Unit,
    private val onQuit: () -> Unit
) : MprisRoot, MprisPlayerIface, Properties {

    @Volatile var playbackStatus: String = "Stopped"
    @Volatile var metadata: Map<String, Variant<*>> = emptyMap()

    override fun getObjectPath() = MPRIS_PATH
    override fun isRemote() = false

    // --- org.mpris.MediaPlayer2 ---
    override fun Raise() = onRaise()
    override fun Quit() = onQuit()

    // --- org.mpris.MediaPlayer2.Player ---
    override fun Next() { controller.next() }
    override fun Previous() { controller.previous() }
    override fun Pause() { controller.pause() }
    override fun PlayPause() { controller.playPause() }
    override fun Stop() { controller.pause(); controller.seekTo(0) }
    override fun Play() { controller.play() }
    override fun Seek(offset: Long) {
        controller.seekTo((controller.positionMs.value + offset / 1000).coerceAtLeast(0))
    }
    override fun SetPosition(trackId: DBusPath, position: Long) {
        controller.seekTo((position / 1000).coerceAtLeast(0))
    }
    override fun OpenUri(uri: String) { /* no soportado */ }

    // --- org.freedesktop.dbus.interfaces.Properties ---
    // Con su `Variant` y no el valor suelto: dbus-java no sabe de qué tipo son un mapa o una lista, y fallaba
    // justo `Metadata`, que es donde va el título.
    @Suppress("UNCHECKED_CAST")
    override fun <A : Any?> Get(interfaceName: String, propertyName: String): A =
        propValue(interfaceName, propertyName) as A

    override fun GetAll(interfaceName: String): MutableMap<String, Variant<*>> {
        val keys = when (interfaceName) {
            IFACE_ROOT -> listOf(
                "CanQuit", "CanRaise", "HasTrackList", "Identity", "SupportedUriSchemes", "SupportedMimeTypes"
            )

            IFACE_PLAYER -> listOf(
                "PlaybackStatus", "LoopStatus", "Rate", "Shuffle", "Metadata", "Volume", "Position",
                "MinimumRate", "MaximumRate", "CanGoNext", "CanGoPrevious", "CanPlay", "CanPause",
                "CanSeek", "CanControl"
            )

            else -> emptyList()
        }
        return keys.mapNotNull { k -> propValue(interfaceName, k)?.let { k to it } }.toMap().toMutableMap()
    }

    /**
     * Propiedades que el panel del escritorio puede CAMBIAR.
     *
     * Era un no-op con el comentario "solo lectura", así que el widget de KDE/GNOME ofrecía control de
     * volumen y de repetición y no pasaba nada al usarlos. Se aceptan las tres que la app sabe aplicar; el
     * resto se ignora en silencio, como pide la spec para lo que no se soporta.
     */
    override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) {
        if (interfaceName != IFACE_PLAYER) return
        when (propertyName) {
            "Volume" -> (value as? Double)?.let {
                val percent = (it * 100).toInt().coerceIn(0, 100)
                PlayerPreferences.volume = percent
                AudioEffects.setVolume(percent)
            }

            "LoopStatus" -> (value as? String)?.let { controller.setRepeatMode(it.toRepeatMode()) }

            "Rate" -> (value as? Double)?.let {
                val rate = it.coerceIn(MIN_RATE, MAX_RATE)
                PlayerPreferences.speed = rate.toFloat()
                controller.setSpeed(rate.toFloat())
            }

            else -> Unit
        }
    }

    /**
     * Valor actual de una propiedad MPRIS.
     *
     * `LoopStatus`, `Rate` y `Volume` iban clavadas a "None", 1.0 y 1.0 mientras la app tenía el dato de
     * verdad al lado: el widget del panel enseñaba la repetición apagada y el volumen al 100% pasara lo que
     * pasara. `Shuffle` sí se queda en `false` a conciencia: ViGroove baraja la cola de una vez (como el
     * original), no tiene un modo aleatorio continuo que anunciar.
     */
    private fun propValue(iface: String, name: String): Variant<*>? = when (iface) {
        IFACE_ROOT -> when (name) {
            "CanQuit" -> Variant(true)
            "CanRaise" -> Variant(true)
            "HasTrackList" -> Variant(false)
            "Identity" -> Variant("ViGroove")
            "SupportedUriSchemes" -> Variant(emptyList<String>(), "as")
            "SupportedMimeTypes" -> Variant(emptyList<String>(), "as")
            else -> null
        }

        IFACE_PLAYER -> when (name) {
            "PlaybackStatus" -> Variant(playbackStatus)
            "LoopStatus" -> Variant(controller.repeatMode.value.toLoopStatus())
            "Rate" -> Variant(PlayerPreferences.speed.toDouble())
            "Shuffle" -> Variant(false)
            "Metadata" -> Variant(metadata, "a{sv}")
            "Volume" -> Variant(PlayerPreferences.volume / 100.0)
            "Position" -> Variant(controller.positionMs.value * 1000L)
            "MinimumRate" -> Variant(MIN_RATE)
            "MaximumRate" -> Variant(MAX_RATE)
            "CanGoNext" -> Variant(true)
            "CanGoPrevious" -> Variant(true)
            "CanPlay" -> Variant(true)
            "CanPause" -> Variant(true)
            "CanSeek" -> Variant(true)
            "CanControl" -> Variant(true)
            else -> null
        }

        else -> null
    }
}

object MprisService {
    private var connection: org.freedesktop.dbus.connections.impl.DBusConnection? = null
    private var obj: MprisObject? = null
    private var jobScope: CoroutineScope? = null

    /** Arranca el servicio MPRIS y sincroniza su estado con el [controller]. No lanza si D-Bus no está. */
    fun start(controller: PlayerController, scope: CoroutineScope, onRaise: () -> Unit, onQuit: () -> Unit) {
        stop() // limpia una instancia previa (conexión + collectors) antes de arrancar otra
        runCatching {
            val conn = DBusConnectionBuilder.forSessionBus().build()
            // Se asigna YA: si requestBusName/exportObject lanzan (nombre tomado por una instancia zombie), el
            // catch de abajo puede desconectar la conexión en vez de dejar sus hilos reader huérfanos.
            connection = conn
            val o = MprisObject(controller, onRaise, onQuit)
            conn.requestBusName(MPRIS_BUS_NAME)
            conn.exportObject(o)
            obj = o

            // Collectors en un scope hijo cancelable (como DiscordRpc.jobScope): stop() los corta, así un
            // start() posterior no los apila duplicando el tráfico PropertiesChanged.
            val js = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
            jobScope = js

            // Estado de reproducción → PlaybackStatus.
            js.launch {
                controller.isPlaying.combine(controller.currentItem) { playing, item ->
                    when {
                        item == null -> "Stopped"
                        playing -> "Playing"
                        else -> "Paused"
                    }
                }.collect { status ->
                    o.playbackStatus = status
                    emitChanged(mapOf("PlaybackStatus" to Variant(status)))
                }
            }

            // Metadatos del tema actual → Metadata.
            js.launch {
                controller.currentItem.combine(controller.durationMs) { item, dur -> item to dur }
                    .collect { (item, durMs) ->
                        val meta = buildMetadata(item, durMs)
                        o.metadata = meta
                        emitChanged(mapOf("Metadata" to Variant(meta, "a{sv}")))
                    }
            }

            // Modo de repetición → LoopStatus. Sin esto el panel se enteraba del cambio solo si volvía a
            // preguntar por su cuenta: cambiar la repetición en la app no se reflejaba en su widget.
            js.launch {
                controller.repeatMode.collect { mode ->
                    emitChanged(mapOf("LoopStatus" to Variant(mode.toLoopStatus())))
                }
            }
        }.onFailure {
            // Si algo lanzó tras build(), la conexión ya está en `connection`: se desconecta para no filtrar
            // sus hilos reader.
            runCatching { connection?.disconnect() }
            connection = null
            obj = null
            System.err.println("[ViGroove] MPRIS no disponible: ${it.message}")
        }
    }

    fun stop() {
        jobScope?.cancel()
        jobScope = null
        runCatching { connection?.disconnect() }
        connection = null
        obj = null
    }

    private fun emitChanged(changed: Map<String, Variant<*>>) {
        val conn = connection ?: return
        runCatching {
            conn.sendMessage(
                Properties.PropertiesChanged(MPRIS_PATH, IFACE_PLAYER, changed, emptyList())
            )
        }
    }

    /**
     * Señal `Seeked` de la spec MPRIS, obligatoria tras un salto de posición.
     *
     * La clase estaba declarada y no la emitía nadie. `Position` no genera `PropertiesChanged` (la spec lo
     * prohíbe expresamente: cambia continuamente), así que un cliente —KDE, GNOME, playerctl— solo se entera
     * de un salto por esta señal. Sin ella, arrastrar la barra en ViGroove dejaba el widget del panel
     * contando desde donde estaba: se quedaba desincronizado hasta el siguiente cambio de tema.
     */
    fun emitSeeked(positionMs: Long) {
        val conn = connection ?: return
        runCatching { conn.sendMessage(Seeked(MPRIS_PATH, positionMs * 1000L)) }
    }

    private fun buildMetadata(item: PlayableItem?, durationMs: Long): Map<String, Variant<*>> {
        if (item == null) return emptyMap()
        val m = LinkedHashMap<String, Variant<*>>()
        val safeId = item.id.replace(Regex("[^A-Za-z0-9]"), "_").ifEmpty { "unknown" }
        m["mpris:trackid"] = Variant(DBusPath("/org/mpris/MediaPlayer2/Track/$safeId"))
        if (durationMs > 0) m["mpris:length"] = Variant(durationMs * 1000L)
        item.artworkUrl?.let { m["mpris:artUrl"] = Variant(it) }
        item.title?.let { m["xesam:title"] = Variant(it) }
        item.artist?.let { m["xesam:artist"] = Variant(listOf(it), "as") }
        return m
    }
}

/** Señal Seeked de MPRIS (se emite tras un salto de posición). */
class Seeked(path: String, position: Long) : DBusSignal(path, position)

/**
 * Le pide por MPRIS a la ViGroove que ya está abierta que se ponga delante.
 *
 * Lo usa la SEGUNDA instancia (ver [app.vigroove.desktop.SingleInstance]): abrir la app cuando ya está
 * abierta debe traerte su ventana, que es lo que esperas al pulsar el lanzador — no que no pase nada, que
 * parece que la app está rota.
 *
 * `Raise()` ya lo expone [MprisRoot] para el panel del escritorio; aquí solo se llama desde fuera. Y si no
 * hay bus (o el otro proceso no llegó a registrarse), se devuelve `false` sin ruido: quien llama decide.
 */
fun raiseRunningInstance(): Boolean = runCatching {
    DBusConnectionBuilder.forSessionBus().build().use { conn ->
        conn.getRemoteObject(MPRIS_BUS_NAME, MPRIS_PATH, MprisRoot::class.java).Raise()
    }
    true
}.getOrDefault(false)
