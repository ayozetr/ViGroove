package app.vigroove.core.ui

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs

@Suppress("NOTHING_TO_INLINE")
@JvmInline
value class Hsl(@PublishedApi internal val raw: FloatArray) {
    @Suppress("unused") // not unused
    object Saver : androidx.compose.runtime.saveable.Saver<Hsl, FloatArray> {
        override fun restore(value: FloatArray) = value.hsl
        override fun SaverScope.save(value: Hsl) = value.raw
    }

    init {
        assert(raw.size == 3) { "Invalid Hsl value! Expected size: 3, actual size: ${raw.size}" }
    }

    inline val hue get() = raw[0]
    inline val saturation get() = raw[1]
    inline val lightness get() = raw[2]

    inline val color
        get() = Color.hsl(
            hue = hue,
            saturation = saturation,
            lightness = lightness
        )

    inline operator fun component1() = hue
    inline operator fun component2() = saturation
    inline operator fun component3() = lightness
}

val FloatArray.hsl get() = Hsl(raw = this)

/**
 * Multiplatform RGB → HSL conversion, equivalent to
 * `androidx.core.graphics.ColorUtils.colorToHSL`.
 * Hue in [0, 360), saturation & lightness in [0, 1].
 */
val Color.hsl: Hsl
    get() {
        val argb = toArgb()
        val rf = ((argb shr 16) and 0xff) / 255f
        val gf = ((argb shr 8) and 0xff) / 255f
        val bf = (argb and 0xff) / 255f

        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val delta = max - min

        val l = (max + min) / 2f
        var h: Float
        val s: Float

        if (max == min) {
            h = 0f
            s = 0f
        } else {
            h = when (max) {
                rf -> ((gf - bf) / delta) % 6f
                gf -> ((bf - rf) / delta) + 2f
                else -> ((rf - gf) / delta) + 4f
            }
            s = delta / (1f - abs(2f * l - 1f))
        }

        h = (h * 60f) % 360f
        if (h < 0f) h += 360f

        return floatArrayOf(
            h.coerceIn(0f, 360f),
            s.coerceIn(0f, 1f),
            l.coerceIn(0f, 1f)
        ).hsl
    }
