package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

/* Lettering, tones and panels (ADR-0037). All of them stay settings that can be changed again. */

@Serializable
enum class TextSide(val labelKo: String) { LEFT("왼쪽"), CENTER("가운데"), RIGHT("오른쪽") }

@Serializable
enum class BalloonShape(val labelKo: String) {
    NONE("없음"), OVAL("말"), ROUND("둥근 상자"), BOX("설명 상자"), SHOUT("외침"), THOUGHT("생각"), WHISPER("속삭임"),
}

@Serializable
data class Balloon(
    val shape: BalloonShape = BalloonShape.OVAL,
    val halfWidth: Float = 120f,
    val halfHeight: Float = 80f,
    /** Where the tail points to; null = no tail. */
    val tail: Vec2? = null,
    val lineWidthPx: Float = 4f,
    val lineArgb: Long = 0xFF111111,
    val fillArgb: Long = 0xFFFFFFFF,
)

/** How the text of a text layer looks. With it, the position of the text is its middle. */
@Serializable
data class TextLook(
    /** Id of a font; empty = the device's own. An unknown one is shown in the device's own. */
    val font: String = "",
    val vertical: Boolean = false,
    val side: TextSide = TextSide.CENTER,
    /** Distance of lines, in letter heights. */
    val lineSpacing: Float = 1.3f,
    /** Extra distance of letters, in letter heights. */
    val letterSpacing: Float = 0f,
    val rotationDeg: Float = 0f,
    val outlinePx: Float = 0f,
    val outlineArgb: Long = 0xFFFFFFFF,
    val balloon: Balloon? = null,
)

@Serializable
enum class ToneKind(val labelKo: String) { DOTS("망점"), LINES("선"), GRID("격자"), SAND("모래"), FOCUS("집중선"), SPEED("속도선") }

/** A screentone that covers the canvas; the layer's mask says where it shows. */
@Serializable
data class ToneSpec(
    val kind: ToneKind = ToneKind.DOTS,
    /** Distance of dots or lines. */
    val spacingPx: Float = 12f,
    /** Share of the paper that is covered, 0..1. */
    val density: Float = 0.3f,
    val angleDeg: Float = 45f,
    val colorArgb: Long = 0xFF111111,
    /** With both ends the tone changes from [density] at [from] to [densityEnd] at [to]. */
    val densityEnd: Float = 0f,
    val from: Vec2? = null,
    val to: Vec2? = null,
    /** Focus lines: the middle, and how much around it stays free, as a share of the canvas. */
    val center: Vec2? = null,
    val clear: Float = 0.35f,
    val seed: Int = 1,
)

/** Comic panels: outside of [frames] the paper covers the picture. */
@Serializable
data class PanelSpec(
    val frames: List<List<Vec2>> = emptyList(),
    val borderPx: Float = 5f,
    val borderArgb: Long = 0xFF111111,
    val gutterArgb: Long = 0xFFFFFFFF,
    /** Space left between panels that are cut apart: side by side, and one above the other. */
    val gutterX: Float = 20f,
    val gutterY: Float = 30f,
)
