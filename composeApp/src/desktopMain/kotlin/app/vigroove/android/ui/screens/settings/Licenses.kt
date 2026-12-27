package app.vigroove.android.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import app.vigroove.core.ui.utils.roundedShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.format_bundled_components
import app.vigroove.composeapp.generated.resources.licenses
import app.vigroove.composeapp.generated.resources.licenses_relink_notice
import app.vigroove.composeapp.generated.resources.open_source_licenses
import org.jetbrains.compose.resources.stringResource
import app.vigroove.core.ui.LocalAppearance
import org.jetbrains.compose.resources.ExperimentalResourceApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

/**
 * Un componente de terceros que ViGroove **distribuye**, o del que depende.
 *
 * [licenseFile] es un fichero de `composeResources/files/licenses/`: los textos viajan **dentro de la app**,
 * no solo dentro del AppImage, así que también están si se distribuye de otra forma (`.deb`, jpackage…).
 */
private data class Component(
    val name: String,
    val license: String,
    val url: String,
    val licenseFile: String
)

/**
 * Lo que se distribuye y bajo qué licencia.
 *
 * **Esto no es cortesía, es obligación.** El AppImage embebe libVLC y sus plugins, que son **LGPL-2.1+**, y
 * su §6 exige entregar el texto de la licencia y avisar de que se usa. Faltaba por completo.
 *
 * Ya NO aparecen x264/x265 ni dvdnav/dvdread (**GPL**): la poda de plugins de `build-appimage.sh` los dejó
 * fuera precisamente para que lo distribuido de VLC sea solo LGPL.
 *
 * FFmpeg tampoco está, y desde 2026-07-16 ni siquiera se enlaza: `build-appimage.sh` borra los plugins que
 * dependen de libavcodec (VLC decodifica con los suyos nativos), así que no se distribuye ni se usa. Si
 * algún día se revierte esa poda, **hay que añadir aquí su LGPL-2.1**.
 *
 * ViTune/ViMusic tampoco: esta lista es de lo que se DISTRIBUYE. Nuestro código es GPL-3 (su entrada de
 * abajo) y su ascendencia está atribuida donde toca — el `LICENSE` y el README.
 *
 * **La entrada de yt-dlp NO basta con "Unlicense"**, y durante un tiempo fue lo único que había: la
 * Unlicense cubre el código de yt-dlp y nada más, pero lo que se embebe arrastra un intérprete de Python
 * entero y una pila de C estática. Se comprobó mirando el binario, no la documentación: dentro de
 * `curl_cffi/_wrapper.abi3.so` van **libcurl/8.15.0-IMPERSONATE, BoringSSL, Brotli y zstd**. Todo eso se
 * distribuye, así que todo eso va aquí abajo. Si se toca `packaging/fetch-python.sh` y cambia lo que se
 * embebe, **esta lista hay que revisarla**.
 *
 * `cffi` no aparece a propósito: es **MIT-0**, la variante de MIT que renuncia expresamente a la
 * atribución. Es la única omisión deliberada.
 */
private val COMPONENTS = listOf(
    Component(
        name = "libVLC / libVLCcore",
        license = "LGPL-2.1-or-later",
        url = "https://www.videolan.org/vlc/libvlc.html",
        licenseFile = "files/licenses/lgpl-2.1.txt"
    ),
    Component(
        name = "yt-dlp",
        license = "Unlicense",
        url = "https://github.com/yt-dlp/yt-dlp",
        licenseFile = "files/licenses/unlicense.txt"
    ),
    Component(
        name = "Python",
        license = "PSF-2.0",
        url = "https://www.python.org/",
        licenseFile = "files/licenses/psf-python.txt"
    ),
    Component(
        name = "QuickJS-ng",
        license = "MIT",
        url = "https://github.com/quickjs-ng/quickjs",
        licenseFile = "files/licenses/mit-quickjs.txt"
    ),
    Component(
        name = "curl_cffi",
        license = "MIT",
        url = "https://github.com/lexiforest/curl_cffi",
        licenseFile = "files/licenses/mit-curl-cffi.txt"
    ),
    Component(
        name = "libcurl (curl-impersonate)",
        license = "curl",
        url = "https://curl.se/docs/copyright.html",
        licenseFile = "files/licenses/curl.txt"
    ),
    Component(
        name = "BoringSSL",
        license = "Apache-2.0 / ISC / OpenSSL",
        url = "https://boringssl.googlesource.com/boringssl/",
        licenseFile = "files/licenses/boringssl.txt"
    ),
    Component(
        name = "Brotli",
        license = "MIT",
        url = "https://github.com/google/brotli",
        licenseFile = "files/licenses/brotli.txt"
    ),
    Component(
        // Dual BSD-3/GPL-2: se toma la BSD, que es la que va sin condiciones para nosotros.
        name = "Zstandard",
        license = "BSD-3-Clause",
        url = "https://github.com/facebook/zstd",
        licenseFile = "files/licenses/zstd.txt"
    ),
    Component(
        name = "certifi",
        license = "MPL-2.0",
        url = "https://github.com/certifi/python-certifi",
        licenseFile = "files/licenses/mpl-2.0.txt"
    ),
    Component(
        name = "pycparser",
        license = "BSD-3-Clause",
        url = "https://github.com/eliben/pycparser",
        licenseFile = "files/licenses/bsd-3-pycparser.txt"
    ),
    Component(
        name = "vlcj",
        license = "GPL-3.0-or-later",
        url = "https://github.com/caprica/vlcj",
        licenseFile = "files/licenses/gpl-3.0.txt"
    ),
    // Se distribuye dentro del AppImage (`lib/app/jaudiotagger-*.jar`), así que su aviso es obligatorio
    // igual que el de libVLC — faltaba. Es lo que lee los tags de la biblioteca local.
    Component(
        name = "jaudiotagger",
        license = "LGPL-2.1-or-later",
        url = "https://bitbucket.org/ijabz/jaudiotagger",
        licenseFile = "files/licenses/lgpl-2.1.txt"
    ),
    Component(
        name = "ViGroove",
        license = "GPL-3.0-or-later",
        url = "https://github.com/ayozetr/ViGroove",
        licenseFile = "files/licenses/gpl-3.0.txt"
    )
)

/**
 * Grupo "Licencias" de Ajustes → About: **una fila** que abre la lista; al pulsar un componente, su texto.
 *
 * Va en dos niveles a propósito. Antes eran los 12 componentes plantados en About, uno por fila, y ese
 * cribado tapaba lo demás de la pantalla. Son 12 porque **hay que declararlos**: todo lo que se distribuye
 * dentro del AppImage y cuya licencia exija el aviso de copyright (MIT, BSD, LGPL, PSF, MPL, curl). Lo que
 * sobra no es ninguna entrada, es el ruido de enseñarlas todas de golpe a quien no las ha pedido.
 *
 * Incluye el aviso de **relinkado** que pide la LGPL §6: se cumple porque libVLC va como **librería
 * compartida** (`libvlc.so`), así que se puede sustituir por otra compilación sin tocar la app.
 */
@Composable
fun LicensesGroup() {
    var listing by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf<Component?>(null) }

    showing?.let { component ->
        LicenseTextDialog(component = component, onDismiss = { showing = null })
    }
    if (listing && showing == null) LicenseListDialog(
        onPick = { showing = it },
        onDismiss = { listing = false }
    )

    SettingsGroup(title = stringResource(Res.string.licenses)) {
        SettingsEntry(
            title = stringResource(Res.string.open_source_licenses),
            text = stringResource(Res.string.format_bundled_components, COMPONENTS.size.toString()),
            onClick = { listing = true }
        )
    }
}

/** La lista de componentes. Es el primer nivel: de aquí se entra al texto de cada licencia. */
@Composable
private fun LicenseListDialog(onPick: (Component) -> Unit, onDismiss: () -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current

    DefaultDialog(onDismiss = onDismiss) {
        BasicText(
            text = stringResource(Res.string.open_source_licenses),
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp)
        )
        BasicText(
            // El aviso de la LGPL §6 vive aquí, con la lista, y no en About: es donde tiene sentido
            // leerlo y donde lo va a buscar quien lo necesite.
            text = stringResource(Res.string.licenses_relink_notice),
            style = typography.xxs.secondary,
            modifier = Modifier.width(320.dp).padding(bottom = 8.dp, start = 16.dp, end = 16.dp)
        )

        LazyColumn(
            modifier = Modifier.width(320.dp).weight(weight = 1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(COMPONENTS) { component ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorPalette.background0, 4.dp.roundedShape)
                        .clickable { onPick(component) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    BasicText(text = component.name, style = typography.xxs.semiBold)
                    BasicText(text = component.license, style = typography.xxs.secondary)
                }
            }
        }

        DialogTextButton(text = stringResource(Res.string.close), onClick = onDismiss, modifier = Modifier.padding(top = 8.dp))
    }
}

private val LICENSE_TEXT_SIZE = 10.sp

/** Muestra el texto ÍNTEGRO de la licencia (con scroll): es lo que exige entregar la LGPL. */
@OptIn(ExperimentalResourceApi::class)
@Composable
private fun LicenseTextDialog(component: Component, onDismiss: () -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current
    var text by remember(component.licenseFile) { mutableStateOf<String?>(null) }

    LaunchedEffect(component.licenseFile) {
        text = runCatching { Res.readBytes(component.licenseFile).decodeToString() }.getOrNull()
            ?: "Couldn't load the license text."
    }

    val textStyle = typography.xxs.secondary.copy(
        // MONOESPACIADA a propósito: estos textos vienen maquetados a columnas de ancho fijo (títulos
        // centrados con espacios, sangrías). En una proporcional como Poppins se descolocan enteros.
        fontFamily = FontFamily.Monospace,
        fontSize = LICENSE_TEXT_SIZE,
        lineHeight = 14.sp
    )

    // Ancho de la caja: el **percentil 95** de las líneas, medido con la fuente real.
    //
    // No el máximo, y esto es el quid: en la LGPL el máximo son 81 columnas pero está enterrado en el
    // apéndice del final — el 95% del texto son ~70 (mediana 66). Dimensionando al máximo, la caja salía
    // 11 columnas más ancha que TODO lo que se ve, y el texto quedaba pegado a la izquierda con un socavón
    // a la derecha. (Y por eso la Unlicense sí se veía centrada: ahí el máximo Y el p95 son los mismos 71.)
    //
    // Coste: las ~18 líneas de 417 que pasan del p95 se ajustan a la siguiente línea. En un texto legal no
    // se nota, y es infinitamente mejor que el hueco.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = remember(text, textStyle) {
        val lengths = text?.lineSequence()?.map { it.length }?.sorted()?.toList().orEmpty()
        if (lengths.isEmpty()) return@remember null
        val columns = lengths[(lengths.size * 95 / 100).coerceAtMost(lengths.lastIndex)]
        // Monoespaciada: cualquier carácter mide lo mismo, así que N eses miden lo que N caracteres.
        val px = measurer.measure("M".repeat(columns), style = textStyle, softWrap = false).size.width
        with(density) { px.toDp() }
    }

    // `wide` quita el TOPE de ancho del diálogo (con él puesto, el texto se cortaba). No lo estira: el
    // `Column` de dentro se ajusta a su hijo más ancho, que es la caja del texto.
    DefaultDialog(onDismiss = onDismiss, wide = true, horizontalPadding = 16.dp) {
        BasicText(
            text = "${component.name} — ${component.license}",
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
        )
        BasicText(
            text = component.url,
            style = typography.xxs.secondary,
            modifier = Modifier
                .clickable { app.vigroove.android.utils.openInBrowser(component.url) }
                .padding(bottom = 8.dp, start = 8.dp, end = 8.dp)
        )

        // SIN `fillMaxWidth`: la caja se AJUSTA a su texto (acotada por si acaso al ancho medido). Y como
        // el `Column` del diálogo también se ajusta a su hijo más ancho, **el diálogo entero acaba midiendo
        // lo que el texto** y se centra solo en la ventana.
        //
        // Antes tenía `fillMaxWidth` y el diálogo se estiraba a toda la ventana con la caja pequeña dentro:
        // por eso el texto parecía tirado a la izquierda. Ojo: si se vuelve a poner `fillMaxWidth` aquí (o
        // en el botón de abajo), el diálogo vuelve a estirarse y regresa el problema.
        Box(
            modifier = Modifier
                .widthIn(max = textWidth?.plus(16.dp) ?: Dp.Infinity)
                .weight(1f, fill = false)
                .background(colorPalette.background0)
        ) {
            BasicText(
                text = text ?: "…",
                style = textStyle,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            )
        }

        DialogTextButton(text = stringResource(Res.string.close), onClick = onDismiss, modifier = Modifier.padding(top = 8.dp))
    }
}
