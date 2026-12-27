
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

// `composeApp` es **solo escritorio**. La app de Android es el módulo `:app` (el ViTune
// original), no este. Antes esto aplicaba `com.android.application` y `androidTarget()` bajo el
// flag `vigroove.enableAndroid`, pero al activar Android eso convertía composeApp en una segunda
// app Android sin `compileSdk` y rompía la configuración. No hay `androidMain` que perder.
kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(projects.core.data)
            implementation(projects.core.ui)
        }

        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(projects.providers.innertube)
                implementation(projects.providers.lrclib)
                implementation(projects.providers.kugou)
                // Deezer con matching verificado (`Matching`): el escritorio traía una búsqueda propia que
                // se quedaba con el PRIMER resultado, que es justo el bug que en Android puso la portada de
                // un recopilatorio de Elvis Crespo en "Linda Eh" de Grupo Manía.
                implementation(projects.providers.deezer)
                implementation(projects.providers.github)
                implementation(projects.providers.radiobrowser)
                implementation(projects.core.database)
                implementation(projects.core.musicimport)
                implementation(projects.compose.preferences)
                implementation(projects.compose.reordering)
                // Provee Dispatchers.Main (Swing EDT) en escritorio; lo usa compose:reordering (onDragEnd).
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
                // Parseo JSON en árbol (parseToJsonElement) para los resolvers de import de playlists
                // (Spotify/Deezer). No necesita el plugin del compilador: no hay clases @Serializable.
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
                implementation(libs.compose.shimmer)
                implementation(libs.coil.compose)
                implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
                implementation("uk.co.caprica:vlcj:4.12.1")
                implementation("net.jthink:jaudiotagger:3.0.1")
                // MPRIS (D-Bus) para teclas multimedia + control desde el panel de escritorio (Linux).
                implementation("com.github.hypfvieh:dbus-java-core:5.2.2")
                implementation("com.github.hypfvieh:dbus-java-transport-native-unixsocket:5.2.2")
            }
        }

        val desktopTest by getting {
            dependencies { implementation(libs.kotlin.test.junit) }
        }
    }
}

// El mismo `download.py` que usa Android. Lo carga `resources/python/server.py`.
tasks.named<ProcessResources>("desktopProcessResources") {
    from(rootProject.file("app/src/main/python")) { into("python") }
}

compose.desktop {
    application {
        mainClass = providers.gradleProperty("vigroove.mainClass").getOrElse("app.vigroove.desktop.MainKt")

        // La enseña Ajustes y la compara el actualizador (ver AppUpdater.kt).
        jvmArgs += "-Dvigroove.version=${project.version}"

        // jpackage/jlink necesitan un JDK con `jmods`; el JDK 25 de foojay no los trae, el 26 del sistema sí.
        //
        // El respaldo solo vale en Linux, así que **fuera de Linux se exige la variable**: si no, Gradle
        // buscaría `/usr/lib/jvm/...` en Windows y fallaría con un error que no dice lo que pasa de verdad.
        javaHome = System.getenv("JPACKAGE_JAVA_HOME")
            ?: if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
                error("En Windows hay que exportar JPACKAGE_JAVA_HOME a un JDK **con jmods** (jpackage no va sin ellos).")
            } else "/usr/lib/jvm/java-26-openjdk"

        nativeDistributions {
            // En Linux NO hay `targetFormats`, y es a propósito: aquí ponía `TargetFormat.Deb`, que estaba
            // roto por partida doble — no construye en el host (Arch no trae `dpkg-deb`, y jpackage aborta
            // con "Unknown native package type") y donde construyera empaquetaría **solo el app-image de
            // jpackage**: la JVM y los jars. libVLC, sus plugins, el cierre de dependencias, Python y yt-dlp
            // los mete `build-appimage.sh`, que es un paso posterior. O sea, un reproductor sin nada con lo
            // que reproducir. Lo que se publica es el AppImage: `./packaging/build-in-container.sh`.
            //
            // En **Windows** se declara `Msi` pero NO es lo que se distribuye: lo que se publica es el
            // `.exe` que genera `packaging/windows/bundle.ps1` llamando a `jpackage --app-image`. Esto está
            // aquí porque su presencia hace que Gradle **descargue WiX** (tareas `downloadWix`/`unzipWix`),
            // que jpackage necesita para cualquier instalador de Windows y que el script reutiliza de
            // `build\wix311`. Quitarlo deja al script sin WiX.
            if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
                targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            }
            packageName = "ViGroove"
            packageVersion = project.version.toString()

            // Módulos del JDK que entran en el runtime. Antes esto era `includeAllModules = true`, que son
            // **173 MB** de los 360 del AppDir: casi la mitad del peso para meter los 68 módulos del JDK.
            // Con esta lista, 92 MB.
            //
            // La lista NO se puede recalcular con `suggestRuntimeModules` y ya: eso es jdeps, o sea análisis
            // ESTÁTICO, y aquí media app carga por reflexión o ServiceLoader. jdeps solo ve 5 de estos.
            // Los que sugiere jdeps van marcados; los demás están por un motivo que no se ve en el bytecode,
            // y quitarlos no rompe el build — rompe la app en ejecución, en casa del usuario.
            modules(
                "java.desktop",         // AWT: de aquí cuelgan Compose y Skiko
                "java.instrument",      // (jdeps)
                "java.logging",
                "java.management",      // (jdeps)
                "java.naming",
                "java.net.http",        // (jdeps)
                "java.prefs",
                "java.scripting",
                "java.security.jgss",
                "java.sql",             // Room / androidx.sqlite
                "java.xml",
                "jdk.accessibility",    // lectores de pantalla
                "jdk.charsets",         // etiquetas ID3 antiguas: vienen en Latin-1/Windows-1252, no en UTF-8
                "jdk.crypto.cryptoki",
                "jdk.crypto.ec",        // proveedor SunEC = TLS con ECDHE. Sin él no se habla con YouTube
                "jdk.management",
                "jdk.net",
                "jdk.security.auth",    // (jdeps)
                "jdk.unsupported",      // sun.misc.Unsafe: lo usan JNA (vlcj) y kotlinx
                "jdk.xml.dom",
                "jdk.zipfs"
            )
            // Fuera `jdk.localedata`: **27 MB**, el módulo más caro de todos, y aquí no pinta nada. Lo único
            // sensible al idioma que hay en la app es el `SimpleDateFormat("yyyyMMddHHmmss")` del nombre de
            // los backups, que es todo números; el resto ya fuerza `Locale.US`. Si algún día se traduce la
            // interfaz o se muestran fechas con el mes en letra, hay que volver a meterlo.
            linux {
                iconFile.set(project.file("src/desktopMain/resources/vigroove.png"))
                packageName = "ViGroove"
                appCategory = "AudioVideo"
            }
            windows {
                // `.ico`, no PNG: jpackage en Windows **rechaza** el PNG. Se genera desde el mismo
                // `vigroove.png` con las 6 resoluciones que pide el explorador (16→256).
                iconFile.set(project.file("src/desktopMain/resources/vigroove.ico"))
                // UUID FIJO y estable: es lo que usa el instalador MSI para reconocer que una instalación
                // posterior es **una actualización de esta app** y no una app distinta. Si cambia, Windows
                // instala una copia al lado en vez de actualizar. No regenerarlo nunca.
                upgradeUuid = "8f7a3d21-6b4e-4c9a-9e15-2d0f7c3a8b64"
                menuGroup = "ViGroove"
                // El instalador deja elegir carpeta y crea acceso directo; sin esto es un MSI mudo.
                dirChooser = true
                shortcut = true
            }
        }
    }
}
