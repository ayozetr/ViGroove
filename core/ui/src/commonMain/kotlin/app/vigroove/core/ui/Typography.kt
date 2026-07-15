package app.vigroove.core.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class Typography(
    internal val style: TextStyle,
    internal val fontFamily: BuiltInFontFamily
) {
    val xxs by lazy { style.copy(fontSize = 12.sp) }
    val xs by lazy { style.copy(fontSize = 14.sp) }
    val s by lazy { style.copy(fontSize = 16.sp) }
    val m by lazy { style.copy(fontSize = 18.sp) }
    val l by lazy { style.copy(fontSize = 20.sp) }
    val xxl by lazy { style.copy(fontSize = 32.sp) }

    fun copy(color: Color) = Typography(
        style = style.copy(color = color),
        fontFamily = fontFamily
    )
}

enum class BuiltInFontFamily {
    Poppins,
    Roboto,
    Montserrat,
    Nunito,
    Rubik,
    System
}

fun typographyOf(
    color: Color,
    fontFamily: BuiltInFontFamily,
    applyFontPadding: Boolean
): Typography {
    val textStyle = TextStyle(
        fontFamily = if (fontFamily == BuiltInFontFamily.System) FontFamily.Default
        else fontFamilyOf(fontFamily),
        fontWeight = FontWeight.Normal,
        color = color,
        platformStyle = platformTextStyleFor(applyFontPadding)
    )

    return Typography(
        style = textStyle,
        fontFamily = fontFamily
    )
}
