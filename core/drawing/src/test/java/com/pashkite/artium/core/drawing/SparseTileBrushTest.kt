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

    @org.robolectric.annotation.Config(sdk=[35])
    @Test fun brushWorkspaceReuseDoesNotLeakAcrossLayersShapesOrLargeFallback() {
        val a=File(folder.root,"fresh.atj");val b=File(folder.root,"reuse.atj");val id=java.util.UUID.randomUUID()
        fun open(f:File,create:Boolean)=SparseTileJournal.open(f,40_000,40_000,premultiplied=true,boundIdentity=id,
            createBound=create,receiptEnabled=true)
        val records=listOf(
            0L to stroke(BrushType.ROUND_BRUSH,20f,30f),
            1L to stroke(BrushType.INK_PEN,35f,50f),
            0L to stroke(BrushType.ERASER_PARTIAL,26f,34f),
            1L to stroke(BrushType.ROUND_BRUSH,247f,247f),
            1L to stroke(BrushType.ROUND_BRUSH,1024f,1024f).let { it.copy(style=it.style.copy(sizePx=600f)) },
            0L to stroke(BrushType.PENCIL,39_918f,39_918f),
            0L to stroke(BrushType.ERASER_PARTIAL,300f,300f),
            1L to stroke(BrushType.MARKER,50f,60f))
        open(a,true).use { old -> open(b,true).use { next ->
            val baseline=SparseTileBrushEngine(old,reuseWorkArrays=false,directFullTile=false)
            val optimized=SparseTileBrushEngine(next,reuseWorkArrays=true)
            for((layer,record) in records) {
                val op=java.util.UUID.randomUUID()
                assertEquals(baseline.paint(layer,record,operationId=op),optimized.paint(layer,record,operationId=op))
                assertEquals(old.commitReceipt(),next.commitReceipt())
                assertArrayEquals(a.readBytes(),b.readBytes())
            }
            val undo=java.util.UUID.randomUUID();val redo=java.util.UUID.randomUUID()
            assertTrue(old.undo(undo));assertTrue(next.undo(undo));assertTrue(old.redo(redo));assertTrue(next.redo(redo))
            assertArrayEquals(a.readBytes(),b.readBytes())
        } }
        open(a,false).use { old -> open(b,false).use { next ->
            for(layer in 0L..1L) for((x,y) in listOf(0 to 0,768 to 768,39_680 to 39_680)) {
                val pa=IntArray(320*320);val pb=IntArray(pa.size)
                old.readRegion(layer,x,y,320,320,pa);next.readRegion(layer,x,y,320,320,pb);assertArrayEquals(pa,pb)
            }
        } }
    }
    @Test @org.robolectric.annotation.Config(sdk=[35])
    fun directFullTileMatchesCopyAndDoesNotAliasReusableBrushArrays() {
        val a=File(folder.root,"direct-baseline.atj");val b=File(folder.root,"direct-fast.atj")
        val id=java.util.UUID.randomUUID()
        fun open(f:File,create:Boolean)=SparseTileJournal.open(f,40_000,40_000,premultiplied=true,boundIdentity=id,
            createBound=create,receiptEnabled=true)
        open(a,true).use { old -> open(b,true).use { next ->
            val baseline=SparseTileBrushEngine(old,directFullTile=false)
            val fast=SparseTileBrushEngine(next,directFullTile=true)
            repeat(24) { i ->
                val layer=i%3L
                val x=if(i%5==0) 247f else 20f+i
                val y=if(i%5==0) 247f else 40f+i
                val row=stroke(if(i%4==0) BrushType.ERASER_PARTIAL else BrushType.ROUND_BRUSH,x,y)
                val op=java.util.UUID.randomUUID()
                assertEquals(baseline.paint(layer,row,operationId=op),fast.paint(layer,row,operationId=op))
                assertArrayEquals(a.readBytes(),b.readBytes())
                // Same-size workspace is reused across layers; cached pixels
                // already committed to a different layer must not alias it.
                for(l in 0L..2L) {
                    val pa=IntArray(SparseTileJournal.PIXELS){-1};val pb=pa.copyOf()
                    old.readRegion(l,0,0,256,256,pa,fastFullTile=false);next.readRegion(l,0,0,256,256,pb)
                    assertArrayEquals(pa,pb)
                    next.readRegion(l,512,512,256,256,pb);assertTrue(pb.all { it==0 })
                }
            }
        } }
        open(a,false).use { old -> open(b,false).use { next ->
            assertEquals(old.commitReceipt(),next.commitReceipt())
            val pa=IntArray(512*512);val pb=IntArray(pa.size)
            old.readRegion(1,0,0,512,512,pa);next.readRegion(1,0,0,512,512,pb);assertArrayEquals(pa,pb)
        } }
    }


    @Test @org.robolectric.annotation.Config(sdk=[35])
    fun boundsOnlyDiscoveryMatchesEverySupportedBrushAcrossVersionsAndEdges() {
        val a=File(folder.root,"bounds-draw.atj");val b=File(folder.root,"bounds-only.atj")
        val types=BrushType.entries.filter { it !in setOf(BrushType.SMUDGE,BrushType.OIL_STYLE) }
        fun open(f:File)=SparseTileJournal.open(f,40_000,40_000,premultiplied=true)
        open(a).use { old->open(b).use { next->
            val slow=SparseTileBrushEngine(old,boundsOnlyDiscovery=false)
            val fast=SparseTileBrushEngine(next,boundsOnlyDiscovery=true)
            for(version in 1..StrokeRasterizer.CURRENT_BRUSH_VERSION) for((i,type) in types.withIndex()) {
                val x=if(i%3==0) 247f else if(i%3==1) 39_918f else 45f
                val y=x
                val original=stroke(type,x,y,"bounds-$version-$i")
                val row=original.copy(rawPoints=listOf(
                    RawStylusPoint(x,y,0,.2f,.35f,.8f,StylusToolType.STYLUS),
                    RawStylusPoint(x+24,y+12,10,.9f,.8f,1.2f,StylusToolType.STYLUS)),
                    style=original.style.copy(brushVersion=version,sizePx=18f),
                    vectorWidths=if(i%2==0) listOf(8f,29f) else emptyList(),
                    clipPolygon=if(i%2==0) listOf(Vec2(x-1,y-5),Vec2(x+40,y-5),Vec2(x+40,y+40),Vec2(x-1,y+40)) else emptyList())
                assertEquals(slow.paint(0,row,seed=13,alphaLock=i%3==2),fast.paint(0,row,seed=13,alphaLock=i%3==2))
                assertArrayEquals(a.readBytes(),b.readBytes())
            }
        } }
        open(a).use { old->open(b).use { next->
            for((x,y) in listOf(0 to 0,39_680 to 39_680)) {
                val p=IntArray(320*320);val q=IntArray(p.size)
                old.readRegion(0,x,y,320,320,p);next.readRegion(0,x,y,320,320,q);assertArrayEquals(p,q)
            }
        } }
        val target=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
        try {
            for(version in 1..StrokeRasterizer.CURRENT_BRUSH_VERSION) for(type in listOf(BrushType.PENCIL,BrushType.TEXTURE)) {
                val row=stroke(type,20f,20f).let { it.copy(style=it.style.copy(sizePx=30f,brushVersion=version)) }
                for(lock in listOf(false,true)) {
                    val actual=mutableListOf<Triple<Float,Float,Float>>();val only=mutableListOf<Triple<Float,Float,Float>>()
                    target.eraseColor(0x80334455.toInt())
                    StrokeRasterizer.renderStroke(target,row,alphaLock=lock,onStampBounds={ x,y,r->actual+=Triple(x,y,r) })
                    target.eraseColor(0x80334455.toInt())
                    val before=IntArray(128*128);target.getPixels(before,0,128,0,0,128,128)
                    StrokeRasterizer.renderStroke(target,row,alphaLock=lock,boundsOnly=true,onStampBounds={x,y,r->only+=Triple(x,y,r)})
                    assertEquals(actual,only);assertTrue(actual.isNotEmpty())
                    val pixels=IntArray(128*128);target.getPixels(pixels,0,128,0,0,128,128);assertArrayEquals(before,pixels)
                }
            }
        } finally { target.recycle() }
    }
    @Test @org.robolectric.annotation.Config(sdk=[35])
    fun skippingUnusedRngPreservesPencilTextureAndEraserPixelsAcrossVersions() {
        val a=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
        val b=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
        try {
            for(version in 1..StrokeRasterizer.CURRENT_BRUSH_VERSION)
                for(type in listOf(BrushType.PENCIL,BrushType.TEXTURE))
                    for(eraser in listOf(false,true)) for(lock in listOf(false,true)) {
                        val row=stroke(type,20f,20f).let {
                            it.copy(style=it.style.copy(sizePx=30f,brushVersion=version,isEraser=eraser))
                        }
                        a.eraseColor(0x80334455.toInt());b.eraseColor(0x80334455.toInt())
                        StrokeRasterizer.renderStroke(a,row,alphaLock=lock,skipUnusedStampRng=false)
                        StrokeRasterizer.renderStroke(b,row,alphaLock=lock,skipUnusedStampRng=true)
                        val p=IntArray(128*128);val q=IntArray(p.size)
                        a.getPixels(p,0,128,0,0,128,128);b.getPixels(q,0,128,0,0,128,128)
                        assertArrayEquals(p,q)
                    }
        } finally { a.recycle();b.recycle() }
    }

}
