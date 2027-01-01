package com.pashkite.artium.feature.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** ADR-0116: stroke commits do not recompose what reads the chrome view of the canvas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasChromeStateTest {

    @get:Rule
    val rule = createComposeRule()

    private fun DrawingEngineController.stroke(id: String) {
        val layerId = state.value.activeLayerId
        execute(
            DocumentCommand.AddStroke(
                sequenceId = nextSeq(),
                timestampMs = 1L,
                layerId = layerId,
                stroke = StrokeRecord(
                    strokeId = id,
                    layerId = layerId,
                    rawPoints = emptyList(),
                    renderedPoints = listOf(Vec2(4f, 4f), Vec2(40f, 30f)),
                    style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xFF000000, sizePx = 6f),
                    createdAtMs = 1L,
                ),
            ),
        )
    }

    @Test
    fun chromeViewIsUnchangedByAStrokeCommit() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        c.stroke("first")
        val before = c.state.value
        c.stroke("second")
        val after = c.state.value

        // The full state changes on every commit: a new bitmap for the layer and new counters ...
        assertThat(after.revision).isGreaterThan(before.revision)
        assertThat(after.commandCount).isGreaterThan(before.commandCount)
        assertThat(after.layers).isNotEqualTo(before.layers)
        // ... the chrome view does not.
        assertThat(after.chromeView()).isEqualTo(before.chromeView())
    }

    @Test
    fun chromeViewFollowsWhatTheBarsShow() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val start = c.state.value.chromeView()
        c.stroke("first")
        val drawn = c.state.value.chromeView()
        assertThat(drawn.canUndo).isTrue()
        assertThat(drawn.isDirty).isTrue()
        assertThat(drawn).isNotEqualTo(start)

        c.setBrushSize(21f)
        assertThat(c.state.value.chromeView().brushSizePx).isEqualTo(21f)
        c.setBrushColor(0xFF3366CC)
        assertThat(c.state.value.chromeView().selectedColorArgb).isEqualTo(0xFF3366CC)
        c.undo()
        assertThat(c.state.value.chromeView().canRedo).isTrue()
        // Active layer, size and name stay readable; the per-stroke fields are left out.
        val view = c.state.value.chromeView()
        assertThat(view.activeLayerId).isEqualTo(c.state.value.activeLayerId)
        assertThat(view.widthPx).isEqualTo(64)
        assertThat(view.layers).isEmpty()
        assertThat(view.revision).isEqualTo(0L)
    }

    @Test
    fun layerOutlineIgnoresStrokesButFollowsLayerChanges() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val start = c.state.value.layerOutline()
        c.stroke("first")
        c.stroke("second")
        assertThat(c.state.value.layerOutline()).isEqualTo(start)
        c.execute(
            DocumentCommand.AddLayer(
                sequenceId = c.nextSeq(),
                timestampMs = 2L,
                layerId = "added",
                layerType = LayerType.RASTER,
                props = c.state.value.layers.first().props.copy(name = "새 레이어"),
                insertIndex = c.state.value.layers.size,
            ),
        )
        assertThat(c.state.value.layerOutline()).hasSize(start.size + 1)
    }

    @Test
    fun strokeCommitsDoNotRecomposeChromeReaders() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        var chromeCompositions = 0
        var fullCompositions = 0
        rule.setContent {
            Column {
                ChromeReader(c) { chromeCompositions++ }
                FullReader(c) { fullCompositions++ }
            }
        }
        // The first stroke turns on undo and marks the work unsaved: the bars do follow that.
        rule.runOnIdle { c.stroke("first") }
        rule.waitForIdle()
        val chromeBefore = rule.runOnIdle { chromeCompositions }
        val fullBefore = rule.runOnIdle { fullCompositions }

        repeat(5) { i ->
            rule.runOnIdle { c.stroke("more-$i") }
            rule.waitForIdle()
        }

        rule.runOnIdle {
            // A reader of the whole state recomposes on every commit; a chrome reader does not.
            assertThat(fullCompositions - fullBefore).isEqualTo(5)
            assertThat(chromeCompositions - chromeBefore).isEqualTo(0)
        }

        // A change the chrome shows still reaches it.
        rule.runOnIdle { c.setBrushSize(33f) }
        rule.waitForIdle()
        rule.runOnIdle { assertThat(chromeCompositions - chromeBefore).isEqualTo(1) }
    }

    @Composable
    private fun ChromeReader(c: DrawingEngineController, onComposed: () -> Unit) {
        val chrome by c.rememberChromeState()
        SideEffect { onComposed() }
        Text("${chrome.projectName} ${chrome.brushSizePx} ${chrome.canUndo}")
    }

    @Composable
    private fun FullReader(c: DrawingEngineController, onComposed: () -> Unit) {
        val full by c.state.collectAsStateWithLifecycle()
        SideEffect { onComposed() }
        Text("${full.revision}")
    }
}
