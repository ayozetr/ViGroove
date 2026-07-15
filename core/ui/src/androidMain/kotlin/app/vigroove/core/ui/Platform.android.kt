package app.vigroove.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.googlefonts.isAvailableOnDevice
import androidx.core.view.WindowCompat
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Dynamic accent color (androidx.palette) — same logic as the original ViTune.
// ---------------------------------------------------------------------------
actual fun dynamicAccentColorOf(image: ImageBitmap?, isDark: Boolean): Hsl? {
    val bitmap = image?.asAndroidBitmap() ?: return null

    val palette = Palette
        .from(bitmap)
        .maximumColorCount(8)
        .addFilter(if (isDark) ({ _, hsl -> hsl[0] !in 36f..100f }) else null)
        .generate()

    val hsl = if (isDark) {
        palette.dominantSwatch ?: Palette
            .from(bitmap)
            .maximumColorCount(8)
            .generate()
            .dominantSwatch
    } else {
        palette.dominantSwatch
    }?.hsl ?: return null

    val arr = if (hsl[1] < 0.08)
        palette.swatches
            .map(Palette.Swatch::getHsl)
            .sortedByDescending(FloatArray::component2)
            .find { it[1] != 0f }
            ?: hsl
    else hsl

    return arr.hsl
}

// ---------------------------------------------------------------------------
// Fonts: bundled Poppins + downloadable Google Fonts.
// ---------------------------------------------------------------------------
private val googleFontsProvider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs
)

private val poppinsFonts = listOf(
    Font(resId = R.font.poppins_w300, weight = FontWeight.Light),
    Font(resId = R.font.poppins_w400, weight = FontWeight.Normal),
    Font(resId = R.font.poppins_w500, weight = FontWeight.Medium),
    Font(resId = R.font.poppins_w600, weight = FontWeight.SemiBold),
    Font(resId = R.font.poppins_w700, weight = FontWeight.Bold)
)

private val poppinsFontFamily = FontFamily(poppinsFonts)

private fun googleFontOf(family: BuiltInFontFamily): GoogleFont? = when (family) {
    BuiltInFontFamily.Roboto -> GoogleFont("Roboto")
    BuiltInFontFamily.Montserrat -> GoogleFont("Montserrat")
    BuiltInFontFamily.Nunito -> GoogleFont("Nunito")
    BuiltInFontFamily.Rubik -> GoogleFont("Rubik")
    else -> null
}

private fun googleFontsFamilyFrom(googleFont: GoogleFont) = FontFamily(
    listOf(
        Font(googleFont = googleFont, fontProvider = googleFontsProvider, weight = FontWeight.Light),
        Font(googleFont = googleFont, fontProvider = googleFontsProvider, weight = FontWeight.Normal),
        Font(googleFont = googleFont, fontProvider = googleFontsProvider, weight = FontWeight.Medium),
        Font(googleFont = googleFont, fontProvider = googleFontsProvider, weight = FontWeight.SemiBold),
        Font(googleFont = googleFont, fontProvider = googleFontsProvider, weight = FontWeight.Bold)
    ) + poppinsFonts
)

actual fun fontFamilyOf(family: BuiltInFontFamily): FontFamily = when {
    family == BuiltInFontFamily.System -> FontFamily.Default
    googleFontOf(family) != null -> googleFontsFamilyFrom(googleFontOf(family)!!)
    else -> poppinsFontFamily
}

actual fun platformTextStyleFor(includeFontPadding: Boolean): PlatformTextStyle? =
    PlatformTextStyle(includeFontPadding = includeFontPadding)

@Composable
actual fun googleFontsAvailable(): Boolean {
    val context = LocalContext.current

    return runCatching {
        googleFontsProvider.isAvailableOnDevice(context.applicationContext)
    }.getOrElse {
        it.printStackTrace()
        if (it is IllegalStateException) Log.e(
            "Typography",
            "Google Fonts certificates don't match. Is the user using a VPN?"
        )
        false
    }
}

// ---------------------------------------------------------------------------
// System bars.
// ---------------------------------------------------------------------------
fun Activity.setSystemBarAppearance(isDark: Boolean) {
    with(WindowCompat.getInsetsController(window, window.decorView.rootView)) {
        isAppearanceLightStatusBars = !isDark
        isAppearanceLightNavigationBars = !isDark
    }

    val color = (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()

    @Suppress("DEPRECATION")
    if (!isAtLeastAndroid6) window.statusBarColor = color
    @Suppress("DEPRECATION")
    if (!isAtLeastAndroid8) window.navigationBarColor = color
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
actual fun SystemBarAppearance(palette: ColorPalette) {
    val activity = LocalContext.current.findActivity()
    LaunchedEffect(palette, activity) {
        withContext(Dispatchers.Main) {
            activity?.setSystemBarAppearance(palette.isDark)
        }
    }
}

actual val isAtLeastAndroid6: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
actual val isAtLeastAndroid7: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
actual val isAtLeastAndroid8: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
actual val isAtLeastAndroid9: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
actual val isAtLeastAndroid10: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
actual val isAtLeastAndroid11: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
actual val isAtLeastAndroid12: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
actual val isAtLeastAndroid13: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
actual val isAtLeastAndroid17: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
