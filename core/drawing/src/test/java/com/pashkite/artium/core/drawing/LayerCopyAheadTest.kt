package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.engine.LayerCopyAhead
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.*
import java.util.concurrent.Executor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** ADR-0028: a copy made ahead is only ever a private, exact copy of the layer it is used for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerCopyAheadTest {
    private val side = 1500
    private fun bitmap(color: Int, size: Int = side) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test fun preparedCopyIsHandedOutOnceAndOnlyForItsSource() {
        val queued = ArrayDeque<Runnable>()
        val ahead = LayerCopyAhead(Executor { queued += it })
        val a = bitmap(Color.RED)
        val b = bitmap(Color.BLUE)
        ahead.prepare(a)
        ahead.prepare(a)
        check(queued.size == 1 && ahead.retainedBytes == side * side * 4L)
        queued.removeFirst().run()
        check(ahead.copyOf(b).sameAs(b))
        val first = ahead.copyOf(a)
        val second = ahead.copyOf(a)
        check(first !== a && first !== second && first.isMutable && first.sameAs(a) && second.sameAs(a))
        check(ahead.retainedBytes == 0L)

        // Not started yet: copied by the caller, and the queued work then does nothing.
        ahead.prepare(b)
        val early = ahead.copyOf(b)
        early.eraseColor(Color.GREEN)
        while (queued.isNotEmpty()) queued.removeFirst().run()
        check(early.getPixel(3, 3) == Color.GREEN && b.getPixel(3, 3) == Color.BLUE)

        ahead.prepare(a)
        ahead.prepare(bitmap(Color.WHITE, 256))
        check(ahead.retainedBytes == 0L)
        ahead.prepare(a)
        ahead.clear()
        while (queued.isNotEmpty()) queued.removeFirst().run()
        check(ahead.retainedBytes == 0L && !a.isRecycled)
    }

    @Test fun publishedLayersNeverChangeWhileStrokesUndoAndRedoUsePreparedCopies() {
        val c = DrawingEngineController(widthPx = 16, heightPx = 16)
        fun raster(id: String, color: Int) = DrawingLayer(id, LayerType.RASTER, LayerProps(id), bitmap(color))
        c.loadDocument(ArtiumDocumentData(ArtiumArchiveManifest(projectId = "p", name = "n", widthPx = side, heightPx = side,
            createdAtMs = 0, updatedAtMs = 0, layerCount = 2, commandCount = 0), listOf(raster("a", 0x55336699), raster("b", 0)), emptyList()))
        val live = LiveStrokeComposite(side, side)
        // What an autosave on another thread may still be reading.
        val published = ArrayList<Pair<Bitmap, Int>>()
        fun hash(b: Bitmap) = IntArray(side * side).also { b.getPixels(it, 0, side, 0, 0, side, side) }.contentHashCode()
        fun settle() {
            val shown = c.renderScreen(live)
            check(shown.sameAs(LayerCompositor.composite(side, side, c.state.value.layers)))
            for (l in c.state.value.layers) if (published.none { it.first === l.rasterBitmap }) published += l.rasterBitmap!! to hash(l.rasterBitmap!!)
        }
        settle()
        val rnd = kotlin.random.Random(5)
        repeat(24) { i ->
            when (i % 6) {
                0, 1, 2 -> {
                    val id = c.state.value.activeLayerId
                    val points = List(5) { Vec2(rnd.nextInt(side).toFloat(), rnd.nextInt(side).toFloat()) }
                    c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = id, stroke = StrokeRecord("s$i", id, emptyList(), points,
                        DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xff222222 + i * 0x090909L, sizePx = 20f), createdAtMs = 1)))
                }
                3 -> check(c.undo())
                4 -> { check(c.undo()); check(c.redo()) }
                else -> c.selectLayer(if (c.state.value.activeLayerId == "a") "b" else "a")
            }
            settle()
        }
        for ((bitmap, before) in published) check(!bitmap.isRecycled && hash(bitmap) == before) { "a published layer was changed" }
        check(published.size > 12)
    }
}
