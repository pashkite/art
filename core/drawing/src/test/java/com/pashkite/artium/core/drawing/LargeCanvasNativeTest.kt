package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.ExperimentalLargeCanvas
import com.pashkite.artium.core.drawing.layer.LargeCanvasSession
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalLargeCanvas::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeCanvasNativeTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun fortyThousandDocumentPaintViewportLayerVisibilityAndDurableUndo() {
        val file = File(folder.root,"large.atj")
        var visiblePixels = IntArray(100*100)
        LargeCanvasSession.create(file, 40_000, 40_000).use { s ->
            val stroke = StrokeRecord("p", "0", emptyList(),
                listOf(Vec2(39_918f,39_918f),Vec2(39_950f,39_950f)),
                StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=0xff123456,sizePx=11f),
                createdAtMs=1)
            assertTrue(s.paint(0,stroke) >= 2)
            s.viewport(39_900,39_900,100,100).also { b ->
                b.getPixels(visiblePixels,0,100,0,0,100,100); b.recycle()
            }
            assertTrue(visiblePixels.any { it ushr 24 != 0 })
            s.updateLayer(s.layers().single().copy(visible=false))
            s.viewport(39_900,39_900,100,100).also { b ->
                assertEquals(0,b.getPixel(18,18)); b.recycle()
            }
            assertTrue(s.undo())
        }
        LargeCanvasSession.open(file).use { s ->
            s.viewport(39_900,39_900,100,100).also { b ->
                val reopened=IntArray(visiblePixels.size); b.getPixels(reopened,0,100,0,0,100,100)
                assertArrayEquals(visiblePixels,reopened); b.recycle()
            }
            assertTrue(s.undo())
            s.viewport(39_900,39_900,100,100).also { b ->
                val reopened=IntArray(visiblePixels.size); b.getPixels(reopened,0,100,0,0,100,100)
                assertTrue(reopened.all { it == 0 }); b.recycle()
            }
            assertTrue(s.redo())
        }
    }
}
