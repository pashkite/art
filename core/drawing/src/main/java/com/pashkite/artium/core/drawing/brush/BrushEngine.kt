package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.drawing.input.PressureCurve
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BrushTip
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.GrainTexture
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.TipShape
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
    val tiltSupported: Boolean = false,
    val tiltSizeScale: Float = 2.6f,
    val tiltAspectRatio: Float = 0.42f,
    val tiltOpacityReduction: Float = 0.35f,
    val textureGrain: Float = 0f,
    val wetness: Float = 0f,
    val pigmentLoad: Float = 1f,
    val defaultStabilization: Int = 15,
    val isCustom: Boolean = false,
    /** Pressure response exponent (<1 softer: light pressure already gives width; >1 firmer). */
    val pressureGamma: Float = 1f,
    /** For a custom brush: the built-in brush it was made from. */
    val baseBrushId: String? = null,
    /** Set for brushes of the mark-by-mark engine (ADR-0034). */
    val tip: BrushTip? = null,
) {
    /** The same brush with every value inside what the engine can draw; for brushes read from a file. */
    fun withinLimits(): BrushPreset {
        fun Float.within(from: Float, to: Float, other: Float) = if (isFinite()) coerceIn(from, to) else other
        val small = minSizePx.within(0.5f, 50f, 1f)
        val large = maxSizePx.within(small, 500f, 240f)
        return copy(
            nameKo = nameKo.take(30), minSizePx = small, maxSizePx = large, defaultSizePx = defaultSizePx.within(small, large, small),
            defaultOpacity = defaultOpacity.within(0.05f, 1f, 1f), spacingRatio = spacingRatio.within(0.02f, 3f, 0.1f),
            pressureSizeInfluence = pressureSizeInfluence.within(0f, 1f, 0.5f), pressureOpacityInfluence = pressureOpacityInfluence.within(0f, 1f, 0f),
            tiltWidthInfluence = tiltWidthInfluence.within(0f, 1f, 0f), tiltSizeScale = tiltSizeScale.within(0f, 4f, 1f), tiltAspectRatio = tiltAspectRatio.within(0.2f, 1f, 1f),
            wetness = wetness.within(0f, 1f, 0f), pressureGamma = pressureGamma.within(0.2f, 4f, 1f), defaultStabilization = defaultStabilization.coerceIn(0, 100),
            tip = tip?.let { t ->
                t.copy(
                    hardness = t.hardness.within(0f, 1f, 1f), roundness = t.roundness.within(0.05f, 1f, 1f), angleDeg = t.angleDeg.within(-180f, 180f, 0f), flow = t.flow.within(0.01f, 1f, 1f),
                    grainScale = t.grainScale.within(0.25f, 8f, 1f), grainStrength = t.grainStrength.within(0f, 1f, 0f), scatter = t.scatter.within(0f, 4f, 0f), count = t.count.coerceIn(1, 16),
                    sizeJitter = t.sizeJitter.within(0f, 1f, 0f), angleJitter = t.angleJitter.within(0f, 1f, 0f), opacityJitter = t.opacityJitter.within(0f, 1f, 0f),
                    hueJitter = t.hueJitter.within(0f, 1f, 0f), saturationJitter = t.saturationJitter.within(0f, 1f, 0f), valueJitter = t.valueJitter.within(0f, 1f, 0f),
                    wetEdge = t.wetEdge.within(0f, 1f, 0f), mix = t.mix.within(0f, 1f, 0f), taperIn = t.taperIn.within(0f, 40f, 0f),
                )
            },
        )
    }

    /** A see-through line of an ink pen needs its own layer too, or it darkens where its marks overlap. */
    private fun tipFor(opacity: Float): BrushTip? =
        tip ?: if (brushType == BrushType.INK_PEN && (opacity < 0.995f || pressureOpacityInfluence > 0.1f)) BrushTip() else null

    fun toStrokeStyle(
        colorArgb: Long,
        sizePx: Float = defaultSizePx,
        opacity: Float = defaultOpacity,
        stabilization: Int = defaultStabilization,
    ): StrokeStyle = StrokeStyle(
        brushId = id,
        brushType = brushType,
        brushVersion = StrokeRasterizer.CURRENT_BRUSH_VERSION,
        colorArgb = colorArgb,
        sizePx = sizePx.coerceIn(minSizePx, maxSizePx),
        opacity = opacity.coerceIn(0.01f, 1f),
        stabilization = stabilization.coerceIn(0, 100),
        pressureSensitivity = pressureSizeInfluence,
        isEraser = brushType == BrushType.ERASER_STROKE ||
            brushType == BrushType.ERASER_PARTIAL ||
            brushType == BrushType.ERASER_INTERSECTION,
        baseBrushId = baseBrushId ?: id,
        spacingRatio = spacingRatio,
        pressureSizeInfluence = pressureSizeInfluence,
        pressureOpacityInfluence = pressureOpacityInfluence,
        pressureGamma = pressureGamma,
        tiltWidthInfluence = tiltWidthInfluence,
        tip = tipFor(opacity),
        wetness = if (tip != null) wetness else null,
    )
}

/**
 * Computes elliptical brush contact footprint from stylus tilt (radians, 0 = vertical, pi/2 = flat)
 * and orientation (radians) without interfering with pressure dynamics.
 */
data class TiltFootprint(
    val majorRadiusPx: Float,
    val minorRadiusPx: Float,
    val rotationDegrees: Float,
    val opacityMultiplier: Float,
    val normalizedTilt: Float,
)

object BrushTiltDynamics {
    private const val HALF_PI = 1.5707964f
    private const val TILT_DEADZONE_RAD = 0.14f // ~8 degrees upright deadzone

    fun computeFootprint(
        baseRadiusPx: Float,
        tiltRad: Float,
        orientationRad: Float,
        tiltAxisSupported: Boolean,
        preset: BrushPreset,
    ): TiltFootprint {
        val safeBase = max(0.5f, baseRadiusPx)
        if (!preset.tiltSupported || !tiltAxisSupported || !tiltRad.isFinite()) {
            return TiltFootprint(
                majorRadiusPx = safeBase,
                minorRadiusPx = safeBase,
                rotationDegrees = 0f,
                opacityMultiplier = 1f,
                normalizedTilt = 0f,
            )
        }
        val clampedTilt = tiltRad.coerceIn(0f, HALF_PI)
        val activeTilt = ((clampedTilt - TILT_DEADZONE_RAD) / (HALF_PI - TILT_DEADZONE_RAD)).coerceIn(0f, 1f)
        if (activeTilt <= 0.001f) {
            return TiltFootprint(
                majorRadiusPx = safeBase,
                minorRadiusPx = safeBase,
                rotationDegrees = 0f,
                opacityMultiplier = 1f,
                normalizedTilt = 0f,
            )
        }
        val strength = preset.tiltWidthInfluence.coerceIn(0f, 1f)
        val effectiveFactor = activeTilt * strength
        val major = safeBase * (1f + preset.tiltSizeScale * effectiveFactor)
        val minorScale = 1f - (1f - preset.tiltAspectRatio.coerceIn(0.2f, 1f)) * effectiveFactor
        val minor = max(0.5f, safeBase * (1f + 0.5f * effectiveFactor) * minorScale)
        val opacityMult = (1f - preset.tiltOpacityReduction.coerceIn(0f, 0.7f) * effectiveFactor).coerceIn(0.25f, 1f)
        val safeOrient = if (orientationRad.isFinite()) orientationRad else 0f
        val angleDeg = Math.toDegrees(safeOrient.toDouble()).toFloat()
        return TiltFootprint(
            majorRadiusPx = major,
            minorRadiusPx = minor,
            rotationDegrees = angleDeg,
            opacityMultiplier = opacityMult,
            normalizedTilt = activeTilt,
        )
    }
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
            defaultSizePx = 10f,
            defaultOpacity = 0.88f,
            spacingRatio = 0.14f,
            hardness = 0.7f,
            pressureSizeInfluence = 0.45f,
            pressureOpacityInfluence = 0.55f,
            tiltWidthInfluence = 0.95f,
            tiltSupported = true,
            tiltSizeScale = 3.2f,
            tiltAspectRatio = 0.36f,
            tiltOpacityReduction = 0.42f,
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
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            defaultStabilization = 35,
        ),
        BrushPreset(
            id = "brush_round",
            nameKo = "둥근 붓",
            brushType = BrushType.ROUND_BRUSH,
            defaultSizePx = 22f,
            defaultOpacity = 0.92f,
            spacingRatio = 0.08f,
            hardness = 0.78f,
            pressureSizeInfluence = 0.7f,
            pressureOpacityInfluence = 0.35f,
            tiltWidthInfluence = 0.65f,
            tiltSupported = true,
            tiltSizeScale = 2.0f,
            tiltAspectRatio = 0.52f,
            tiltOpacityReduction = 0.18f,
            defaultStabilization = 20,
            tip = BrushTip(hardness = 0.55f, flow = 0.55f),
        ),
        BrushPreset(
            id = "brush_marker",
            nameKo = "마커",
            brushType = BrushType.MARKER,
            defaultSizePx = 32f,
            defaultOpacity = 0.75f,
            spacingRatio = 0.05f,
            hardness = 0.9f,
            pressureSizeInfluence = 0.2f,
            pressureOpacityInfluence = 0.15f,
            tiltWidthInfluence = 0.75f,
            tiltSupported = true,
            tiltSizeScale = 1.8f,
            tiltAspectRatio = 0.35f,
            tiltOpacityReduction = 0.10f,
            defaultStabilization = 25,
            tip = BrushTip(shape = TipShape.SQUARE, roundness = 0.45f, angleDeg = -40f),
        ),
        BrushPreset(
            id = "brush_airbrush",
            nameKo = "에어브러시",
            brushType = BrushType.AIRBRUSH,
            defaultSizePx = 64f,
            defaultOpacity = 1f,
            spacingRatio = 0.06f,
            hardness = 0.15f,
            pressureSizeInfluence = 0.25f,
            pressureOpacityInfluence = 0.75f,
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            defaultStabilization = 15,
            tip = BrushTip(hardness = 0f, flow = 0.12f),
        ),
        BrushPreset(
            id = "brush_texture_charcoal",
            nameKo = "질감 텍스처 (목탄)",
            brushType = BrushType.TEXTURE,
            defaultSizePx = 28f,
            defaultOpacity = 0.85f,
            spacingRatio = 0.09f,
            hardness = 0.55f,
            pressureSizeInfluence = 0.5f,
            pressureOpacityInfluence = 0.5f,
            tiltWidthInfluence = 1.0f,
            tiltSupported = true,
            tiltSizeScale = 3.0f,
            tiltAspectRatio = 0.38f,
            tiltOpacityReduction = 0.38f,
            textureGrain = 0.8f,
            defaultStabilization = 10,
            tip = BrushTip(shape = TipShape.CHALK, flow = 0.6f, grain = GrainTexture.PAPER, grainScale = 1.6f, grainStrength = 0.7f, angleJitter = 1f),
        ),
        BrushPreset(
            id = "brush_watercolor",
            nameKo = "수채화풍 붓",
            brushType = BrushType.WATERCOLOR_STYLE,
            defaultSizePx = 38f,
            defaultOpacity = 0.7f,
            spacingRatio = 0.05f,
            hardness = 0.45f,
            pressureSizeInfluence = 0.6f,
            pressureOpacityInfluence = 0.15f,
            tiltWidthInfluence = 0.55f,
            tiltSupported = true,
            tiltSizeScale = 1.6f,
            tiltAspectRatio = 0.58f,
            tiltOpacityReduction = 0.20f,
            wetness = 0.75f,
            pigmentLoad = 0.65f,
            defaultStabilization = 20,
            tip = BrushTip(hardness = 0.72f, flow = 0.5f, grain = GrainTexture.WATERCOLOR, grainScale = 1.5f, grainStrength = 0.16f, wetEdge = 0.95f, sizeJitter = 0.08f),
        ),
        BrushPreset(
            id = "brush_oil",
            nameKo = "유화풍 붓",
            brushType = BrushType.OIL_STYLE,
            defaultSizePx = 34f,
            defaultOpacity = 0.95f,
            spacingRatio = 0.04f,
            hardness = 0.82f,
            pressureSizeInfluence = 0.55f,
            pressureOpacityInfluence = 0.2f,
            tiltWidthInfluence = 0.60f,
            tiltSupported = true,
            tiltSizeScale = 1.7f,
            tiltAspectRatio = 0.50f,
            tiltOpacityReduction = 0.12f,
            wetness = 0.6f,
            pigmentLoad = 0.85f,
            textureGrain = 0.3f,
            defaultStabilization = 18,
            tip = BrushTip(shape = TipShape.BRISTLE, followStroke = true, mix = 0.55f, flow = 0.85f),
        ),
        BrushPreset(
            id = "brush_smudge",
            nameKo = "문지르기 (블렌더)",
            brushType = BrushType.SMUDGE,
            defaultSizePx = 30f,
            defaultOpacity = 0.9f,
            spacingRatio = 0.06f,
            hardness = 0.4f,
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            wetness = 0.9f,
            pigmentLoad = 0.1f,
            defaultStabilization = 15,
            pressureOpacityInfluence = 0.5f,
            pressureSizeInfluence = 0.3f,
            tip = BrushTip(hardness = 0.35f, smudge = true),
        ),
        BrushPreset(
            id = "eraser_partial",
            nameKo = "부분 지우개",
            brushType = BrushType.ERASER_PARTIAL,
            defaultSizePx = 24f,
            defaultOpacity = 1f,
            spacingRatio = 0.05f,
            hardness = 0.9f,
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            defaultStabilization = 10,
            tip = BrushTip(hardness = 0.92f),
        ),
        BrushPreset(
            id = "eraser_stroke",
            nameKo = "선 단위 지우개",
            brushType = BrushType.ERASER_STROKE,
            defaultSizePx = 18f,
            defaultOpacity = 1f,
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            defaultStabilization = 0,
        ),
        BrushPreset(
            id = "eraser_intersection",
            nameKo = "교차점 지우개",
            brushType = BrushType.ERASER_INTERSECTION,
            defaultSizePx = 16f,
            defaultOpacity = 1f,
            tiltWidthInfluence = 0f,
            tiltSupported = false,
            defaultStabilization = 0,
        ),
        // Additional built-ins: variations of the brush engines above with their own settings.
        BrushPreset(
            id = "brush_pencil_2b", nameKo = "연필 (2B, 진하게)", brushType = BrushType.PENCIL,
            defaultSizePx = 6f, defaultOpacity = 0.95f, spacingRatio = 0.12f, pressureSizeInfluence = 0.55f,
            pressureOpacityInfluence = 0.6f, tiltWidthInfluence = 0.8f, tiltSupported = true, tiltSizeScale = 3.4f,
            tiltAspectRatio = 0.34f, tiltOpacityReduction = 0.3f, textureGrain = 0.7f, defaultStabilization = 8,
            pressureGamma = 0.8f,
        ),
        BrushPreset(
            id = "brush_mechanical", nameKo = "샤프 (가는 선)", brushType = BrushType.PENCIL,
            defaultSizePx = 2.5f, minSizePx = 0.5f, maxSizePx = 12f, defaultOpacity = 0.9f, spacingRatio = 0.1f,
            pressureSizeInfluence = 0.2f, pressureOpacityInfluence = 0.55f, tiltWidthInfluence = 0f,
            textureGrain = 0.3f, defaultStabilization = 12,
        ),
        BrushPreset(
            id = "brush_fine_liner", nameKo = "펜 (일정한 굵기)", brushType = BrushType.INK_PEN,
            defaultSizePx = 4f, spacingRatio = 0.08f, pressureSizeInfluence = 0f, pressureOpacityInfluence = 0f,
            tiltWidthInfluence = 0f, defaultStabilization = 40,
        ),
        BrushPreset(
            id = "brush_maru_pen", nameKo = "마루펜 (만화 가는 선)", brushType = BrushType.INK_PEN,
            defaultSizePx = 5f, spacingRatio = 0.08f, pressureSizeInfluence = 1f, pressureOpacityInfluence = 0f,
            tiltWidthInfluence = 0f, defaultStabilization = 45, pressureGamma = 1.4f,
        ),
        BrushPreset(
            id = "brush_flat", nameKo = "평붓 (기울기)", brushType = BrushType.ROUND_BRUSH,
            defaultSizePx = 28f, defaultOpacity = 0.9f, spacingRatio = 0.05f, pressureSizeInfluence = 0.4f,
            pressureOpacityInfluence = 0.3f, tiltWidthInfluence = 1f, tiltSupported = true, tiltSizeScale = 2.8f,
            tiltAspectRatio = 0.25f, tiltOpacityReduction = 0.2f, defaultStabilization = 10,
            tip = BrushTip(shape = TipShape.BRISTLE, followStroke = true, flow = 0.7f),
        ),
        BrushPreset(
            id = "brush_soft_air", nameKo = "부드러운 에어브러시 (큰)", brushType = BrushType.AIRBRUSH,
            defaultSizePx = 90f, maxSizePx = 300f, defaultOpacity = 1f, spacingRatio = 0.05f,
            pressureSizeInfluence = 0.2f, pressureOpacityInfluence = 0.8f, tiltWidthInfluence = 0f, defaultStabilization = 5,
            tip = BrushTip(hardness = 0f, flow = 0.06f),
        ),
        BrushPreset(
            id = "brush_crayon", nameKo = "크레용", brushType = BrushType.TEXTURE,
            defaultSizePx = 16f, defaultOpacity = 0.9f, spacingRatio = 0.1f, pressureSizeInfluence = 0.35f,
            pressureOpacityInfluence = 0.45f, tiltWidthInfluence = 0.5f, tiltSupported = true, textureGrain = 0.9f,
            defaultStabilization = 8,
            tip = BrushTip(shape = TipShape.CHALK, grain = GrainTexture.ROUGH, grainScale = 1.2f, grainStrength = 0.75f, angleJitter = 1f, flow = 0.8f),
        ),
        BrushPreset(
            id = "brush_flat_marker", nameKo = "넓은 마커 (채색)", brushType = BrushType.MARKER,
            defaultSizePx = 40f, maxSizePx = 300f, defaultOpacity = 1f, spacingRatio = 0.05f,
            pressureSizeInfluence = 0.1f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10,
            tip = BrushTip(hardness = 0.94f),
        ),
        BrushPreset(
            id = "brush_watercolor_wash", nameKo = "수채 번짐 (넓게)", brushType = BrushType.WATERCOLOR_STYLE,
            defaultSizePx = 60f, maxSizePx = 300f, defaultOpacity = 0.6f, spacingRatio = 0.06f,
            pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.5f, tiltWidthInfluence = 0.4f, tiltSupported = true,
            wetness = 0.8f, defaultStabilization = 8,
            tip = BrushTip(hardness = 0.25f, flow = 0.25f, grain = GrainTexture.WATERCOLOR, grainScale = 2f, grainStrength = 0.22f, wetEdge = 0.6f, sizeJitter = 0.15f),
        ),
        // Brushes of the mark-by-mark engine (ADR-0034).
        BrushPreset(
            id = "brush_cel", nameKo = "셀 채색 (경계 또렷)", brushType = BrushType.ROUND_BRUSH, defaultSizePx = 36f,
            defaultOpacity = 1f, spacingRatio = 0.06f, pressureSizeInfluence = 0.35f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(hardness = 0.97f),
        ),
        BrushPreset(
            id = "brush_soft_paint", nameKo = "부드러운 채색", brushType = BrushType.ROUND_BRUSH, defaultSizePx = 48f,
            defaultOpacity = 1f, spacingRatio = 0.06f, pressureSizeInfluence = 0.3f, pressureOpacityInfluence = 0.7f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(hardness = 0.2f, flow = 0.35f),
        ),
        BrushPreset(
            id = "brush_anime_blend", nameKo = "번짐 채색 (색 섞기)", brushType = BrushType.OIL_STYLE, defaultSizePx = 44f,
            defaultOpacity = 1f, spacingRatio = 0.05f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.4f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f, wetness = 0.8f,
            tip = BrushTip(hardness = 0.45f, mix = 0.8f, flow = 0.55f),
        ),
        BrushPreset(
            id = "brush_taper_pen", nameKo = "선화 펜 (입 끝 가늘게)", brushType = BrushType.INK_PEN, defaultSizePx = 9f,
            defaultOpacity = 1f, spacingRatio = 0.04f, pressureSizeInfluence = 0.85f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 40, maxSizePx = 400f,
            tip = BrushTip(hardness = 0.95f, taperIn = 6f),
        ),
        BrushPreset(
            id = "brush_rough_ink", nameKo = "거친 잉크 펜", brushType = BrushType.INK_PEN, defaultSizePx = 12f,
            defaultOpacity = 1f, spacingRatio = 0.06f, pressureSizeInfluence = 0.85f, pressureOpacityInfluence = 0.25f, tiltWidthInfluence = 0f, defaultStabilization = 25, maxSizePx = 400f,
            tip = BrushTip(hardness = 0.9f, grain = GrainTexture.PAPER, grainScale = 1.3f, grainStrength = 0.42f, sizeJitter = 0.18f),
        ),
        BrushPreset(
            id = "brush_calligraphy", nameKo = "캘리그래피 펜", brushType = BrushType.INK_PEN, defaultSizePx = 22f,
            defaultOpacity = 1f, spacingRatio = 0.03f, pressureSizeInfluence = 0.15f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 25, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.SQUARE, roundness = 0.16f, angleDeg = -45f),
        ),
        BrushPreset(
            id = "brush_dry", nameKo = "마른 붓", brushType = BrushType.OIL_STYLE, defaultSizePx = 46f,
            defaultOpacity = 1f, spacingRatio = 0.04f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.6f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.BRISTLE, followStroke = true, grain = GrainTexture.CANVAS, grainScale = 1.2f, grainStrength = 0.6f),
        ),
        BrushPreset(
            id = "brush_gouache", nameKo = "과슈 (불투명 물감)", brushType = BrushType.OIL_STYLE, defaultSizePx = 40f,
            defaultOpacity = 1f, spacingRatio = 0.05f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.2f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.CHALK, followStroke = true, mix = 0.25f, flow = 0.8f, angleJitter = 0.15f),
        ),
        BrushPreset(
            id = "brush_chalk", nameKo = "분필·파스텔", brushType = BrushType.TEXTURE, defaultSizePx = 34f,
            defaultOpacity = 1f, spacingRatio = 0.09f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.6f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.CHALK, grain = GrainTexture.WATERCOLOR, grainScale = 1.2f, grainStrength = 0.6f, angleJitter = 1f, flow = 0.5f),
        ),
        BrushPreset(
            id = "brush_sponge", nameKo = "스펀지", brushType = BrushType.TEXTURE, defaultSizePx = 70f,
            defaultOpacity = 1f, spacingRatio = 0.3f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.5f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.SPONGE, angleJitter = 1f, opacityJitter = 0.4f, sizeJitter = 0.25f, flow = 0.6f),
        ),
        BrushPreset(
            id = "brush_splatter", nameKo = "물감 튀기기", brushType = BrushType.TEXTURE, defaultSizePx = 90f,
            defaultOpacity = 1f, spacingRatio = 0.6f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.SPLATTER, angleJitter = 1f, scatter = 0.5f, sizeJitter = 0.5f),
        ),
        BrushPreset(
            id = "brush_cloud", nameKo = "구름·연기", brushType = BrushType.AIRBRUSH, defaultSizePx = 120f,
            defaultOpacity = 1f, spacingRatio = 0.14f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.6f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.CLOUD, angleJitter = 1f, scatter = 0.25f, sizeJitter = 0.4f, opacityJitter = 0.4f, flow = 0.22f),
        ),
        BrushPreset(
            id = "brush_leaves", nameKo = "나뭇잎", brushType = BrushType.TEXTURE, defaultSizePx = 42f,
            defaultOpacity = 1f, spacingRatio = 0.45f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.LEAF, angleJitter = 1f, scatter = 1.1f, count = 2, sizeJitter = 0.5f, hueJitter = 0.06f, valueJitter = 0.22f, saturationJitter = 0.15f),
        ),
        BrushPreset(
            id = "brush_grass", nameKo = "풀밭", brushType = BrushType.TEXTURE, defaultSizePx = 70f,
            defaultOpacity = 1f, spacingRatio = 0.22f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.GRASS, angleJitter = 0.06f, scatter = 0.25f, sizeJitter = 0.45f, hueJitter = 0.04f, valueJitter = 0.18f),
        ),
        BrushPreset(
            id = "brush_petals", nameKo = "꽃잎 날리기", brushType = BrushType.TEXTURE, defaultSizePx = 38f,
            defaultOpacity = 1f, spacingRatio = 1.3f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.PETAL, angleJitter = 1f, scatter = 2.2f, sizeJitter = 0.55f, opacityJitter = 0.35f, valueJitter = 0.08f, saturationJitter = 0.12f),
        ),
        BrushPreset(
            id = "brush_sparkle", nameKo = "반짝이", brushType = BrushType.AIRBRUSH, defaultSizePx = 64f,
            defaultOpacity = 1f, spacingRatio = 0.7f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.SPARKLE, scatter = 1.4f, sizeJitter = 0.75f, opacityJitter = 0.4f),
        ),
        BrushPreset(
            id = "brush_hair", nameKo = "머리카락 결", brushType = BrushType.TEXTURE, defaultSizePx = 40f,
            defaultOpacity = 1f, spacingRatio = 0.03f, pressureSizeInfluence = 0.7f, pressureOpacityInfluence = 0.3f, tiltWidthInfluence = 0f, defaultStabilization = 30, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.HAIR, followStroke = true, taperIn = 1.5f),
        ),
        BrushPreset(
            id = "brush_blur_blend", nameKo = "경계 풀기 (약하게)", brushType = BrushType.SMUDGE, defaultSizePx = 60f,
            defaultOpacity = 0.55f, spacingRatio = 0.08f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.6f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f, wetness = 0.5f,
            tip = BrushTip(hardness = 0.1f, smudge = true),
        ),
        BrushPreset(
            id = "brush_bristle_blend", nameKo = "붓자국 섞기", brushType = BrushType.SMUDGE, defaultSizePx = 50f,
            defaultOpacity = 1f, spacingRatio = 0.05f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.3f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f, wetness = 0.85f,
            tip = BrushTip(shape = TipShape.BRISTLE, followStroke = true, smudge = true),
        ),
        BrushPreset(
            id = "eraser_soft", nameKo = "부드러운 지우개", brushType = BrushType.ERASER_PARTIAL, defaultSizePx = 70f,
            defaultOpacity = 1f, spacingRatio = 0.06f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.7f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(hardness = 0.05f, flow = 0.3f),
        ),
        BrushPreset(
            id = "eraser_rough", nameKo = "거친 지우개", brushType = BrushType.ERASER_PARTIAL, defaultSizePx = 44f,
            defaultOpacity = 1f, spacingRatio = 0.1f, pressureSizeInfluence = 0.5f, pressureOpacityInfluence = 0.5f, tiltWidthInfluence = 0f, defaultStabilization = 10, maxSizePx = 400f,
            tip = BrushTip(shape = TipShape.CHALK, grain = GrainTexture.PAPER, grainScale = 1.5f, grainStrength = 0.55f, angleJitter = 1f),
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

    /**
     * The brush a stroke was drawn with: its built-in base brush with the settings recorded in the
     * stroke applied on top (older strokes record none and get the built-in values).
     */
    fun effectivePreset(style: StrokeStyle): BrushPreset {
        val base = ALL.firstOrNull { it.id == (style.baseBrushId ?: style.brushId) }
            ?: ALL.firstOrNull { it.brushType == style.brushType }
            ?: ALL.first()
        return base.copy(
            spacingRatio = style.spacingRatio ?: base.spacingRatio,
            pressureSizeInfluence = style.pressureSizeInfluence ?: base.pressureSizeInfluence,
            pressureOpacityInfluence = style.pressureOpacityInfluence ?: base.pressureOpacityInfluence,
            pressureGamma = style.pressureGamma ?: base.pressureGamma,
            tiltWidthInfluence = style.tiltWidthInfluence ?: base.tiltWidthInfluence,
            tip = style.tip,
            wetness = style.wetness ?: base.wetness,
        )
    }

    /** Pressure curve recorded in a stroke (gamma only; the built-in floor/ceiling are kept). */
    fun pressureCurveFor(style: StrokeStyle): PressureCurve =
        PressureCurve(gamma = style.pressureGamma ?: 1f)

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
    /**
     * Version 2 (2026-12-06): stamps at even distances along the path and the paper-tooth pencil.
     * Strokes saved with version 1 keep the old per-point stamping and pencil, so existing vector
     * layers and timelapses look as they did.
     *
     * Version 3 (2026-12-31, ADR-0117): pencil and texture grain come from pre-rendered tiles, one
     * oval per stamp instead of up to 48 or 24 small circles. Everything else draws as in version 2,
     * and version-2 strokes keep their dots.
     */
    const val CURRENT_BRUSH_VERSION = 3

    /** Width at pressure [p] (already mapped by the pressure curve). Shared by the final raster and the live preview. */
    fun pressureWidth(preset: BrushPreset, sizePx: Float, p: Float): Float =
        sizePx * (1f - preset.pressureSizeInfluence + preset.pressureSizeInfluence * p)

    /** Opacity at pressure [p]. Shared by the final raster and the live preview. */
    fun pressureAlpha(preset: BrushPreset, opacity: Float, p: Float): Float =
        opacity * (1f - preset.pressureOpacityInfluence + preset.pressureOpacityInfluence * p)

    /** Raw-point index whose pressure/tilt belongs to rendered point [index] of [renderedCount]. */
    fun rawIndexFor(index: Int, renderedCount: Int, rawCount: Int): Int {
        if (rawCount <= 0) return 0
        return ((index.toFloat() / max(1, renderedCount - 1)) * (rawCount - 1)).roundToInt().coerceIn(0, rawCount - 1)
    }

    fun renderStroke(
        target: Bitmap,
        stroke: StrokeRecord,
        preset: BrushPreset = DefaultBrushes.effectivePreset(stroke.style),
        prngSeed: Long = 0L,
        pressureCurve: PressureCurve = DefaultBrushes.pressureCurveFor(stroke.style),
        alphaLock: Boolean = false,
        /** Confines the paint to this polygon (a lasso selection); empty = whole bitmap. */
        clipPolygon: List<Vec2> = stroke.clipPolygon,
        /** Maps document coordinates to target pixels (live drawing into a screen-sized layer). */
        transform: android.graphics.Matrix? = null,
        /** Render only segments [segmentFrom, segmentTo) — used to stamp a stroke while the pen moves. */
        segmentFrom: Int = 0,
        segmentTo: Int = Int.MAX_VALUE,
        damage: StrokeDamage? = null,
        /** Document-space stamp bounds, for non-sampling brushes without custom tips. */
        onStampBounds: ((Float, Float, Float) -> Unit)? = null,
        /** Optional conservative document-space stamp CENTRE bounds for private
         * canonical tile crops only. Caller must prove a maximum footprint.
         * Unbounded/default rendering and all legacy/sampling brushes are unchanged. */
        stampCenterBounds: android.graphics.RectF? = null,
        /** Private tile admission only: enumerate the exact same footprints without painting. */
        boundsOnly:Boolean=false,
        /** Opt-in private rendering: skip seeds only for brushes that never read the RNG. */
        skipUnusedStampRng:Boolean=false,
    ) {
        if(boundsOnly) require(onStampBounds!=null && damage==null && stampCenterBounds==null &&
            stroke.style.tip==null && stroke.style.brushType !in setOf(BrushType.SMUDGE,BrushType.OIL_STYLE))
        if (stampCenterBounds != null) {
            require(stroke.style.brushVersion >= 2 && stroke.style.tip == null &&
                !stroke.style.isEraser && !alphaLock && damage == null && onStampBounds == null &&
                stroke.style.brushType in setOf(BrushType.ROUND_BRUSH, BrushType.INK_PEN, BrushType.PENCIL, BrushType.MARKER))
        }
        fun visibleCenter(x:Float,y:Float):Boolean = stampCenterBounds?.let {
            x >= it.left && x <= it.right && y >= it.top && y <= it.bottom
        } ?: true
        val points = if (stroke.renderedPoints.isNotEmpty()) {
            stroke.renderedPoints
        } else {
            stroke.rawPoints.map { Vec2(it.x, it.y) }
        }
        if (points.isEmpty()) return

        val tip = stroke.style.tip
        if (tip != null && transform == null) {
            TipStroke.paint(listOf(TipStroke(target, stroke, preset, tip, alphaLock, clipPolygon, prngSeed, damage)), listOf(stroke))
            return
        }

        val canvas = Canvas(target)
        if (transform != null) canvas.setMatrix(transform)
        if (clipPolygon.size >= 3) {
            canvas.clipPath(
                android.graphics.Path().apply {
                    moveTo(clipPolygon[0].x, clipPolygon[0].y)
                    for (k in 1 until clipPolygon.size) lineTo(clipPolygon[k].x, clipPolygon[k].y)
                    close()
                },
            )
        }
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
        // One generator per segment, so stamping a stroke piece by piece while the pen moves gives
        // exactly the same grain as rendering it at once (replay/timelapse determinism).
        val seedBase = prngSeed xor stroke.strokeId.hashCode().toLong()
        val seedStampRng=!boundsOnly && (!skipUnusedStampRng || isEraser ||
            (stroke.style.brushVersion<3 && (stroke.style.brushType==BrushType.PENCIL || stroke.style.brushType==BrushType.TEXTURE)))
        var rng:Random? = if(seedStampRng) Random(seedBase) else null
        var carryColor = baseColor

        fun samplePressureAt(index: Int): Float {
            if (stroke.rawPoints.isEmpty()) return 1f
            return pressureCurve.map(stroke.rawPoints[rawIndexFor(index, points.size, stroke.rawPoints.size)].pressure)
        }

        fun sampleTiltAt(index: Int): Float {
            if (stroke.rawPoints.isEmpty()) return 0f
            val rawIdx = ((index.toFloat() / max(1, points.lastIndex)) * stroke.rawPoints.lastIndex)
                .roundToInt()
                .coerceIn(0, stroke.rawPoints.lastIndex)
            return stroke.rawPoints[rawIdx].tilt
        }

        fun sampleOrientationAt(index: Int): Float {
            if (stroke.rawPoints.isEmpty()) return 0f
            val rawIdx = ((index.toFloat() / max(1, points.lastIndex)) * stroke.rawPoints.lastIndex)
                .roundToInt()
                .coerceIn(0, stroke.rawPoints.lastIndex)
            return stroke.rawPoints[rawIdx].orientation
        }

        val strokeTiltSupported = stroke.rawPoints.any { it.tiltSupported }
        val legacy = stroke.style.brushVersion < 2
        // Version 3: pencil and texture grain from pre-rendered tiles (ADR-0117). Erasers keep the dots.
        val grainTiles = if (!boundsOnly && stroke.style.brushVersion >= 3 && !isEraser &&
            (stroke.style.brushType == BrushType.PENCIL || stroke.style.brushType == BrushType.TEXTURE)
        ) GrainStamper(baseColor, alphaLock, seedBase) else null

        fun drawOrientedOval(x: Float, y: Float, majorR: Float, minorR: Float, angleDeg: Float, p: Paint) {
            if (kotlin.math.abs(majorR - minorR) < 0.25f) {
                canvas.drawCircle(x, y, majorR, p)
                return
            }
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(angleDeg)
            canvas.drawOval(-majorR, -minorR, majorR, minorR, p)
            canvas.restore()
        }

        // Grain used by the texture brushes and by version-1 pencil strokes.
        fun legacyGrain(x: Float, y: Float, fp: TiltFootprint, clampedAlpha: Int) {
            val grainRng=checkNotNull(rng)
            // Tilted side-of-lead shading: oriented elliptical core + textured graphite/charcoal grain
            val coreAlpha = (clampedAlpha * (0.62f - 0.24f * fp.normalizedTilt)).roundToInt().coerceIn(1, 255)
            paint.color = Color.argb(coreAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            drawOrientedOval(x, y, fp.majorRadiusPx * 0.88f, fp.minorRadiusPx * 0.88f, fp.rotationDegrees, paint)

            val grainCount = max(3, ((fp.majorRadiusPx + fp.minorRadiusPx) * 0.65f).roundToInt().coerceAtMost(24))
            val rotRad = Math.toRadians(fp.rotationDegrees.toDouble()).toFloat()
            val cosR = cos(rotRad)
            val sinR = kotlin.math.sin(rotRad)
            for (g in 0 until grainCount) {
                val a = grainRng.nextFloat() * 6.283185f
                val rNorm = kotlin.math.sqrt(grainRng.nextFloat())
                val localX = cos(a) * rNorm * fp.majorRadiusPx
                val localY = kotlin.math.sin(a) * rNorm * fp.minorRadiusPx
                val gx = x + localX * cosR - localY * sinR
                val gy = y + localX * sinR + localY * cosR
                val dotA = (clampedAlpha * (0.35f + grainRng.nextFloat() * 0.55f)).roundToInt().coerceIn(1, 255)
                paint.color = Color.argb(dotA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                canvas.drawCircle(gx, gy, max(0.8f, fp.minorRadiusPx * 0.26f), paint)
            }
        }

        fun stamp(x: Float, y: Float, radius: Float, alpha: Float, tilt: Float, orientation: Float, pressure: Float = 1f) {
            val fp = BrushTiltDynamics.computeFootprint(
                baseRadiusPx = radius,
                tiltRad = tilt,
                orientationRad = orientation,
                tiltAxisSupported = strokeTiltSupported,
                preset = preset,
            )
            // All stamp writes must fit this envelope. Rotated grain centres are within the
            // larger radius, with up to 26% extra for dots, plus AA and minimum stroke widths.
            // Include actual samples (pressure, tilt, vector widths and symmetry already applied).
            val reach = 2f * max(fp.majorRadiusPx, fp.minorRadiusPx) + 4f
            damage?.include(target, transform != null, x, y, reach)
            onStampBounds?.invoke(x, y, reach)
            // Position/footprint do not depend on paint RNG, grain or target.
            if(boundsOnly) return
            val effectiveAlpha = (alpha * fp.opacityMultiplier).coerceIn(0.01f, 1f)
            val clampedAlpha = (effectiveAlpha * 255f).roundToInt().coerceIn(1, 255)
            if (grainTiles != null) {
                val r = Color.red(baseColor)
                val g = Color.green(baseColor)
                val b = Color.blue(baseColor)
                if (stroke.style.brushType == BrushType.PENCIL) {
                    // The same faint core as version 2, then the paper tile instead of the grains.
                    val coreAlpha = (clampedAlpha * (0.03f + 0.08f * pressure) * (1f - 0.3f * fp.normalizedTilt)).roundToInt().coerceIn(1, 255)
                    paint.color = Color.argb(coreAlpha, r, g, b)
                    drawOrientedOval(x, y, fp.majorRadiusPx * 0.8f, fp.minorRadiusPx * 0.8f, fp.rotationDegrees, paint)
                    grainTiles.paper(canvas, x, y, fp, clampedAlpha, pressure)
                } else {
                    // The same core as the version-2 texture grain, then the speckle tile instead of the dots.
                    val coreAlpha = (clampedAlpha * (0.62f - 0.24f * fp.normalizedTilt)).roundToInt().coerceIn(1, 255)
                    paint.color = Color.argb(coreAlpha, r, g, b)
                    drawOrientedOval(x, y, fp.majorRadiusPx * 0.88f, fp.minorRadiusPx * 0.88f, fp.rotationDegrees, paint)
                    grainTiles.speckle(canvas, x, y, fp, clampedAlpha)
                }
                return
            }
            when (stroke.style.brushType) {
                BrushType.SMUDGE -> {
                    val ix = x.roundToInt().coerceIn(0, target.width - 1)
                    val iy = y.roundToInt().coerceIn(0, target.height - 1)
                    val sampled = target.getPixel(ix, iy)
                    carryColor = ColorMixer.mixPigments(carryColor, sampled, 0.35f)
                    paint.color = Color.argb(clampedAlpha, Color.red(carryColor), Color.green(carryColor), Color.blue(carryColor))
                    drawOrientedOval(x, y, fp.majorRadiusPx, fp.minorRadiusPx, fp.rotationDegrees, paint)
                }
                BrushType.OIL_STYLE -> {
                    val ix = x.roundToInt().coerceIn(0, target.width - 1)
                    val iy = y.roundToInt().coerceIn(0, target.height - 1)
                    val under = target.getPixel(ix, iy)
                    carryColor = ColorMixer.mixPigments(carryColor, under, preset.wetness * 0.25f)
                    carryColor = ColorMixer.mixPigments(carryColor, baseColor, preset.pigmentLoad * 0.45f)
                    paint.color = Color.argb(clampedAlpha, Color.red(carryColor), Color.green(carryColor), Color.blue(carryColor))
                    drawOrientedOval(x, y, fp.majorRadiusPx, fp.minorRadiusPx, fp.rotationDegrees, paint)
                }
                BrushType.WATERCOLOR_STYLE -> {
                    val innerAlpha = (clampedAlpha * 0.55f).roundToInt().coerceAtLeast(1)
                    paint.style = Paint.Style.FILL
                    paint.color = Color.argb(innerAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    drawOrientedOval(x, y, fp.majorRadiusPx, fp.minorRadiusPx, fp.rotationDegrees, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = max(1f, fp.minorRadiusPx * 0.14f)
                    paint.color = Color.argb((clampedAlpha * 0.72f).roundToInt().coerceAtLeast(1), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    drawOrientedOval(x, y, fp.majorRadiusPx * 0.94f, fp.minorRadiusPx * 0.94f, fp.rotationDegrees, paint)
                    paint.style = Paint.Style.FILL
                }
                BrushType.PENCIL -> if (legacy) {
                    legacyGrain(x, y, fp, clampedAlpha)
                } else {
                    val grainRng=checkNotNull(rng)
                    // Graphite on paper: a faint core, plus grains that only stick where the paper's
                    // tooth (fixed to the canvas, so overlapping strokes share it) rises above a
                    // pressure threshold. Light pressure catches only the peaks; firm pressure fills in.
                    val coreAlpha = (clampedAlpha * (0.03f + 0.08f * pressure) * (1f - 0.3f * fp.normalizedTilt)).roundToInt().coerceIn(1, 255)
                    paint.color = Color.argb(coreAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    drawOrientedOval(x, y, fp.majorRadiusPx * 0.8f, fp.minorRadiusPx * 0.8f, fp.rotationDegrees, paint)

                    val grainCount = (fp.majorRadiusPx * fp.minorRadiusPx * 1.1f).roundToInt().coerceIn(4, 48)
                    val threshold = PaperGrain.threshold(pressure)
                    val rotRad = Math.toRadians(fp.rotationDegrees.toDouble()).toFloat()
                    val cosR = cos(rotRad)
                    val sinR = kotlin.math.sin(rotRad)
                    for (g in 0 until grainCount) {
                        val a = grainRng.nextFloat() * 6.283185f
                        val rNorm = kotlin.math.sqrt(grainRng.nextFloat())
                        val sizeJitter = grainRng.nextFloat()
                        val alphaJitter = grainRng.nextFloat()
                        val localX = cos(a) * rNorm * fp.majorRadiusPx
                        val localY = kotlin.math.sin(a) * rNorm * fp.minorRadiusPx
                        val gx = x + localX * cosR - localY * sinR
                        val gy = y + localX * sinR + localY * cosR
                        val cover = PaperGrain.coverage(PaperGrain.tooth(gx, gy), threshold)
                        if (cover <= 0f) continue
                        val dotA = (clampedAlpha * cover * (0.30f + 0.35f * alphaJitter)).roundToInt()
                        if (dotA < 1) continue
                        paint.color = Color.argb(dotA.coerceAtMost(255), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                        canvas.drawCircle(gx, gy, 0.5f + 0.2f * sizeJitter, paint)
                    }
                }
                BrushType.TEXTURE -> legacyGrain(x, y, fp, clampedAlpha)
                BrushType.AIRBRUSH -> {
                    for (ring in 3 downTo 1) {
                        val frac = ring / 3f
                        val ringA = (clampedAlpha * (0.18f / frac)).roundToInt().coerceIn(1, 255)
                        paint.color = Color.argb(ringA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                        canvas.drawCircle(x, y, fp.majorRadiusPx * frac, paint)
                    }
                }
                else -> {
                    paint.color = if (isEraser) Color.TRANSPARENT else Color.argb(
                        clampedAlpha,
                        Color.red(baseColor),
                        Color.green(baseColor),
                        Color.blue(baseColor),
                    )
                    drawOrientedOval(x, y, fp.majorRadiusPx, fp.minorRadiusPx, fp.rotationDegrees, paint)
                }
            }
        }

        if (points.size == 1) {
            if (segmentFrom > 0 || !visibleCenter(points[0].x,points[0].y)) return
            val p = samplePressureAt(0)
            val width = if (stroke.vectorWidths.isNotEmpty()) stroke.vectorWidths[0] else {
                pressureWidth(preset, stroke.style.sizePx, p)
            }
            if (!legacy && seedStampRng) rng = Random(stampSeed(seedBase, 0))
            val dotAlpha = if (legacy) stroke.style.opacity else pressureAlpha(preset, stroke.style.opacity, p)
            stamp(points[0].x, points[0].y, max(0.5f, width * 0.5f), dotAlpha, sampleTiltAt(0), sampleOrientationAt(0), p)
            return
        }

        if (legacy) {
            for (i in segmentFrom.coerceAtLeast(0) until minOf(points.lastIndex, segmentTo)) {
                if(seedStampRng) rng = Random(seedBase + 0x9E3779B97F4A7C15uL.toLong() * (i + 1))
                val a = points[i]
                val b = points[i + 1]
                val dist = hypot(b.x - a.x, b.y - a.y)
                val pA = samplePressureAt(i)
                val pB = samplePressureAt(i + 1)
                val wA = stroke.vectorWidths.getOrNull(i) ?: pressureWidth(preset, stroke.style.sizePx, pA)
                val wB = stroke.vectorWidths.getOrNull(i + 1) ?: pressureWidth(preset, stroke.style.sizePx, pB)
                val stepPx = max(1.0f, max(wA, wB) * preset.spacingRatio.coerceIn(0.08f, 0.5f))
                val steps = max(1, (dist / stepPx).roundToInt())
                val tiltA = sampleTiltAt(i)
                val tiltB = sampleTiltAt(i + 1)
                val orientA = sampleOrientationAt(i)
                val orientB = sampleOrientationAt(i + 1)
                for (s in 0..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    val p = pA + (pB - pA) * t
                    stamp(
                        x = a.x + (b.x - a.x) * t,
                        y = a.y + (b.y - a.y) * t,
                        radius = max(0.5f, (wA + (wB - wA) * t) * 0.5f),
                        alpha = pressureAlpha(preset, stroke.style.opacity, p),
                        tilt = tiltA + (tiltB - tiltA) * t,
                        orientation = orientA + (orientB - orientA) * t,
                        pressure = p,
                    )
                }
            }
            return
        }

        // Stamps fall at even distances along the path (carried across segments), so how densely the
        // pen or the stabilizer sampled the line does not change how dark it is: the live preview (raw
        // points) and the committed stroke (smoothed and subdivided points) put down the same ink.
        // The walk always starts at the first point so a piece rendered with [segmentFrom] gets the
        // same stamp positions and grain as the whole stroke.
        val spacing = preset.spacingRatio.coerceIn(0.08f, 0.5f)
        var nextAt = 0f
        var stampIndex = 0
        for (i in 0 until minOf(points.lastIndex, segmentTo)) {
            val a = points[i]
            val b = points[i + 1]
            val dist = hypot(b.x - a.x, b.y - a.y)
            val pA = samplePressureAt(i)
            val pB = samplePressureAt(i + 1)
            val wA = stroke.vectorWidths.getOrNull(i)
                ?: pressureWidth(preset, stroke.style.sizePx, pA)
            val wB = stroke.vectorWidths.getOrNull(i + 1)
                ?: pressureWidth(preset, stroke.style.sizePx, pB)
            val stepPx = max(1.0f, max(wA, wB) * spacing)
            val draw = i >= segmentFrom
            var d = nextAt
            if (draw) {
                val tiltA = sampleTiltAt(i)
                val tiltB = sampleTiltAt(i + 1)
                val orientA = sampleOrientationAt(i)
                val orientB = sampleOrientationAt(i + 1)
                while (d <= dist) {
                    val t = if (dist > 0f) d / dist else 0f
                    val x = a.x + (b.x - a.x) * t
                    val y = a.y + (b.y - a.y) * t
                    // Preserve phase and per-stamp seed even for rejected off-crop stamps.
                    // Modern lineart stamps neither sample neighbors nor share PRNG state.
                    if (visibleCenter(x,y)) {
                        val p = pA + (pB - pA) * t
                        if(seedStampRng) rng = Random(stampSeed(seedBase, stampIndex))
                        stamp(
                            x = x, y = y,
                            radius = max(0.5f, (wA + (wB - wA) * t) * 0.5f),
                            alpha = pressureAlpha(preset, stroke.style.opacity, p),
                            tilt = tiltA + (tiltB - tiltA) * t,
                            orientation = orientA + (orientB - orientA) * t,
                            pressure = p,
                        )
                    }
                    stampIndex++
                    d += stepPx
                }
            } else {
                while (d <= dist) {
                    stampIndex++
                    d += stepPx
                }
            }
            nextAt = d - dist
        }
    }
}

/** Per-stamp random seed: the same stamp gets the same grain however the stroke is split up. */
internal fun stampSeed(seedBase: Long, stampIndex: Int): Long = seedBase + 0x9E3779B97F4A7C15uL.toLong() * (stampIndex + 1)

/**
 * The paper's tooth for the pencil: deterministic value noise in document pixels (fine grain plus a
 * softer, larger variation), so every stroke over the same spot meets the same bumps — hatching
 * builds up the way graphite does on real paper instead of as random speckle.
 */
object PaperGrain {
    private fun hash(ix: Int, iy: Int): Float {
        var h = ix * 374761393 + iy * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun valueNoise(x: Float, y: Float, cell: Float): Float {
        val gx = x / cell
        val gy = y / cell
        val ix = kotlin.math.floor(gx).toInt()
        val iy = kotlin.math.floor(gy).toInt()
        val fx = gx - ix
        val fy = gy - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val top = hash(ix, iy) + (hash(ix + 1, iy) - hash(ix, iy)) * sx
        val bottom = hash(ix, iy + 1) + (hash(ix + 1, iy + 1) - hash(ix, iy + 1)) * sx
        return top + (bottom - top) * sy
    }

    /** Height of the paper at (x, y), 0..1. */
    fun tooth(x: Float, y: Float): Float = 0.72f * valueNoise(x, y, 1.7f) + 0.28f * valueNoise(x + 31.7f, y - 12.3f, 5.3f)

    /** Tooth height above which graphite sticks at [pressure] (0..1): firmer pressure reaches lower. */
    fun threshold(pressure: Float): Float = 0.62f - 0.55f * pressure.coerceIn(0f, 1f)

    /** How much of a grain lands on paper of height [tooth] (0..1). */
    fun coverage(tooth: Float, threshold: Float): Float = ((tooth - threshold) / 0.34f).coerceIn(0f, 1f)
}
