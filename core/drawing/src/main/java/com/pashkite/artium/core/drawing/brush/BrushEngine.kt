package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.drawing.input.PressureCurve
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Serializable brush preset supporting both built-in and custom user brushes.
 */
@Serializable
data class BrushPreset(
    val id: String,
    val nameKo: String,
    val brushType: BrushType,
    val defaultSizePx: Float,
    val minSizePx: Float = 1f,
    val maxSizePx: Float = 240f,
    val defaultOpacity: Float = 1f,
    val spacingRatio: Float = 0.18f,
    val hardness: Float = 0.85f,
    val pressureSizeInfluence: Float = 0.75f,
    val pressureOpacityInfluence: Float = 0.2f,
    val tiltWidthInfluence: Float = 0.35f,
    val textureGrain: Float = 0f,
    val wetness: Float = 0f,
    val pigmentLoad: Float = 1f,
    val defaultStabilization: Int = 15,
    val isCustom: Boolean = false,
) {
    fun toStrokeStyle(
        colorArgb: Long,
        sizePx: Float = defaultSizePx,
        opacity: Float = defaultOpacity,
        stabilization: Int = defaultStabilization,
    ): StrokeStyle = StrokeStyle(
        brushId = id,
        brushType = brushType,
        brushVersion = 1,
        colorArgb = colorArgb,
        sizePx = sizePx.coerceIn(minSizePx, maxSizePx),
        opacity = opacity.coerceIn(0.01f, 1f),
        stabilization = stabilization.coerceIn(0, 100),
        pressureSensitivity = pressureSizeInfluence,
        isEraser = brushType == BrushType.ERASER_STROKE ||
            brushType == BrushType.ERASER_PARTIAL ||
            brushType == BrushType.ERASER_INTERSECTION,
    )
}

@Serializable
data class ColorPalette(
    val id: String,
    val nameKo: String,
    val colorsArgb: List<Long>,
    val isCustom: Boolean = false,
)

/**
 * Default pro brush library covering all 12 BrushTypes and custom preset serialization.
 */
object DefaultBrushes {
    val ALL: List<BrushPreset> = listOf(
        BrushPreset(
            id = "brush_pencil_hb",
            nameKo = "연필 (HB)",
            brushType = BrushType.PENCIL,
            defaultSizePx = 8f,
            defaultOpacity = 0.85f,
            spacingRatio = 0.15f,
            hardness = 0.7f,
            pressureSizeInfluence = 0.45f,
            pressureOpacityInfluence = 0.6f,
            tiltWidthInfluence = 0.85f,
            textureGrain = 0.55f,
            defaultStabilization = 10,
        ),
        BrushPreset(
            id = "brush_ink_gpen",
            nameKo = "잉크 펜 (G펜)",
            brushType = BrushType.INK_PEN,
            defaultSizePx = 10f,
            defaultOpacity = 1f,
            spacingRatio = 0.10f,
            hardness = 1.0f,
            pressureSizeInfluence = 0.9f,
            pressureOpacityInfluence = 0.05f,
            tiltWidthInfluence = 0.15f,
            defaultStabilization = 35,
        ),
        BrushPreset(
            id = "brush_round",
            nameKo = "둥근 붓",
            brushType = BrushType.ROUND_BRUSH,
            defaultSizePx = 22f,
            defaultOpacity = 0.92f,
            spacingRatio = 0.12f,
            hardness = 0.78f,
            pressureSizeInfluence = 0.7f,
            pressureOpacityInfluence = 0.35f,
            tiltWidthInfluence = 0.4f,
            defaultStabilization = 20,
        ),
        BrushPreset(
            id = "brush_marker",
            nameKo = "마커",
            brushType = BrushType.MARKER,
            defaultSizePx = 32f,
            defaultOpacity = 0.75f,
            spacingRatio = 0.14f,
            hardness = 0.9f,
            pressureSizeInfluence = 0.2f,
            pressureOpacityInfluence = 0.15f,
            tiltWidthInfluence = 0.3f,
            defaultStabilization = 25,
        ),
        BrushPreset(
            id = "brush_airbrush",
            nameKo = "에어브러시",
            brushType = BrushType.AIRBRUSH,
            defaultSizePx = 64f,
            defaultOpacity = 0.35f,
            spacingRatio = 0.18f,
            hardness = 0.15f,
            pressureSizeInfluence = 0.25f,
            pressureOpacityInfluence = 0.75f,
            defaultStabilization = 15,
        ),
        BrushPreset(
            id = "brush_texture_charcoal",
            nameKo = "질감 텍스처 (목탄)",
            brushType = BrushType.TEXTURE,
            defaultSizePx = 28f,
            defaultOpacity = 0.85f,
            spacingRatio = 0.22f,
            hardness = 0.55f,
            pressureSizeInfluence = 0.5f,
            pressureOpacityInfluence = 0.5f,
            tiltWidthInfluence = 0.75f,
            textureGrain = 0.8f,
            defaultStabilization = 10,
        ),
        BrushPreset(
            id = "brush_watercolor",
            nameKo = "수채화풍 붓",
            brushType = BrushType.WATERCOLOR_STYLE,
            defaultSizePx = 38f,
            defaultOpacity = 0.55f,
            spacingRatio = 0.14f,
            hardness = 0.45f,
            pressureSizeInfluence = 0.6f,
            pressureOpacityInfluence = 0.45f,
            wetness = 0.75f,
            pigmentLoad = 0.65f,
            defaultStabilization = 20,
        ),
        BrushPreset(
            id = "brush_oil",
            nameKo = "유화풍 붓",
            brushType = BrushType.OIL_STYLE,
            defaultSizePx = 34f,
            defaultOpacity = 0.95f,
            spacingRatio = 0.12f,
            hardness = 0.82f,
            pressureSizeInfluence = 0.55f,
            pressureOpacityInfluence = 0.2f,
            wetness = 0.6f,
            pigmentLoad = 0.85f,
            textureGrain = 0.3f,
            defaultStabilization = 18,
        ),
        BrushPreset(
            id = "brush_smudge",
            nameKo = "문지르기 (블렌더)",
            brushType = BrushType.SMUDGE,
            defaultSizePx = 30f,
            defaultOpacity = 0.7f,
            spacingRatio = 0.15f,
            hardness = 0.4f,
            wetness = 0.9f,
            pigmentLoad = 0.1f,
            defaultStabilization = 15,
        ),
        BrushPreset(
            id = "eraser_partial",
            nameKo = "부분 지우개",
            brushType = BrushType.ERASER_PARTIAL,
            defaultSizePx = 24f,
            defaultOpacity = 1f,
            spacingRatio = 0.15f,
            hardness = 0.9f,
            defaultStabilization = 10,
        ),
        BrushPreset(
            id = "eraser_stroke",
            nameKo = "선 단위 지우개",
            brushType = BrushType.ERASER_STROKE,
            defaultSizePx = 18f,
            defaultOpacity = 1f,
            defaultStabilization = 0,
        ),
        BrushPreset(
            id = "eraser_intersection",
            nameKo = "교차점 지우개",
            brushType = BrushType.ERASER_INTERSECTION,
            defaultSizePx = 16f,
            defaultOpacity = 1f,
            defaultStabilization = 0,
        ),
    )

    val DEFAULT_PALETTES: List<ColorPalette> = listOf(
        ColorPalette(
            id = "palette_basic_sketch",
            nameKo = "기본 스케치",
            colorsArgb = listOf(
                0xFF1A1A1A, 0xFF4A4A4A, 0xFF8C8C8C, 0xFFD9D9D9, 0xFFFFFFFF,
                0xFF2B4C7E, 0xFF567EBB, 0xFFC0392B, 0xFFE67E22, 0xFF27AE60,
            ),
        ),
        ColorPalette(
            id = "palette_skin_tones",
            nameKo = "인물 피부톤",
            colorsArgb = listOf(
                0xFFFFE5D4, 0xFFF7CFAF, 0xFFE8B490, 0xFFD4966E, 0xFFB06D49,
                0xFF8C4E32, 0xFF633422, 0xFFE89B9B, 0xFFC46D6D, 0xFF7B5B6B,
            ),
        ),
        ColorPalette(
            id = "palette_watercolor",
            nameKo = "수채화 팔레트",
            colorsArgb = listOf(
                0xFF3A5BA0, 0xFF5B9BD5, 0xFF48A999, 0xFF82B366, 0xFFF1C40F,
                0xFFE59866, 0xFFD98880, 0xFFAF7AC5, 0xFF5D6D7E, 0xFF2C3E50,
            ),
        ),
    )

    fun byId(id: String): BrushPreset = ALL.firstOrNull { it.id == id } ?: ALL.first()

    fun byType(type: BrushType): BrushPreset = ALL.firstOrNull { it.brushType == type } ?: ALL.first()

    fun encodePresets(presets: List<BrushPreset>): String = ArtiumJson.encodeToString(presets)

    fun decodePresets(json: String): List<BrushPreset> = ArtiumJson.decodeFromString(json)

    fun encodePalettes(palettes: List<ColorPalette>): String = ArtiumJson.encodeToString(palettes)

    fun decodePalettes(json: String): List<ColorPalette> = ArtiumJson.decodeFromString(json)
}

/**
 * Color wheel conversion, eyedropper sampling, and painterly pigment mixing.
 */
object ColorMixer {
    fun hsvToArgb(hue: Float, saturation: Float, value: Float, alpha: Float = 1f): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
    }

    fun argbToHsv(argb: Long): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val h = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val s = if (maxC < 1e-5f) 0f else delta / maxC
        return floatArrayOf((h + 360f) % 360f, s, maxC)
    }

    /**
     * Subtractive-leaning painterly blend between canvas pigment and brush pigment.
     */
    fun mixPigments(baseArgb: Int, brushArgb: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val ba = Color.alpha(baseArgb)
        if (ba == 0) return brushArgb
        val br = Color.red(baseArgb)
        val bg = Color.green(baseArgb)
        val bb = Color.blue(baseArgb)
        val nr = Color.red(brushArgb)
        val ng = Color.green(brushArgb)
        val nb = Color.blue(brushArgb)
        val r = (br * (1f - t) + nr * t).roundToInt().coerceIn(0, 255)
        val g = (bg * (1f - t) + ng * t).roundToInt().coerceIn(0, 255)
        val b = (bb * (1f - t) + nb * t).roundToInt().coerceIn(0, 255)
        val a = max(ba, Color.alpha(brushArgb))
        return Color.argb(a, r, g, b)
    }

    fun sampleEyedropper(bitmap: Bitmap, docX: Float, docY: Float): Long? {
        val ix = docX.roundToInt()
        val iy = docY.roundToInt()
        if (ix !in 0 until bitmap.width || iy !in 0 until bitmap.height) return null
        return bitmap.getPixel(ix, iy).toLong() and 0xFFFFFFFFL
    }
}

/**
 * Deterministic rasterizer for all BrushTypes using seeded PRNG so replay/timelapse
 * produces identical pixel output across runs.
 */
object StrokeRasterizer {
    fun renderStroke(
        target: Bitmap,
        stroke: StrokeRecord,
        preset: BrushPreset = DefaultBrushes.byId(stroke.style.brushId),
        prngSeed: Long = 0L,
        pressureCurve: PressureCurve = PressureCurve.LINEAR,
        alphaLock: Boolean = false,
    ) {
        val points = if (stroke.renderedPoints.isNotEmpty()) {
            stroke.renderedPoints
        } else {
            stroke.rawPoints.map { Vec2(it.x, it.y) }
        }
        if (points.isEmpty()) return

        val canvas = Canvas(target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val isEraser = stroke.style.isEraser ||
            stroke.style.brushType == BrushType.ERASER_PARTIAL ||
            stroke.style.brushType == BrushType.ERASER_STROKE

        if (isEraser) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        } else if (alphaLock) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }

        val baseColor = stroke.style.colorArgb.toInt()
        val rng = Random(prngSeed xor stroke.strokeId.hashCode().toLong())
        var carryColor = baseColor

        fun samplePressureAt(index: Int): Float {
            if (stroke.rawPoints.isEmpty()) return 1f
            val rawIdx = ((index.toFloat() / max(1, points.lastIndex)) * stroke.rawPoints.lastIndex)
                .roundToInt()
                .coerceIn(0, stroke.rawPoints.lastIndex)
            return pressureCurve.map(stroke.rawPoints[rawIdx].pressure)
        }

        fun sampleTiltAt(index: Int): Float {
            if (stroke.rawPoints.isEmpty()) return 0f
            val rawIdx = ((index.toFloat() / max(1, points.lastIndex)) * stroke.rawPoints.lastIndex)
                .roundToInt()
                .coerceIn(0, stroke.rawPoints.lastIndex)
            return stroke.rawPoints[rawIdx].tilt
        }

        fun stamp(x: Float, y: Float, radius: Float, alpha: Float, tilt: Float) {
            val clampedAlpha = (alpha.coerceIn(0.01f, 1f) * 255f).roundToInt().coerceIn(1, 255)
            val effectiveRadius = radius * (1f + preset.tiltWidthInfluence * (tilt / 1.57f).coerceIn(0f, 1f))
            when (stroke.style.brushType) {
                BrushType.SMUDGE -> {
                    val ix = x.roundToInt().coerceIn(0, target.width - 1)
                    val iy = y.roundToInt().coerceIn(0, target.height - 1)
                    val sampled = target.getPixel(ix, iy)
                    carryColor = ColorMixer.mixPigments(carryColor, sampled, 0.35f)
                    paint.color = Color.argb(clampedAlpha, Color.red(carryColor), Color.green(carryColor), Color.blue(carryColor))
                    canvas.drawCircle(x, y, effectiveRadius, paint)
                }
                BrushType.OIL_STYLE -> {
                    val ix = x.roundToInt().coerceIn(0, target.width - 1)
                    val iy = y.roundToInt().coerceIn(0, target.height - 1)
                    val under = target.getPixel(ix, iy)
                    carryColor = ColorMixer.mixPigments(carryColor, under, preset.wetness * 0.25f)
                    carryColor = ColorMixer.mixPigments(carryColor, baseColor, preset.pigmentLoad * 0.45f)
                    paint.color = Color.argb(clampedAlpha, Color.red(carryColor), Color.green(carryColor), Color.blue(carryColor))
                    canvas.drawCircle(x, y, effectiveRadius, paint)
                }
                BrushType.WATERCOLOR_STYLE -> {
                    // Soft translucent interior + subtle wet pigment edge ring
                    val innerAlpha = (clampedAlpha * 0.55f).roundToInt().coerceAtLeast(1)
                    paint.style = Paint.Style.FILL
                    paint.color = Color.argb(innerAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    canvas.drawCircle(x, y, effectiveRadius, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = max(1f, effectiveRadius * 0.14f)
                    paint.color = Color.argb((clampedAlpha * 0.72f).roundToInt().coerceAtLeast(1), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    canvas.drawCircle(x, y, effectiveRadius * 0.94f, paint)
                    paint.style = Paint.Style.FILL
                }
                BrushType.PENCIL, BrushType.TEXTURE -> {
                    val grainCount = max(2, (effectiveRadius * 0.8f).roundToInt().coerceAtMost(14))
                    for (g in 0 until grainCount) {
                        val angle = rng.nextFloat() * 6.283185f
                        val dist = rng.nextFloat() * effectiveRadius
                        val gx = x + cos(angle) * dist
                        val gy = y + kotlin.math.sin(angle) * dist
                        val dotA = (clampedAlpha * (0.4f + rng.nextFloat() * 0.6f)).roundToInt().coerceIn(1, 255)
                        paint.color = Color.argb(dotA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                        canvas.drawCircle(gx, gy, max(0.8f, effectiveRadius * 0.28f), paint)
                    }
                }
                BrushType.AIRBRUSH -> {
                    // Multi-ring soft falloff
                    for (ring in 3 downTo 1) {
                        val frac = ring / 3f
                        val ringA = (clampedAlpha * (0.18f / frac)).roundToInt().coerceIn(1, 255)
                        paint.color = Color.argb(ringA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                        canvas.drawCircle(x, y, effectiveRadius * frac, paint)
                    }
                }
                else -> {
                    paint.color = if (isEraser) Color.TRANSPARENT else Color.argb(
                        clampedAlpha,
                        Color.red(baseColor),
                        Color.green(baseColor),
                        Color.blue(baseColor),
                    )
                    canvas.drawCircle(x, y, effectiveRadius, paint)
                }
            }
        }

        if (points.size == 1) {
            val p = samplePressureAt(0)
            val width = if (stroke.vectorWidths.isNotEmpty()) stroke.vectorWidths[0] else {
                stroke.style.sizePx * (1f - preset.pressureSizeInfluence + preset.pressureSizeInfluence * p)
            }
            stamp(points[0].x, points[0].y, max(0.5f, width * 0.5f), stroke.style.opacity, sampleTiltAt(0))
            return
        }

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val dist = hypot(b.x - a.x, b.y - a.y)
            val pA = samplePressureAt(i)
            val pB = samplePressureAt(i + 1)
            val wA = stroke.vectorWidths.getOrNull(i)
                ?: (stroke.style.sizePx * (1f - preset.pressureSizeInfluence + preset.pressureSizeInfluence * pA))
            val wB = stroke.vectorWidths.getOrNull(i + 1)
                ?: (stroke.style.sizePx * (1f - preset.pressureSizeInfluence + preset.pressureSizeInfluence * pB))
            val stepPx = max(1.0f, max(wA, wB) * preset.spacingRatio.coerceIn(0.08f, 0.5f))
            val steps = max(1, (dist / stepPx).roundToInt())
            val tiltA = sampleTiltAt(i)
            val tiltB = sampleTiltAt(i + 1)

            for (s in 0..steps) {
                val t = s.toFloat() / steps.toFloat()
                val x = a.x + (b.x - a.x) * t
                val y = a.y + (b.y - a.y) * t
                val w = wA + (wB - wA) * t
                val p = pA + (pB - pA) * t
                val alpha = stroke.style.opacity * (1f - preset.pressureOpacityInfluence + preset.pressureOpacityInfluence * p)
                stamp(x, y, max(0.5f, w * 0.5f), alpha, tiltA + (tiltB - tiltA) * t)
            }
        }
    }
}
