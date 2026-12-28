package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.SparseTileBrushEngine
import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SparseTileBrushTest {
    @get:Rule val folder = TemporaryFolder()
    private fun stroke(type: BrushType, x: Float, y: Float, id: String = "s") = StrokeRecord(
        id, "v", listOf(RawStylusPoint(x, y, 1, 0.7f, 0.4f, 0.3f, StylusToolType.STYLUS)),
        listOf(Vec2(x, y), Vec2(x + 24f, y + 12f)),
        StrokeStyle("round", type, brushVersion = 2, colorArgb = 0xff123456, sizePx = 9f, opacity = 0.9f),
        createdAtMs = 1,
    )

    @Test fun nativeBrushTraversesTileBoundaryAndReopensFortyThousandCanvas() {
        val path = File(folder.root, "large.atj")
        SparseTileJournal.open(path, 40_000, 40_000, premultiplied = true).use { store ->
            val engine = SparseTileBrushEngine(store)
            assertTrue(engine.paint(9, stroke(BrushType.ROUND_BRUSH, 39_918f, 39_918f)) >= 2)
            assertTrue(store.tileCount in 1..4)
            val image = engine.viewport(39_900, 39_900, 100, 100, listOf(SparseTileBrushEngine.LayerView(9)))
            assertTrue((0 until 100).any { x -> (0 until 100).any { y -> image.getPixel(x,y) ushr 24 != 0 } })
            image.recycle()
            assertThrows(IllegalArgumentException::class.java) {
                engine.paint(9, stroke(BrushType.SMUDGE, 39_918f, 39_918f))
            }
        }
        SparseTileJournal.open(path, 40_000, 40_000, premultiplied = true).use { store ->
            val image = SparseTileBrushEngine(store).viewport(39_900,39_900,100,100,listOf(SparseTileBrushEngine.LayerView(9)))
            assertTrue((image.getPixel(18,18) ushr 24) != 0)
            image.recycle()
        }
    }

    @Test fun tileOutputEqualsConventionalBitmapForSeamCrossingInkAndEraser() {
        val path = File(folder.root, "compare.atj")
        val normal = Bitmap.createBitmap(520, 520, Bitmap.Config.ARGB_8888)
        SparseTileJournal.open(path, 520, 520, premultiplied = true).use { store ->
            val engine = SparseTileBrushEngine(store)
            val ink = stroke(BrushType.ROUND_BRUSH, 247f, 247f)
            val erase = stroke(BrushType.ERASER_PARTIAL, 251f, 248f, "eraser")
            for (record in listOf(ink, erase)) {
                StrokeRasterizer.renderStroke(normal, record, prngSeed = 12)
                engine.paint(0, record, seed = 12)
                val image = engine.viewport(0,0,520,520,listOf(SparseTileBrushEngine.LayerView(0)))
                if (!normal.sameAs(image)) {
                    val expected = IntArray(520 * 520)
                    val actual = IntArray(expected.size)
                    normal.getPixels(expected, 0, 520, 0, 0, 520, 520)
                    image.getPixels(actual, 0, 520, 0, 0, 520, 520)
                    val differences = expected.indices.filter { expected[it] != actual[it] }
                    fail("Tile seam or brush result differs after ${record.strokeId}, ARGB mismatches=${differences.size}, sample=" +
                        differences.take(8).joinToString { i -> "(${i % 520},${i / 520}):${expected[i].toUInt().toString(16)}/${actual[i].toUInt().toString(16)}" })
                }
                image.recycle()
            }
        }
        normal.recycle()
    }
    @Test fun premultipliedNativeRoundTripPreservesBytesOfTranslucentStroke() {
        val original = Bitmap.createBitmap(259, 257, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(original, stroke(BrushType.ROUND_BRUSH, 100.4f, 100.8f))
        val raw = IntArray(259 * 257)
        com.pashkite.artium.core.drawing.layer.NativeRasterPixels.read(original, raw, 259)
        val restored = Bitmap.createBitmap(259, 257, Bitmap.Config.ARGB_8888)
        com.pashkite.artium.core.drawing.layer.NativeRasterPixels.write(restored, raw)
        assertTrue(original.sameAs(restored))
        original.recycle(); restored.recycle()
    }
    @Test fun farEdgeTilesEqualSingleNativePatchAndReopenAfterSeamCrossing() {
        val path = File(folder.root, "far-parity.atj")
        val source = stroke(BrushType.ROUND_BRUSH,39_918f,39_925f)
        val expected = Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888)
        val matrix = android.graphics.Matrix().apply { setTranslate(-39_680f,-39_680f) }
        StrokeRasterizer.renderStroke(expected, source, prngSeed=7, transform=matrix)
        SparseTileJournal.open(path,40_000,40_000,premultiplied=true).use { store ->
            val engine=SparseTileBrushEngine(store)
            assertTrue(engine.paint(0,source,seed=7)>=2)
            val actual=engine.viewport(39_680,39_680,320,320,listOf(SparseTileBrushEngine.LayerView(0)))
            assertTrue("Far-edge seam changes the single patch",expected.sameAs(actual)); actual.recycle()
        }
        SparseTileJournal.open(path,40_000,40_000,premultiplied=true).use { store ->
            val actual=SparseTileBrushEngine(store).viewport(39_680,39_680,320,320,listOf(SparseTileBrushEngine.LayerView(0)))
            assertTrue(expected.sameAs(actual)); actual.recycle()
        }
        expected.recycle()
    }
}
