package app.vigroove.desktop

import app.vigroove.core.data.AppDirs
import java.io.File
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import kotlin.concurrent.thread

/**
 * Impide que ViGroove se abra dos veces.
 *
 * Antes no había NADA. Lanzarla otra vez (doble clic en el lanzador, o abrirla desde el menú sin ver que ya
 * estaba) arrancaba un segundo proceso con su propio VLC — dos canciones sonando a la vez—, un segundo MPRIS
 * peleándose por el mismo nombre del bus, y **un segundo escritor sobre la misma `data.db`**.
 *
 * Se usa un `FileLock` y no un puerto en escucha por un motivo concreto: el lock lo suelta el **kernel** al
 * morir el proceso, aunque sea de un `kill -9` o de un cuelgue. Así no puede quedarse un candado zombi que
 * impida abrir la app para siempre — que es el fallo clásico de hacer esto con un fichero-testigo a pelo.
 */
object SingleInstance {
    // Referencias a nivel de objeto A PROPÓSITO: el lock vive mientras viva su canal. En una variable local
    // el GC podría llevarse el canal (al finalizarlo lo cierra) y **soltar el lock con la app abierta**.
    private var channel: FileChannel? = null
    private var lock: FileLock? = null

    /** `true` si somos la primera instancia; `false` si ya hay otra viva. */
    fun acquire(): Boolean = try {
        AppDirs.data.mkdirs()
        val candidate = RandomAccessFile(File(AppDirs.data, "instance.lock"), "rw").channel
        val acquired = candidate.tryLock()
        if (acquired == null) {
            candidate.close()
            false
        } else {
            channel = candidate
            lock = acquired
            true
        }
    } catch (e: Exception) {
        // Si el lock no se puede ni intentar (un $XDG_DATA_HOME en NFS sin locking, permisos raros…), se
        // ABRE. Que falle esta protección no puede dejar al usuario sin poder usar la app: el peor caso de
        // arrancar dos veces es molesto; el de no arrancar nunca, inaceptable.
        true
    }

    private val socketFile get() = File(AppDirs.data, "instance.sock").toPath()

    /**
     * Escucha a las siguientes instancias, que se conectan para pedir que se enseñe la ventana.
     *
     * Es un socket Unix (los hay también en Windows 10 en adelante) y no un puerto: vive en la carpeta de
     * datos del usuario y no abre nada a la red. MPRIS no basta porque necesita D-Bus, que en Windows no hay.
     */
    fun listen(onRaise: () -> Unit) {
        if (lock == null) return // sin el candado puede haber otra instancia, y el socket sería el suyo
        runCatching {
            Files.deleteIfExists(socketFile) // el que dejó una sesión anterior
            val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
                .bind(UnixDomainSocketAddress.of(socketFile))
            thread(isDaemon = true, name = "single-instance") {
                while (server.isOpen) {
                    val connected = runCatching { server.accept().close() }.isSuccess
                    if (connected) onRaise() else runCatching { server.close() }
                }
            }
        }
    }

    /** Pide a la instancia abierta que enseñe su ventana. `false` si no contesta nadie. */
    fun raiseRunning(): Boolean = runCatching {
        SocketChannel.open(UnixDomainSocketAddress.of(socketFile)).close()
    }.isSuccess
}
