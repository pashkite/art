package com.pashkite.artium.core.drawing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.drawing.layer.BoundMixedDocument
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.CachedMixedViewport
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.MixedActionIntentLog
import com.pashkite.artium.core.drawing.layer.MixedOrdering
import com.pashkite.artium.core.drawing.layer.MixedLargeViewport
import com.pashkite.artium.core.drawing.layer.MixedLayerLayout
import com.pashkite.artium.core.drawing.layer.MixedLayerLayoutFile
import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.drawing.layer.SparseTileBrushEngine
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.drawing.vector.VectorLabSession
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Android's real SQLite and bitmap implementation, not the Robolectric substitutes. */
@RunWith(AndroidJUnit4::class)
class DeviceDiskVectorTest {
    private val context:Context=ApplicationProvider.getApplicationContext()

    private fun record():StrokeRecord {
        val points=List(21) { i -> Vec2(210f+i*4.5f,220f+i*3.0f) }
        return StrokeRecord("test-touch","lab-lineart",
            points.mapIndexed { i,p -> RawStylusPoint(p.x,p.y,i*16L,
                if(i==points.lastIndex) 0f else 1f,0f,0f,StylusToolType.FINGER,
                pressureSupported=false,tiltSupported=false,orientationSupported=false) },
            points,StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=0xff202124,sizePx=8f),
            isVector=true,createdAtMs=0)
    }
    private fun pixels(b:Bitmap):IntArray = IntArray(b.width*b.height).also {
        NativeRasterPixels.read(b,it,b.width)
    }
    private fun Bitmap.consume():IntArray = try { pixels(this) } finally { recycle() }

    @Test fun devicePackedNativeTransfersMatchGeneralBytes() {
        val rng=kotlin.random.Random(331)
        val data=IntArray(263*31) {
            val a=rng.nextInt(256)
            (a shl 24) or (rng.nextInt(a+1) shl 16) or (rng.nextInt(a+1) shl 8) or rng.nextInt(a+1)
        }
        val a=Bitmap.createBitmap(257,31,Bitmap.Config.ARGB_8888)
        val b=Bitmap.createBitmap(257,31,Bitmap.Config.ARGB_8888)
        try {
            NativeRasterPixels.write(a,data,263,fast=false)
            NativeRasterPixels.write(b,data,263,fast=true)
            fun raw(bitmap:Bitmap)=ByteArray(bitmap.byteCount).also { bitmap.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(it)) }
            assertArrayEquals(raw(a),raw(b))
            val x=IntArray(100*12);val y=x.copyOf()
            NativeRasterPixels.read(a,x,100,4,6,91,12,fast=false)
            NativeRasterPixels.read(b,y,100,4,6,91,12,fast=true)
            assertArrayEquals(x,y)
            NativeRasterPixels.seedCrop(a,data,263,4,6,91,12,ByteArray(a.byteCount),fast=false)
            NativeRasterPixels.seedCrop(b,data,263,4,6,91,12,ByteArray(b.byteCount),fast=true)
            assertArrayEquals(raw(a),raw(b))
            Log.i("ArtiumDeviceTest","vector device: native packed transfer pixelIdentical=true")
        } finally { a.recycle();b.recycle() }
    }

    @Test fun deviceIndexedViewportAndLabHistoryPaintActualPixels() {
        val dir=File(context.cacheDir,"vector-device-"+UUID.randomUUID()).apply { check(mkdir()) }
        val r=record()
        try {
            val file=File(dir,"query.avdb")
            DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
                val view=DiskVectorViewport(store)
                val before=view.render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertTrue("initial transparent viewport", before.all { it==0 })
                store.append(listOf(r))
                assertEquals("unfiltered record",r,store.read(r.layerId).records.single())
                val box=DiskVectorStrokeStore.Box(0,0,512,512)
                assertEquals("spatial query real Android binding",listOf(r),store.read(r.layerId,box).records)
                val direct=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
                val reference=try {
                    StrokeRasterizer.renderStroke(direct,r,transform=Matrix())
                    val count=pixels(direct).count { it ushr 24 != 0 }
                    assertTrue("direct Android rasterizer produced no ink",count>0)
                    count
                } finally { direct.recycle() }
                val cold=DiskVectorViewport(store,cacheTiles=0).render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertTrue("cold indexed renderer produced no ink",cold.any { it ushr 24!=0 })
                val grouped=DiskVectorViewport(store,cacheTiles=0)
                assertArrayEquals(cold,grouped.render(r.layerId,0,0,512,512,40_000,40_000).consume())
                assertEquals(1,grouped.lastPrefetchedRecords)
                val tiny=DiskVectorViewport(store,cacheTiles=0,decodeMemoBytes=1)
                assertArrayEquals(cold,tiny.render(r.layerId,0,0,512,512,40_000,40_000).consume())
                assertTrue(tiny.lastPrefetchFallback)
                Log.i("ArtiumDeviceTest","vector device: bounded cold union and fallback pixelIdentical=true")

                val cached=view.render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertArrayEquals("dirty cache must match no-cache",cold,cached)
                val second=r.copy(strokeId="second",style=r.style.copy(colorArgb=0x99446688,opacity=.7f))
                store.append(listOf(second))
                val replayed=view.render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertArrayEquals(DiskVectorViewport(store,cacheTiles=0).render(r.layerId,0,0,512,512,40_000,40_000).consume(),replayed)
                assertTrue(view.lastReplayedTiles>0)
                assertEquals(1,view.lastDecodedRecords)
                assertTrue(store.undo())
                assertArrayEquals(cached,view.render(r.layerId,0,0,512,512,40_000,40_000).consume())
                assertEquals(0,view.lastReplayedTiles)
                Log.i("ArtiumDeviceTest","vector device: append replay pixelIdentical=true")
                assertTrue(view.lastHistoryTiles>0)
                assertEquals(0,view.lastRenderedTiles)
                assertTrue(store.redo())
                assertArrayEquals(replayed,view.render(r.layerId,0,0,512,512,40_000,40_000).consume())
                assertEquals(0,view.lastRenderedTiles)
                assertTrue(store.undo())
                val branch=second.copy(style=second.style.copy(colorArgb=0xffbb4422))
                store.append(listOf(branch))
                assertArrayEquals(DiskVectorViewport(store,cacheTiles=0).render(r.layerId,0,0,512,512,40_000,40_000).consume(),
                    view.render(r.layerId,0,0,512,512,40_000,40_000).consume())
                assertFalse(store.redo())
                Log.i("ArtiumDeviceTest","vector device: verified history tile reuse and fork pixelIdentical=true")

                Log.i("ArtiumDeviceTest","vector device: indexed query=1, direct ink=$reference, cached ink=${cached.count { it ushr 24!=0 }}")
            }

            val labDir=File(dir,"lab")
            val saved=VectorLabSession.open(labDir).use { lab ->
                val before=lab.render(0,0).consume()
                lab.append(r)
                val after=lab.render(0,0).consume()
                assertTrue("lab committed nontransparent pixels",after.any { it ushr 24 != 0 })
                assertTrue(lab.undo())
                assertArrayEquals(before,lab.render(0,0).consume())
                after
            }
            VectorLabSession.open(labDir).use { lab ->
                assertTrue(lab.redo())
                assertArrayEquals(saved,lab.render(0,0).consume())
            }
            VectorLabSession.open(labDir).use { lab ->
                assertArrayEquals(saved,lab.render(0,0).consume())
            }
            Log.i("ArtiumDeviceTest","vector device: lab undo/reopen/redo/reopen pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }
    @Test fun deviceMixedRasterAndVectorLayersMatchMaskedClippedStudioComposition() {
        val dir=File(context.cacheDir,"mixed-device-"+UUID.randomUUID()+".mixlab").apply { check(mkdir()) }
        try {
            SparseTileJournal.open(File(dir,"raster.atj"),40_000,40_000,premultiplied=true).use { raster ->
                val paintId=raster.addLayer("paint")
                val maskId=raster.addLayer("mask")
                val side=SparseTileJournal.SIDE
                // Only the top-left 256-square tile is painted, the other three are sparse.
                val paintPixels=IntArray(side*side) { 0xff997744.toInt() }
                val maskPixels=IntArray(side*side) { i -> if(i%side<150) 0x80000000.toInt() else 0xff000000.toInt() }
                raster.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paintId,0,0),paintPixels),
                    SparseTileJournal.Edit(SparseTileJournal.Key(maskId,0,0),maskPixels)))
                DiskVectorStrokeStore.create(File(dir,"vector.avdb"),lineartOnly=true).use { vector ->
                    val stroke=record()
                    vector.append(listOf(stroke))
                    val line=DiskVectorViewport(vector,cacheTiles=0).render(stroke.layerId,0,0,512,512,40_000,40_000)
                    fun fromTile(tile:IntArray):Bitmap=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888).apply {
                        val whole=IntArray(512*512)
                        for(y in 0 until side) tile.copyInto(whole,y*512,y*side,(y+1)*side)
                        NativeRasterPixels.write(this,whole,512)
                    }
                    val color=fromTile(paintPixels)
                    val mask=fromTile(maskPixels)
                    try {
                        val mixed=MixedLargeViewport(raster,vector)
                        val rasterLayer=MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(paintId),
                            opacity=.65f,maskRasterId=maskId)
                        val vectorLayer=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(stroke.layerId),
                            opacity=.8f,blend=BlendModeType.MULTIPLY,clipping=true)
                        val reference=LayerCompositor.composite(512,512,
                            listOf(DrawingLayer("paint",LayerType.RASTER,LayerProps("paint",opacity=.65f,hasLayerMask=true),
                                rasterBitmap=color,maskBitmap=mask),
                                DrawingLayer("line",LayerType.RASTER,LayerProps("line",opacity=.8f,blendMode=BlendModeType.MULTIPLY,
                                    clippingMask=true),rasterBitmap=line)),0)
                        val expected=reference.consume()
                        val actual=mixed.render(listOf(rasterLayer,vectorLayer),0,0,512,512).consume()
                        assertArrayEquals(expected,actual)
                        val withoutLine=mixed.render(listOf(rasterLayer),0,0,512,512).consume()
                        assertFalse("clipped line must affect painted pixels",withoutLine.contentEquals(actual))
                        val emptyBase=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("empty"))
                        val sparse=listOf(rasterLayer,emptyBase,vectorLayer)
                        val optimized=mixed.render(sparse,0,0,512,512).consume()
                        val unoptimized=MixedLargeViewport(raster,vector,skipEmptySources=false)
                            .render(sparse,0,0,512,512).consume()
                        assertArrayEquals(withoutLine,optimized)
                        assertArrayEquals(unoptimized,optimized)
                        assertEquals(1,mixed.lastSourcesRendered)
                        assertEquals(2,mixed.lastSourcesSkipped)
                        vector.append(listOf(stroke.copy(strokeId="remote",layerId="far-layer",
                            renderedPoints=listOf(Vec2(30_000f,30_000f),Vec2(30_100f,30_100f)))))
                        val ids=setOf(stroke.layerId,"far-layer","empty")
                        assertEquals(setOf(stroke.layerId),vector.layersWithCandidates(ids,DiskVectorStrokeStore.Box(-384,-384,896,896)))
                        val wideIds=ids+(0 until 150).map { "extra-$it" }
                        val queryBox=DiskVectorStrokeStore.Box(-384,-384,896,896)
                        assertTrue(vector.viewportIndexed)
                        assertEquals(vector.layersWithCandidates(wideIds,queryBox,useViewportIndex=false),
                            vector.layersWithCandidates(wideIds,queryBox))
                        assertTrue(vector.lastViewportFirst)
                        val many=listOf(rasterLayer,vectorLayer)+(0 until 150).map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("extra-$it"),visible=true) }
                        assertArrayEquals(MixedLargeViewport(raster,vector,viewportFirstAdmission=false).render(many,0,0,512,512).consume(),
                            MixedLargeViewport(raster,vector).render(many,0,0,512,512).consume())
                        Log.i("ArtiumDeviceTest","mixed device: viewport-first candidate index pixelIdentical=true")
                        val simple=listOf(rasterLayer.copy(maskRasterId=null,clipping=false),
                            vectorLayer.copy(maskRasterId=null,clipping=false))
                        val fullSource=MixedLargeViewport(raster,vector,tightVectorSources=false)
                        val tightSource=MixedLargeViewport(raster,vector)
                        assertArrayEquals(fullSource.render(simple,2,2,512,512).consume(),
                            tightSource.render(simple,2,2,512,512).consume())
                        assertTrue(tightSource.lastVectorSourcePixels<fullSource.lastVectorSourcePixels)
                        Log.i("ArtiumDeviceTest","mixed device: exact tight vector crop pixelIdentical=true")
                        val manySimple=simple+(0 until 150).map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("empty-crop-$it")) }
                        val unbounded=MixedLargeViewport(raster,vector,coverageVectorSources=false)
                        val bounded=MixedLargeViewport(raster,vector,cacheVectorAdmission=true)
                        assertArrayEquals(unbounded.render(manySimple,2,2,512,512).consume(),
                            bounded.render(manySimple,2,2,512,512).consume())
                        assertTrue(bounded.lastVectorSourceViewPixels<unbounded.lastVectorSourceViewPixels)
                        assertArrayEquals(unbounded.render(manySimple,4,4,512,512).consume(),
                            bounded.render(manySimple,4,4,512,512).consume())
                        Log.i("ArtiumDeviceTest","mixed device: conservative painted coverage pixelIdentical=true")
                        val scratchRows=(0 until 8).map { i->stroke.copy(strokeId="scratch-device-$i",layerId="scratch-$i",
                            renderedPoints=listOf(Vec2(10_100f+i,10_100f+i),Vec2(10_130f+i,10_130f+i))) }
                        vector.append(scratchRows)
                        val scratchLayers=scratchRows.map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(it.layerId)) }
                        val separateScratch=MixedLargeViewport(raster,vector,shareVectorScratch=false)
                        val shared=MixedLargeViewport(raster,vector)
                        assertArrayEquals(separateScratch.render(scratchLayers,9984,9984,512,512).consume(),
                            shared.render(scratchLayers,9984,9984,512,512).consume())
                        assertTrue(shared.lastVectorScratchAllocations<separateScratch.lastVectorScratchAllocations)
                        Log.i("ArtiumDeviceTest","mixed device: shared scratch source isolation pixelIdentical=true")
                        val maskedSimple=listOf(rasterLayer.copy(maskRasterId=null,clipping=false),
                            vectorLayer.copy(maskRasterId=maskId,clipping=false))
                        val fullMask=MixedLargeViewport(raster,vector,tightMaskedSources=false)
                        val tightMask=MixedLargeViewport(raster,vector)
                        for(mode in BlendModeType.entries) {
                            val masked=maskedSimple.map { if(it.source is MixedLargeViewport.Source.Vector) it.copy(blend=mode) else it }
                            assertArrayEquals(fullMask.render(masked,2,2,512,512).consume(),
                                tightMask.render(masked,2,2,512,512).consume())
                            assertTrue(tightMask.lastMaskReadPixels<fullMask.lastMaskReadPixels)
                        }
                        Log.i("ArtiumDeviceTest","mixed device: tight masked vector source pixelIdentical=true")
                        val narrowBase=vectorLayer.copy(maskRasterId=maskId,clipping=false,opacity=0f)
                        val clippedRaster=rasterLayer.copy(clipping=true)
                        val fullClip=MixedLargeViewport(raster,vector,tightClippingSources=false)
                        val tightClip=MixedLargeViewport(raster,vector)
                        for(mode in BlendModeType.entries) {
                            val order=listOf(narrowBase,clippedRaster.copy(blend=mode),vectorLayer.copy(blend=mode,clipping=true))
                            assertArrayEquals(fullClip.render(order,2,2,512,512).consume(),
                                tightClip.render(order,2,2,512,512).consume())
                            assertTrue(tightClip.lastMaskReadPixels<fullClip.lastMaskReadPixels)
                        }
                        Log.i("ArtiumDeviceTest","mixed device: tight clipping source and offset pixelIdentical=true")
                        val compactRows=(0 until 48).map { i->stroke.copy(strokeId="compact-device-$i",layerId="compact-$i",
                            renderedPoints=listOf(Vec2(10100f+i%7,10100f+i%9),Vec2(10108f+i%7,10106f+i%9))) }
                        vector.append(compactRows)
                        val compactLayers=compactRows.map { MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(it.layerId)) }
                        val fixedCache=MixedLargeViewport(raster,vector,compactVectorCache=false)
                        val compactCache=MixedLargeViewport(raster,vector,compactVectorCache=true)
                        repeat(2) {
                            assertArrayEquals(fixedCache.render(compactLayers,9984,9984,512,512).consume(),
                                compactCache.render(compactLayers,9984,9984,512,512).consume())
                        }
                        assertTrue(compactCache.retainedVectorTileCount>32)
                        assertTrue(compactCache.retainedVectorTileWeight<=32L*256*256*4)
                        assertEquals(0,compactCache.lastVectorTilesRendered)
                        assertTrue(fixedCache.lastVectorTilesRendered>0)
                        Log.i("ArtiumDeviceTest","mixed device: compact bounded vector cache pixelIdentical=true")





                        val offscreenBase=MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("far-layer"))
                        val remoteOrder=listOf(rasterLayer,offscreenBase,vectorLayer)
                        val culled=mixed.render(remoteOrder,0,0,512,512).consume()
                        val global=MixedLargeViewport(raster,vector,spatialVectorAdmission=false)
                            .render(remoteOrder,0,0,512,512).consume()
                        assertArrayEquals(global,culled)
                        assertArrayEquals(withoutLine,culled)
                        assertEquals(1,mixed.lastSourcesRendered)
                        val layout=MixedLayerLayout(UUID.randomUUID().toString(),40_000,40_000,entries=listOf(
                            MixedLayerLayout.Entry("paint","채색",rasterId=paintId,opacity=.65f,maskRasterId=maskId),
                            MixedLayerLayout.Entry("line","선화",vectorId=stroke.layerId,opacity=.8f,
                                blend=BlendModeType.MULTIPLY,clipping=true)))
                        val persisted=MixedLayerLayoutFile.create(dir,layout).use { file ->
                            assertArrayEquals(actual,mixed.render(file.snapshot(),0,0,512,512).consume())
                            val revised=file.replace(0,layout.entries.reversed().map { it.copy(clipping=false) })
                            assertEquals(1L,revised.revision)
                            mixed.render(revised,0,0,512,512).consume()
                        }
                        MixedLayerLayoutFile.open(dir).use { file ->
                            assertArrayEquals(persisted,mixed.render(file.snapshot(),0,0,512,512).consume())
                        }
                        val cachedPan=CachedMixedViewport(raster,vector)
                        val ordered=listOf(rasterLayer,vectorLayer)
                        assertArrayEquals(actual,cachedPan.render(ordered,0,0,512,512).consume())
                        val panned=cachedPan.render(ordered,2,2,512,512).consume()
                        assertEquals(510*510,cachedPan.lastReusedPixels)
                        assertArrayEquals(mixed.render(ordered,2,2,512,512).consume(),panned)
                        assertArrayEquals(panned,cachedPan.render(ordered,2,2,512,512).consume())
                        assertEquals(512*512,cachedPan.lastReusedPixels)
                        vector.append(listOf(stroke.copy(strokeId="pan-edit",style=stroke.style.copy(colorArgb=0xff559911))))
                        assertArrayEquals(mixed.render(ordered,2,2,512,512).consume(),
                            cachedPan.render(ordered,2,2,512,512).consume())
                        assertTrue(cachedPan.lastReusedPixels>0)
                        assertTrue(cachedPan.lastRenderedPixels in 1 until 512*512/4)
                        Log.i("ArtiumDeviceTest","mixed device: mask/clipping/opacity/multiply, empty/offscreen admission, layout reopen, cached pan and dirty edit pixelIdentical=true")
                        raster.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(maskId,0,0),null)))
                        assertArrayEquals(MixedLargeViewport(raster,vector).render(ordered,2,2,512,512).consume(),
                            cachedPan.render(ordered,2,2,512,512).consume())
                        assertEquals(254*254,cachedPan.lastRenderedPixels)
                        assertTrue(raster.undo())
                        assertArrayEquals(MixedLargeViewport(raster,vector).render(ordered,2,2,512,512).consume(),
                            cachedPan.render(ordered,2,2,512,512).consume())
                        assertEquals(254*254,cachedPan.lastRenderedPixels)
                        Log.i("ArtiumDeviceTest","mixed device: raster mask erase and undo local patch pixelIdentical=true")
                        val tiny=maskPixels.copyOf()
                        for(y in 20 until 24) for(x in 20 until 23) tiny[y*side+x]=0
                        raster.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(maskId,0,0),tiny)))
                        assertArrayEquals(MixedLargeViewport(raster,vector).render(ordered,2,2,512,512).consume(),
                            cachedPan.render(ordered,2,2,512,512).consume())
                        assertEquals(12,cachedPan.lastRenderedPixels)
                        Log.i("ArtiumDeviceTest","mixed device: exact raster mask damage pixelIdentical=true")
                        val copy=IntArray(SparseTileJournal.PIXELS) { 0xff443322.toInt() }
                        copy[0]=0x00112233
                        raster.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paintId,0,0),copy)))
                        copy.fill(0)
                        val observed=IntArray(2)
                        raster.readRegion(paintId,0,0,2,1,observed)
                        assertArrayEquals(intArrayOf(0,0xff443322.toInt()),observed)
                        assertArrayEquals(MixedLargeViewport(raster,vector).render(ordered,2,2,512,512).consume(),
                            cachedPan.render(ordered,2,2,512,512).consume())
                        Log.i("ArtiumDeviceTest","mixed device: committed raster cache detached and pixelIdentical=true")
                        val frames=CachedMixedViewport(raster,vector)
                        val positions=listOf(0,8192,16384,30000)
                        repeat(2) { pass -> positions.forEach { pos ->
                            assertArrayEquals(mixed.render(ordered,pos,pos,512,512).consume(),
                                frames.render(ordered,pos,pos,512,512).consume())
                            if(pass==1) assertTrue(frames.lastExactFrameHit)
                        } }
                        assertEquals(4,frames.retainedFrameCount)
                        assertEquals(4L*1024*1024,frames.retainedFrameBytes)
                        vector.append(listOf(stroke.copy(strokeId="frame-local-edit",renderedPoints=listOf(Vec2(20f,20f),Vec2(30f,30f)))))
                        assertArrayEquals(mixed.render(ordered,8192,8192,512,512).consume(),
                            frames.render(ordered,8192,8192,512,512).consume())
                        assertEquals(0,frames.lastRenderedPixels)
                        assertEquals(4,frames.retainedFrameCount)
                        assertEquals(1,frames.lastProofComputations)
                        Log.i("ArtiumDeviceTest","mixed device: unaffected revision frame pixelIdentical=true")
                        Log.i("ArtiumDeviceTest","mixed device: memoized dirty proof pixelIdentical=true")
                        assertArrayEquals(mixed.render(ordered.reversed(),0,0,512,512).consume(),
                            frames.render(ordered.reversed(),0,0,512,512).consume())
                        assertFalse(frames.lastExactFrameHit)
                        assertEquals(1,frames.retainedFrameCount)
                        Log.i("ArtiumDeviceTest","mixed device: bounded disjoint frame cache pixelIdentical=true")
                        val async=com.pashkite.artium.core.drawing.layer.AsyncMixedViewport(raster,vector)
                        try {
                            val mutable=ordered.toMutableList()
                            val old=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(mutable,0,0,512,512))
                            val latest=async.submit(com.pashkite.artium.core.drawing.layer.AsyncMixedViewport.Query(mutable,2,2,512,512))
                            mutable.clear()
                            assertNull(async.poll(old))
                            val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
                            var result=async.poll(latest)
                            while(result==null && System.nanoTime()<deadline) { Thread.sleep(2);result=async.poll(latest) }
                            if(result is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Failure) throw result.error
                            assertTrue(result is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success)
                            val b=(result as com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success<Bitmap>).value
                            assertArrayEquals(MixedLargeViewport(raster,vector).render(ordered,2,2,512,512).consume(),b.consume())
                            assertNull(async.poll(latest))
                            async.invalidateBeforeEdit()
                            Log.i("ArtiumDeviceTest","mixed device: async latest detached request pixelIdentical=true")
                        } finally {
                            async.close()
                            assertTrue(async.awaitTermination(10,java.util.concurrent.TimeUnit.SECONDS))
                        }




                    } finally { line.recycle(); color.recycle(); mask.recycle() }
                }
            }
        } finally { dir.deleteRecursively() }
    }


    @Test fun deviceBoundStoreIdentityPreflightAndReopen() {
        val dir=File(context.cacheDir,"bound-device-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val raster=File(dir,"paint.atj");val vector=File(dir,"ink.avdb")
            val rId=UUID.randomUUID();val vId=UUID.randomUUID();val wrong=UUID.randomUUID()
            val payload=IntArray(SparseTileJournal.PIXELS){0xff445566.toInt()}
            var layer=0L
            SparseTileJournal.open(raster,40_000,40_000,premultiplied=true,boundIdentity=rId,createBound=true).use {
                layer=it.addLayer("paint")
                it.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layer,0,0),payload)))
            }
            val row=record()
            var expected=IntArray(0)
            DiskVectorStrokeStore.create(vector,lineartOnly=true,historyEnabled=true,boundIdentity=vId).use {
                it.append(listOf(row))
                expected=DiskVectorViewport(it).render(row.layerId,0,0,512,512,40_000,40_000).consume()
            }
            val rawRaster=raster.readBytes();val rawVector=vector.readBytes()
            assertEquals(rId,SparseTileJournal.inspectBoundHeader(raster).identity)
            assertEquals(vId,DiskVectorStrokeStore.inspectBoundIdentity(vector))
            assertTrue(runCatching { SparseTileJournal.open(raster,40_000,40_000,premultiplied=true,boundIdentity=wrong).close() }.isFailure)
            assertTrue(runCatching { DiskVectorStrokeStore.open(vector,lineartOnly=true,historyEnabled=true,boundIdentity=wrong).close() }.isFailure)
            assertTrue(runCatching { DiskVectorStrokeStore.open(vector,lineartOnly=true,historyEnabled=true).close() }.isFailure)
            assertArrayEquals(rawRaster,raster.readBytes());assertArrayEquals(rawVector,vector.readBytes())
            SparseTileJournal.open(raster,40_000,40_000,premultiplied=true,boundIdentity=rId).use {
                val actual=IntArray(SparseTileJournal.PIXELS)
                it.readRegion(layer,0,0,256,256,actual);assertArrayEquals(payload,actual)
            }
            DiskVectorStrokeStore.open(vector,lineartOnly=true,historyEnabled=true,boundIdentity=vId).use {
                assertArrayEquals(expected,DiskVectorViewport(it).render(row.layerId,0,0,512,512,40_000,40_000).consume())
            }
            Log.i("ArtiumDeviceTest","bound store identities reject wrong mode and reopen pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceBoundMixedPairPreflightAndReopen() {
        val dir=File(context.cacheDir,"bound-pair-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val a=File(dir,"a.mixlab");val b=File(dir,"b.mixlab")
            var expected=IntArray(0)
            BoundMixedDocument.create(a,40_000,40_000).use { doc ->
                val paint=checkNotNull(doc.snapshot().entries[0].rasterId)
                doc.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paint,0,0),
                    IntArray(SparseTileJournal.PIXELS){0xff998877.toInt()})))
                doc.appendVector(listOf(record().copy(layerId="lineart")))
                expected=doc.render(0,0,512,512).consume()
            }
            BoundMixedDocument.create(b,40_000,40_000).close()
            val raster=File(a,"paint.atj");val vector=File(a,"ink.avdb")
            val originalVector=vector.readBytes();val originalRaster=raster.readBytes()
            vector.writeBytes(File(b,"ink.avdb").readBytes());raster.appendBytes(byteArrayOf(1,2,3))
            val torn=raster.readBytes();val foreign=vector.readBytes()
            assertTrue(runCatching { BoundMixedDocument.open(a).close() }.isFailure)
            assertArrayEquals(torn,raster.readBytes());assertArrayEquals(foreign,vector.readBytes())
            vector.writeBytes(originalVector)
            BoundMixedDocument.open(a).use { assertArrayEquals(expected,it.render(0,0,512,512).consume()) }
            assertArrayEquals(originalRaster,raster.readBytes())
            Log.i("ArtiumDeviceTest","bound mixed pair identity preflight and reopen pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceColdMixedBatchExactAcrossLayerOrder() {
        val dir=File(context.cacheDir,"mixed-cold-batch-"+UUID.randomUUID()).apply { mkdir() }
        try {
            SparseTileJournal.open(File(dir,"paint.atj"),40_000,40_000,premultiplied=true).use { r ->
                val paint=r.addLayer("paint")
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paint,0,0),
                    IntArray(SparseTileJournal.PIXELS){0xff998877.toInt()})))
                DiskVectorStrokeStore.create(File(dir,"ink.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                    val ids=(0 until 256).map { "batch$it" }
                    for(id in ids) {
                        val row=record().copy(strokeId="$id-a",layerId=id)
                        v.append(listOf(row,row.copy(strokeId="$id-b",style=row.style.copy(colorArgb=0x993355cc))))
                    }
                    val entries=listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(paint)))+
                        ids.mapIndexed { i,id -> MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector(id),
                            opacity=if(i%2==0) .6f else 1f,clipping=i%4==0) }
                    val old=MixedLargeViewport(r,v,mixedColdBatch=false)
                    val fast=MixedLargeViewport(r,v,mixedColdBatch=true)
                    assertArrayEquals(old.render(entries,0,0,512,512).consume(),fast.render(entries,0,0,512,512).consume())
                    assertEquals(512,fast.lastMixedPrefetchedRecords)
                    assertArrayEquals(old.render(entries,0,0,512,512).consume(),fast.render(entries,0,0,512,512).consume())
                    assertEquals(0,fast.lastMixedPrefetchedRecords)
                    Log.i("ArtiumDeviceTest","bounded multi-layer cold prefetch pixelIdentical=true")
                }
            }
        } finally { dir.deleteRecursively() }
    }


    @Test fun deviceIntegerSrcCropMatchesFullNativeTransfer() {
        val bitmap=Bitmap.createBitmap(641,519,Bitmap.Config.ARGB_8888)
        val rng=kotlin.random.Random(483)
        val colors=IntArray(bitmap.width*bitmap.height) {
            val a=rng.nextInt(256)
            (a shl 24) or (rng.nextInt(a+1) shl 16) or (rng.nextInt(a+1) shl 8) or rng.nextInt(a+1)
        }
        try {
            NativeRasterPixels.write(bitmap,colors)
            DiskVectorViewport.Scratch().use { scratch ->
                for((x,y,w,h) in listOf(listOf(384,250,256,256),listOf(0,0,256,256),listOf(13,37,91,63),
                    listOf(123,98,91,63),listOf(640,518,1,1),listOf(100,200,256,256))) {
                    val direct=IntArray(256*h)
                    val cropped=direct.copyOf()
                    NativeRasterPixels.read(bitmap,direct,256,x,y,w,h)
                    scratch.readCrop(bitmap,cropped,x,y,w,h,true)
                    assertArrayEquals(direct,cropped)
                    cropped.fill(0)
                    scratch.readCrop(bitmap,cropped,x,y,w,h,true,bucketed=true)
                    assertArrayEquals(direct,cropped)
                }
            }
            Log.i("ArtiumDeviceTest","integer SRC crop native premul bytes pixelIdentical=true")
        } finally { bitmap.recycle() }
    }


    @Test fun deviceNarrowColdTransferMatchesCanonicalFullTile() {
        val directory=File(context.cacheDir,"tight-cold-"+UUID.randomUUID()).apply { mkdir() }
        try {
            DiskVectorStrokeStore.create(File(directory,"ink.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
                val types=listOf(BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.INK_PEN,BrushType.MARKER)
                val rows=types.mapIndexed { i,type ->
                    val points=listOf(Vec2(60f+i,70f+i),Vec2(89f+i,95f+i))
                    record().copy(strokeId="small$i",layerId="cold$i",renderedPoints=points,
                        rawPoints=points.mapIndexed{j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS)},
                        style=record().style.copy(brushType=type,colorArgb=0x88335588,sizePx=9f))
                }
                store.append(rows)
                val base=DiskVectorViewport(store,compactCache=true,tightColdTransfer=false)
                val fast=DiskVectorViewport(store,compactCache=true,tightColdTransfer=true)
                DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                    fun render(v:DiskVectorViewport,scratch:DiskVectorViewport.Scratch,id:String)=
                        v.renderWithScratch(id,0,0,256,256,40_000,40_000,scratch){true}.consume()
                    for(row in rows) {
                        assertArrayEquals(render(base,bs,row.layerId),render(fast,fs,row.layerId))
                        assertTrue(fast.lastNativeReadBytes<base.lastNativeReadBytes)
                    }
                    val previous=render(fast,fs,rows.first().layerId)
                    store.append(listOf(rows.first().copy(strokeId="seeded",renderedPoints=listOf(Vec2(150f,160f),Vec2(170f,180f)))))
                    val updated=render(fast,fs,rows.first().layerId)
                    assertArrayEquals(render(base,bs,rows.first().layerId),updated)
                    assertTrue(fast.lastReplayedTiles>0)
                    assertTrue(store.undo())
                    assertArrayEquals(previous,render(fast,fs,rows.first().layerId))
                    assertTrue(store.redo())
                    assertArrayEquals(updated,render(fast,fs,rows.first().layerId))
                } }
                Log.i("ArtiumDeviceTest","narrow canonical cold paint transfer with seed fallback pixelIdentical=true")
            }
        } finally { directory.deleteRecursively() }
    }


    @Test fun devicePartialScratchClearDoesNotLeakInkBetweenLayers() {
        val directory=File(context.cacheDir,"partial-clear-"+UUID.randomUUID()).apply { mkdir() }
        try {
            DiskVectorStrokeStore.create(File(directory,"ink.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
                val rows=List(40) { n ->
                    val x=20f+n%7*30;val y=30f+n%5*30
                    val points=listOf(Vec2(x,y),Vec2(x+7,y+9))
                    record().copy(strokeId="clear$n",layerId="clear$n",renderedPoints=points,
                        rawPoints=points.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) },
                        style=record().style.copy(brushType=listOf(BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.INK_PEN,BrushType.MARKER)[n%4],
                            colorArgb=0x99553388,sizePx=8f))
                }
                store.append(rows)
                val base=DiskVectorViewport(store,compactCache=true,partialScratchClear=false)
                val fast=DiskVectorViewport(store,compactCache=true,partialScratchClear=true)
                DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                    for(row in rows) {
                        val a=base.renderWithScratch(row.layerId,0,0,256,256,40_000,40_000,bs){true}.consume()
                        val b=fast.renderWithScratch(row.layerId,0,0,256,256,40_000,40_000,fs){true}.consume()
                        assertArrayEquals(a,b)
                    }
                    assertTrue(fs.clearedPixels<bs.clearedPixels/4)
                } }
                Log.i("ArtiumDeviceTest","partial canonical scratch clear source isolated pixelIdentical=true")
            }
        } finally { directory.deleteRecursively() }
    }


    @Test fun deviceBoundVectorDurableReceiptTracksMutationAndRejectedDuplicate() {
        val dir=File(context.cacheDir,"vector-receipt-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val path=File(dir,"ink.avdb");val id=UUID.randomUUID()
            val a=UUID.randomUUID();val b=UUID.randomUUID();val c=UUID.randomUUID()
            val row=record()
            DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
                assertEquals(0L,store.commitReceipt()!!.sequence)
                store.append(listOf(row),a)
                assertEquals(DiskVectorStrokeStore.CommitReceipt(1L,a),store.commitReceipt())
                assertTrue(runCatching { store.append(listOf(row),b) }.isFailure)
                assertEquals(DiskVectorStrokeStore.CommitReceipt(1L,a),store.commitReceipt())
                assertTrue(store.undo(b));assertEquals(DiskVectorStrokeStore.CommitReceipt(2L,b),store.commitReceipt())
                assertTrue(store.redo(c));assertEquals(DiskVectorStrokeStore.CommitReceipt(3L,c),store.commitReceipt())
            }
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
                assertEquals(DiskVectorStrokeStore.CommitReceipt(3L,c),store.commitReceipt())
                assertEquals(listOf(row),store.read(row.layerId).records)
            }
            Log.i("ArtiumDeviceTest","AVH3 bound vector durable receipt edit undo redo reopen exact")
        } finally { dir.deleteRecursively() }
    }


    @Test fun deviceBoundRasterReceiptTracksPaintUndoRedoAndReopen() {
        val dir=File(context.cacheDir,"raster-receipt-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val path=File(dir,"paint.atj");val id=UUID.randomUUID()
            fun open(create:Boolean=false)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
                boundIdentity=id,createBound=create,receiptEnabled=true)
            val a=UUID.randomUUID();val b=UUID.randomUUID();val c=UUID.randomUUID();val d=UUID.randomUUID()
            val pixels=IntArray(SparseTileJournal.PIXELS) { 0xffaabbcc.toInt() }
            open(true).use { r ->
                assertEquals(SparseTileJournal.CommitReceipt(0,id),r.commitReceipt())
                val layer=r.addLayer("Paint",operationId=a)
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layer,0,0),pixels)),b)
                assertEquals(SparseTileJournal.CommitReceipt(2,b),r.commitReceipt())
                val before=r.bytesOnDisk
                assertTrue(runCatching { r.undo(b) }.isFailure)
                assertEquals(before,r.bytesOnDisk)
                assertTrue(r.undo(c));assertEquals(SparseTileJournal.CommitReceipt(3,c),r.commitReceipt())
            }
            open().use { r ->
                assertEquals(SparseTileJournal.CommitReceipt(3,c),r.commitReceipt())
                val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(0,out.single())
                assertTrue(r.redo(d));assertEquals(SparseTileJournal.CommitReceipt(4,d),r.commitReceipt())
            }
            open().use { r ->
                assertEquals(SparseTileJournal.CommitReceipt(4,d),r.commitReceipt())
                val out=IntArray(pixels.size);r.readRegion(0,0,0,256,256,out);assertArrayEquals(pixels,out)
            }
            Log.i("ArtiumDeviceTest","ATP3 bound raster durable receipt edit undo redo reopen exact")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceBoundRasterMemoryStageAndFileFallbackAreByteIdentical() {
        val dir=File(context.cacheDir,"raster-stage-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val a=File(dir,"file.atj");val b=File(dir,"memory.atj");val id=UUID.randomUUID()
            val op1=UUID.randomUUID();val op2=UUID.randomUUID()
            val random=java.util.Random(93)
            val small=listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){-1}))
            val large=List(7) { n -> SparseTileJournal.Edit(SparseTileJournal.Key(0,n+1,0),
                IntArray(SparseTileJournal.PIXELS) { random.nextInt() or 0xff000000.toInt() }) }
            for((path,fast) in listOf(a to false,b to true)) {
                SparseTileJournal.open(path,40_000,40_000,premultiplied=true,boundIdentity=id,createBound=true,
                    receiptEnabled=true,memoryStage=fast).use { r ->
                    r.commit(small,op1);r.commit(large,op2)
                    assertEquals(SparseTileJournal.CommitReceipt(2,op2),r.commitReceipt())
                }
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
            assertFalse(dir.listFiles()!!.any { it.extension=="stage" })
            Log.i("ArtiumDeviceTest","bounded raster in-memory stage and file spill byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceRasterReusableEncoderIsByteIdenticalAfterInvalidInput() {
        val dir=File(context.cacheDir,"raster-codec-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val a=File(dir,"fresh.atj");val b=File(dir,"reuse.atj");val id=UUID.randomUUID()
            val op1=UUID.randomUUID();val op2=UUID.randomUUID();val op3=UUID.randomUUID()
            val random=java.util.Random(997)
            val first=List(4) { n -> SparseTileJournal.Edit(SparseTileJournal.Key(0,n,0),
                IntArray(SparseTileJournal.PIXELS) { random.nextInt() or 0xff000000.toInt() }) }
            val second=List(4) { n -> SparseTileJournal.Edit(SparseTileJournal.Key(0,n,0),
                IntArray(SparseTileJournal.PIXELS) { i->if(i%67==n) 0x80402010.toInt() else 0x00123456 }) }
            for((file,fast) in listOf(a to false,b to true)) {
                SparseTileJournal.open(file,40_000,40_000,premultiplied=true,boundIdentity=id,
                    createBound=true,receiptEnabled=true,reuseEncoder=fast).use { r ->
                    r.commit(first,op1)
                    val before=r.bytesOnDisk
                    assertTrue(runCatching { r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),
                        IntArray(SparseTileJournal.PIXELS){i->if(i==65_535) 0x10203040 else -1})),op2) }.isFailure)
                    assertEquals(before,r.bytesOnDisk);r.commit(second,op3)
                    assertEquals(SparseTileJournal.CommitReceipt(2,op3),r.commitReceipt())
                }
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
            Log.i("ArtiumDeviceTest","reusable raster encoder detached compressed output byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceVectorOutputTransferScratchKeepsDetachedPixelsAcrossFrames() {
        val dir=File(context.cacheDir,"output-transfer-"+UUID.randomUUID()).apply { mkdir() }
        try {
            DiskVectorStrokeStore.create(File(dir,"ink.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
                val rows=List(12) { n ->
                    val points=listOf(Vec2(20f+n*12,26f+n*9),Vec2(35f+n*12,45f+n*9))
                    record().copy(strokeId="output$n",layerId="output$n",renderedPoints=points,
                        rawPoints=points.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) })
                }
                store.append(rows)
                val base=DiskVectorViewport(store,compactCache=true,reuseOutputBuffers=false)
                val fast=DiskVectorViewport(store,compactCache=true,reuseOutputBuffers=true)
                fun pixels(bitmap:Bitmap)=IntArray(bitmap.width*bitmap.height).also { NativeRasterPixels.read(bitmap,it,bitmap.width) }
                DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                    val old=fast.renderWithScratch("output0",0,0,256,256,40_000,40_000,fs){true}
                    try {
                        val original=pixels(old)
                        for(row in rows) {
                            val a=base.renderTightWithScratch(row.layerId,0,0,256,256,40_000,40_000,bs){true}
                            val b=fast.renderTightWithScratch(row.layerId,0,0,256,256,40_000,40_000,fs){true}
                            try {
                                assertEquals(a?.left,b?.left);assertEquals(a?.top,b?.top)
                                if(a!=null && b!=null) assertArrayEquals(pixels(a.bitmap),pixels(b.bitmap))
                                else assertTrue(a==null && b==null)
                            } finally { a?.bitmap?.recycle();b?.bitmap?.recycle() }
                        }
                        assertArrayEquals(original,pixels(old))
                    } finally { old.recycle() }
                } }
            }
            Log.i("ArtiumDeviceTest","vector output transfer reuse detached pixels pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceMixedIntentRecoversCommittedStoreBeforeCoordinatorReturn() {
        val dir=File(context.cacheDir,"mixed-action-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val folder=File(dir,"paint.mixlab")
            lateinit var initial:MixedActionIntentLog.State
            BoundMixedDocument.create(folder,40_000,40_000).use { d ->
                val r=d.rasterCommitReceipt()!!;val v=d.vectorCommitReceipt()!!
                initial=MixedActionIntentLog.State(MixedActionIntentLog.Receipt(r.sequence,r.nonce),
                    MixedActionIntentLog.Receipt(v.sequence,v.nonce))
            }
            val buffer=java.nio.ByteBuffer.wrap(File(folder,"binding.amb").readBytes())
            assertEquals(0x414d4233,buffer.int)
            fun uuid()=UUID(buffer.long,buffer.long)
            val binding=MixedActionIntentLog.Identity(uuid(),uuid(),uuid())
            val op=UUID.randomUUID()
            val pending=File(folder,"actions.amj")
            MixedActionIntentLog.open(pending,binding,initial).use { it.begin(initial,MixedActionIntentLog.Target.RASTER) }
            BoundMixedDocument.open(folder).use { d -> assertEquals(initial.raster.sequence,d.rasterCommitReceipt()!!.sequence) }
            MixedActionIntentLog.open(pending,binding,initial).use { it.begin(initial,MixedActionIntentLog.Target.VECTOR,op) }
            val row=record().copy(layerId="lineart")
            DiskVectorStrokeStore.open(File(folder,"ink.avdb"),lineartOnly=true,historyEnabled=true,boundIdentity=binding.vector).use { v ->
                v.append(listOf(row),op)
            }
            var expected=IntArray(0)
            BoundMixedDocument.open(folder).use { d ->
                assertEquals(DiskVectorStrokeStore.CommitReceipt(1,op),d.vectorCommitReceipt())
                d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xffaabbcc.toInt()})))
                val frame=d.render(0,0,256,256);try {
                    expected=IntArray(256*256).also { NativeRasterPixels.read(frame,it,256) }
                } finally { frame.recycle() }
            }
            BoundMixedDocument.open(folder).use { d ->
                val frame=d.render(0,0,256,256)
                try { assertArrayEquals(expected,IntArray(256*256).also { NativeRasterPixels.read(frame,it,256) }) }
                finally { frame.recycle() }
            }
            Log.i("ArtiumDeviceTest","AMB3 single-store durable intent crash before and after mutation pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceRasterBrushWorkArraysAreIsolatedAcrossDifferentLayers() {
        val dir=File(context.cacheDir,"brush-work-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val a=File(dir,"fresh.atj");val b=File(dir,"reuse.atj");val id=UUID.randomUUID()
            fun open(path:File,create:Boolean)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
                boundIdentity=id,createBound=create,receiptEnabled=true)
            open(a,true).use { old -> open(b,true).use { next ->
                val baseline=SparseTileBrushEngine(old,reuseWorkArrays=false,directFullTile=false)
                val fast=SparseTileBrushEngine(next,reuseWorkArrays=true)
                repeat(16) { n ->
                    val x=if(n%4==0) 247f else 20f+n*5
                    val y=if(n%4==0) 247f else 40f+n*5
                    val points=listOf(Vec2(x,y),Vec2(x+20,y+10))
                    val row=record().copy(strokeId="brush$n",isVector=false,renderedPoints=points,
                        rawPoints=points.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) })
                    val op=UUID.randomUUID();val layer=n%2L
                    assertEquals(baseline.paint(layer,row,operationId=op),fast.paint(layer,row,operationId=op))
                    assertEquals(old.commitReceipt(),next.commitReceipt());assertArrayEquals(a.readBytes(),b.readBytes())
                }
            } }
            open(a,false).use { old -> open(b,false).use { next ->
                for(layer in 0L..1L) {
                    val pa=IntArray(512*512);val pb=IntArray(pa.size)
                    old.readRegion(layer,0,0,512,512,pa);next.readRegion(layer,0,0,512,512,pb)
                    assertArrayEquals(pa,pb)
                }
            } }
            Log.i("ArtiumDeviceTest","raster brush bounded work array reuse byteIdentical=true; direct full tile byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceRasterDecoderReuseReopensExactDetachedTileCache() {
        val dir=File(context.cacheDir,"raster-decode-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val path=File(dir,"history.atj");val id=UUID.randomUUID()
            fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(path,40_000,40_000,
                cacheBytes=3L*SparseTileJournal.BYTES,premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,reuseDecoder=fast)
            val random=java.util.Random(324)
            val pixels=List(3) { n->IntArray(SparseTileJournal.PIXELS) { i->
                if(n==0) random.nextInt() or 0xff000000.toInt()
                else if(i%23==n) 0x80402010.toInt() else 0
            } }
            open(true).use { r -> r.commit(pixels.mapIndexed { n,p -> SparseTileJournal.Edit(SparseTileJournal.Key(n.toLong(),0,0),p) }) }
            for(fast in listOf(false,true)) open(fast=fast).use { r ->
                val out=IntArray(SparseTileJournal.PIXELS)
                for(n in listOf(0,1,2,0,2,1)) {
                    r.readRegion(n.toLong(),0,0,256,256,out);assertArrayEquals(pixels[n],out)
                }
            }
            Log.i("ArtiumDeviceTest","raster decoder reusable raw scratch detached cache pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun devicePackedRasterValidationMatchesScalarForRandomAndBoundaryChannels() {
        val bytes=java.nio.ByteBuffer.allocate(4)
        val random=java.util.Random(834)
        repeat(12000) { n ->
            val pixel=if(n%4==0) 0 else if(n%4==1) random.nextInt() or 0xff000000.toInt()
                else random.nextInt()
            bytes.putInt(0,pixel)
            assertEquals(runCatching { SparseTileJournal.validatePremultiplied(bytes.array(),false) }.isSuccess,
                runCatching { SparseTileJournal.validatePremultiplied(bytes.array(),true) }.isSuccess)
        }
        for(alpha in 0..255) {
            val v=(alpha shl 24) or (alpha shl 16) or (alpha shl 8) or alpha
            bytes.putInt(0,v);SparseTileJournal.validatePremultiplied(bytes.array(),true)
            if(alpha<255) {
                bytes.putInt(0,(alpha shl 24) or (alpha+1))
                assertTrue(runCatching { SparseTileJournal.validatePremultiplied(bytes.array(),true) }.isFailure)
            }
        }
        Log.i("ArtiumDeviceTest","packed raster alpha validation exact scalar parity")
    }

    @Test fun deviceVerifiedRecoveryIndexRestoresExactTailAndHistory() {
        val dir=File(context.cacheDir,"raster-index-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val path=File(dir,"paint.atj");val id=UUID.randomUUID()
            fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(path,40_000,40_000,
                premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,
                recoveryIndex=fast,recoveryIndexMinBytes=0)
            open(true).use { r ->
                val a=r.addLayer("paint");val b=r.addLayer("second")
                repeat(65) { n ->r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(a,0,0),
                    IntArray(SparseTileJournal.PIXELS) { 0xff001100.toInt()+n }))) }
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(b,156,156),IntArray(SparseTileJournal.PIXELS){-1})))
                r.removeLayer(b);assertTrue(r.undo())
            }
            val prefix=path.length()
            val index=File(dir,path.name+".recovery-v1");assertTrue(index.isFile)
            open(fast=false).use { r ->
                assertTrue(r.redo());assertTrue(r.undo())
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xff223344.toInt()})))
            }
            var receipt:SparseTileJournal.CommitReceipt?=null
            open().use { r ->
                assertEquals(prefix,r.recoveredPrefixBytes);receipt=r.commitReceipt()
                val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(0xff223344.toInt(),out[0])
                r.readRegion(1,39_999,39_999,1,1,out);assertEquals(-1,out[0])
                assertTrue(r.canUndo);assertFalse(r.canRedo)
            }
            open().use { r ->
                assertEquals(path.length(),r.recoveredPrefixBytes);assertEquals(receipt,r.commitReceipt())
                assertTrue(r.undo());val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(0xff001140.toInt(),out[0])
                assertTrue(r.redo());r.readRegion(0,0,0,1,1,out);assertEquals(0xff223344.toInt(),out[0])
            }
            Log.i("ArtiumDeviceTest","ATP3 verified recovery index exact prefix tail history pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceAvh4OrderedLinkCommitsWithExactHistoryTargetAndReceipt() {
        val dir=File(context.cacheDir,"ordered-vector-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val path=File(dir,"ink.avdb");val id=UUID.randomUUID()
            val other=MixedOrdering.Receipt(1,UUID.randomUUID())
            val row=record().copy(layerId="lineart")
            var expected:DiskVectorStrokeStore.OrderedState?=null
            DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id,orderedReceipts=true).use { v ->
                assertTrue(runCatching { v.append(listOf(row)) }.isFailure)
                v.append(listOf(row),counterpart=other)
                val first=v.orderedState();val action=first.event!!.historyAction
                assertEquals(1L,first.event.link.ordinal)
                assertTrue(runCatching { v.append(listOf(row),counterpart=other) }.isFailure)
                assertEquals(first,v.orderedState())
                assertTrue(runCatching { v.undo(counterpart=other,expectedHistoryAction=action+1) }.isFailure)
                assertEquals(first,v.orderedState())
                assertTrue(v.undo(counterpart=other,expectedHistoryAction=action))
                assertTrue(v.read("lineart").records.isEmpty())
                assertTrue(v.redo(counterpart=other,expectedHistoryAction=action))
                assertEquals(listOf(row),v.read("lineart").records)
                expected=v.orderedState();assertEquals(3L,expected!!.event!!.link.ordinal)
            }
            val bytes=path.readBytes()
            assertTrue(runCatching { DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).close() }.isFailure)
            assertArrayEquals(bytes,path.readBytes())
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id,orderedReceipts=true).use { v ->
                assertEquals(expected,v.orderedState())
                assertEquals(listOf(row),v.read("lineart").records)
            }
            Log.i("ArtiumDeviceTest","AVH4 atomic ordered link exact target history and receipt reopen")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceAtp4Avh4MixedOrderedPairRecoveryAndHistory() {
        val dir=File(context.cacheDir,"ordered-pair-"+UUID.randomUUID()).apply { mkdir() }
        try {
            val rasterPath=File(dir,"paint.atj");val vectorPath=File(dir,"ink.avdb")
            val rid=UUID.randomUUID();val vid=UUID.randomUUID()
            fun raster(create:Boolean=false)=SparseTileJournal.open(rasterPath,40_000,40_000,premultiplied=true,
                boundIdentity=rid,createBound=create,receiptEnabled=true,orderedReceipts=true,
                recoveryIndex=true,recoveryIndexMinBytes=0)
            fun vector(create:Boolean=false)=if(create) DiskVectorStrokeStore.create(vectorPath,lineartOnly=true,
                historyEnabled=true,boundIdentity=vid,orderedReceipts=true) else DiskVectorStrokeStore.open(vectorPath,
                lineartOnly=true,historyEnabled=true,boundIdentity=vid,orderedReceipts=true)
            val key=SparseTileJournal.Key(0,0,0)
            val row=record().copy(layerId="lineart")
            var action=0L
            raster(true).use { r -> vector(true).use { v ->
                r.addLayer("Paint")
                assertEquals(0L,MixedOrdering.validatePair(r.orderedState(),v.orderedState().stamp))
                r.commit(listOf(SparseTileJournal.Edit(key,IntArray(SparseTileJournal.PIXELS){-1})),
                    counterpart=v.orderedState().stamp.local)
                action=r.orderedHistoryTarget(false)!!
                v.append(listOf(row),counterpart=r.orderedState().local)
                assertEquals(2L,MixedOrdering.validatePair(r.orderedState(),v.orderedState().stamp))
                assertTrue(runCatching { r.undo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=action+1) }.isFailure)
                assertTrue(r.undo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=action))
                assertEquals(3L,MixedOrdering.validatePair(r.orderedState(),v.orderedState().stamp))
            } }
            raster().use { r -> vector().use { v ->
                assertEquals(rasterPath.length(),r.recoveredPrefixBytes)
                assertEquals(1,r.lastOrderedEvent()!!.kind)
                assertEquals(action,r.lastOrderedEvent()!!.historyOffset)
                assertTrue(r.redo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=action))
                assertEquals(4L,MixedOrdering.validatePair(r.orderedState(),v.orderedState().stamp))
                val pixels=IntArray(1);r.readRegion(0,0,0,1,1,pixels);assertEquals(-1,pixels[0])
                assertEquals(listOf(row),v.read("lineart").records)
            } }
            Log.i("ArtiumDeviceTest","ATP4 AVH4 actual ordered pair exact pixels and history index reopen")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceAmb4OrderedMixedWorkerExactReopenAndSafeTailRepair() {
        val dir=File(context.cacheDir,"ordered-worker-"+UUID.randomUUID()+".mixlab")
        try {
            val raster=File(dir,"paint.atj")
            val row=record().copy(layerId="lineart")
            var expected=IntArray(0)
            lateinit var stale:ByteArray
            BoundMixedDocument.create(dir,40_000,40_000,ordered=true).use { d ->
                assertEquals(0L,d.orderedOrdinal())
                fun paint(color:Int)=d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),
                    IntArray(SparseTileJournal.PIXELS){color})))
                paint(-1);stale=raster.readBytes();paint(0xff223344.toInt())
                d.appendVector(listOf(row));assertEquals(3L,d.orderedOrdinal())
                assertTrue(runCatching { d.appendVector(listOf(row)) }.isFailure)
                assertEquals(3L,d.orderedOrdinal())
                val frame=d.render(0,0,512,512)
                try { expected=IntArray(512*512);NativeRasterPixels.read(frame,expected,512) } finally { frame.recycle() }
            }
            assertFalse(File(dir,"actions.amj").exists())
            val stable=raster.readBytes()
            raster.writeBytes(stale);raster.appendBytes(byteArrayOf(1,2,3));val suspect=raster.readBytes()
            assertTrue(runCatching { BoundMixedDocument.open(dir).close() }.isFailure)
            assertArrayEquals(suspect,raster.readBytes())
            raster.writeBytes(stable);raster.appendBytes(byteArrayOf(1,2,3))
            BoundMixedDocument.open(dir).use { d ->
                assertEquals(3L,d.orderedOrdinal())
                val frame=d.render(0,0,512,512)
                try { val pixels=IntArray(512*512);NativeRasterPixels.read(frame,pixels,512);assertArrayEquals(expected,pixels) }
                finally { frame.recycle() }
            }
            assertArrayEquals(stable,raster.readBytes())
            Log.i("ArtiumDeviceTest","AMB4 ordered worker actual mixed pixels and preflight-before-tail-repair")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceBorrowedRasterPrefixMatchesCopiedAcrossSpillAndReopen() {
        val dir=File(context.cacheDir,"compressed-prefix-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=File(dir,"copied.atj");val b=File(dir,"borrowed.atj");val rng=java.util.Random(1432)
            val dense=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){rng.nextInt() or 0xff000000.toInt()}) }
            val sparse=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){n->if(n%113==i) 0x80402010.toInt() else 0}) }
            fun open(path:File,borrow:Boolean)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
                borrowEncodedPrefix=borrow)
            open(a,false).use { old->open(b,true).use { next->
                for(r in listOf(old,next)) {
                    r.commit(dense);val length=r.bytesOnDisk
                    val bad=SparseTileJournal.Edit(SparseTileJournal.Key(0,7,0),IntArray(SparseTileJournal.PIXELS){0x10203040})
                    assertTrue(runCatching { r.commit(dense+bad) }.isFailure)
                    assertEquals(length,r.bytesOnDisk)
                    r.commit(sparse);assertTrue(r.undo());assertTrue(r.redo())
                }
                assertArrayEquals(a.readBytes(),b.readBytes())
            } }
            open(b,true).use { r->
                for(e in sparse) {
                    val out=IntArray(SparseTileJournal.PIXELS)
                    r.readRegion(0,e.key.col*256,0,256,256,out)
                    assertArrayEquals(e.argb,out)
                }
            }
            Log.i("ArtiumDeviceTest","raster borrowed compressed prefix spill and reopen byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceBoundsOnlyDiscoveryMatchesPaintedFootprintsAndJournal() {
        val dir=File(context.cacheDir,"bounds-discovery-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=File(dir,"draw.atj");val b=File(dir,"bounds.atj")
            val types=BrushType.entries.filter { it !in setOf(BrushType.SMUDGE,BrushType.OIL_STYLE) }
            fun open(path:File)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true)
            open(a).use { old->open(b).use { next->
                val slow=SparseTileBrushEngine(old,boundsOnlyDiscovery=false)
                val fast=SparseTileBrushEngine(next,boundsOnlyDiscovery=true)
                for(version in 1..2) for((i,type) in types.withIndex()) {
                    val x=if(i%2==0) 247f else 39_918f;val y=x
                    val pts=listOf(Vec2(x,y),Vec2(x+24,y+12))
                    val row=record().copy(strokeId="bounds-$version-$i",layerId="0",rawPoints=pts.mapIndexed { index,p ->
                        RawStylusPoint(p.x,p.y,index*10L,if(index==0) .2f else .9f,.4f,.5f,StylusToolType.STYLUS)
                    },renderedPoints=pts,style=record().style.copy(brushType=type,brushVersion=version,sizePx=18f),
                        vectorWidths=listOf(8f,29f),isVector=false,clipPolygon=listOf(Vec2(x-1,y-5),Vec2(x+40,y-5),Vec2(x+40,y+40),Vec2(x-1,y+40)))
                    assertEquals(slow.paint(0,row,seed=13),fast.paint(0,row,seed=13))
                    assertArrayEquals(a.readBytes(),b.readBytes())
                }
            } }
            open(a).use { old->open(b).use { next->
                for((x,y) in listOf(0 to 0,39_680 to 39_680)) {
                    val p=IntArray(320*320);val q=IntArray(p.size)
                    old.readRegion(0,x,y,320,320,p);next.readRegion(0,x,y,320,320,q);assertArrayEquals(p,q)
                }
            } }
            Log.i("ArtiumDeviceTest","exact stamp bounds-only discovery all supported brush types and versions byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceOptInDenseStorageIsLosslessAndHonorsQuota() {
        val dir=File(context.cacheDir,"dense-storage-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=File(dir,"baseline.atj");val b=File(dir,"fast.atj");val c=File(dir,"quota.atj")
            val rng=java.util.Random(821)
            val dense=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){rng.nextInt() or 0xff000000.toInt()}) }
            val sparse=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){n->if(n%113==i) 0x80402010.toInt() else 0}) }
            fun open(path:File,fast:Boolean,quota:Long=64L*1024*1024)=SparseTileJournal.open(path,40_000,40_000,
                premultiplied=true,diskBudget=quota,fastDenseStorage=fast)
            open(a,false).use { it.commit(dense) }
            open(c,true,a.length()).use { it.commit(dense) }
            assertArrayEquals(a.readBytes(),c.readBytes())
            open(b,true).use { r->
                r.commit(dense);assertTrue(b.length()>a.length())
                r.commit(sparse);assertTrue(r.undo())
            }
            open(b,false).use { r->
                for(e in dense) {
                    val out=IntArray(SparseTileJournal.PIXELS)
                    r.readRegion(0,e.key.col*256,0,256,256,out);assertArrayEquals(e.argb,out)
                }
                assertTrue(r.redo())
                for(e in sparse) {
                    val out=IntArray(SparseTileJournal.PIXELS)
                    r.readRegion(0,e.key.col*256,0,256,256,out);assertArrayEquals(e.argb,out)
                }
            }
            Log.i("ArtiumDeviceTest","opt-in dense stored zlib exact pixels and tight quota fallback")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceRasterStageBufferReuseSurvivesSpillAndFailedCommit() {
        val dir=File(context.cacheDir,"stage-buffer-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=File(dir,"fresh.atj");val b=File(dir,"reuse.atj");val random=java.util.Random(325)
            val dense=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
            val sparse=listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){-1}))
            fun open(path:File,reuse:Boolean)=SparseTileJournal.open(path,40_000,40_000,
                premultiplied=true,reuseStageMemory=reuse)
            open(a,false).use { old->open(b,true).use { fast->
                for(r in listOf(old,fast)) {
                    r.commit(dense.take(2));r.commit(dense)
                    val before=r.bytesOnDisk
                    assertTrue(runCatching { r.commit(dense+dense.first()) }.isFailure)
                    assertEquals(before,r.bytesOnDisk)
                    r.commit(sparse);r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,1,0),null)))
                    assertTrue(r.undo());assertTrue(r.redo())
                }
                assertArrayEquals(a.readBytes(),b.readBytes())
                assertFalse(dir.listFiles()!!.any { it.extension=="stage" })
            } }
            open(b,true).use { r->
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,0,0,256,256,out);assertArrayEquals(sparse.first().argb,out)
                r.readRegion(0,256,0,256,256,out);assertTrue(out.all { it==0 })
                r.readRegion(0,512,0,256,256,out);assertArrayEquals(dense[2].argb,out)
            }
            Log.i("ArtiumDeviceTest","raster stage memory reuse spill rejection and reopen byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceOptionalDenseMemoryStageMatchesFileSpillAndReopen() {
        val dir=File(context.cacheDir,"dense-memory-stage-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val a=File(dir,"spill.atj");val b=File(dir,"memory.atj");val random=java.util.Random(325)
            val dense=List(7) { i->SparseTileJournal.Edit(SparseTileJournal.Key(0,i,0),
                IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
            fun open(path:File,fast:Boolean)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
                fastDenseStorage=true,denseMemoryStage=fast)
            open(a,false).use { old->open(b,true).use { fast->
                for(r in listOf(old,fast)) {
                    r.commit(dense)
                    val before=r.bytesOnDisk
                    assertTrue(runCatching { r.commit(dense+dense.first()) }.isFailure)
                    assertEquals(before,r.bytesOnDisk)
                    r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){-1})))
                    assertTrue(r.undo());assertTrue(r.redo())
                }
                assertArrayEquals(a.readBytes(),b.readBytes())
            } }
            open(b,true).use { r->
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,0,0,256,256,out);assertTrue(out.all { it==-1 })
                r.readRegion(0,256,0,256,256,out);assertArrayEquals(dense[1].argb,out)
            }
            Log.i("ArtiumDeviceTest","optional dense transient memory stage matches spill and reopen byteIdentical=true")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceCheckpointWorksInPrivateStorageAndIncompleteFilesFailClosed() {
        val dir=File(context.cacheDir,"checkpoint-exclusive-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val source=File(dir,"source.atj");val target=File(dir,"target.atj");val other=File(dir,"exclusive.atj")
            val empty=File(dir,"empty.atj");val incomplete=File(dir,"incomplete.atj")
            fun open(path:File)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true)
            val tile=IntArray(SparseTileJournal.PIXELS){0xff223344.toInt()}
            open(source).use { r->
                r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),tile)))
                val before=source.readBytes()
                r.checkpoint(target);r.checkpoint(other,preferHardLink=false)
                assertArrayEquals(target.readBytes(),other.readBytes())
                assertTrue(runCatching { r.checkpoint(target,preferHardLink=false) }.isFailure)
                assertArrayEquals(before,source.readBytes())
            }
            empty.createNewFile();assertTrue(runCatching { open(empty).close() }.isFailure);assertEquals(0L,empty.length())
            incomplete.writeBytes(other.readBytes().apply { for(i in 0..3) this[i]=0 })
            val bad=incomplete.readBytes()
            assertTrue(runCatching { open(incomplete).close() }.isFailure)
            assertArrayEquals(bad,incomplete.readBytes())
            open(target).use { r->
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,0,0,256,256,out);assertArrayEquals(tile,out)
            }
            Log.i("ArtiumDeviceTest","checkpoint private storage exclusive publish verified source intact and incomplete rejected")
        } finally { dir.deleteRecursively() }
    }

    @Test fun devicePrivateVectorUnusedStampSeedPreservesCanonicalPixels() {
        val file=File(context.cacheDir,"rng-parity-"+UUID.randomUUID()+".avdb")
        try {
            val base=record()
            val types=listOf(BrushType.ROUND_BRUSH,BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER)
            val rows=(1..2).flatMap { version->types.mapIndexed { i,type->
                val pts=base.renderedPoints.map { Vec2(it.x+i*14,it.y+i*5) }
                base.copy(strokeId="rng-$version-$i",layerId="rng",
                    rawPoints=pts.mapIndexed {j,p->RawStylusPoint(p.x,p.y,j*10L,.5f,.3f,.6f,StylusToolType.STYLUS)},
                    renderedPoints=pts,style=base.style.copy(brushType=type,brushVersion=version))
            } }
            DiskVectorStrokeStore.create(file,lineartOnly=true).use { store->
                store.append(rows)
                val old=DiskVectorViewport(store,cacheTiles=0,skipUnusedStampRng=false)
                val fast=DiskVectorViewport(store,cacheTiles=0,skipUnusedStampRng=true)
                for((x,y) in listOf(0 to 0,128 to 128))
                    assertArrayEquals(old.render("rng",x,y,512,512,1024,1024).consume(),
                        fast.render("rng",x,y,512,512,1024,1024).consume())
            }
            Log.i("ArtiumDeviceTest","unused deterministic stamp seed skip canonical pixels identical including grain")
        } finally { file.delete();File(file.path+"-wal").delete();File(file.path+"-shm").delete() }
    }

    @Test fun devicePreparedAppendMatchesLegacyRowsAndAtomicRollback() {
        val a=File(context.cacheDir,"legacy-writes-"+UUID.randomUUID()+".avdb")
        val b=File(context.cacheDir,"prepared-writes-"+UUID.randomUUID()+".avdb")
        val base=record()
        val rows=List(320) { i->
            val x=15f+(i%20)*24;val y=20f+(i/20)*26
            val pts=listOf(Vec2(x,y),Vec2(x+40,y+36),Vec2(x+61,y+47))
            base.copy(strokeId="prepared-$i",layerId="pair",renderedPoints=pts,
                rawPoints=pts.mapIndexed { j,p -> RawStylusPoint(p.x,p.y,j*10L,.7f,.2f,.4f,StylusToolType.STYLUS) })
        }
        try {
            com.pashkite.artium.core.drawing.vector.CompactVectorRecordCodec.Encoder().use { encoder ->
                for(row in rows) {
                    val previous=checkNotNull(com.pashkite.artium.core.drawing.vector.CompactVectorRecordCodec.tryEncode(row))
                    val reused=checkNotNull(encoder.tryEncode(row))
                    assertEquals(previous.rawBytes,reused.rawBytes);assertArrayEquals(previous.bytes,reused.bytes)
                }
            }
            for((file,prepared) in listOf(a to false,b to true)) {
                DiskVectorStrokeStore.create(file,lineartOnly=true,compactPayload=true).use { store ->
                    rows.chunked(128).forEach { store.append(it,preparedWrites=prepared,reuseCompactEncoder=prepared) }
                    val duplicate=rows.first().copy(strokeId="rollback")
                    assertTrue(runCatching { store.append(listOf(duplicate,rows.first()),preparedWrites=prepared,
                        reuseCompactEncoder=prepared) }.isFailure)
                    fun collect(reuse:Boolean,styles:Boolean):List<StrokeRecord> {
                        val result=ArrayList<StrokeRecord>();var token:DiskVectorStrokeStore.PageToken?=null
                        do { val page=store.read("pair",token=token,reuseCompactDecoder=reuse,cacheCompactStyles=styles);result+=page.records;token=page.next } while(token!=null)
                        return result
                    }
                    assertEquals(rows,collect(false,false));assertEquals(rows,collect(true,false));assertEquals(rows,collect(true,true))
                }
            }
            DiskVectorStrokeStore.open(a,lineartOnly=true,compactPayload=true).use { old ->
                DiskVectorStrokeStore.open(b,lineartOnly=true,compactPayload=true).use { fast ->
                    assertArrayEquals(DiskVectorViewport(old,reuseCompactDecoder=false).render("pair",0,0,512,512,1024,1024).consume(),
                        DiskVectorViewport(fast,reuseCompactDecoder=true).render("pair",0,0,512,512,1024,1024).consume())
                    assertArrayEquals(DiskVectorViewport(fast,reuseCompactDecoder=true,cacheCompactStyles=false)
                        .render("pair",0,0,512,512,1024,1024).consume(),
                        DiskVectorViewport(fast,reuseCompactDecoder=true,cacheCompactStyles=true)
                        .render("pair",0,0,512,512,1024,1024).consume())
                }
            }
            Log.i("ArtiumDeviceTest","prepared vector append and reused compact encoder exact records rollback reopen and canonical pixels")
            Log.i("ArtiumDeviceTest","compact page decoder reuse exact records and canonical pixels")
            Log.i("ArtiumDeviceTest","bounded immutable compact style cache exact records and canonical pixels")
        } finally {
            for(file in listOf(a,b)) { file.delete();File(file.path+"-wal").delete();File(file.path+"-shm").delete() }
        }
    }

    @Test fun deviceParallelColdTilesMatchSequentialPagesAndCancellation() {
        val file=File(context.cacheDir,"cold-pair-"+UUID.randomUUID()+".avdb")
        try {
            val base=record()
            val types=listOf(BrushType.ROUND_BRUSH,BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER)
            val rows=List(320) { i->
                val x=15f+(i%20)*25;val y=15f+(i/20)*27
                val pts=listOf(Vec2(x,y),Vec2(x+42,y+36),Vec2(x+67,y+45))
                base.copy(strokeId="parallel-$i",layerId="pair",
                    rawPoints=pts.mapIndexed {j,p->RawStylusPoint(p.x,p.y,j*10L,.5f,.3f,.6f,StylusToolType.STYLUS)},
                    renderedPoints=pts,style=base.style.copy(brushType=types[i%4],brushVersion=if(i%3==0) 1 else 2))
            }
            DiskVectorStrokeStore.create(file,lineartOnly=true).use { store->
                store.append(rows)
                val old=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false)
                val fast=DiskVectorViewport(store,cacheTiles=32,prefetchColdTiles=false,parallelColdTiles=true)
                val owner=Thread.currentThread()
                val expected=old.render("pair",0,0,512,512,1024,1024).consume()
                val actual=fast.render("pair",0,0,512,512,1024,1024){assertSame(owner,Thread.currentThread());true}.consume()
                assertArrayEquals(expected,actual);assertEquals(4,fast.lastParallelTiles)
                assertEquals(4,fast.lastPlannedTiles)
                assertEquals(4,fast.lastSharedPlanTiles)
                val separate=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=true,
                    plannedColdPages=true,sharedColdPairPages=false)
                assertArrayEquals(actual,separate.render("pair",0,0,512,512,1024,1024).consume())
                assertEquals(0,separate.lastSharedPlanTiles)
                Log.i("ArtiumDeviceTest","shared adjacent cold metadata page plan exact canonical pixels")
                val legacyParallel=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,
                    parallelColdTiles=true,plannedColdPages=false)
                assertArrayEquals(actual,legacyParallel.render("pair",0,0,512,512,1024,1024).consume())
                assertEquals(0,legacyParallel.lastPlannedTiles)
                Log.i("ArtiumDeviceTest","bounded cold metadata page plan vs legacy parallel exact canonical pixels")
                assertArrayEquals(expected,fast.render("pair",0,0,512,512,1024,1024).consume())
                assertEquals(0,fast.lastParallelTiles)
                val cancelled=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=true)
                var checks=0
                assertTrue(runCatching { cancelled.render("pair",0,0,512,512,1024,1024){++checks<40}.recycle() }.exceptionOrNull()
                    is java.util.concurrent.CancellationException)
                assertArrayEquals(expected,cancelled.render("pair",0,0,512,512,1024,1024).consume())
            }
            Log.i("ArtiumDeviceTest","bounded parallel cold vector pages and cancellation exact canonical pixels")
        } finally { file.delete();File(file.path+"-wal").delete();File(file.path+"-shm").delete() }
    }

    @Test fun deviceBoundMixedParallelColdOptInReopensExactComposite() {
        val path=File(context.cacheDir,"parallel-"+UUID.randomUUID()+".mixlab")
        try {
            val base=record()
            val rows=List(320) { i->
                val x=15f+(i%20)*25;val y=15f+(i/20)*27
                val pts=listOf(Vec2(x,y),Vec2(x+42,y+36),Vec2(x+67,y+45))
                base.copy(strokeId="mixed-parallel-$i",layerId="lineart",
                    rawPoints=pts.mapIndexed {j,p->RawStylusPoint(p.x,p.y,j*10L,.5f,.3f,.6f,StylusToolType.STYLUS)},
                    renderedPoints=pts)
            }
            lateinit var expected:IntArray
            BoundMixedDocument.create(path,40_000,40_000,ordered=true).use { d->
                d.commitRaster(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xffaa9988.toInt()})))
                d.appendVector(rows)
                expected=d.render(0,0,512,512).consume()
            }
            BoundMixedDocument.open(path,parallelVectorColdTiles=true).use { d->
                assertArrayEquals(expected,d.render(0,0,512,512).consume())
            }
            Log.i("ArtiumDeviceTest","bound mixed parallel cold opt-in reopened exact composite")
        } finally { path.deleteRecursively() }
    }

    @Test fun deviceBoundVectorDerivedSnapshotReopenAndStaleReceipt() {
        val dir=File(context.cacheDir,"vector-snapshot-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val path=File(dir,"source.avdb");val cache=File(dir,"snapshot.vtc");val id=UUID.randomUUID()
            val base=record()
            val rows=List(180) { i->
                val x=15f+(i%15)*30;val y=15f+(i/15)*30
                val pts=listOf(Vec2(x,y),Vec2(x+52,y+40),Vec2(x+67,y+55))
                base.copy(strokeId="snapshot-$i",layerId="v",
                    rawPoints=pts.mapIndexed {j,p->RawStylusPoint(p.x,p.y,j*10L,.5f,.3f,.6f,StylusToolType.STYLUS)},
                    renderedPoints=pts)
            }
            lateinit var expected:IntArray
            DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
                s.append(rows)
                val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=cache)
                expected=v.render("v",0,0,512,512,1024,1024).consume()
                assertTrue(v.persistCurrentTiles())
            }
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
                val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=cache)
                val expectedQuarter=IntArray(256*256){i->expected[(i/256)*512+i%256]}
                assertArrayEquals(expectedQuarter,v.render("v",0,0,256,256,1024,1024).consume())
                assertEquals(1,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
                val mtime=cache.lastModified()
                assertTrue(v.persistCurrentTiles());assertEquals(mtime,cache.lastModified())
                assertArrayEquals(expected,v.render("v",0,0,512,512,1024,1024).consume())
                assertEquals(4,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
            }
            java.io.RandomAccessFile(cache,"rw").use { file->
                val offset=file.length()-100
                file.seek(offset);val value=file.read();file.seek(offset);file.write(value xor 1)
            }
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
                val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=cache)
                assertArrayEquals(expected,v.render("v",0,0,512,512,1024,1024).consume())
                assertEquals(3,v.lastRestoredSnapshotTiles);assertEquals(1,v.lastRenderedTiles)
                s.append(listOf(rows.first().copy(strokeId="new-snapshot-receipt")))
            }
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
                val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=cache)
                val fresh=DiskVectorViewport(s,cacheTiles=0)
                assertArrayEquals(fresh.render("v",0,0,512,512,1024,1024).consume(),v.render("v",0,0,512,512,1024,1024).consume())
                assertEquals(0,v.lastRestoredSnapshotTiles);assertTrue(v.lastRenderedTiles>0)
            }
            Log.i("ArtiumDeviceTest","bound vector derived tile snapshot exact lazy reopen, corrupt tile fallback and stale receipt rejected")
        } finally { dir.deleteRecursively() }
    }
    @Test fun deviceBoundSnapshotCarriesOnlyProvedUnchangedTilesAfterEdit() {
        val dir=File(context.cacheDir,"snapshot-edit-"+UUID.randomUUID()).apply { mkdirs() }
        try {
            val source=File(dir,"source.avdb");val cache=File(dir,"snapshot.vtc");val id=UUID.randomUUID()
            val positions=listOf(0,4096,8192,12288);val base=record()
            fun stroke(i:Int,x:Int):StrokeRecord {
                val pts=listOf(Vec2(x+16f,20f),Vec2(x+180f,180f))
                return base.copy(strokeId="snapshot-edit-$i",layerId="v",
                    rawPoints=pts.mapIndexed {j,p->RawStylusPoint(p.x,p.y,j*10L,.5f,.3f,.6f,StylusToolType.STYLUS)},
                    renderedPoints=pts)
            }
            fun read(v:DiskVectorViewport,x:Int)=v.render("v",x,0,256,256,16384,1024).consume()
            DiskVectorStrokeStore.create(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
                s.append(positions.mapIndexed(::stroke))
                val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=cache)
                positions.forEach {read(v,it)};assertTrue(v.persistCurrentTiles())
            }
            DiskVectorStrokeStore.open(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
                val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=cache)
                read(v,0);assertEquals(1,v.lastRestoredSnapshotTiles)
                s.append(listOf(stroke(9,0)))
                assertArrayEquals(read(DiskVectorViewport(s,cacheTiles=0),4096),read(v,4096))
                assertEquals(0,v.lastRenderedTiles);assertTrue(v.persistCurrentTiles())
            }
            DiskVectorStrokeStore.open(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
                val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=cache)
                val fresh=DiskVectorViewport(s,cacheTiles=0)
                positions.drop(1).forEach {x->assertArrayEquals(read(fresh,x),read(v,x));assertEquals(0,v.lastRenderedTiles)}
                assertEquals(3,v.lastRestoredSnapshotTiles)
                assertArrayEquals(read(fresh,0),read(v,0));assertEquals(1,v.lastRenderedTiles)
            }
            Log.i("ArtiumDeviceTest","bound snapshot localized edit preserves only proved unchanged tiles exact reopen")
        } finally { dir.deleteRecursively() }
    }

    @Test fun deviceCompactLineartOptInReopensExactRecordsAndPixels() {
        val dir=File(context.cacheDir,"compact-lineart-"+UUID.randomUUID()).apply {mkdirs()}
        try {
            val legacy=File(dir,"legacy.avdb");val compact=File(dir,"compact.avdb")
            val base=record()
            val rows=List(180){i->base.copy(strokeId="compact-$i",createdAtMs=i.toLong())}
            DiskVectorStrokeStore.create(legacy,lineartOnly=true).use {it.append(rows)}
            DiskVectorStrokeStore.create(compact,lineartOnly=true,compactPayload=true).use {it.append(rows)}
            assertTrue(runCatching{DiskVectorStrokeStore.open(compact,lineartOnly=true).close()}.isFailure)
            assertTrue(runCatching{DiskVectorStrokeStore.open(legacy,lineartOnly=true,compactPayload=true).close()}.isFailure)
            DiskVectorStrokeStore.open(legacy,lineartOnly=true).use {a->
              DiskVectorStrokeStore.open(compact,lineartOnly=true,compactPayload=true).use {b->
                var ap:DiskVectorStrokeStore.PageToken?=null;var bp:DiskVectorStrokeStore.PageToken?=null;var count=0
                do{
                    val aa=a.read(base.layerId,token=ap);val bb=b.read(base.layerId,token=bp)
                    assertEquals(aa.records,bb.records);count+=aa.records.size
                    ap=aa.next;bp=bb.next;assertEquals(ap==null,bp==null)
                }while(ap!=null)
                assertEquals(rows.size,count)
                assertArrayEquals(DiskVectorViewport(a,cacheTiles=0).render(base.layerId,0,0,512,512,1024,1024).consume(),
                    DiskVectorViewport(b,cacheTiles=0).render(base.layerId,0,0,512,512,1024,1024).consume())
              }
            }
            Log.i("ArtiumDeviceTest","compact private lineart explicit mode exact records and canonical pixels reopened")
        }finally{dir.deleteRecursively()}
    }

    @Test fun deviceCompactOrderedBoundPairMatchesLegacyAndReopens() {
        val root=File(context.cacheDir,"compact-ordered-"+UUID.randomUUID()).apply{mkdirs()}
        try{
            val legacy=File(root,"legacy.mixlab");val compact=File(root,"compact.mixlab")
            val row=record().copy(strokeId="compact-bound",layerId="lineart")
            val edit=SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),IntArray(SparseTileJournal.PIXELS){0xff557799.toInt()})
            lateinit var expected:IntArray
            BoundMixedDocument.create(legacy,40000,40000,ordered=true).use{a->
              BoundMixedDocument.create(compact,40000,40000,ordered=true,compactVectorPayload=true,persistVectorTiles=true).use{b->
                a.commitRaster(listOf(edit));b.commitRaster(listOf(edit))
                a.appendVector(listOf(row));b.appendVector(listOf(row))
                assertEquals(2L,b.orderedOrdinal())
                expected=a.render(0,0,512,512).consume();assertArrayEquals(expected,b.render(0,0,512,512).consume())
              }
            }
            assertEquals(0x414d4235,java.nio.ByteBuffer.wrap(File(compact,"binding.amb").readBytes()).int)
            BoundMixedDocument.open(compact,persistVectorTiles=true).use{b->
                assertEquals(2L,b.orderedOrdinal());assertArrayEquals(expected,b.render(0,0,512,512).consume())
            }
            Log.i("ArtiumDeviceTest","compact AMB5 ordered bound pair exact canonical composite reopen")
        }finally{root.deleteRecursively()}
    }

}
