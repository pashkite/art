package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AdjustmentKind(val labelKo: String) {
    HUE("색조·채도"), LEVELS("레벨"), CURVES("커브"), BRIGHTNESS("밝기·대비"), BALANCE("색 균형"),
    GRADIENT_MAP("그라데이션 맵"), POSTERIZE("색 단계 줄이기"), THRESHOLD("이진화"), INVERT("색 반전"),
}

/**
 * A change of colours (ADR-0036). On an adjustment layer it changes how everything below looks, and can be
 * edited or switched off at any time; applied to a layer it changes the pixels. Only the values of [kind] count.
 */
@Serializable
data class Adjustment(
    val kind: AdjustmentKind,
    /** Degrees, -180..180. */
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val lightness: Float = 0f,
    /** Input values that become black and white, and the exponent between them (above 1 = lighter). */
    val black: Float = 0f,
    val white: Float = 1f,
    val gamma: Float = 1f,
    /** Points from (0,0) dark to (1,1) light; all channels, then each on top of that. */
    val curve: List<Vec2> = STRAIGHT,
    val curveRed: List<Vec2> = STRAIGHT,
    val curveGreen: List<Vec2> = STRAIGHT,
    val curveBlue: List<Vec2> = STRAIGHT,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    /** -1 cyan .. 1 red, -1 magenta .. 1 green, -1 yellow .. 1 blue. */
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
    /** Colours from the darkest to the lightest tone. */
    val stops: List<Long> = listOf(0xFF2B2140, 0xFFB5566B, 0xFFFFE6C4),
    val steps: Int = 4,
    val threshold: Float = 0.5f,
) {
    companion object { val STRAIGHT = listOf(Vec2(0f, 0f), Vec2(1f, 1f)) }
}

@Serializable
enum class MaskAction { REVEAL_ALL, HIDE_ALL, SHOW_SELECTION, HIDE_SELECTION, INVERT, REMOVE, APPLY }
