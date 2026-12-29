package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.drawing.layer.*
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class MixedLargeViewportTest {
    @get:Rule val folder=TemporaryFolder()
    private val originX=39_600
    private val originY=39_700
    private val w=300
    private val h=240
    private fun pixels(b:Bitmap)=IntArray(b.width*b.height).also { NativeRasterPixels.read(b,it,b.width) }
    private fun src(x:Int,y:Int,kind:Int):Int {
        val a=if((x/61+y/43+kind)%4==0) 0 else (80+(x*13+y*7+kind*19)%176)
        val r=if(kind==2) 0 else a*3/4
        val g=if(kind==0) a/2 else a/5
        val b=if(kind==1) a*2/3 else a/9
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    private fun fixtureBitmap(kind:Int):Bitmap =
        Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply {
            NativeRasterPixels.write(this,IntArray(w*h) { i -> src(originX+i%w,originY+i/w,kind) })
        }
    private fun installRaster(s:SparseTileJournal,id:Long,kind:Int) {
        val side=SparseTileJournal.SIDE
        val edits=(originY/side..(originY+h-1)/side).flatMap { row ->
            (originX/side..(originX+w-1)/side).map { col ->
                SparseTileJournal.Edit(SparseTileJournal.Key(id,col,row),IntArray(side*side) { i ->
                    val x=col*side+i%side; val y=row*side+i/side
                    if(x>=40_000 || y>=40_000) 0 else src(x,y,kind)
                })
            }
        }
        s.commit(edits)
    }
    private fun stroke(id:String,layer:String,color:Long,offset:Int):StrokeRecord {
        val points=List(48) { i -> Vec2(originX+10f+i*5.4f,originY+45f+offset+i*2.1f) }
        return StrokeRecord(id,layer,points.mapIndexed { i,p ->
            RawStylusPoint(p.x,p.y,i*8L,.6f,0f,0f,StylusToolType.STYLUS)
        },points,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=color,sizePx=14f),
            isVector=true,createdAtMs=0)
    }

    @Test fun allBlendModesMasksOpacityClippingOrderMatchStudioCompositionOfSameLayerPixels() {
        val rp=File(folder.root,"raster.atj"); val vp=File(folder.root,"vector.avdb")
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint A"); val b=r.addLayer("paint B"); val m=r.addLayer("alpha mask")
            installRaster(r,a,0); installRaster(r,b,1); installRaster(r,m,2)
            DiskVectorStrokeStore.create(vp,lineartOnly=true,historyEnabled=true).use { v ->
                v.append(listOf(stroke("first","v1",0xffcc3355,0),stroke("second","v2",0xff224488,24)))
                val mixed=MixedLargeViewport(r,v)
                val ra=fixtureBitmap(0); val rb=fixtureBitmap(1); val mask=fixtureBitmap(2)
                val canonical=DiskVectorViewport(v,cacheTiles=0)
                val va=canonical.render("v1",originX,originY,w,h,40_000,40_000)
                val vb=canonical.render("v2",originX,originY,w,h,40_000,40_000)
                val images=mapOf(MixedLargeViewport.Source.Raster(a) to ra,
                    MixedLargeViewport.Source.Raster(b) to rb,
                    MixedLargeViewport.Source.Vector("v1") to va,
                    MixedLargeViewport.Source.Vector("v2") to vb)
                try {
                    fun verify(layers:List<MixedLargeViewport.Layer>,background:Int) {
                        val reference=LayerCompositor.composite(w,h,layers.mapIndexed { i,l ->
                            DrawingLayer("$i",LayerType.RASTER,
                                LayerProps("$i",visible=l.visible,opacity=l.opacity,blendMode=l.blend,
                                    clippingMask=l.clipping,hasLayerMask=l.maskRasterId!=null),
                                rasterBitmap=checkNotNull(images[l.source]),maskBitmap=if(l.maskRasterId!=null) mask else null)
                        },background)
                        val actual=mixed.render(layers,originX,originY,w,h,background)
                        try { assertArrayEquals("mixed composition",pixels(reference),pixels(actual)) }
                        finally { reference.recycle();actual.recycle() }
                    }
                    val rasterA=MixedLargeViewport.Source.Raster(a)
                    val rasterB=MixedLargeViewport.Source.Raster(b)
                    val vectorA=MixedLargeViewport.Source.Vector("v1")
                    val vectorB=MixedLargeViewport.Source.Vector("v2")
                    for(mode in BlendModeType.entries) {
                        val layers=listOf(
                            MixedLargeViewport.Layer(rasterA,opacity=.55f,maskRasterId=m),
                            MixedLargeViewport.Layer(vectorA,opacity=.77f,blend=mode,clipping=true),
                            MixedLargeViewport.Layer(rasterB,visible=false),
                            MixedLargeViewport.Layer(vectorB,opacity=.43f,blend=mode,maskRasterId=m,clipping=true),
                            MixedLargeViewport.Layer(rasterB,opacity=.31f,blend=mode))
                        verify(layers,Color.TRANSPARENT)
                        verify(layers.reversed(),Color.WHITE)
                    }
                    // Zero-opacity still serves as clipping base, hidden orphans do not.
                    verify(listOf(MixedLargeViewport.Layer(rasterA,opacity=0f,maskRasterId=m),
                        MixedLargeViewport.Layer(vectorA,clipping=true)),Color.TRANSPARENT)
                    verify(listOf(MixedLargeViewport.Layer(rasterA,visible=false),
                        MixedLargeViewport.Layer(vectorA,clipping=true),
                        MixedLargeViewport.Layer(vectorB,clipping=true)),Color.WHITE)
                } finally { listOf(ra,rb,mask,va,vb).forEach { it.recycle() } }
            }
        }
        // Reopen both files without a migration or persisted mixed metadata.
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { r ->
            DiskVectorStrokeStore.open(vp,lineartOnly=true,historyEnabled=true).use { v ->
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(r.layers().first().id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1")))
                val mixed=MixedLargeViewport(r,v)
                val before=mixed.render(layers,originX,originY,w,h)
                val px=pixels(before); before.recycle()
                assertTrue(px.any { it ushr 24!=0 })
                assertTrue(v.undo())
                val again=mixed.render(layers,originX,originY,w,h)
                // Undo last vector batch removes both vectors, not raster.
                try { assertFalse(px.contentEquals(pixels(again))); assertTrue(pixels(again).any { it ushr 24!=0 }) }
                finally { again.recycle() }
                assertTrue(v.redo())
                val restored=mixed.render(layers,originX,originY,w,h)
                try { assertArrayEquals(px,pixels(restored)) } finally { restored.recycle() }
                assertTrue(runCatching { mixed.render(layers,0,0,2048,2048) }.isFailure)
                assertTrue(runCatching { mixed.render(layers+MixedLargeViewport.Layer(
                    MixedLargeViewport.Source.Raster(999999)),originX,originY,w,h) }.isFailure)
                var checks=0
                assertTrue(runCatching { mixed.render(layers,originX,originY,w,h,isCurrent={ ++checks<4 }) }
                    .exceptionOrNull() is CancellationException)
                val complete=mixed.render(layers,originX,originY,w,h)
                try { assertArrayEquals(px,pixels(complete)) } finally { complete.recycle() }
            }
        }
    }
    @Test fun sparseEmptySourcesAndEmptyClippingBasesAreExactForEveryBlendMode() {
        SparseTileJournal.open(File(folder.root,"sparse.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint"); val empty=r.addLayer("empty"); val remote=r.addLayer("remote")
            val zeroMask=r.addLayer("empty mask")
            installRaster(r,a,0)
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(remote,0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xff223344.toInt() })))
            // Caller-supplied visibility must win over hidden store metadata.
            r.updateLayer(r.layers().first { it.id==a }.copy(visible=false,opacity=0f))
            DiskVectorStrokeStore.create(File(folder.root,"sparse.avdb"),lineartOnly=true).use { v ->
                v.append(listOf(stroke("line","v1",0xffcc3355,0)))
                val fast=MixedLargeViewport(r,v)
                val slow=MixedLargeViewport(r,v,skipEmptySources=false)
                val paint=MixedLargeViewport.Source.Raster(a)
                val line=MixedLargeViewport.Source.Vector("v1")
                for(mode in BlendModeType.entries) {
                    val layers=listOf(
                        MixedLargeViewport.Layer(paint,opacity=.7f),
                        MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(empty),blend=mode),
                        MixedLargeViewport.Layer(line,blend=mode,clipping=true),
                        MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("empty"),clipping=true),
                        MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(remote),blend=mode),
                        MixedLargeViewport.Layer(line,clipping=true),
                        MixedLargeViewport.Layer(line,maskRasterId=zeroMask,blend=mode),
                        MixedLargeViewport.Layer(paint,clipping=true),
                        MixedLargeViewport.Layer(paint,blend=mode,opacity=.4f),
                        MixedLargeViewport.Layer(line,opacity=.8f,blend=mode,clipping=true))
                    val expected=slow.render(layers,originX,originY,w,h,Color.WHITE)
                    val actual=fast.render(layers,originX,originY,w,h,Color.WHITE)
                    try {
                        assertArrayEquals("empty source blend $mode",pixels(expected),pixels(actual))
                        assertTrue(fast.lastSourcesSkipped>=7)
                        assertEquals(layers.size,slow.lastSourcesRendered)
                    } finally { expected.recycle();actual.recycle() }
                }
                // The first, empty orphan clipping layer must establish an empty base.
                val orphan=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("empty"),clipping=true),
                    MixedLargeViewport.Layer(line,clipping=true))
                val actual=fast.render(orphan,originX,originY,w,h)
                try { assertTrue(pixels(actual).all { it==0 }); assertEquals(0,fast.lastSourcesRendered) }
                finally { actual.recycle() }
                // Delete/undo of the only vector record must change global occupancy immediately.
                v.remove("line")
                val deleted=fast.render(listOf(MixedLargeViewport.Layer(line)),originX,originY,w,h)
                try { assertEquals(0,fast.lastSourcesRendered); assertTrue(pixels(deleted).all { it==0 }) }
                finally { deleted.recycle() }
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(empty,originX/256,originY/256),
                    IntArray(SparseTileJournal.PIXELS) { 0xff224488.toInt() })))
                val painted=fast.render(listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(empty))),originX,originY,w,h)
                try { assertEquals(1,fast.lastSourcesRendered); assertTrue(pixels(painted).any { it ushr 24!=0 }) }
                finally { painted.recycle() }
            }
        }
    }

    @Test fun spatialAdmissionKeepsBrushReachLongCrossingsAndClippingBaseSemantics() {
        SparseTileJournal.open(File(folder.root,"spatial.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint"); installRaster(r,a,0)
            DiskVectorStrokeStore.create(File(folder.root,"spatial.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val local=stroke("local","local",0xffcc3355,0)
                // Centerline just outside the requested viewport, but thick ink reaches it.
                val edge=stroke("edge","edge",0xff3355cc,0).copy(
                    renderedPoints=listOf(Vec2(originX-5f,originY+80f),Vec2(originX-5f,originY+160f)),
                    style=local.style.copy(sizePx=64f))
                val remote=stroke("far","remote",0xff00cc00,0).copy(
                    renderedPoints=listOf(Vec2(10f,10f),Vec2(20f,20f)))
                val crossing=stroke("cross","cross",0xff886633,0).copy(
                    renderedPoints=listOf(Vec2(100f,originY+120f),Vec2(39_999f,originY+120f)))
                v.append(listOf(local,edge,remote,crossing))
                val fast=MixedLargeViewport(r,v)
                val slow=MixedLargeViewport(r,v,spatialVectorAdmission=false)
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("remote")),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("local"),clipping=true),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("edge")),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("cross")))
                fun verify() {
                    val expected=slow.render(layers,originX,originY,w,h)
                    val actual=fast.render(layers,originX,originY,w,h)
                    try { assertArrayEquals(pixels(expected),pixels(actual)) }
                    finally { expected.recycle();actual.recycle() }
                }
                verify()
                assertTrue(fast.lastSourcesSkipped>slow.lastSourcesSkipped)
                // Nonempty remote layer becomes visible after replace; no stale admission.
                v.replace(remote.copy(renderedPoints=local.renderedPoints))
                verify()
                assertTrue(v.undo());verify()
                assertTrue(v.redo());verify()
                val large=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("remote")))
                val x=38_976; val y=39_000
                val actual=fast.render(large,x,y,1024,512)
                val expected=slow.render(large,x,y,1024,512)
                try { assertArrayEquals(pixels(expected),pixels(actual)) }
                finally { expected.recycle();actual.recycle() }
            }
        }
    }

    @Test fun smallPanReuseMatchesFullCompositionAndInvalidatesOnBothStoreEdits() {
        val rp=File(folder.root,"pan.atj")
        val vp=File(folder.root,"pan.avdb")
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint");val m=r.addLayer("mask")
            installRaster(r,a,0);installRaster(r,m,2)
            DiskVectorStrokeStore.create(vp,lineartOnly=true,historyEnabled=true).use { v ->
                val record=stroke("line","line",0xffcc3355,0)
                v.append(listOf(record))
                var layers=listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a),opacity=.61f,maskRasterId=m),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("line"),blend=BlendModeType.MULTIPLY,clipping=true))
                val fast=CachedMixedViewport(r,v,reuseVectorEdits=false,reuseRasterEdits=false)
                val slow=CachedMixedViewport(r,v,reuseOverlap=false)
                fun equal(x:Int,y:Int,background:Int=0,ww:Int=w,hh:Int=h):IntArray {
                    val actual=fast.render(layers,x,y,ww,hh,background)
                    val expected=slow.render(layers,x,y,ww,hh,background)
                    try {
                        val px=pixels(actual)
                        assertArrayEquals(pixels(expected),px)
                        return px
                    } finally { actual.recycle();expected.recycle() }
                }
                equal(originX,originY)
                assertEquals(w*h,fast.lastRenderedPixels)
                equal(originX,originY)
                assertEquals(w*h,fast.lastReusedPixels)
                assertEquals(0,fast.lastRenderedPixels)
                equal(originX+3,originY+5)
                assertEquals((w-3)*(h-5),fast.lastReusedPixels)
                assertEquals(w*h-fast.lastReusedPixels,fast.lastRenderedPixels)
                equal(originX-4,originY-2,ww=w-8,hh=h-8)
                assertTrue(fast.lastReusedPixels>0)
                val x=originX;val y=originY
                equal(x,y)
                v.replace(record.copy(style=record.style.copy(colorArgb=0xff117799)))
                val edited=equal(x,y)
                assertEquals(0,fast.lastReusedPixels)
                assertTrue(v.undo()); val undone=equal(x,y)
                assertEquals(0,fast.lastReusedPixels)
                assertFalse(edited.contentEquals(undone))
                assertTrue(v.redo());assertArrayEquals(edited,equal(x,y))
                val key=SparseTileJournal.Key(a,originX/256,originY/256)
                r.commit(listOf(SparseTileJournal.Edit(key,IntArray(SparseTileJournal.PIXELS) { 0xffdd9933.toInt() })))
                val painted=equal(x,y)
                assertEquals(0,fast.lastReusedPixels)
                assertFalse(edited.contentEquals(painted))
                assertTrue(r.undo());assertArrayEquals(edited,equal(x,y))
                assertEquals(0,fast.lastReusedPixels)
                assertTrue(r.redo());assertArrayEquals(painted,equal(x,y))
                layers=layers.reversed()
                equal(x,y);assertEquals(0,fast.lastReusedPixels)
                equal(x,y,Color.WHITE);assertEquals(0,fast.lastReusedPixels)
                var count=0
                assertTrue(runCatching { fast.render(layers,x+2,y+2,w,h,Color.WHITE) { ++count<3 } }
                    .exceptionOrNull() is CancellationException)
                equal(x+2,y+2,Color.WHITE)
                // Non-overlapping viewport must use a complete fresh composition.
                equal(0,0,Color.WHITE)
                assertEquals(w*h,fast.lastRenderedPixels);assertEquals(0,fast.lastReusedPixels)
            }
        }
    }

    @Test fun localizedVectorEditsReuseOnlyProvenUnaffectedCompositePixels() {
        SparseTileJournal.open(File(folder.root,"patch.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint");val m=r.addLayer("mask")
            installRaster(r,a,0);installRaster(r,m,2)
            DiskVectorStrokeStore.create(File(folder.root,"patch.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val base=stroke("base","base",0xff335588,0)
                val remote=stroke("remote","remote",0xffaa1133,0).copy(renderedPoints=listOf(Vec2(50f,50f),Vec2(70f,70f)))
                v.append(listOf(base,remote))
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("base"),maskRasterId=m),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("remote"),clipping=true,blend=BlendModeType.MULTIPLY))
                val fast=CachedMixedViewport(r,v)
                val slow=CachedMixedViewport(r,v,reuseOverlap=false)
                fun equal():IntArray {
                    val actual=fast.render(layers,originX,originY,w,h)
                    val expected=slow.render(layers,originX,originY,w,h)
                    try { val result=pixels(actual);assertArrayEquals(pixels(expected),result);return result }
                    finally { actual.recycle();expected.recycle() }
                }
                val initial=equal()
                val local=stroke("local","remote",0xffcc5522,0).copy(
                    renderedPoints=listOf(Vec2(originX+92f,originY+80f),Vec2(originX+103f,originY+90f)),
                    style=base.style.copy(sizePx=6f))
                v.append(listOf(local))
                val edit=equal()
                assertTrue(fast.lastRenderedPixels in 1 until w*h/4)
                assertTrue(fast.lastReusedPixels>w*h*3/4)
                assertFalse(initial.contentEquals(edit))
                assertTrue(v.undo()); assertArrayEquals(initial,equal())
                assertTrue(fast.lastRenderedPixels in 1 until w*h/4)
                assertTrue(v.redo()); assertArrayEquals(edit,equal())
                // Far change is retained as a vector edit but affects no visible pixel.
                v.replace(remote.copy(renderedPoints=listOf(Vec2(800f,800f),Vec2(820f,820f))))
                assertArrayEquals(edit,equal());assertEquals(0,fast.lastRenderedPixels)
                assertEquals(w*h,fast.lastReusedPixels)
                // Expired dirty journal must fail closed to complete render.
                repeat(33) { i -> v.append(listOf(remote.copy(strokeId="far-$i",layerId="remote"))) }
                assertArrayEquals(edit,equal());assertEquals(w*h,fast.lastRenderedPixels)
            }
        }
    }

    @Test fun rasterTileAndMaskEditsUndoRedoAndCombinedVectorDirtyMatchCold() {
        SparseTileJournal.open(File(folder.root,"raster-dirty.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint");val m=r.addLayer("mask");val hidden=r.addLayer("hidden")
            val key=SparseTileJournal.Key(a,0,0);val mk=key.copy(layer=m)
            val red=IntArray(SparseTileJournal.PIXELS) { 0xffaa1122.toInt() }
            val blue=IntArray(SparseTileJournal.PIXELS) { 0xff2233aa.toInt() }
            r.commit(listOf(SparseTileJournal.Edit(key,red),SparseTileJournal.Edit(mk,red)))
            DiskVectorStrokeStore.create(File(folder.root,"raster-dirty.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a),maskRasterId=m),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v"),clipping=true),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(hidden),visible=false))
                val fast=CachedMixedViewport(r,v);val cold=CachedMixedViewport(r,v,reuseOverlap=false)
                fun equal():IntArray {
                    val a=fast.render(layers,0,0,512,512);val b=cold.render(layers,0,0,512,512)
                    return try { pixels(a).also { assertArrayEquals(pixels(b),it) } } finally { a.recycle();b.recycle() }
                }
                val initial=equal()
                r.commit(listOf(SparseTileJournal.Edit(key,blue)))
                val painted=equal();assertFalse(initial.contentEquals(painted))
                assertEquals(256*256,fast.lastRenderedPixels)
                assertTrue(r.undo());assertArrayEquals(initial,equal());assertEquals(256*256,fast.lastRenderedPixels)
                assertTrue(r.redo());assertArrayEquals(painted,equal());assertEquals(256*256,fast.lastRenderedPixels)
                r.commit(listOf(SparseTileJournal.Edit(mk,null)))
                assertFalse(painted.contentEquals(equal()));assertEquals(256*256,fast.lastRenderedPixels)
                assertTrue(r.undo());assertArrayEquals(painted,equal())
                r.commit(listOf(SparseTileJournal.Edit(key.copy(col=90,row=90),red),SparseTileJournal.Edit(key.copy(layer=hidden),red)))
                assertArrayEquals(painted,equal());assertEquals(0,fast.lastRenderedPixels)
                r.commit(listOf(SparseTileJournal.Edit(key,red)))
                v.append(listOf(stroke("near","v",0xffeedd33,0).copy(renderedPoints=listOf(Vec2(20f,20f),Vec2(40f,40f)))))
                equal();assertEquals(256*256,fast.lastRenderedPixels)
                val state=r.bytesOnDisk
                assertTrue(runCatching { r.commit(listOf(SparseTileJournal.Edit(key,blue),SparseTileJournal.Edit(key,red))) }.isFailure)
                assertEquals(state,r.bytesOnDisk)
                equal();assertEquals(0,fast.lastRenderedPixels)
                r.moveLayer(hidden,0);equal();assertEquals(512*512,fast.lastRenderedPixels)
                repeat(33) { r.commit(listOf(SparseTileJournal.Edit(key.copy(col=100,row=100),red))) }
                equal();assertEquals(512*512,fast.lastRenderedPixels)
            }
        }
    }
    @Test fun exactRasterDamageUsesCanonicalBytesAndUnknownFallback() {
        SparseTileJournal.open(File(folder.root,"pixel-damage.atj"),1024,1024,premultiplied=true,
            cacheBytes=SparseTileJournal.BYTES.toLong(),primeCommittedTile=false).use { r ->
            val a=r.addLayer("paint");val key=SparseTileJournal.Key(a,0,0)
            val original=IntArray(SparseTileJournal.PIXELS) { 0xff112233.toInt() }
            r.commit(listOf(SparseTileJournal.Edit(key,original)))
            // Cache known old tile with an actual read.
            r.readRegion(a,0,0,256,256,IntArray(SparseTileJournal.PIXELS))
            var boundary=r.bytesOnDisk
            val changed=original.copyOf()
            for(y in 11 until 15) for(x in 3 until 12) changed[y*256+x]=0xff662211.toInt()
            r.commit(listOf(SparseTileJournal.Edit(key,changed)))
            assertEquals(listOf(SparseTileJournal.TileDamage(key,3,11,12,15)),r.dirtyTilesSince(boundary))
            r.readRegion(a,0,0,256,256,IntArray(SparseTileJournal.PIXELS))
            boundary=r.bytesOnDisk
            r.commit(listOf(SparseTileJournal.Edit(key,changed)))
            assertEquals(emptyList<SparseTileJournal.TileDamage>(),r.dirtyTilesSince(boundary))
            // Cache miss cannot assume unchanged compressed data.
            boundary=r.bytesOnDisk
            r.commit(listOf(SparseTileJournal.Edit(key,changed)))
            assertEquals(listOf(SparseTileJournal.TileDamage(key)),r.dirtyTilesSince(boundary))
            boundary=r.bytesOnDisk
            assertTrue(r.undo());assertEquals(listOf(SparseTileJournal.TileDamage(key)),r.dirtyTilesSince(boundary))
            // Canonical alpha-zero data contributes no visible difference.
            val missing=key.copy(col=1)
            boundary=r.bytesOnDisk
            r.commit(listOf(SparseTileJournal.Edit(missing,IntArray(SparseTileJournal.PIXELS) { 0x00123456 })))
            assertEquals(emptyList<SparseTileJournal.TileDamage>(),r.dirtyTilesSince(boundary))
        }
    }
    @Test fun asynchronousMixedLatestOwnsDetachedMetadataAndInvalidatesBeforeEdit() {
        SparseTileJournal.open(File(folder.root,"async-mixed.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint")
            installRaster(r,a,0)
            DiskVectorStrokeStore.create(File(folder.root,"async-mixed.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val rows=List(100) { i -> stroke("async-$i","line",0xff223344,i%12) }
                v.append(rows)
                val layers=mutableListOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("line")))
                val frozen=layers.toList()
                val async=com.pashkite.artium.core.drawing.layer.AsyncMixedViewport(r,v)
                fun await(id:Long):IntArray {
                    val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(15)
                    var value=async.poll(id)
                    while(value==null && System.nanoTime()<deadline) { Thread.sleep(2);value=async.poll(id) }
                    if(value is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Failure) throw value.error
                    assertTrue(value is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success)
                    val b=(value as com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success<Bitmap>).value
                    return try { pixels(b) } finally { b.recycle() }
                }
                fun expected(x:Int,y:Int):IntArray {
                    val bm=MixedLargeViewport(r,v).render(frozen,x,y,w,h)
                    return try { pixels(bm) } finally { bm.recycle() }
                }
                try {
                    val first=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(layers,0,0,w,h))
                    val latest=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(layers,originX,originY,w,h))
                    layers.clear()
                    assertNull(async.poll(first))
                    assertArrayEquals(expected(originX,originY),await(latest))
                    assertNull(async.poll(latest))
                    val old=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(frozen,originX,originY,w,h))
                    async.invalidateBeforeEdit()
                    v.append(listOf(stroke("async-edit","line",0xffee1133,1)))
                    assertNull(async.poll(old))
                    val current=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(frozen,originX,originY,w,h))
                    assertArrayEquals(expected(originX,originY),await(current))
                    assertTrue(runCatching { async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(frozen,-1,0,w,h)) }.isFailure)
                } finally {
                    async.close()
                    assertTrue(async.awaitTermination(15,java.util.concurrent.TimeUnit.SECONDS))
                }
            }
        }
    }
    @Test fun tightVectorSourceCropsMatchFullForEveryBlendAndEdgePan() {
        SparseTileJournal.open(File(folder.root,"tight.atj"),40_000,40_000,premultiplied=true).use { r ->
            val a=r.addLayer("paint");val mask=r.addLayer("mask")
            installRaster(r,a,0);installRaster(r,mask,2)
            DiskVectorStrokeStore.create(File(folder.root,"tight.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val first=stroke("tight-a","v1",0x995577cc,0).copy(
                    renderedPoints=listOf(Vec2(originX+40f,originY+30f),Vec2(originX+75f,originY+55f)))
                val second=stroke("tight-b","v2",0xaaee5522,0).copy(
                    renderedPoints=listOf(Vec2(originX+53f,originY+42f),Vec2(originX+85f,originY+66f)))
                v.append(listOf(first,second))
                val full=MixedLargeViewport(r,v,tightVectorSources=false)
                val tight=MixedLargeViewport(r,v,tightMaskedSources=false,tightClippingSources=false)
                val aLayer=MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(a))
                val firstLayer=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1"),opacity=.66f)
                val secondLayer=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v2"),opacity=.43f)
                fun verify(layers:List<MixedLargeViewport.Layer>,x:Int=originX,y:Int=originY,background:Int=0):IntArray {
                    val a=full.render(layers,x,y,w,h,background);val b=tight.render(layers,x,y,w,h,background)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b)) } } finally { a.recycle();b.recycle() }
                }
                for(mode in BlendModeType.entries) {
                    verify(listOf(aLayer,firstLayer,secondLayer.copy(blend=mode)))
                    assertTrue(tight.lastVectorSourcePixels<full.lastVectorSourcePixels/4)
                    verify(listOf(aLayer,firstLayer,secondLayer.copy(blend=mode)),originX+3,originY+7,Color.WHITE)
                }
                val layers=listOf(aLayer,firstLayer,secondLayer)
                val original=verify(layers)
                v.remove(first.strokeId)
                assertFalse(original.contentEquals(verify(layers)))
                assertTrue(v.undo());assertArrayEquals(original,verify(layers))
                assertTrue(v.redo());verify(layers)
                // Baseline masked path and clipping retain full source/base semantics.
                verify(listOf(aLayer,secondLayer.copy(maskRasterId=mask)))
                assertEquals(w.toLong()*h,tight.lastVectorSourcePixels)
                verify(listOf(aLayer,secondLayer.copy(clipping=true)))
                assertEquals(w.toLong()*h,tight.lastVectorSourcePixels)
                // Partial edge document tile and empty crop.
                val edge=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("edge"))
                v.append(listOf(second.copy(strokeId="edge",layerId="edge",renderedPoints=
                    listOf(Vec2(39_998f,39_998f),Vec2(39_999f,39_999f)))))
                verify(listOf(edge),39_700,39_760)
                assertTrue(tight.lastVectorSourcePixels<w*h)
                val empty=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("empty"))
                verify(listOf(empty));assertEquals(0L,tight.lastVectorSourcePixels)
            }
        }
    }
    @Test fun provenCoverageCropsManyLayersAndInvalidatesTouchedBounds() {
        SparseTileJournal.open(File(folder.root,"coverage.atj"),40_000,40_000,premultiplied=true).use { r ->
            val base=r.addLayer("paint");installRaster(r,base,0)
            DiskVectorStrokeStore.create(File(folder.root,"coverage.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val a=stroke("coverage-a","v0",0xff112244,0).copy(
                    renderedPoints=listOf(Vec2(39_625f,39_720f),Vec2(39_630f,39_725f)))
                val b=a.copy(strokeId="coverage-b",renderedPoints=listOf(Vec2(39_890f,39_905f),Vec2(39_895f,39_910f)))
                val c=a.copy(strokeId="coverage-c",layerId="v1",
                    renderedPoints=listOf(Vec2(39_650f,39_750f),Vec2(39_655f,39_755f)))
                val remote=a.copy(strokeId="coverage-remote",layerId="v2",
                    renderedPoints=listOf(Vec2(39_300f,39_400f),Vec2(39_310f,39_410f)))
                v.append(listOf(a,b,c,remote))
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(base)))+
                    (0 until 160).map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$it")) }
                val full=MixedLargeViewport(r,v,coverageVectorSources=false)
                val fast=MixedLargeViewport(r,v,cacheVectorAdmission=true)
                fun verify(x:Int=originX,y:Int=originY):IntArray {
                    val a=full.render(layers,x,y,w,h);val b=fast.render(layers,x,y,w,h)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b)) } } finally { a.recycle();b.recycle() }
                }
                val result=v.layerAdmission((0 until 160).map { "v$it" }.toSet(),
                    DiskVectorStrokeStore.Box(39_000,39_000,40_384,40_384),withBounds=true)!!
                val bound=result.paintedBounds.getValue("v0")
                assertTrue(bound.left<=39_625 && bound.right>=39_895)
                assertTrue(bound.top<=39_720 && bound.bottom>=39_910)
                val before=verify()
                assertTrue(fast.lastVectorSourceViewPixels<full.lastVectorSourceViewPixels)
                verify(originX+3,originY+5)
                // New far endpoint must not use stale v1 coverage. The small
                // changed-set layer-first refresh removes its old proof.
                val moved=c.copy(renderedPoints=listOf(Vec2(39_875f,39_870f),Vec2(39_880f,39_875f)))
                v.replace(moved)
                assertFalse(before.contentEquals(verify()))
                assertTrue(v.undo());assertArrayEquals(before,verify())
                assertTrue(v.redo());verify()
                // Forced fresh scan recovers exact new proof for v1.
                val fresh=MixedLargeViewport(r,v)
                val b1=full.render(layers,originX,originY,w,h);val b2=fresh.render(layers,originX,originY,w,h)
                try { assertArrayEquals(pixels(b1),pixels(b2)) } finally { b1.recycle();b2.recycle() }
            }
        }
    }
    @Test fun mixedScratchReuseClearsPreviousSourceAndMatchesMaskedClippingFallback() {
        SparseTileJournal.open(File(folder.root,"scratch.atj"),40_000,40_000,premultiplied=true).use { r ->
            val raster=r.addLayer("paint");val mask=r.addLayer("mask")
            installRaster(r,raster,0);installRaster(r,mask,2)
            DiskVectorStrokeStore.create(File(folder.root,"scratch.avdb"),lineartOnly=true).use { v ->
                val rows=List(24) { i -> stroke("scratch-$i","v$i",0x994466bb,i).copy(
                    renderedPoints=listOf(Vec2(5100f+i,5100f+i),Vec2(5120f+i,5122f+i))) }
                v.append(rows)
                val layers=rows.map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(it.layerId)) }
                val base=MixedLargeViewport(r,v,shareVectorScratch=false)
                val fast=MixedLargeViewport(r,v,shareVectorScratch=true)
                fun verify(order:List<MixedLargeViewport.Layer>,x:Int,y:Int) {
                    val a=base.render(order,x,y,512,512);val b=fast.render(order,x,y,512,512)
                    try { assertArrayEquals(pixels(a),pixels(b)) } finally { a.recycle();b.recycle() }
                }
                verify(layers,4864,4864)
                assertTrue(base.lastVectorScratchAllocations>=24)
                assertTrue(fast.lastVectorScratchAllocations<base.lastVectorScratchAllocations)
                verify(layers.reversed(),4867,4869)
                // Actual mask/clipping path near the document edge with differing shapes.
                v.append(listOf(stroke("edge-a","edgeA",0xffaa3311,0),stroke("edge-b","edgeB",0xff1133aa,9)))
                val full=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(raster),maskRasterId=mask),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("edgeA"),clipping=true),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("edgeB"),maskRasterId=mask))
                verify(full,39_488,39_488)
                var checks=0
                assertTrue(runCatching { fast.render(layers,4864,4864,512,512) { ++checks<8 } }
                    .exceptionOrNull() is java.util.concurrent.CancellationException)
                verify(layers,4864,4864)
            }
        }
    }

    @Test fun tightMaskedVectorMatchesFullForBlendOpacityPanAndEdits() {
        SparseTileJournal.open(File(folder.root,"maskcrop.atj"),40_000,40_000,premultiplied=true).use { r ->
            val paint=r.addLayer("paint");val mask=r.addLayer("mask");val empty=r.addLayer("empty mask")
            installRaster(r,paint,0);installRaster(r,mask,2)
            DiskVectorStrokeStore.create(File(folder.root,"maskcrop.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val row=stroke("masked","v1",0xaa885533,0).copy(
                    renderedPoints=listOf(Vec2(originX+40f,originY+30f),Vec2(originX+75f,originY+55f)))
                v.append(listOf(row))
                val base=MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(paint))
                val ink=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1"),opacity=.67f,maskRasterId=mask)
                val full=MixedLargeViewport(r,v,tightMaskedSources=false,tightClippingSources=false)
                val fast=MixedLargeViewport(r,v,tightClippingSources=false)
                fun verify(order:List<MixedLargeViewport.Layer>,x:Int=originX,y:Int=originY,bg:Int=0):IntArray {
                    val a=full.render(order,x,y,w,h,bg);val b=fast.render(order,x,y,w,h,bg)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b)) } } finally { a.recycle();b.recycle() }
                }
                for(mode in BlendModeType.entries) {
                    verify(listOf(base,ink.copy(blend=mode)))
                    assertTrue(fast.lastMaskReadPixels<full.lastMaskReadPixels/4)
                    verify(listOf(ink.copy(blend=mode,opacity=.24f)),originX+3,originY+7,Color.WHITE)
                }
                val order=listOf(base,ink)
                val original=verify(order)
                assertFalse(original.contentEquals(verify(listOf(base))))
                verify(listOf(base,ink.copy(maskRasterId=empty)))
                assertEquals(0L,fast.lastMaskReadPixels)
                verify(listOf(base,ink.copy(clipping=true)))
                assertEquals(full.lastMaskReadPixels,fast.lastMaskReadPixels)
                v.remove(row.strokeId)
                assertFalse(original.contentEquals(verify(order)))
                assertTrue(v.undo());assertArrayEquals(original,verify(order))
                assertTrue(v.redo());verify(order)
                // Crop at document edge, including an unallocated mask region.
                v.append(listOf(row.copy(strokeId="edge",renderedPoints=listOf(Vec2(39998f,39998f),Vec2(39999f,39999f)))))
                verify(order,39700,39760)
            }
        }
    }

    @Test fun tightClipBaseWithOffsetMatchesFullRasterVectorMasksAndOrphans() {
        SparseTileJournal.open(File(folder.root,"clipcrop.atj"),40_000,40_000,premultiplied=true).use { r ->
            val paint=r.addLayer("paint");val mask=r.addLayer("mask");val empty=r.addLayer("empty")
            installRaster(r,paint,0);installRaster(r,mask,2)
            DiskVectorStrokeStore.create(File(folder.root,"clipcrop.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val a=stroke("clip-a","v1",0x995544bb,0).copy(
                    renderedPoints=listOf(Vec2(originX+40f,originY+30f),Vec2(originX+75f,originY+55f)))
                val b=a.copy(strokeId="clip-b",layerId="v2",renderedPoints=listOf(Vec2(originX+55f,originY+32f),Vec2(originX+110f,originY+70f)))
                v.append(listOf(a,b))
                val base=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1"),opacity=.0f,maskRasterId=mask)
                val ink=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v2"),opacity=.67f,maskRasterId=mask,clipping=true)
                val raster=MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(paint),opacity=.35f,maskRasterId=mask,clipping=true)
                val full=MixedLargeViewport(r,v,tightClippingSources=false)
                val fast=MixedLargeViewport(r,v)
                fun verify(order:List<MixedLargeViewport.Layer>,x:Int=originX,y:Int=originY,bg:Int=0):IntArray {
                    val a=full.render(order,x,y,w,h,bg);val b=fast.render(order,x,y,w,h,bg)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b)) } } finally { a.recycle();b.recycle() }
                }
                for(mode in BlendModeType.entries) {
                    verify(listOf(base,ink.copy(blend=mode),raster.copy(blend=mode)))
                    assertTrue(fast.lastVectorSourcePixels<full.lastVectorSourcePixels/4)
                    assertTrue(fast.lastMaskReadPixels<full.lastMaskReadPixels/4)
                    verify(listOf(base.copy(opacity=.8f),ink.copy(blend=mode),raster),originX+3,originY+7,Color.WHITE)
                    verify(listOf(raster.copy(clipping=false),ink.copy(blend=mode)))
                }
                val order=listOf(base,ink,raster)
                val original=verify(order)
                assertTrue(original.any { it!=0 })
                verify(listOf(base.copy(clipping=true),ink,raster)) // orphan clipping becomes base
                verify(listOf(base.copy(maskRasterId=empty),ink,raster))
                verify(listOf(base.copy(visible=false),ink,raster))
                verify(listOf(base.copy(source=MixedLargeViewport.Source.Vector("absent")),ink,raster))
                v.remove(a.strokeId);assertFalse(original.contentEquals(verify(order)))
                assertTrue(v.undo());assertArrayEquals(original,verify(order))
                assertTrue(v.redo());verify(order)
                v.append(listOf(a.copy(strokeId="edge",renderedPoints=listOf(Vec2(39998f,39998f),Vec2(39999f,39999f)))))
                verify(order,39700,39760)
            }
        }
    }

    @Test fun exactDisjointFramesReuseWithinByteBudgetAndNeverAcrossEdits() {
        SparseTileJournal.open(File(folder.root,"frames.atj"),40_000,40_000,premultiplied=true).use { r ->
            val raster=r.addLayer("paint");val mask=r.addLayer("mask")
            installRaster(r,raster,0);installRaster(r,mask,2)
            DiskVectorStrokeStore.create(File(folder.root,"frames.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val row=stroke("frame","v1",0xff443388,0)
                v.append(listOf(row))
                var layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(raster)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1"),maskRasterId=mask,clipping=true))
                val full=CachedMixedViewport(r,v,rememberDisjointFrames=false)
                val fast=CachedMixedViewport(r,v,reuseUnaffectedFrames=false)
                val coords=listOf(0 to 0,4096 to 4096,8192 to 8192,39488 to 39488)
                fun verify(i:Int,bg:Int=0):IntArray {
                    val (x,y)=coords[i]
                    val a=full.render(layers,x,y,512,512,bg);val b=fast.render(layers,x,y,512,512,bg)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b));assertTrue(fast.retainedFrameBytes<=4L*1024*1024) } }
                    finally { a.recycle();b.recycle() }
                }
                repeat(4) { verify(it);assertFalse(fast.lastExactFrameHit) }
                assertEquals(4,fast.retainedFrameCount)
                repeat(8) { verify(it%4);assertTrue(fast.lastExactFrameHit);assertEquals(0,fast.lastRenderedPixels) }
                v.replace(row.copy(style=row.style.copy(colorArgb=0xffcc9933)))
                verify(3);assertFalse(fast.lastExactFrameHit);assertEquals(1,fast.retainedFrameCount)
                verify(0);assertFalse(fast.lastExactFrameHit)
                verify(3);assertTrue(fast.lastExactFrameHit)
                assertTrue(v.undo());verify(0);assertFalse(fast.lastExactFrameHit)
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(raster,0,0),IntArray(SparseTileJournal.PIXELS) {0xff778899.toInt()})))
                verify(0);assertFalse(fast.lastExactFrameHit)
                layers=layers.reversed();verify(3);assertFalse(fast.lastExactFrameHit)
                verify(3,Color.WHITE);assertFalse(fast.lastExactFrameHit)
                var checks=0
                assertTrue(runCatching { fast.render(layers,coords[3].first,coords[3].second,512,512,Color.WHITE) { ++checks<2 } }
                    .exceptionOrNull() is CancellationException)
                verify(3,Color.WHITE);assertTrue(fast.lastExactFrameHit)
                // A fifth full frame evicts least recent, and a 1M px frame
                // consumes the entire byte budget without retaining other data.
                fast.render(layers,0,0,1024,1024,Color.WHITE).recycle()
                assertEquals(1,fast.retainedFrameCount);assertEquals(4L*1024*1024,fast.retainedFrameBytes)
            }
        }
    }

    @Test fun disjointFramesRebindOnlyWithCompleteUnchangedRegionProof() {
        SparseTileJournal.open(File(folder.root,"rebind.atj"),40_000,40_000,premultiplied=true).use { r ->
            val raster=r.addLayer("paint");val mask=r.addLayer("mask")
            val tile=IntArray(SparseTileJournal.PIXELS) { 0xffaa8855.toInt() }
            val key=SparseTileJournal.Key(raster,0,0)
            r.commit(listOf(SparseTileJournal.Edit(key,tile)))
            DiskVectorStrokeStore.create(File(folder.root,"rebind.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                val row=stroke("rebind","v1",0xff443388,0).copy(renderedPoints=listOf(Vec2(80f,100f),Vec2(90f,110f)))
                v.append(listOf(row))
                var layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(raster)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v1")))
                val cold=CachedMixedViewport(r,v,reuseOverlap=false)
                val fast=CachedMixedViewport(r,v)
                val coords=listOf(0,4096,8192,16384)
                fun verify(i:Int):IntArray {
                    val x=coords[i]
                    val a=cold.render(layers,x,x,512,512);val b=fast.render(layers,x,x,512,512)
                    return try { pixels(a).also { assertArrayEquals(it,pixels(b));assertTrue(fast.retainedFrameBytes<=4L*1024*1024) } }
                    finally { a.recycle();b.recycle() }
                }
                val original=verify(0);for(i in 1..3) verify(i)
                v.replace(row.copy(style=row.style.copy(colorArgb=0xffcc9933)))
                verify(1);assertEquals(0,fast.lastRenderedPixels);assertEquals(4,fast.retainedFrameCount)
                assertEquals(1,fast.lastProofComputations)
                verify(2);assertTrue(fast.lastExactFrameHit)
                assertFalse(original.contentEquals(verify(0)));assertTrue(fast.lastRenderedPixels in 1 until 512*512/4)
                assertTrue(v.undo());verify(3);assertEquals(0,fast.lastRenderedPixels)
                assertArrayEquals(original,verify(0));assertTrue(fast.lastRenderedPixels>0)
                // Raster edit unrelated to cached remote frames.
                r.commit(listOf(SparseTileJournal.Edit(key,IntArray(SparseTileJournal.PIXELS) {0xff112233.toInt()})))
                verify(2);assertEquals(0,fast.lastRenderedPixels)
                assertFalse(original.contentEquals(verify(0)))
                assertTrue(r.undo());verify(1);assertEquals(0,fast.lastRenderedPixels)
                assertArrayEquals(original,verify(0))
                // A change to mask assignment/metadata is never a selective proof.
                layers=listOf(layers[0].copy(maskRasterId=mask),layers[1])
                verify(1);assertEquals(512*512,fast.lastRenderedPixels);assertEquals(1,fast.retainedFrameCount)
            }
        }
    }

    @Test fun boundStoreIdentitiesRejectWrongMissingAndCorruptFilesWithoutReset() {
        val rasterFile=File(folder.root,"bound.atj");val vectorFile=File(folder.root,"bound.avdb")
        val rId=java.util.UUID.randomUUID();val vId=java.util.UUID.randomUUID()
        val wrong=java.util.UUID.randomUUID()
        val rasterPixels=IntArray(SparseTileJournal.PIXELS){0xff665544.toInt()}
        var layer=0L
        SparseTileJournal.open(rasterFile,40_000,40_000,premultiplied=true,boundIdentity=rId,createBound=true).use { r ->
            layer=r.addLayer("paint")
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layer,0,0),rasterPixels)))
            assertTrue(runCatching { r.checkpoint(File(folder.root,"unsafe.atj")) }.isFailure)
            assertEquals(rId,r.boundIdentity)
        }
        val row=stroke("bind","v1",0xff443388,0)
        var before:IntArray=IntArray(0)
        DiskVectorStrokeStore.create(vectorFile,lineartOnly=true,historyEnabled=true,boundIdentity=vId).use { v ->
            v.append(listOf(row))
            val b=DiskVectorViewport(v).render("v1",originX,originY,w,h,40_000,40_000)
            try { before=pixels(b) } finally { b.recycle() }
            assertEquals(vId,v.boundIdentity)
        }
        val rawRaster=rasterFile.readBytes();val rawVector=vectorFile.readBytes()
        SparseTileJournal.inspectBoundHeader(rasterFile).let {
            assertEquals(40_000,it.width);assertEquals(40_000,it.height);assertEquals(rId,it.identity)
        }
        assertEquals(vId,DiskVectorStrokeStore.inspectBoundIdentity(vectorFile))
        assertArrayEquals(rawVector,vectorFile.readBytes())
        assertTrue(runCatching { SparseTileJournal.open(rasterFile,40_000,40_000,premultiplied=true,boundIdentity=wrong).close() }.isFailure)
        assertTrue(runCatching { SparseTileJournal.open(rasterFile,40_000,40_000,premultiplied=true).close() }.isFailure)
        assertTrue(runCatching { SparseTileJournal.open(rasterFile,40_000,40_000,premultiplied=true,boundIdentity=rId,createBound=true).close() }.isFailure)
        assertArrayEquals(rawRaster,rasterFile.readBytes())
        assertTrue(runCatching { DiskVectorStrokeStore.open(vectorFile,lineartOnly=true,historyEnabled=true,boundIdentity=wrong).close() }.isFailure)
        assertArrayEquals(rawVector,vectorFile.readBytes())
        assertTrue(runCatching { DiskVectorStrokeStore.open(vectorFile,lineartOnly=true,historyEnabled=true).close() }.isFailure)
        assertArrayEquals(rawVector,vectorFile.readBytes())
        val missing=File(folder.root,"missing.atj")
        assertTrue(runCatching { SparseTileJournal.open(missing,40_000,40_000,premultiplied=true,boundIdentity=rId).close() }.isFailure)
        assertFalse(missing.exists())
        val empty=File(folder.root,"empty.atj").apply{createNewFile()}
        assertTrue(runCatching { SparseTileJournal.open(empty,40_000,40_000,premultiplied=true,boundIdentity=rId).close() }.isFailure)
        assertEquals(0L,empty.length())
        val corrupt=File(folder.root,"corrupt.atj")
        val damaged=rawRaster.copyOf().apply { this[25]=(this[25].toInt() xor 1).toByte() }
        corrupt.writeBytes(damaged)
        assertTrue(runCatching { SparseTileJournal.inspectBoundHeader(corrupt) }.isFailure)
        assertTrue(runCatching { SparseTileJournal.open(corrupt,40_000,40_000,premultiplied=true,boundIdentity=rId).close() }.isFailure)
        assertArrayEquals(damaged,corrupt.readBytes())
        SparseTileJournal.open(rasterFile,40_000,40_000,premultiplied=true,boundIdentity=rId).use { r ->
            val actual=IntArray(256*256)
            r.readRegion(layer,0,0,256,256,actual);assertArrayEquals(rasterPixels,actual)
            DiskVectorStrokeStore.open(vectorFile,lineartOnly=true,historyEnabled=true,boundIdentity=vId).use { v ->
                val b=DiskVectorViewport(v).render("v1",originX,originY,w,h,40_000,40_000)
                try { assertArrayEquals(before,pixels(b)) } finally { b.recycle() }
                assertTrue(runCatching { MixedLargeViewport(r,v) }.isFailure)
            }
        }
    }

    @Test fun boundDocumentPreflightsBothStoresBeforeAnyRecoveryAndRestoresExactPixels() {
        val a=File(folder.root,"a.mixlab");val b=File(folder.root,"b.mixlab")
        var expected=IntArray(0)
        val row=stroke("paired","lineart",0xff5544bb,0).copy(renderedPoints=listOf(Vec2(90f,110f),Vec2(150f,170f)))
        BoundMixedDocument.create(a,40_000,40_000).use { doc ->
            val layout=doc.snapshot()
            val paint=checkNotNull(layout.entries[0].rasterId)
            val operation=java.util.UUID.randomUUID()
            doc.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paint,0,0),
                IntArray(SparseTileJournal.PIXELS){0xffaabbcc.toInt()})),operation)
            assertEquals(SparseTileJournal.CommitReceipt(2,operation),doc.rasterCommitReceipt())
            doc.appendVector(listOf(row))
            doc.replaceLayout(layout.revision,layout.entries.map { if(it.vectorId!=null) it.copy(opacity=.7f) else it })
            val bitmap=doc.render(0,0,512,512)
            try { expected=pixels(bitmap) } finally { bitmap.recycle() }
            assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
        }
        BoundMixedDocument.create(b,40_000,40_000).close()
        val raster=File(a,"paint.atj");val vector=File(a,"ink.avdb");val binding=File(a,"binding.amb")
        val originalRaster=raster.readBytes();val originalVector=vector.readBytes();val originalBinding=binding.readBytes()
        assertTrue(runCatching { BoundMixedDocument.create(a,40_000,40_000).close() }.isFailure)
        assertArrayEquals(originalBinding,binding.readBytes())
        // Same dims, valid foreign UUID, and torn raster suffix: reject pair
        // before recovering even the otherwise valid raster.
        vector.writeBytes(File(b,"ink.avdb").readBytes())
        raster.appendBytes(byteArrayOf(1,2,3))
        val wrongVector=vector.readBytes();val torn=raster.readBytes()
        assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
        assertArrayEquals(torn,raster.readBytes());assertArrayEquals(wrongVector,vector.readBytes())
        vector.writeBytes(originalVector)
        val badBinding=originalBinding.copyOf().apply { this[9]=(this[9].toInt() xor 1).toByte() }
        binding.writeBytes(badBinding)
        assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
        assertArrayEquals(torn,raster.readBytes());assertArrayEquals(badBinding,binding.readBytes())
        binding.writeBytes(originalBinding)
        BoundMixedDocument.open(a).use { doc ->
            val actual=doc.render(0,0,512,512)
            try { assertArrayEquals(expected,pixels(actual)) } finally { actual.recycle() }
            assertEquals(1L,doc.snapshot().revision)
            assertEquals(2L,doc.rasterCommitReceipt()!!.sequence)
            assertEquals(1L,doc.vectorCommitReceipt()!!.sequence)
            assertTrue(runCatching { doc.appendVector(listOf(row.copy(strokeId="wrong",layerId="unbound"))) }.isFailure)
        }
        assertArrayEquals(originalRaster,raster.readBytes())
        val incomplete=File(folder.root,"incomplete.mixlab").apply { mkdir() }
        assertTrue(runCatching { BoundMixedDocument.open(incomplete).close() }.isFailure)
        assertTrue(runCatching { BoundMixedDocument.create(incomplete,40_000,40_000).close() }.isFailure)
        assertEquals(0,incomplete.listFiles()!!.size)
    }

    @Test fun coldMixedBatchMatchesCanonicalOrderAndFallsBackOnBudgetOrCancellation() {
        val rp=File(folder.root,"cold-batch.atj");val vp=File(folder.root,"cold-batch.avdb")
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { r ->
            val raster=r.addLayer("paint")
            installRaster(r,raster,0)
            DiskVectorStrokeStore.create(vp,lineartOnly=true,historyEnabled=true).use { v ->
                val rows=(0 until 256).flatMap { n ->
                    listOf(stroke("first-$n","batch$n",0xff7744aa,0),stroke("second-$n","batch$n",0x99224466,12))
                }
                // Per-layer temporal ordering interleaves across the global sequence.
                v.append(rows.filterIndexed { i,_ -> i%2==0 })
                v.append(rows.filterIndexed { i,_ -> i%2==1 })
                val ids=(0 until 256).map { "batch$it" }.toSet()
                val box=DiskVectorStrokeStore.Box(originX-384,originY-384,originX+w+384,originY+h+384)
                assertNull(v.readMixedColdUnion(ids,box,1){true})
                val fetched=checkNotNull(v.readMixedColdUnion(ids,box,4*1024*1024){true})
                assertEquals(ids,fetched.keys)
                assertTrue(fetched.values.all { it.records[0].strokeId.startsWith("first") && it.records[1].strokeId.startsWith("second") })
                assertTrue(runCatching { v.readMixedColdUnion(ids,box,4*1024*1024){false} }.exceptionOrNull() is CancellationException)
                val layers=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(raster)))+
                    ids.mapIndexed { index,id -> MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(id),
                        opacity=if(index%2==0) .7f else 1f,blend=if(index%3==0) BlendModeType.MULTIPLY else BlendModeType.NORMAL,
                        clipping=index%5==0) }
                val old=MixedLargeViewport(r,v,mixedColdBatch=false)
                val fast=MixedLargeViewport(r,v,mixedColdBatch=true)
                fun render(renderer:MixedLargeViewport):IntArray {
                    val b=renderer.render(layers,originX,originY,w,h)
                    return try { pixels(b) } finally { b.recycle() }
                }
                assertArrayEquals(render(old),render(fast))
                assertEquals(512,fast.lastMixedPrefetchedRecords)
                assertArrayEquals(render(old),render(fast))
                assertEquals(0,fast.lastMixedPrefetchedRecords)
                // Request cancelled before any result can publish; next render is exact.
                val cancelled=MixedLargeViewport(r,v,mixedColdBatch=true)
                var checks=0
                assertTrue(runCatching { cancelled.render(layers,originX,originY,w,h,isCurrent={++checks<100}) }.exceptionOrNull() is CancellationException)
                assertArrayEquals(render(old),render(cancelled))
            }
        }
    }


    @Test fun coordinatedBoundDocumentResolvesCrashBeforeAndAfterIndependentStoreCommit() {
        val a=File(folder.root,"coordinated.mixlab")
        lateinit var initial:MixedActionIntentLog.State
        BoundMixedDocument.create(a,40_000,40_000).use { d ->
            val r=d.rasterCommitReceipt()!!;val v=d.vectorCommitReceipt()!!
            initial=MixedActionIntentLog.State(MixedActionIntentLog.Receipt(r.sequence,r.nonce),
                MixedActionIntentLog.Receipt(v.sequence,v.nonce))
        }
        val b=java.nio.ByteBuffer.wrap(File(a,"binding.amb").readBytes())
        assertEquals(0x414d4233,b.int)
        fun uuid()=java.util.UUID(b.long,b.long)
        val id=MixedActionIntentLog.Identity(uuid(),uuid(),uuid())
        val path=File(a,"actions.amj")
        val row=stroke("crash-committed","lineart",0xff5544bb,0).copy(
            renderedPoints=listOf(Vec2(90f,110f),Vec2(150f,170f)))
        // Intent persisted, selected store not changed: open resolves as not committed.
        MixedActionIntentLog.open(path,id,initial).use { it.begin(initial,MixedActionIntentLog.Target.RASTER) }
        BoundMixedDocument.open(a).use { d ->
            assertEquals(initial.raster.sequence,d.rasterCommitReceipt()!!.sequence)
            assertEquals(initial.vector.sequence,d.vectorCommitReceipt()!!.sequence)
        }
        // Intent persisted, vector store commits, process exits before coordinator finish.
        val op=java.util.UUID.randomUUID()
        MixedActionIntentLog.open(path,id,initial).use { it.begin(initial,MixedActionIntentLog.Target.VECTOR,op) }
        DiskVectorStrokeStore.open(File(a,"ink.avdb"),lineartOnly=true,historyEnabled=true,boundIdentity=id.vector).use { v ->
            v.append(listOf(row),op)
        }
        var expected=IntArray(0)
        val paintOp=java.util.UUID.randomUUID()
        BoundMixedDocument.open(a).use { d ->
            assertEquals(DiskVectorStrokeStore.CommitReceipt(1,op),d.vectorCommitReceipt())
            assertTrue(runCatching { d.appendVector(listOf(row)) }.isFailure)
            assertEquals(DiskVectorStrokeStore.CommitReceipt(1,op),d.vectorCommitReceipt())
            d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),
                IntArray(SparseTileJournal.PIXELS){0xffaabbcc.toInt()})),paintOp)
            assertEquals(SparseTileJournal.CommitReceipt(2,paintOp),d.rasterCommitReceipt())
            val frame=d.render(0,0,512,512);try { expected=pixels(frame) } finally { frame.recycle() }
        }
        // Corrupt a complete action frame: reject before touching the otherwise
        // recoverable raster torn suffix, not silently reset the action log.
        val actionBytes=path.readBytes();val raster=File(a,"paint.atj");val originalRaster=raster.readBytes()
        raster.appendBytes(byteArrayOf(1,2,3))
        val tornRaster=raster.readBytes()
        val bad=actionBytes.copyOf().apply { this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte() }
        path.writeBytes(bad)
        assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
        assertArrayEquals(tornRaster,raster.readBytes());assertArrayEquals(bad,path.readBytes())
        path.writeBytes(actionBytes)
        BoundMixedDocument.open(a).use { d ->
            assertEquals(SparseTileJournal.CommitReceipt(2,paintOp),d.rasterCommitReceipt())
            assertEquals(DiskVectorStrokeStore.CommitReceipt(1,op),d.vectorCommitReceipt())
            val frame=d.render(0,0,512,512);try { assertArrayEquals(expected,pixels(frame)) } finally { frame.recycle() }
        }
        assertArrayEquals(originalRaster,raster.readBytes())
        // A writer bypassing the intent log cannot silently continue a bound session.
        DiskVectorStrokeStore.open(File(a,"ink.avdb"),lineartOnly=true,historyEnabled=true,boundIdentity=id.vector).use { v ->
            v.append(listOf(row.copy(strokeId="uncoordinated")))
        }
        assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
        assertArrayEquals(actionBytes,path.readBytes())
    }

    @Test fun legacyAmb2RemainsEditableWithoutCreatingIntentLog() {
        val a=File(folder.root,"legacy-amb2.mixlab")
        BoundMixedDocument.create(a,40_000,40_000,coordinated=false).use { d ->
            d.appendVector(listOf(stroke("legacy","lineart",0xff5544bb,0)))
            assertEquals(1L,d.vectorCommitReceipt()!!.sequence)
        }
        assertFalse(File(a,"actions.amj").exists())
        BoundMixedDocument.open(a).use { d ->
            d.appendVector(listOf(stroke("legacy2","lineart",0xff5544bb,0)))
            assertEquals(2L,d.vectorCommitReceipt()!!.sequence)
        }
        assertFalse(File(a,"actions.amj").exists())
    }

    @Test fun orderedAmb4SingleStoreCommitsMatchAmb3AndRefuseDivergedPairBeforeTailRepair() {
        val legacy=File(folder.root,"amb3-baseline.mixlab")
        val ordered=File(folder.root,"amb4-ordered.mixlab")
        val rasterPath=File(ordered,"paint.atj")
        val vectorPath=File(ordered,"ink.avdb")
        val row=stroke("ordered-vector","lineart",0xff5544bb,0)
        val edit=SparseTileJournal.Edit(SparseTileJournal.Key(0,155,155),
            IntArray(SparseTileJournal.PIXELS){0xff778899.toInt()})
        lateinit var stale:ByteArray
        lateinit var expected:IntArray
        BoundMixedDocument.create(legacy,40000,40000).use { a ->
            BoundMixedDocument.create(ordered,40000,40000,ordered=true).use { b ->
                assertEquals(0L,b.orderedOrdinal())
                assertFalse(File(ordered,"actions.amj").exists())
                assertTrue(File(legacy,"actions.amj").isFile)
                val rasterOp=java.util.UUID.randomUUID()
                a.commitRaster(listOf(edit),rasterOp);b.commitRaster(listOf(edit),rasterOp)
                assertEquals(1L,b.orderedOrdinal());stale=rasterPath.readBytes()
                val second=edit.copy(argb=IntArray(SparseTileJournal.PIXELS){0xff123456.toInt()})
                a.commitRaster(listOf(second));b.commitRaster(listOf(second))
                val vectorOp=java.util.UUID.randomUUID()
                a.appendVector(listOf(row),vectorOp);b.appendVector(listOf(row),vectorOp)
                assertEquals(3L,b.orderedOrdinal())
                assertTrue(runCatching { b.appendVector(listOf(row)) }.isFailure)
                assertTrue(runCatching { b.commitRaster(listOf(edit,edit)) }.isFailure)
                assertEquals(3L,b.orderedOrdinal())
                b.commitRaster(emptyList());assertEquals(3L,b.orderedOrdinal())
                assertTrue(runCatching { b.replaceLayout(b.snapshot().revision,b.snapshot().entries) }.isFailure)
                val ap=a.render(originX,originY,w,h);val bp=b.render(originX,originY,w,h)
                try { expected=pixels(ap);assertArrayEquals(expected,pixels(bp)) }
                finally { ap.recycle();bp.recycle() }
            }
        }
        val stable=rasterPath.readBytes()
        // Stale raster doesn't contain the receipt observed by the latest ink action.
        rasterPath.writeBytes(stale);rasterPath.appendBytes(byteArrayOf(1,2,3))
        val tornStale=rasterPath.readBytes();val vectorBytes=vectorPath.readBytes()
        assertTrue(runCatching { BoundMixedDocument.open(ordered).close() }.isFailure)
        assertArrayEquals(tornStale,rasterPath.readBytes());assertArrayEquals(vectorBytes,vectorPath.readBytes())
        rasterPath.writeBytes(stable);rasterPath.appendBytes(byteArrayOf(1,2,3))
        BoundMixedDocument.open(ordered).use { b ->
            assertEquals(3L,b.orderedOrdinal())
            val bp=b.render(originX,originY,w,h);try { assertArrayEquals(expected,pixels(bp)) } finally { bp.recycle() }
        }
        assertArrayEquals(stable,rasterPath.readBytes())
        // Unexpected intent log must not be overwritten or interpreted as AMB3.
        File(ordered,"actions.amj").writeBytes(byteArrayOf(1,2,3))
        assertTrue(runCatching { BoundMixedDocument.open(ordered).close() }.isFailure)
        assertArrayEquals(byteArrayOf(1,2,3),File(ordered,"actions.amj").readBytes())
        assertArrayEquals(stable,rasterPath.readBytes())
    }

    @Test fun boundMixedOptInParallelColdVectorReopenMatchesSequentialComposite() {
        val path=File(folder.root,"parallel.mixlab")
        val rows=List(320) { i->
            val x=15f+(i%20)*25;val y=15f+(i/20)*27
            val pts=listOf(Vec2(x,y),Vec2(x+42,y+36),Vec2(x+67,y+45))
            StrokeRecord("pair-$i","lineart",pts.mapIndexed { j,p ->
                RawStylusPoint(p.x,p.y,j*8L,.7f,.3f,.4f,StylusToolType.STYLUS)
            },pts,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0x80334455,sizePx=7f),
                isVector=true,createdAtMs=i.toLong())
        }
        var expected=IntArray(0)
        BoundMixedDocument.create(path,40_000,40_000,ordered=true).use { d ->
            d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xffaa9988.toInt()})))
            d.appendVector(rows)
            val b=d.render(0,0,512,512)
            try {expected=pixels(b)} finally {b.recycle()}
        }
        BoundMixedDocument.open(path,parallelVectorColdTiles=true).use { d->
            val b=d.render(0,0,512,512)
            try {assertArrayEquals(expected,pixels(b))} finally {b.recycle()}
        }
    }

    @Test fun boundMixedDerivedVectorSnapshotIsOptInAndReopensExactComposite() {
        val path=File(folder.root,"snapshot-mixed.mixlab")
        lateinit var expected:IntArray
        BoundMixedDocument.create(path,40_000,40_000,ordered=true,persistVectorTiles=true).use { d->
            d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xff998877.toInt()})))
            val row=stroke("cached-line","lineart",0xff334455,0)
            d.appendVector(listOf(row))
            val b=d.render(originX,originY,w,h);try { expected=pixels(b) } finally { b.recycle() }
        }
        assertTrue(File(path,"vector.vtc").isFile)
        BoundMixedDocument.open(path,persistVectorTiles=true).use { d->
            val b=d.render(originX,originY,w,h);try {assertArrayEquals(expected,pixels(b))} finally { b.recycle() }
        }
    }
    @Test fun compactAmb5OrderedMixedPairMatchesAmb4AndRejectsModeMismatchBeforeWrite() {
        val legacy=File(folder.root,"amb4-reference.mixlab");val compact=File(folder.root,"amb5-compact.mixlab")
        val raster=File(compact,"paint.atj");val vector=File(compact,"ink.avdb");val binding=File(compact,"binding.amb")
        val row=stroke("compact-ordered-ink","lineart",0xff5544bb,0)
        val edit=SparseTileJournal.Edit(SparseTileJournal.Key(0,155,155),IntArray(SparseTileJournal.PIXELS){0xff778899.toInt()})
        lateinit var expected:IntArray
        BoundMixedDocument.create(legacy,40000,40000,ordered=true).use {a->
          BoundMixedDocument.create(compact,40000,40000,ordered=true,compactVectorPayload=true,persistVectorTiles=true).use {b->
            a.commitRaster(listOf(edit));b.commitRaster(listOf(edit))
            a.appendVector(listOf(row));b.appendVector(listOf(row));assertEquals(2L,b.orderedOrdinal())
            assertTrue(runCatching{b.appendVector(listOf(row))}.isFailure);assertEquals(2L,b.orderedOrdinal())
            val af=a.render(originX,originY,w,h);val bf=b.render(originX,originY,w,h)
            try{expected=pixels(af);assertArrayEquals(expected,pixels(bf))}finally{af.recycle();bf.recycle()}
          }
        }
        val stableBinding=binding.readBytes()
        assertEquals(0x414d4235,java.nio.ByteBuffer.wrap(stableBinding).int)
        assertEquals(0x414d4234,java.nio.ByteBuffer.wrap(File(legacy,"binding.amb").readBytes()).int)
        val bad=stableBinding.clone()
        java.nio.ByteBuffer.wrap(bad).putInt(0x414d4234)
        java.nio.ByteBuffer.wrap(bad).putInt(bad.size-4,java.util.zip.CRC32().apply{update(bad,0,bad.size-4)}.value.toInt())
        val rasterBefore=raster.readBytes();val vectorBefore=vector.readBytes()
        binding.writeBytes(bad)
        assertTrue(runCatching{BoundMixedDocument.open(compact).close()}.isFailure)
        assertArrayEquals(rasterBefore,raster.readBytes());assertArrayEquals(vectorBefore,vector.readBytes())
        assertArrayEquals(bad,binding.readBytes())
        binding.writeBytes(stableBinding)
        BoundMixedDocument.open(compact,persistVectorTiles=true).use {b->
            assertEquals(2L,b.orderedOrdinal());val frame=b.render(originX,originY,w,h)
            try{assertArrayEquals(expected,pixels(frame))}finally{frame.recycle()}
        }
    }

}
