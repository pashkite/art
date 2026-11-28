package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.assist.DetectedShapeKind
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.ExpandableSketchboard
import com.pashkite.artium.core.drawing.assist.GuideSettings
import com.pashkite.artium.core.drawing.assist.PerspectiveGuideConfig
import com.pashkite.artium.core.drawing.assist.ShapeAutoCorrector
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.ColorMixer
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.input.InputFilterPolicy
import com.pashkite.artium.core.drawing.input.PressureCurve
import com.pashkite.artium.core.drawing.input.StrokeStabilizer
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.drawing.tools.SelectionMask
import com.pashkite.artium.core.drawing.tools.SmartFillEngine
import com.pashkite.artium.core.drawing.tools.TransformAndDeformEngine
import com.pashkite.artium.core.drawing.vector.VectorLineartEngine
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.EraseMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class DrawingEngineAndVectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun viewportTransform_and_palmRejection_workAccurately() {
        val vp = ViewportTransform(offsetX = 120f, offsetY = 80f, scale = 2.5f, rotationRadians = 0.4f)
        val doc = vp.screenToDocument(450f, 310f)
        val back = vp.documentToScreen(doc.x, doc.y)
        assertThat(back.x).isWithin(0.05f).of(450f)
        assertThat(back.y).isWithin(0.05f).of(310f)

        val sPenOnlyPolicy = InputFilterPolicy(inputMode = InputMode.STYLUS_ONLY, sPenOnly = true)
        assertThat(sPenOnlyPolicy.shouldAcceptPointer(StylusToolType.STYLUS)).isTrue()
        assertThat(sPenOnlyPolicy.shouldAcceptPointer(StylusToolType.ERASER)).isTrue()
        assertThat(sPenOnlyPolicy.shouldAcceptPointer(StylusToolType.FINGER)).isFalse()

        val palmPolicy = InputFilterPolicy(inputMode = InputMode.STYLUS_AND_TOUCH, sPenOnly = false)
        assertThat(palmPolicy.shouldAcceptPointer(StylusToolType.FINGER, touchMajorPx = 150f)).isFalse()
        assertThat(palmPolicy.shouldAcceptPointer(StylusToolType.FINGER, touchMajorPx = 20f, isStylusActiveOrHovering = true)).isFalse()
        assertThat(palmPolicy.shouldAcceptPointer(StylusToolType.FINGER, touchMajorPx = 20f, isStylusActiveOrHovering = false)).isTrue()

        assertThat(PressureCurve.SOFT.map(0.5f)).isGreaterThan(PressureCurve.FIRM.map(0.5f))
    }

    @Test
    fun strokeStabilizer_and_shapeAutoCorrector_preserveRawPoints() {
        val rawLine = (0..10).map { i ->
            RawStylusPoint(x = i * 20f, y = 100f + (if (i % 2 == 0) 1.5f else -1.5f), t = i * 10L, pressure = 0.7f, tilt = 0f, orientation = 0f, toolType = StylusToolType.STYLUS)
        }
        val stabilized = StrokeStabilizer.stabilize(rawLine, stabilization = 70)
        assertThat(stabilized).isNotEmpty()
        assertThat(rawLine[1].y).isEqualTo(98.5f) // raw untouched

        val lineResult = ShapeAutoCorrector.detectAndCorrect(rawLine)
        assertThat(lineResult.detected).isEqualTo(DetectedShapeKind.LINE)
        assertThat(lineResult.correctedPoints).hasSize(2)

        val rawCircle = (0..36).map { i ->
            val a = (i / 36.0) * 2.0 * PI
            RawStylusPoint(
                x = 200f + (cos(a) * 80.0).toFloat(),
                y = 200f + (sin(a) * 80.0).toFloat(),
                t = i * 10L,
                pressure = 0.8f,
                tilt = 0f,
                orientation = 0f,
                toolType = StylusToolType.STYLUS,
            )
        }
        val circleResult = ShapeAutoCorrector.detectAndCorrect(rawCircle)
        assertThat(circleResult.detected).isEqualTo(DetectedShapeKind.CIRCLE)
    }

    @Test
    fun vectorIntersectionEraser_splitsExactlyAtIntersections() {
        val style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xFF000000)
        // Horizontal line from (0, 50) to (100, 50)
        val horiz = StrokeRecord(
            strokeId = "h1",
            layerId = "v1",
            rawPoints = emptyList(),
            renderedPoints = listOf(Vec2(0f, 50f), Vec2(100f, 50f)),
            style = style,
            isVector = true,
            createdAtMs = 1L,
        )
        // Two vertical lines at x=30 and x=70 intersecting horiz
        val vert1 = horiz.copy(strokeId = "v1", renderedPoints = listOf(Vec2(30f, 0f), Vec2(30f, 100f)))
        val vert2 = horiz.copy(strokeId = "v2", renderedPoints = listOf(Vec2(70f, 0f), Vec2(70f, 100f)))

        // Erase middle segment of horiz at (50, 50) in INTERSECTION mode
        val result = VectorLineartEngine.eraseVectorStrokes(
            layerStrokes = listOf(horiz, vert1, vert2),
            eraserPath = listOf(Vec2(50f, 50f)),
            eraserRadiusPx = 6f,
            mode = EraseMode.INTERSECTION,
        )
        // Expect vert1 + vert2 + 2 remaining horizontal pieces: [0..30] and [70..100]
        assertThat(result).hasSize(4)
        val horizPieces = result.filter { it.strokeId != "v1" && it.strokeId != "v2" }
        assertThat(horizPieces).hasSize(2)
        assertThat(horizPieces[0].renderedPoints.first().x).isWithin(0.5f).of(0f)
        assertThat(horizPieces[0].renderedPoints.last().x).isWithin(0.5f).of(30f)
        assertThat(horizPieces[1].renderedPoints.first().x).isWithin(0.5f).of(70f)
        assertThat(horizPieces[1].renderedPoints.last().x).isWithin(0.5f).of(100f)
    }

    @Test
    fun smartFillEngine_closesSmallGapAndFillsInsideBox() {
        val ref = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(ref)
        val paint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        // Draw box from (10,10) to (50,50) with a 2px gap on top edge
        canvas.drawLine(10f, 10f, 28f, 10f, paint)
        canvas.drawLine(31f, 10f, 50f, 10f, paint) // 2-3px gap
        canvas.drawLine(50f, 10f, 50f, 50f, paint)
        canvas.drawLine(50f, 50f, 10f, 50f, paint)
        canvas.drawLine(10f, 50f, 10f, 10f, paint)

        val target = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val filledPixels = SmartFillEngine.floodFill(
            targetBitmap = target,
            referenceBitmap = ref,
            seed = Vec2(30f, 30f),
            fillColorArgb = 0xFF3366FF,
            tolerance = 20,
            gapClosePx = 3,
            expandPx = 1,
        )
        assertThat(filledPixels).isGreaterThan(500)
        // Outside the box must remain transparent because gap was closed
        assertThat(target.getPixel(2, 2)).isEqualTo(Color.TRANSPARENT)
        assertThat(target.getPixel(30, 30)).isEqualTo(0xFF3366FF.toInt())
    }

    @Test
    fun controller_supports100StepUndoRedo_checkpoints_and_copyOnRestore() {
        val controller = DrawingEngineController(widthPx = 64, heightPx = 64)
        val style = DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(0xFFFF0000)
        val layerId = controller.state.value.activeLayerId

        // Execute 105 strokes
        for (i in 1..105) {
            val stroke = StrokeRecord(
                strokeId = "s_$i",
                layerId = layerId,
                rawPoints = listOf(RawStylusPoint(i % 60f, 10f, i.toLong(), 0.8f, 0f, 0f, StylusToolType.STYLUS)),
                renderedPoints = listOf(Vec2(i % 60f, 10f), Vec2((i % 60f) + 2f, 12f)),
                style = style,
                createdAtMs = i.toLong(),
            )
            controller.execute(
                DocumentCommand.AddStroke(
                    sequenceId = controller.nextSeq(),
                    timestampMs = i.toLong(),
                    layerId = layerId,
                    stroke = stroke,
                ),
            )
        }
        assertThat(controller.state.value.undoDepth).isAtLeast(100)

        // Undo 100 steps and redo 50 steps
        repeat(100) { assertThat(controller.undo()).isTrue() }
        repeat(50) { assertThat(controller.redo()).isTrue() }

        // 1-tap Add Raster Layer helper
        val coloringLayerId = controller.addRasterLayerForColoring()
        assertThat(controller.state.value.layers.any { it.id == coloringLayerId && it.type == LayerType.RASTER }).isTrue()

        // Create 6 automatic checkpoints + 1 manual pin -> keeps 5 auto + 1 manual pin
        val cpDir = tempFolder.newFolder("checkpoints")
        repeat(6) { idx ->
            controller.createCheckpoint(cpDir, label = "auto_$idx", isManualPin = false, nowMs = 1000L + idx)
        }
        val manual = controller.createCheckpoint(cpDir, label = "중요 시점", isManualPin = true, nowMs = 2000L)
        assertThat(controller.state.value.checkpoints.count { !it.isManualPin }).isEqualTo(5)
        assertThat(controller.state.value.checkpoints.any { it.checkpointId == manual.checkpointId }).isTrue()

        // Copy-on-restore preserves original projectId
        val restoredCopy = controller.restoreCheckpointAsCopy(manual)
        assertThat(restoredCopy.state.value.projectId).isNotEqualTo(controller.state.value.projectId)
        assertThat(restoredCopy.state.value.projectName).contains("복구본")
    }

    @Test
    fun guides_selection_deform_and_colorMixer_work() {
        val style = DefaultBrushes.byType(BrushType.PENCIL).toStrokeStyle(0xFF222222)
        val stroke = StrokeRecord(
            strokeId = "sym1",
            layerId = "l1",
            rawPoints = emptyList(),
            renderedPoints = listOf(Vec2(100f, 100f), Vec2(150f, 120f)),
            style = style,
            createdAtMs = 1L,
        )
        val symStrokes = DrawingGuides.generateSymmetryStrokes(
            stroke,
            GuideSettings(symmetryMode = SymmetryMode.QUADRANT, symmetryCenter = Vec2(200f, 200f)),
        )
        assertThat(symStrokes).hasSize(4)

        val snapped = DrawingGuides.snapToPerspective(
            listOf(Vec2(100f, 100f), Vec2(200f, 105f)),
            PerspectiveGuideConfig(enabled = true, vanishingPoints = listOf(Vec2(500f, 100f))),
        )
        assertThat(snapped.last().y).isWithin(0.5f).of(100f)

        val bounds = ExpandableSketchboard.computeContentBounds(symStrokes)
        assertThat(bounds.width).isGreaterThan(200f)

        val mask = SelectionMask.rectangle(32, 32, RectFModel(4f, 4f, 14f, 14f))
        assertThat(mask.selectedCount()).isEqualTo(100)

        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val adjusted = TransformAndDeformEngine.applyColorAdjust(bmp, hueDelta = 120f, saturationDelta = 0f, brightnessDelta = 0f)
        assertThat(Color.green(adjusted.getPixel(16, 16))).isGreaterThan(200)

        val argb = ColorMixer.hsvToArgb(240f, 1f, 1f)
        val hsv = ColorMixer.argbToHsv(argb)
        assertThat(hsv[0]).isWithin(1f).of(240f)
    }
}
