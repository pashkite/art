package com.pashkite.artium.core.content

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Colour measurements used by the colour exercises (F06+). Everything starts from the 8-bit sRGB
 * colour a stroke was painted with.
 * - hue / saturation: HSV, the colour-wheel model the lessons teach (hue in degrees, 0 = red).
 * - lightness: OKLab L (0 black .. 1 white), a perceptual lightness so "lighter" matches what people see
 *   (HSV value would call pure yellow and pure blue equally light).
 * - colours are averaged in linear light, like paint layers mixing optically on screen.
 */
object ColorScience {

    data class Linear(val r: Double, val g: Double, val b: Double)

    data class Measured(
        val hueDeg: Double,
        val saturation: Double,
        val value: Double,
        val lightness: Double,
        val labA: Double,
        val labB: Double,
    ) {
        /** True when the colour is too grey for its hue to mean anything. */
        val isNeutral: Boolean get() = saturation < NEUTRAL_SATURATION || value < 0.06

        /** +1 for saturated orange (warm pole), -1 for saturated cyan-blue (cool pole), 0 for greys. */
        val warmth: Double get() = if (isNeutral) 0.0 else cos(Math.toRadians(hueDeg - WARM_POLE_DEG)) * saturation
    }

    const val NEUTRAL_SATURATION = 0.08
    const val WARM_POLE_DEG = 30.0

    fun toLinear(argb: Long): Linear {
        fun ch(shift: Int): Double {
            val c = ((argb shr shift) and 0xFFL).toDouble() / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return Linear(ch(16), ch(8), ch(0))
    }

    private fun encode(c: Double): Double {
        val x = c.coerceIn(0.0, 1.0)
        return if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1.0 / 2.4) - 0.055
    }

    fun measure(lin: Linear): Measured {
        // OKLab (Björn Ottosson, 2020).
        val l = cbrt(0.4122214708 * lin.r + 0.5363325363 * lin.g + 0.0514459929 * lin.b)
        val m = cbrt(0.2119034982 * lin.r + 0.6806995451 * lin.g + 0.1073969566 * lin.b)
        val s = cbrt(0.0883024619 * lin.r + 0.2817188376 * lin.g + 0.6299787005 * lin.b)
        val bigL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val b = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        // HSV from gamma-encoded sRGB.
        val r = encode(lin.r)
        val g = encode(lin.g)
        val bl = encode(lin.b)
        val mx = max(r, max(g, bl))
        val mn = min(r, min(g, bl))
        val d = mx - mn
        val hue = when {
            d < 1e-9 -> 0.0
            mx == r -> 60.0 * (((g - bl) / d).mod(6.0))
            mx == g -> 60.0 * ((bl - r) / d + 2.0)
            else -> 60.0 * ((r - g) / d + 4.0)
        }
        return Measured(
            hueDeg = (hue + 360.0) % 360.0,
            saturation = if (mx <= 1e-9) 0.0 else d / mx,
            value = mx,
            lightness = bigL,
            labA = a,
            labB = b,
        )
    }

    fun measure(argb: Long): Measured = measure(toLinear(argb))

    fun average(colors: List<Linear>): Linear {
        if (colors.isEmpty()) return Linear(0.0, 0.0, 0.0)
        return Linear(colors.sumOf { it.r } / colors.size, colors.sumOf { it.g } / colors.size, colors.sumOf { it.b } / colors.size)
    }

    /** Smallest angle between two hues, 0..180. */
    fun hueDistance(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    /** Distance from [hue] to the arc that runs clockwise from [from] to [to] (0 when inside). */
    fun hueDistanceToRange(hue: Double, from: Double, to: Double): Double {
        val span = ((to - from) % 360.0 + 360.0) % 360.0
        val off = ((hue - from) % 360.0 + 360.0) % 360.0
        if (off <= span) return 0.0
        return min(hueDistance(hue, from), hueDistance(hue, to))
    }

    /** Perceptual colour difference ×100 (OKLab Euclidean distance; ~2 is barely visible). */
    fun deltaE(a: Measured, b: Measured): Double {
        val dl = a.lightness - b.lightness
        val da = a.labA - b.labA
        val db = a.labB - b.labB
        return sqrt(dl * dl + da * da + db * db) * 100.0
    }

    fun parseHex(hex: String): Long {
        val h = hex.trim().removePrefix("#")
        require(h.length == 6) { "Expected #RRGGBB, got $hex" }
        return 0xFF000000L or h.toLong(16)
    }
}
