package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushSettingsTest {

    private fun Bitmap.pixels(): List<Int> = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()

    private fun stroke(style: StrokeStyle, pressure: Float = 0.3f) = StrokeRecord(
        strokeId = "s", layerId = "l",
        rawPoints = (0..20).map { RawStylusPoint(5f + it * 4f, 20f, it.toLong(), pressure, 0f, 0f, StylusToolType.STYLUS) },
        renderedPoints = (0..20).map { Vec2(5f + it * 4f, 20f) },
        style = style, createdAtMs = 0L,
    )

    private fun render(r: StrokeRecord): Bitmap = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888).also { StrokeRasterizer.renderStroke(it, r) }

    @Test
    fun builtInBrushes_haveUniqueIds_andCoverEveryType() {
        val all = DefaultBrushes.ALL
        assertThat(all.map { it.id }.toSet()).hasSize(all.size)
        assertThat(all.map { it.brushType }.toSet()).containsExactlyElementsIn(BrushType.entries)
        assertThat(all.size).isAtLeast(21)
    }

    @Test
    fun strokesRecordTheirSettings_soTheyRenderTheSameWithoutTheBrush() {
        val custom = DefaultBrushes.byType(BrushType.ROUND_BRUSH).copy(
            id = "custom_x", isCustom = true, baseBrushId = "brush_round", pressureSizeInfluence = 0f, pressureGamma = 2f,
        )
        val style = custom.toStrokeStyle(0xFF000000, sizePx = 10f)
        assertThat(style.baseBrushId).isEqualTo("brush_round")
        // The stroke survives a JSON round trip (as in a saved document) and renders identically.
        val decoded = ArtiumJson.decodeFromString(StrokeRecord.serializer(), ArtiumJson.encodeToString(StrokeRecord.serializer(), stroke(style)))
        assertThat(render(decoded).pixels()).isEqualTo(render(stroke(style)).pixels())

        // With pressure no longer affecting size, a light stroke is as wide as the full brush size.
        val builtIn = DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(0xFF000000, sizePx = 10f)
        val coveredCustom = render(stroke(style)).pixels().count { (it ushr 24) > 16 }
        val coveredBuiltIn = render(stroke(builtIn)).pixels().count { (it ushr 24) > 16 }
        assertThat(coveredCustom).isGreaterThan(coveredBuiltIn)
    }

    @Test
    fun olderStrokesWithoutRecordedSettings_useTheBuiltInValues() {
        val legacy = StrokeStyle(brushId = "brush_round", brushType = BrushType.ROUND_BRUSH, colorArgb = 0xFF000000, sizePx = 10f)
        val preset = DefaultBrushes.effectivePreset(legacy)
        assertThat(preset).isEqualTo(DefaultBrushes.byId("brush_round").copy(tip = null))
        assertThat(DefaultBrushes.pressureCurveFor(legacy).gamma).isEqualTo(1f)
    }
}
