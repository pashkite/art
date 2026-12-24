package com.pashkite.artium.feature.practice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/** What the face of a figure does (ADR-0031). "L" and "R" are the viewer's sides, as everywhere in the skeleton. */
@Serializable
data class FaceExpression(
    /** 0 = shut, 1 = relaxed, more = wide open. */
    val eyeL: Float = 1f,
    val eyeR: Float = 1f,
    /** How far a shut lid bows upwards, as in a laughing eye; open eyes narrow from below. */
    val smilingEyes: Float = 0f,
    /** Where the eyes look: +x to the viewer's right, +y up; -1..1. */
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val browHeight: Float = 0f,
    /** Above 0 the inner ends go down (anger), below 0 they go up (sorrow). */
    val browAngle: Float = 0f,
    /** Above 0 the corners go up. */
    val mouthCurve: Float = 0f,
    val mouthOpen: Float = 0f,
    val mouthWidth: Float = 1f,
    val blush: Boolean = false,
) {
    fun mirrored() = copy(eyeL = eyeR, eyeR = eyeL, gazeX = -gazeX)
}

enum class ExpressionPreset(val labelKo: String, val face: FaceExpression) {
    NEUTRAL("무표정", FaceExpression()),
    SMILE("미소", FaceExpression(smilingEyes = 0.35f, browHeight = 0.15f, mouthCurve = 0.8f, mouthWidth = 1.2f)),
    LAUGH("활짝 웃음", FaceExpression(eyeL = 0f, eyeR = 0f, smilingEyes = 1f, browHeight = 0.5f, mouthCurve = 1f, mouthOpen = 0.8f, mouthWidth = 1.5f)),
    WINK("윙크", FaceExpression(eyeR = 0f, smilingEyes = 0.8f, browHeight = 0.2f, mouthCurve = 0.9f, mouthOpen = 0.5f, mouthWidth = 1.2f)),
    ANGRY("화남", FaceExpression(eyeL = 0.75f, eyeR = 0.75f, browHeight = -0.45f, browAngle = 1f, mouthCurve = -0.8f, mouthWidth = 1.1f)),
    SHOUT("소리침", FaceExpression(eyeL = 1.1f, eyeR = 1.1f, browHeight = -0.2f, browAngle = 1f, mouthCurve = -0.4f, mouthOpen = 1f, mouthWidth = 1.4f)),
    SAD("슬픔", FaceExpression(eyeL = 0.7f, eyeR = 0.7f, gazeY = -0.6f, browAngle = -0.9f, mouthCurve = -0.7f, mouthWidth = 0.9f)),
    SURPRISED("놀람", FaceExpression(eyeL = 1.3f, eyeR = 1.3f, browHeight = 1f, mouthOpen = 0.7f, mouthWidth = 0.75f)),
    SHY("부끄러움", FaceExpression(eyeL = 0.8f, eyeR = 0.8f, gazeX = 0.8f, gazeY = -0.5f, browAngle = -0.6f, mouthCurve = 0.3f, mouthWidth = 0.7f, blush = true)),
    TROUBLED("난처함", FaceExpression(eyeL = 0.85f, eyeR = 0.85f, gazeX = -0.8f, browHeight = 0.2f, browAngle = -0.8f, mouthCurve = -0.3f, mouthOpen = 0.2f, mouthWidth = 1.1f)),
    SMUG("의기양양", FaceExpression(eyeL = 0.6f, eyeR = 0.6f, gazeX = -0.4f, browHeight = 0.1f, browAngle = 0.55f, mouthCurve = 1f, mouthWidth = 1.35f)),
    ASLEEP("눈 감기", FaceExpression(eyeL = 0f, eyeR = 0f)),
}

/** Turns a [FaceExpression] into lines and filled patches lying on the skin of a mesh in its rest pose. */
internal object FaceDrawing {
    enum class Ink { LINE, BROW, FINE, WHITE, IRIS, PUPIL, SHINE, MOUTH, BLUSH }

    /** A polyline when [rows] is 0, otherwise a filled grid of ([rows] + 1) lines of ([COLS] + 1) points each. */
    class Shape(val ink: Ink, val points: FloatArray, val rows: Int)

    const val COLS = 12

    private const val EYE_IN = 0.0165f
    private const val EYE_OUT = 0.0570f
    private const val EYE_MID = 0.0365f

    fun shapes(mesh: SkinnedMesh, e: FaceExpression): List<Shape> {
        val skin = mesh.face
        val out = ArrayList<Shape>()
        fun line(ink: Ink, from: Float, to: Float, y: (Float) -> Float, x: (Float) -> Float) {
            val pts = FloatArray((COLS + 1) * 3)
            for (i in 0..COLS) (from + (to - from) * even(i)).let { u -> skin.place(x(u), y(u), pts, i * 3) }
            out += Shape(ink, pts, 0)
        }
        fun patch(ink: Ink, rows: Int, x: (Float) -> Float, top: (Float) -> Float, bottom: (Float) -> Float) {
            val pts = FloatArray((rows + 1) * (COLS + 1) * 3)
            for (r in 0..rows) for (i in 0..COLS) {
                val u = even(i)
                skin.place(x(u), mix(top(u), bottom(u), r.toFloat() / rows), pts, (r * (COLS + 1) + i) * 3)
            }
            out += Shape(ink, pts, rows)
        }
        for (side in intArrayOf(-1, 1)) {
            val open = (if (side < 0) e.eyeL else e.eyeR).coerceIn(0f, 1.3f)
            val smile = e.smilingEyes.coerceIn(0f, 1f)
            // Both lids run from the inner to the outer corner; shut, they are the same curve.
            val shut = mix(-0.0060f, 0.0095f, smile)
            fun corner(u: Float) = mix(0.0350f + 0.0015f * u, 0.0430f + 0.0050f * u, min(open, 1f))
            fun upper(u: Float) = corner(u) + mix(shut, 0.0155f, open) * bow(u)
            fun lower(u: Float) = corner(u) + mix(shut, -0.0170f + 0.0080f * smile, min(open, 1f)) * bow(u)
            val eyeX = { u: Float -> side * mix(EYE_IN, EYE_OUT, u) }
            if (open > 0.04f) {
                patch(Ink.WHITE, 4, eyeX, ::upper, ::lower)
                val cx = side * EYE_MID + 0.0085f * e.gazeX.coerceIn(-1f, 1f)
                val cy = 0.0440f + 0.0065f * e.gazeY.coerceIn(-1f, 1f)
                val size = 1f - 0.8f * max(0f, open - 1f)
                // Kept between the lids, which is what makes a half shut eye look half shut.
                fun disc(ink: Ink, x0: Float, y0: Float, rx: Float, ry: Float) {
                    fun x(u: Float) = x0 + rx * (2 * u - 1)
                    fun lid(u: Float) = ((side * x(u) - EYE_IN) / (EYE_OUT - EYE_IN)).coerceIn(0f, 1f)
                    fun half(u: Float) = ry * sqrt(max(0f, 1f - (2 * u - 1) * (2 * u - 1)))
                    fun top(u: Float) = (y0 + half(u)).coerceIn(lower(lid(u)), max(lower(lid(u)), upper(lid(u))))
                    fun bottom(u: Float) = (y0 - half(u)).coerceIn(lower(lid(u)), max(lower(lid(u)), upper(lid(u))))
                    patch(ink, 3, ::x, ::top, ::bottom)
                    if (ink == Ink.IRIS) {
                        line(Ink.FINE, 0f, 1f, ::top, ::x)
                        line(Ink.FINE, 0f, 1f, ::bottom, ::x)
                    }
                }
                disc(Ink.IRIS, cx, cy, 0.0105f * size, 0.0145f * size)
                disc(Ink.PUPIL, cx, cy, 0.0048f * size, 0.0075f * size)
                disc(Ink.SHINE, cx - 0.0040f * size, cy + 0.0065f * size, 0.0030f * size, 0.0036f * size)
                line(Ink.LINE, 0.22f, 0.8f, ::lower, eyeX)
            }
            line(Ink.LINE, 0f, 1f, ::upper, eyeX)
            val angle = e.browAngle.coerceIn(-1f, 1f)
            val raise = 0.0095f * e.browHeight.coerceIn(-1f, 1f)
            val inner = 0.0735f + raise - if (angle > 0f) 0.0110f * angle else 0.0085f * angle
            val outer = 0.0745f + raise + if (angle > 0f) 0.0045f * angle else 0.0070f * angle
            line(Ink.BROW, 0f, 1f, { u -> mix(inner, outer, u) + 0.0060f * (1f - 0.6f * abs(angle)) * bow(u) }) { u -> side * mix(0.0165f - 0.0020f * max(0f, angle), 0.0590f, u) }
            if (e.blush) {
                patch(Ink.BLUSH, 2, { u -> side * (0.0470f + 0.0135f * (2 * u - 1)) }, { u -> 0.0100f + 0.0065f * sqrt(bow(u)) }, { u -> 0.0100f - 0.0065f * sqrt(bow(u)) })
                for (k in -1..1) line(Ink.FINE, 0f, 1f, { u -> 0.0070f + 0.0065f * u }) { u -> side * 0.0470f + 0.0065f * k + 0.0030f * u }
            }
        }
        val curve = e.mouthCurve.coerceIn(-1f, 1f)
        val half = 0.0125f * e.mouthWidth.coerceIn(0.5f, 1.6f)
        val drop = 0.0210f * e.mouthOpen.coerceIn(0f, 1f)
        val mouthX = { u: Float -> half * (2 * u - 1) }
        // An open mouth keeps its upper lip flat when smiling and arches it otherwise.
        fun lip(u: Float) = -0.0195f + 0.0045f * curve - (0.0020f + 0.0080f * curve) * bow(u) * (if (drop > 0f && curve > 0f) 0.6f else 1f) + 0.25f * drop * bow(u) * (1f - max(0f, curve))
        fun jaw(u: Float) = lip(u) - drop * sqrt(bow(u))
        if (drop > 0.001f) {
            patch(Ink.MOUTH, 4, mouthX, ::lip, ::jaw)
            line(Ink.LINE, 0f, 1f, ::jaw, mouthX)
        }
        line(Ink.LINE, 0f, 1f, ::lip, mouthX)
        return out
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Points closer together towards both ends, where round shapes turn fastest. */
    private fun even(i: Int) = (1f - cos(PI.toFloat() * i / COLS)) / 2

    /** 0 at both ends, 1 in the middle. */
    private fun bow(u: Float) = max(0f, 4f * u * (1f - u))
}

/** How far forward the skin of the face is, sampled from the mesh in its rest pose. */
internal class FaceSurface(mesh: SkinnedMesh) {
    private val head = mesh.restPositions[mesh.boneNames.indexOf("head")]
    private val depth = FloatArray(NX * NY) { Float.NEGATIVE_INFINITY }

    init {
        val p = mesh.positions
        for (t in 0 until mesh.triangleCount) {
            val v = IntArray(3) { (mesh.triangles[t * 3 + it].toInt() and 0xFFFF) * 3 }
            // In grid units.
            val x = FloatArray(3) { (p[v[it]] - head.x - X0) / STEP }
            val y = FloatArray(3) { (p[v[it] + 1] - head.y - Y0) / STEP }
            val x0 = max(0, x.min().toInt()); val x1 = min(NX - 1, x.max().toInt() + 1)
            val y0 = max(0, y.min().toInt()); val y1 = min(NY - 1, y.max().toInt() + 1)
            val area = (x[1] - x[0]) * (y[2] - y[0]) - (y[1] - y[0]) * (x[2] - x[0])
            if (x0 > x1 || y0 > y1 || abs(area) < 1e-9f) continue
            for (j in y0..y1) for (i in x0..x1) {
                val a = ((x[1] - i) * (y[2] - j) - (y[1] - j) * (x[2] - i)) / area
                val b = ((x[2] - i) * (y[0] - j) - (y[2] - j) * (x[0] - i)) / area
                val c = 1f - a - b
                if (a < -1e-4f || b < -1e-4f || c < -1e-4f) continue
                depth[j * NX + i] = max(depth[j * NX + i], a * p[v[0] + 2] + b * p[v[1] + 2] + c * p[v[2] + 2])
            }
        }
    }

    /** Writes the point just above the skin at ([x], [y]) from the head joint. */
    fun place(x: Float, y: Float, out: FloatArray, at: Int) {
        val gx = ((x - X0) / STEP).coerceIn(0f, NX - 1.001f)
        val gy = ((y - Y0) / STEP).coerceIn(0f, NY - 1.001f)
        val i = gx.toInt(); val j = gy.toInt()
        val fx = gx - i; val fy = gy - j
        fun d(a: Int, b: Int) = depth[(j + b) * NX + i + a]
        out[at] = head.x + x
        out[at + 1] = head.y + y
        out[at + 2] = (d(0, 0) * (1 - fx) + d(1, 0) * fx) * (1 - fy) + (d(0, 1) * (1 - fx) + d(1, 1) * fx) * fy + ABOVE
    }

    private companion object {
        const val STEP = 0.002f
        const val X0 = -0.066f
        const val Y0 = -0.056f
        const val NX = 67
        const val NY = 81
        const val ABOVE = 0.0022f
    }
}
