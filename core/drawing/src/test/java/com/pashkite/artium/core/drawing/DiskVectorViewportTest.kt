package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Matrix
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.drawing.vector.VectorViewportAdmission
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class DiskVectorViewportTest {
    @get:Rule val dir=TemporaryFolder()
    private fun stroke(id: String, pts: List<Vec2>, color: Long, type: BrushType=BrushType.ROUND_BRUSH,
                       width: Float=18f): StrokeRecord=StrokeRecord(id,"v",
        pts.mapIndexed { i,p-> RawStylusPoint(p.x,p.y,i.toLong(),.9f,1.2f,.5f,StylusToolType.STYLUS) },
        pts,StrokeStyle(type.name,type,brushVersion=2,colorArgb=color,sizePx=width,opacity=.75f),
        isVector=true,vectorWidths=pts.map { width },createdAtMs=0)

    @Test fun indexedCanonicalTilesEqualBruteForceAndPanOverlapDoesNotChangePixels() {
        val records=listOf(
            stroke("outside",listOf(Vec2(690f,550f),Vec2(690f,1020f)),0xffa01030, width=64f),
            stroke("across",listOf(Vec2(20f,820f),Vec2(1590f,820f)),0xff0066ff,width=27f),
            stroke("tilt",listOf(Vec2(810f,750f),Vec2(850f,910f)),0xff004422,BrushType.PENCIL,32f),
            stroke("other",listOf(Vec2(20f,20f),Vec2(30f,30f)),0xff000000)
        ) + List(140) { i ->
            val x=700f+(i%20)*7; val y=700f+(i/20)*20
            stroke("page-$i",listOf(Vec2(x,y),Vec2(x+16,y+10)),0xff225577,width=5f)
        }
        val full=Bitmap.createBitmap(1600,1600,Bitmap.Config.ARGB_8888)
        try {
            records.forEach { StrokeRasterizer.renderStroke(full,it,onStampBounds={_,_,r ->
                assertTrue(r<VectorViewportAdmission.MARGIN)
            }) }
            val file=File(dir.root,"lineart.avdb")
            DiskVectorStrokeStore.create(file,lineartOnly=true).use { it.append(records) }
            DiskVectorStrokeStore.open(file,lineartOnly=true).use { s ->
                val viewport=DiskVectorViewport(s)
                fun read(left:Int,top:Int,w:Int,h:Int):IntArray {
                    val rendered=viewport.render("v",left,top,w,h,1600,1600)
                    try { return IntArray(w*h).also { NativeRasterPixels.read(rendered,it,w) } }
                    finally { rendered.recycle() }
                }
                val side=DiskVectorViewport.SIDE
                val col=3;val row=3;val left=col*side;val top=row*side
                val a=VectorViewportAdmission.MARGIN
                val x0=left-a;val y0=top-a
                val brute=Bitmap.createBitmap(side+2*a,side+2*a,Bitmap.Config.ARGB_8888)
                try {
                    // Same fixed scratch coordinates, WITHOUT spatial culling or paging.
                    val transform=Matrix().apply { setTranslate(-x0.toFloat(),-y0.toFloat()) }
                    records.forEach { StrokeRasterizer.renderStroke(brute,it,transform=transform) }
                    val expected=IntArray(side*side)
                    NativeRasterPixels.read(brute,expected,side,a,a,side,side)
                    assertArrayEquals(expected,read(left,top,side,side))
                } finally { brute.recycle() }
                val aView=read(700,700,220,220)
                val bView=read(740,750,220,220)
                for(y in 750 until 920) for(x in 740 until 920) {
                    assertEquals(aView[(y-700)*220+x-700],bView[(y-750)*220+x-740])
                }
                // Diagnose (do not claim) equality to conventional full-surface rasterization.
                // Skia coverage on different translated surfaces is not byte-identical.
                val old=IntArray(220*220)
                NativeRasterPixels.read(full,old,220,700,700,220,220)
                var different=0;var maxDelta=0
                for(i in old.indices) {
                    if(old[i]!=aView[i]) different++
                    for(shift in listOf(0,8,16,24)) {
                        val delta=kotlin.math.abs((old[i] ushr shift and 255)-(aView[i] ushr shift and 255))
                        maxDelta=maxOf(maxDelta,delta)
                    }
                }
                println("conventional vs canonical: $different/${old.size} pixels differ; max premul channel delta=$maxDelta")
                // Bound this fixture's known rasterization delta; not a universal compatibility promise.
                assertTrue("premultiplied channel difference unexpectedly increased",maxDelta<=16)
                assertTrue(aView.any { it ushr 24 != 0 })
                val before=read(700,700,220,220)
                s.remove("page-0")
                assertFalse(before.contentEquals(read(700,700,220,220)))
            }
        } finally { full.recycle() }
    }

    @Test fun stampCentreCullingKeepsLongStrokePhaseAndLegacyPixels() {
        val left=1024; val top=1024; val side=256; val apron=VectorViewportAdmission.MARGIN
        val records=listOf(BrushType.ROUND_BRUSH,BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER)
            .flatMapIndexed { index,type ->
                val pts=List(48) { i ->
                    val t=i/47f
                    Vec2(20f+2000f*t,900f+500f*t+60f*kotlin.math.sin(t*12f+index))
                }
                listOf(stroke("long-$index",pts,0xff334455,type,width=18f),
                    stroke("legacy-$index",pts.map { it.copy(y=it.y+4f) },0xff774433,type,width=9f)
                        .let { it.copy(style=it.style.copy(brushVersion=1)) })
            }
        val dirFile=File(dir.root,"long-cull.avdb")
        DiskVectorStrokeStore.create(dirFile,lineartOnly=true).use { s ->
            s.append(records)
            val reference=Bitmap.createBitmap(side+2*apron,side+2*apron,Bitmap.Config.ARGB_8888)
            val actual=DiskVectorViewport(s).render("v",left,top,side,side,2400,2400)
            try {
                val transform=Matrix().apply { setTranslate((apron-left).toFloat(),(apron-top).toFloat()) }
                records.forEach { StrokeRasterizer.renderStroke(reference,it,transform=transform) }
                val expected=IntArray(side*side)
                NativeRasterPixels.read(reference,expected,side,apron,apron,side,side)
                val found=IntArray(side*side)
                NativeRasterPixels.read(actual,found,side)
                assertTrue(expected.any { it ushr 24 !=0 })
                assertArrayEquals(expected,found)
            } finally { reference.recycle();actual.recycle() }
        }
    }

    @Test fun oneViewportReusesDecodedRecordsButNeverAfterAnEdit() {
        val file=File(dir.root,"memo.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
            val r=stroke("diagonal",listOf(Vec2(100f,100f),Vec2(410f,410f)),0xff112233,width=12f)
            store.append(listOf(r))
            val fast=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false)
            val slow=DiskVectorViewport(store,cacheTiles=0,decodeMemoBytes=0,prefetchColdTiles=false)
            fun read(view:DiskVectorViewport):IntArray {
                val b=view.render("v",0,0,512,512,40_000,40_000)
                return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } }
                finally { b.recycle() }
            }
            val before=read(fast)
            assertArrayEquals(read(slow),before)
            assertTrue(fast.lastReusedRecords>0)
            assertEquals(1,fast.lastDecodedRecords)
            assertTrue(slow.lastDecodedRecords>fast.lastDecodedRecords)
            assertEquals(0,slow.lastReusedRecords)
            store.replace(r.copy(style=r.style.copy(colorArgb=0xffaa3311)))
            val after=read(fast)
            assertArrayEquals(read(slow),after)
            assertFalse(before.contentEquals(after))
            assertTrue(store.undo())
            assertArrayEquals(before,read(fast))
        }
    }

    @Test fun dirtyFootprintsPreserveUnchangedTilesAndCheckOldAndNewLayers() {
        val file=File(dir.root,"dirty.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true).use { store ->
            val cached=DiskVectorViewport(store)
            fun draw(view:DiskVectorViewport,layer:String="v"):IntArray {
                val b=view.render(layer,0,0,512,512,40_000,40_000)
                try { return IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } }
                finally { b.recycle() }
            }
            fun matching(layer:String="v") {
                val actual=draw(cached,layer)
                assertArrayEquals(draw(DiskVectorViewport(store,cacheTiles=0),layer),actual)
            }
            draw(cached); assertEquals(4,cached.lastRenderedTiles)
            draw(cached,"other"); assertEquals(4,cached.lastRenderedTiles)
            val a=stroke("a",listOf(Vec2(75f,80f),Vec2(110f,80f)),0xff102030,width=4f)
            store.append(listOf(a))
            matching(); assertEquals(1,cached.lastRenderedTiles)
            matching("other"); assertEquals(0,cached.lastRenderedTiles)
            // Both old and new tiles must change, not just the destination.
            val b=a.copy(renderedPoints=listOf(Vec2(400f,410f),Vec2(430f,410f)))
            store.replace(b)
            matching(); assertEquals(2,cached.lastRenderedTiles)
            store.replace(b.copy(layerId="other"))
            matching(); assertEquals(1,cached.lastRenderedTiles)
            matching("other"); assertEquals(1,cached.lastRenderedTiles)
            store.remove("a")
            matching("other"); assertEquals(1,cached.lastRenderedTiles)
            // A remote edit and even an increased layer-wide brush margin cannot change
            // existing canonical tiles whose geometry is far away.
            val wide=stroke("remote",listOf(Vec2(12_000f,12_000f),Vec2(12_050f,12_060f)),
                0xff000000,BrushType.PENCIL,64f)
            store.append(listOf(wide)); matching(); assertEquals(0,cached.lastRenderedTiles)
            // Centerline remains in the left tile, but the tilted/wide paint reaches right.
            val crossing=stroke("crossing",listOf(Vec2(254f,100f),Vec2(254f,130f)),
                0xff995500,BrushType.ROUND_BRUSH,20f)
            store.append(listOf(crossing)); matching(); assertEquals(2,cached.lastRenderedTiles)
            val rev=store.currentRevision()
            assertTrue(runCatching { store.append(listOf(wide.copy(strokeId="new"),wide)) }.isFailure)
            assertEquals(rev,store.currentRevision()); matching(); assertEquals(0,cached.lastRenderedTiles)
            // More commits than the bounded journal: full invalidation, never stale pixels.
            repeat(33) { store.append(listOf(wide.copy(strokeId="far-$it"))) }
            matching(); assertEquals(4,cached.lastRenderedTiles)
        }
    }

    @Test fun generalStoresAndUnsupportedStrokesAreRejectedWithoutPartialWrites() {
        val file=File(dir.root,"general.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            assertTrue(runCatching { DiskVectorViewport(s) }.isFailure)
        }
        assertTrue(runCatching { DiskVectorStrokeStore.open(file,lineartOnly=true) }.isFailure)
        val lineart=File(dir.root,"lineart.avdb")
        val ok=stroke("ok",listOf(Vec2(39_900f,39_900f),Vec2(39_950f,39_950f)),0xff332211)
        DiskVectorStrokeStore.create(lineart,lineartOnly=true).use { s ->
            val invalid=ok.copy(strokeId="invalid",style=ok.style.copy(brushType=BrushType.SMUDGE))
            assertTrue(runCatching { s.append(listOf(ok,invalid)) }.isFailure)
            assertTrue(s.read("v").records.isEmpty())
            s.append(listOf(ok))
            assertTrue(runCatching { s.replace(ok.copy(style=ok.style.copy(sizePx=300f))) }.isFailure)
            assertEquals(ok,s.read("v").records.single())
            val result=DiskVectorViewport(s).render("v",39_880,39_880,120,120,40_000,40_000)
            try { assertTrue(result.getPixel(39,39) ushr 24 != 0) } finally { result.recycle() }
        }
        assertTrue(runCatching { DiskVectorStrokeStore.open(lineart) }.isFailure)
    }
    @Test fun cancelledRenderNeverCachesPartialTileAndAsyncLatestMatchesReference() {
        val file=File(dir.root,"async.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true).use { store ->
            val records=List(150) { i ->
                val x=50f+(i%10)*10; val y=50f+(i/10)*10
                stroke("async-$i",listOf(Vec2(x,y),Vec2(x+20,y+5)),0xff445577,width=5f)
            }
            store.append(records)
            val viewport=DiskVectorViewport(store)
            var checks=0
            assertThrows(java.util.concurrent.CancellationException::class.java) {
                viewport.render("v",0,0,512,512,40_000,40_000) { ++checks<20 }
            }
            fun pixels(b:Bitmap):IntArray = try {
                IntArray(b.width*b.height).also { NativeRasterPixels.read(b,it,b.width) }
            } finally { b.recycle() }
            val reference=DiskVectorViewport(store,cacheTiles=0)
            assertArrayEquals(pixels(reference.render("v",0,0,512,512,40_000,40_000)),
                pixels(viewport.render("v",0,0,512,512,40_000,40_000)))
            val async=com.pashkite.artium.core.drawing.vector.AsyncDiskVectorViewport(store)
            try {
                val old=async.submit(com.pashkite.artium.core.drawing.vector.AsyncDiskVectorViewport.Query(
                    "v",512,512,512,512,40_000,40_000))
                val latest=async.submit(com.pashkite.artium.core.drawing.vector.AsyncDiskVectorViewport.Query(
                    "v",0,0,512,512,40_000,40_000))
                assertNull(async.poll(old))
                val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
                var result=async.poll(latest)
                while(result==null && System.nanoTime()<deadline) {
                    Thread.sleep(2);result=async.poll(latest)
                }
                if(result is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Failure)
                    throw result.error
                assertTrue(result is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success)
                val bitmap=(result as com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success<Bitmap>).value
                assertArrayEquals(pixels(reference.render("v",0,0,512,512,40_000,40_000)),pixels(bitmap))
            } finally {
                async.close()
                assertTrue(async.awaitTermination(10,java.util.concurrent.TimeUnit.SECONDS))
            }
        }
    }

    @Test fun durableUndoRedoRestoresOverlappingPaintAndInvalidatesOnlyDirtyTile() {
        val file=File(dir.root,"paint-history.avdb")
        val a=stroke("a",listOf(Vec2(80f,80f),Vec2(150f,150f)),0xffaa0000,width=20f)
        val b=stroke("b",listOf(Vec2(80f,150f),Vec2(150f,80f)),0xff0000aa,width=20f)
        val c=stroke("c",listOf(Vec2(60f,110f),Vec2(180f,110f)),0xff00aa00,width=20f)
        fun pixels(renderer:DiskVectorViewport):IntArray {
            val bitmap=renderer.render("v",0,0,512,512,40_000,40_000)
            return try { IntArray(512*512).also { NativeRasterPixels.read(bitmap,it,512) } }
            finally { bitmap.recycle() }
        }
        lateinit var original:IntArray
        lateinit var removed:IntArray
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
            store.append(listOf(a,b,c))
            val view=DiskVectorViewport(store,reuseHistoryStates=false)
            original=pixels(view)
            store.remove(b.strokeId)
            removed=pixels(view)
            assertFalse(original.contentEquals(removed))
            assertTrue(store.undo())
            assertArrayEquals(original,pixels(view))
            assertEquals(1,view.lastRenderedTiles)
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { store ->
            val view=DiskVectorViewport(store,reuseHistoryStates=false)
            assertArrayEquals(original,pixels(view))
            assertTrue(store.redo())
            assertArrayEquals(removed,pixels(view))
            assertEquals(1,view.lastRenderedTiles)
            assertTrue(store.undo())
            assertArrayEquals(original,pixels(view))
            assertEquals(1,view.lastRenderedTiles)
        }
    }

    @Test fun appendReplayMatchesFullCanonicalAcrossBrushesAndHistory() {
        val file=File(dir.root,"append-cache.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
            val cached=DiskVectorViewport(store)
            val full=DiskVectorViewport(store,cacheTiles=0)
            fun draw(view:DiskVectorViewport):IntArray {
                val b=view.render("v",128,128,512,512,40_000,40_000)
                return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
            }
            val old=List(100) { i ->
                stroke("old-$i",listOf(Vec2(210f+i%16,220f+i%13),Vec2(310f,320f)),0xff183050,width=5f)
            }
            store.append(old)
            assertArrayEquals(draw(full),draw(cached))
            val styles=listOf(BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.INK_PEN,BrushType.MARKER)
            styles.forEachIndexed { i,type ->
                val a=stroke("a-$i",listOf(Vec2(20f,230f),Vec2(810f,310f)),0x99cc5511,type,20f)
                val b=a.copy(strokeId="legacy-$i",style=a.style.copy(brushVersion=1),
                    clipPolygon=listOf(Vec2(100f,100f),Vec2(600f,100f),Vec2(600f,600f)))
                store.append(listOf(a,b))
                assertArrayEquals(draw(full),draw(cached))
                assertTrue(cached.lastReplayedTiles>0)
                assertTrue(cached.lastDecodedRecords<=2)
            }
            store.append(listOf(old.last().copy(strokeId="cancel")))
            var checks=0
            assertThrows(java.util.concurrent.CancellationException::class.java) {
                cached.render("v",128,128,512,512,40_000,40_000) { ++checks<5 }
            }
            assertArrayEquals(draw(full),draw(cached))
            assertTrue(store.undo())
            assertArrayEquals(draw(full),draw(cached))
            assertEquals(0,cached.lastReplayedTiles)
            assertTrue(store.redo())
            assertArrayEquals(draw(full),draw(cached))
            assertEquals(0,cached.lastReplayedTiles)
            store.replace(old.first().copy(style=old.first().style.copy(colorArgb=0xff112244)))
            store.append(listOf(old.last().copy(strokeId="after-replace")))
            assertArrayEquals(draw(full),draw(cached))
            assertEquals(0,cached.lastReplayedTiles)
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { store ->
            val fresh=DiskVectorViewport(store)
            val b=fresh.render("v",128,128,512,512,40_000,40_000)
            b.recycle()
            assertEquals(0,fresh.lastReplayedTiles)
        }
    }
    @Test fun verifiedHistoryStatesReuseTilesWithoutReusingForkedActionIds() {
        val file=File(dir.root,"state-cache.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
            val cached=DiskVectorViewport(store,cacheTiles=12)
            val cold=DiskVectorViewport(store,cacheTiles=0)
            fun draw(view:DiskVectorViewport):IntArray {
                val b=view.render("v",0,0,512,512,40_000,40_000)
                return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
            }
            fun equal():IntArray=draw(cached).also { assertArrayEquals(draw(cold),it);assertTrue(cached.retainedTileCount<=12) }
            val a=List(120) { i -> stroke("dense-$i",listOf(Vec2(55f+i%20,65f+i%17),Vec2(205f,212f)),0xff331144,width=5f) }
            store.append(a); val original=equal();val stateA=store.currentRenderState()
            val b=a.first().copy(strokeId="tail",style=a.first().style.copy(colorArgb=0xffee6633))
            store.append(listOf(b)); val painted=equal();val stateB=store.currentRenderState()
            assertFalse(original.contentEquals(painted));assertNotEquals(stateA,stateB)
            repeat(12) {
                assertTrue(store.undo());assertEquals(stateA,store.currentRenderState());assertArrayEquals(original,equal())
                assertEquals(0,cached.lastRenderedTiles);assertTrue(cached.lastHistoryTiles>0)
                assertTrue(store.redo());assertEquals(stateB,store.currentRenderState());assertArrayEquals(painted,equal())
                assertEquals(0,cached.lastRenderedTiles);assertTrue(cached.lastHistoryTiles>0)
            }
            assertTrue(store.undo());assertArrayEquals(original,equal())
            val branch=b.copy(style=b.style.copy(colorArgb=0xff3366ee))
            store.append(listOf(branch));val fork=equal();val forkState=store.currentRenderState()
            assertNotEquals(stateB,forkState);assertFalse(painted.contentEquals(fork));assertFalse(store.redo())
            assertTrue(store.undo());assertArrayEquals(original,equal())
            assertTrue(store.redo());assertArrayEquals(fork,equal())
            // Failed duplicate transaction has no render-state advance.
            val rev=store.currentRevision()
            assertTrue(runCatching { store.append(listOf(branch)) }.isFailure)
            assertEquals(forkState,store.currentRenderState());assertEquals(rev,store.currentRevision())
            assertArrayEquals(fork,equal())
            // Replace / delete restore via exact durable history, not append proof.
            store.replace(branch.copy(style=branch.style.copy(colorArgb=0xff44bb11)));val changed=equal()
            assertFalse(fork.contentEquals(changed));assertTrue(store.undo());assertArrayEquals(fork,equal())
            assertTrue(store.redo());assertArrayEquals(changed,equal())
            store.remove(branch.strokeId);val gone=equal()
            assertTrue(store.undo());assertArrayEquals(changed,equal())
            assertTrue(store.redo());assertArrayEquals(gone,equal())
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { store ->
            // Initial identity starts fresh; unknown durable edges acquire unique runtime IDs.
            val a=store.currentRenderState();assertTrue(store.undo());val b=store.currentRenderState()
            assertNotEquals(a,b);assertTrue(store.redo());assertEquals(a,store.currentRenderState())
            assertTrue(store.undo());assertEquals(b,store.currentRenderState())
        }
    }
    @Test fun nativePackedTransfersEqualBytePathIncludingOddEdgeAndStride() {
        val random=kotlin.random.Random(314)
        val w=257;val h=191;val stride=w+7;val offset=3
        val data=IntArray(offset+stride*h) {
            val a=random.nextInt(256)
            (a shl 24) or (random.nextInt(a+1) shl 16) or (random.nextInt(a+1) shl 8) or random.nextInt(a+1)
        }
        val a=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {
            NativeRasterPixels.write(a,data,stride,offset,fast=false)
            NativeRasterPixels.write(b,data,stride,offset,fast=true)
            fun bytes(bitmap:Bitmap)=ByteArray(bitmap.byteCount).also { bitmap.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(it)) }
            assertArrayEquals(bytes(a),bytes(b))
            val expected=IntArray(101*87) { 0x12345678 }
            val actual=expected.copyOf()
            NativeRasterPixels.read(a,expected,101,9,12,91,87,fast=false)
            NativeRasterPixels.read(b,actual,101,9,12,91,87,fast=true)
            assertArrayEquals(expected,actual)
            val seed=IntArray(110*90) { data[it] }
            NativeRasterPixels.seedCrop(a,seed,110,8,19,101,90,ByteArray(a.byteCount),fast=false)
            NativeRasterPixels.seedCrop(b,seed,110,8,19,101,90,ByteArray(b.byteCount),fast=true)
            assertArrayEquals(bytes(a),bytes(b))
        } finally { a.recycle();b.recycle() }
    }
    @Test fun coldUnionPrefetchMatchesPagedTilesAndFallsBackOnBudget() {
        DiskVectorStrokeStore.create(File(dir.root,"cold-union.avdb"),lineartOnly=true).use { store ->
            val rows=List(250) { i ->
                val p=Vec2(10f+i%20*25,10f+i/20*30)
                stroke("cold-$i",listOf(p,Vec2(p.x+18,p.y+14)),0xff335577,width=5f)
            } + listOf(stroke("long",listOf(Vec2(0f,255f),Vec2(800f,255f)),0xffbb3322,width=24f))
            store.append(rows)
            val standard=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false)
            val fast=DiskVectorViewport(store,cacheTiles=0)
            val tiny=DiskVectorViewport(store,cacheTiles=0,decodeMemoBytes=32)
            fun draw(view:DiskVectorViewport):IntArray {
                val b=view.render("v",0,0,512,512,40_000,40_000)
                return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
            }
            val expected=draw(standard)
            assertArrayEquals(expected,draw(fast))
            assertEquals(rows.size,fast.lastPrefetchedRecords)
            assertFalse(fast.lastPrefetchFallback)
            assertArrayEquals(expected,draw(tiny))
            assertTrue(tiny.lastPrefetchFallback)
            assertEquals(0,tiny.lastPrefetchedRecords)
            val cached=DiskVectorViewport(store)
            assertArrayEquals(expected,draw(cached))
            assertTrue(cached.lastPrefetchedRecords>0)
            assertArrayEquals(expected,draw(cached))
            assertEquals(0,cached.lastPrefetchedRecords)
            store.append(rows.take(20).mapIndexed { i,r -> r.copy(strokeId="overflow-$i") })
            assertArrayEquals(draw(standard),draw(fast))
            assertTrue(fast.lastPrefetchFallback)
            assertEquals(0,fast.lastPrefetchedRecords)
        }
    }

    @Test fun compactCacheRetainsSparseLayersWithinWeightBudgetAndReplaysExactPixels() {
        DiskVectorStrokeStore.create(File(dir.root,"compact.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
            val rows=List(100) { i ->
                stroke("compact-$i",listOf(Vec2(100f+i%5,120f+i%9),Vec2(108f+i%5,126f+i%9)),0xdd225588,width=5f)
                    .copy(layerId="v$i")
            }
            rows.chunked(32).forEach(store::append)
            val base=DiskVectorViewport(store,cacheTiles=4)
            val fast=DiskVectorViewport(store,cacheTiles=4,compactCache=true)
            fun verify(layer:String,x:Int=0,y:Int=0) {
                val a=base.render(layer,x,y,256,256,1600,1600)
                val b=fast.render(layer,x,y,256,256,1600,1600)
                try {
                    val ap=IntArray(256*256);val bp=IntArray(256*256)
                    NativeRasterPixels.read(a,ap,256);NativeRasterPixels.read(b,bp,256)
                    assertArrayEquals(ap,bp)
                    assertTrue(fast.retainedTileWeight<=4L*256*256*4)
                } finally { a.recycle();b.recycle() }
            }
            rows.forEach { verify(it.layerId) }
            assertTrue(fast.retainedTileCount>80)
            verify("v0");assertEquals(0,fast.lastRenderedTiles)
            assertEquals(1,base.lastRenderedTiles)
            store.append(listOf(rows[0].copy(strokeId="compact-new",renderedPoints=listOf(Vec2(170f,140f),Vec2(180f,145f)))))
            verify("v0");assertTrue(fast.lastReplayedTiles>0)
            assertTrue(store.undo());verify("v0");assertTrue(store.redo());verify("v0")
            verify("v0",7,5)
            store.append(listOf(rows[0].copy(strokeId="edge",layerId="edge",renderedPoints=listOf(Vec2(1597f,1598f),Vec2(1599f,1599f)))))
            verify("edge",1344,1344)
            // The crop spans the whole canonical tile; storage must detach
            // from the borrowed IntArray before another layer reuses it.
            store.append(listOf(
                rows[0].copy(strokeId="full-a",layerId="full",renderedPoints=listOf(Vec2(0f,0f),Vec2(1f,1f))),
                rows[0].copy(strokeId="full-b",layerId="full",renderedPoints=listOf(Vec2(254f,254f),Vec2(255f,255f)))))
            verify("full");verify("v1");verify("empty");verify("full")
        }
    }

    @Test fun integerSrcScratchCropMatchesNativePremulBytesIncludingEdgesAndReuse() {
        val source=Bitmap.createBitmap(641,519,Bitmap.Config.ARGB_8888)
        val rng=kotlin.random.Random(483)
        val colors=IntArray(source.width*source.height) {
            val a=rng.nextInt(256)
            (a shl 24) or (rng.nextInt(a+1) shl 16) or (rng.nextInt(a+1) shl 8) or rng.nextInt(a+1)
        }
        try {
            NativeRasterPixels.write(source,colors)
            DiskVectorViewport.Scratch().use { scratch ->
                for((x,y,w,h) in listOf(listOf(384,250,256,256),listOf(0,0,256,256),listOf(13,37,91,63),
                    listOf(123,98,91,63),listOf(640,518,1,1),listOf(100,200,256,256))) {
                    val old=IntArray(256*h)
                    val cropped=old.copyOf()
                    NativeRasterPixels.read(source,old,256,x,y,w,h)
                    scratch.readCrop(source,cropped,x,y,w,h,true)
                    assertArrayEquals(old,cropped)
                    cropped.fill(0)
                    scratch.readCrop(source,cropped,x,y,w,h,true,bucketed=true)
                    assertArrayEquals(old,cropped)
                }
            }
        } finally { source.recycle() }
    }


    @Test fun narrowColdTransferMatchesFullTileAcrossLineartStylesAndReplay() {
        DiskVectorStrokeStore.create(File(dir.root,"tight-cold.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
            val styles=listOf(BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.INK_PEN,BrushType.MARKER)
            val rows=styles.flatMapIndexed { i,type ->
                listOf(
                    stroke("small-$i",listOf(Vec2(64f+i,75f+i),Vec2(80f+i,90f+i)),0x99bb4499,type,8f).copy(layerId="v$i"),
                    stroke("edge-$i",listOf(Vec2(511f,255f),Vec2(513f,260f)),0xcc112244,type,12f).copy(layerId="edge$i"),
                    stroke("legacy-$i",listOf(Vec2(22f,25f),Vec2(30f,35f)),0x88224466,type,8f)
                        .let { it.copy(layerId="legacy$i",style=it.style.copy(brushVersion=1)) })
            }
            store.append(rows)
            val base=DiskVectorViewport(store,compactCache=true,tightColdTransfer=false)
            val optimized=DiskVectorViewport(store,compactCache=true,tightColdTransfer=true)
            DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                fun draw(view:DiskVectorViewport,scratch:DiskVectorViewport.Scratch,layer:String,x:Int,y:Int):IntArray {
                    val b=view.renderWithScratch(layer,x,y,256,256,517,517,scratch){true}
                    return try { IntArray(256*256).also { NativeRasterPixels.read(b,it,256) } } finally { b.recycle() }
                }
                var baseBytes=0L;var optBytes=0L
                fun eq(layer:String,x:Int=0,y:Int=0):IntArray {
                    val a=draw(base,bs,layer,x,y);baseBytes+=base.lastNativeReadBytes
                    val b=draw(optimized,fs,layer,x,y);optBytes+=optimized.lastNativeReadBytes
                    assertArrayEquals(a,b);return b
                }
                rows.forEach { row -> if(row.layerId.startsWith("edge")) eq(row.layerId,261,261) else eq(row.layerId) }
                assertTrue(optBytes<baseBytes/2)
                val first=eq("v0")
                store.append(listOf(rows[0].copy(strokeId="seed-new",renderedPoints=listOf(Vec2(150f,160f),Vec2(180f,180f)))))
                val modified=eq("v0");assertFalse(first.contentEquals(modified))
                assertTrue(optimized.lastReplayedTiles>0)
                assertTrue(store.undo());assertArrayEquals(first,eq("v0"))
                assertTrue(store.redo());assertArrayEquals(modified,eq("v0"))
            } }
        }
    }


    @Test fun partialScratchClearKeepsAllOtherPixelsTransparentAndMatchesReplay() {
        DiskVectorViewport.Scratch().use { scratch ->
            val b=scratch.acquire(641,519,partial=true)
            val paint=android.graphics.Paint().apply { color=0x994488cc.toInt() }
            scratch.markWrite(70,80,90,110)
            android.graphics.Canvas(b).drawRect(70f,80f,90f,110f,paint)
            val next=scratch.acquire(641,519,partial=true)
            assertSame(b,next)
            val pixels=IntArray(641*519)
            NativeRasterPixels.read(next,pixels,641)
            assertTrue(pixels.all { it==0 })
            assertEquals(600L,scratch.clearedPixels)
            // A failed/aborted seed is treated as potentially writing all pixels.
            scratch.markAll()
            next.eraseColor(0x88442211.toInt())
            NativeRasterPixels.read(scratch.acquire(641,519,partial=true),pixels,641)
            assertTrue(pixels.all { it==0 })
        }
        DiskVectorStrokeStore.create(File(dir.root,"scratch-clear.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
            val rows=List(80) { n ->
                val x=20f+n%7*30;val y=30f+n%5*30
                stroke("clear$n",listOf(Vec2(x,y),Vec2(x+7,y+9)),0x99553388,
                    listOf(BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.MARKER,BrushType.INK_PEN)[n%4],8f).copy(layerId="v$n")
            }
            rows.chunked(32).forEach(store::append)
            val base=DiskVectorViewport(store,compactCache=true,partialScratchClear=false)
            val fast=DiskVectorViewport(store,compactCache=true,partialScratchClear=true)
            DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                fun render(v:DiskVectorViewport,scratch:DiskVectorViewport.Scratch,id:String):IntArray {
                    val b=v.renderWithScratch(id,0,0,256,256,40_000,40_000,scratch){true}
                    return try { IntArray(256*256).also { NativeRasterPixels.read(b,it,256) } } finally { b.recycle() }
                }
                for(row in rows) assertArrayEquals(render(base,bs,row.layerId),render(fast,fs,row.layerId))
                assertTrue(fs.clearedPixels<bs.clearedPixels/4)
                val original=render(fast,fs,"v0")
                store.append(listOf(rows[0].copy(strokeId="more",renderedPoints=listOf(Vec2(220f,220f),Vec2(230f,236f)))))
                val changed=render(fast,fs,"v0")
                assertArrayEquals(render(base,bs,"v0"),changed)
                assertTrue(fast.lastReplayedTiles>0)
                assertTrue(store.undo());assertArrayEquals(original,render(fast,fs,"v0"))
                assertTrue(store.redo());assertArrayEquals(changed,render(fast,fs,"v0"))
            } }
        }
    }


    @Test fun sharedOutputBuffersClearGapsAndNeverAliasDetachedFrames() {
        DiskVectorStrokeStore.create(File(dir.root,"output-buffers.avdb"),lineartOnly=true,historyEnabled=true).use { store ->
            val rows=listOf(
                stroke("left",listOf(Vec2(32f,48f),Vec2(50f,64f)),0x99553388,width=8f).copy(layerId="wide"),
                stroke("right",listOf(Vec2(200f,230f),Vec2(290f,250f)),0xff225533,width=6f).copy(layerId="wide"),
                stroke("small",listOf(Vec2(30f,30f),Vec2(42f,45f)),0xff112233,width=3f).copy(layerId="small"))
            store.append(rows)
            val base=DiskVectorViewport(store,compactCache=true,reuseOutputBuffers=false)
            val fast=DiskVectorViewport(store,compactCache=true,reuseOutputBuffers=true)
            fun pixels(b:Bitmap)=IntArray(b.width*b.height).also { NativeRasterPixels.read(b,it,b.width) }
            DiskVectorViewport.Scratch().use { bs -> DiskVectorViewport.Scratch().use { fs ->
                val retained=fast.renderWithScratch("wide",0,0,512,512,40_000,40_000,fs){true}
                try {
                    val before=pixels(retained)
                    for(i in 0..11) {
                        val id=listOf("wide","small","empty")[i%3]
                        val w=if(i%2==0) 257 else 110
                        val h=if(i%2==0) 299 else 103
                        val a=base.renderWithScratch(id,0,0,w,h,40_000,40_000,bs){true}
                        val b=fast.renderWithScratch(id,0,0,w,h,40_000,40_000,fs){true}
                        try { assertArrayEquals(pixels(a),pixels(b)) } finally { a.recycle();b.recycle() }
                        val t=base.renderTightWithScratch(id,0,0,w,h,40_000,40_000,bs){true}
                        val u=fast.renderTightWithScratch(id,0,0,w,h,40_000,40_000,fs){true}
                        try {
                            assertEquals(t?.left,u?.left);assertEquals(t?.top,u?.top)
                            if(t!=null && u!=null) {
                                assertEquals(t.bitmap.width,u.bitmap.width);assertEquals(t.bitmap.height,u.bitmap.height)
                                assertArrayEquals(pixels(t.bitmap),pixels(u.bitmap))
                            } else assertTrue(t==null && u==null)
                        } finally { t?.bitmap?.recycle();u?.bitmap?.recycle() }
                    }
                    assertArrayEquals(before,pixels(retained));assertTrue(before.any { it!=0 })
                } finally { retained.recycle() }
            } }
        }
    }

    @Test fun skippingUnusedStampRngPreservesCanonicalTilesAcrossVersions() {
        val records=(1..2).flatMap { version ->
            listOf(BrushType.ROUND_BRUSH,BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER).flatMapIndexed { i,type ->
                List(12) { j->
                    val x=245f+j*12+i*4;val y=240f+j*13
                    stroke("rng-$version-$i-$j",listOf(Vec2(x,y),Vec2(x+40,y+22),Vec2(x+54,y+43)),
                         0x90223344, type,7f+i).let { it.copy(style=it.style.copy(brushVersion=version)) }
                }
            }
        }
        DiskVectorStrokeStore.create(File(dir.root,"rng.avdb"),lineartOnly=true).use { store->
            store.append(records)
            val slow=DiskVectorViewport(store,cacheTiles=0,skipUnusedStampRng=false)
            val fast=DiskVectorViewport(store,cacheTiles=0,skipUnusedStampRng=true)
            for((x,y) in listOf(0 to 0,128 to 128,240 to 240)) {
                fun read(v:DiskVectorViewport)=v.render("v",x,y,512,512,1024,1024).let { b->
                    try { IntArray(512*512).also {NativeRasterPixels.read(b,it,512)} } finally { b.recycle() }
                }
                assertArrayEquals(read(slow),read(fast))
            }
        }
    }

    @Test fun privateColdPairsPreserveExactTilesAndCancellation() {
        val records=List(360) { i->
            val x=15f+(i%20)*25;val y=15f+(i/20)*26
            stroke("pair-$i",listOf(Vec2(x,y),Vec2(x+61,y+42),Vec2(x+75,y+58)),
                0x90224466,listOf(BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER,BrushType.ROUND_BRUSH)[i%4],12f)
        }
        DiskVectorStrokeStore.create(File(dir.root,"parallel.avdb"),lineartOnly=true).use { store->
            store.append(records)
            for(compact in listOf(false,true)) {
                val base=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,compactCache=compact)
                val fast=DiskVectorViewport(store,cacheTiles=32,prefetchColdTiles=false,compactCache=compact,parallelColdTiles=true)
                fun read(v:DiskVectorViewport,current:()->Boolean={true}):IntArray {
                    val b=v.render("v",0,0,512,512,1024,1024,current)
                    return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                }
                val owner=Thread.currentThread()
                val expected=read(base)
                assertArrayEquals(expected,read(fast){assertSame(owner,Thread.currentThread());true})
                assertEquals(4,fast.lastParallelTiles)
                assertArrayEquals(expected,read(fast));assertEquals(0,fast.lastParallelTiles);assertEquals(0,fast.lastRenderedTiles)
                val cancelled=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=true)
                var checks=0
                assertThrows(java.util.concurrent.CancellationException::class.java) {
                    read(cancelled) { assertSame(owner,Thread.currentThread());++checks<48 }
                }
                assertArrayEquals(expected,read(cancelled))
            }
        }
    }

    @Test fun boundedColdPlansMatchLegacyDenseTilesWithAndWithoutParallelWorkers() {
        val records=List(720) { i->
            val x=15f+(i%20)*25;val y=15f+(i/20%18)*26
            stroke("plan-$i",listOf(Vec2(x,y),Vec2(x+61,y+42),Vec2(x+75,y+58)),
                0x90224466,listOf(BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER,BrushType.ROUND_BRUSH)[i%4],12f)
        }
        DiskVectorStrokeStore.create(File(dir.root,"planned-dense.avdb"),lineartOnly=true,compactPayload=true).use { store->
            records.chunked(128).forEach(store::append)
            for(parallel in listOf(false,true)) {
                val old=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=parallel,plannedColdPages=false)
                val fast=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=parallel,plannedColdPages=true)
                fun read(v:DiskVectorViewport)=v.render("v",0,0,512,512,1024,1024).let { b ->
                    try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                }
                assertArrayEquals(read(old),read(fast))
                assertEquals(0,old.lastPlannedTiles);assertEquals(4,fast.lastPlannedTiles)
            }
        }
    }

    @Test fun sharedColdPlanMatchesIndividualPlansAndSkipsNonadjacentRowWrap() {
        val records=List(900) { i->
            val x=15f+(i%30)*24;val y=15f+(i/30%22)*22
            stroke("shared-$i",listOf(Vec2(x,y),Vec2(x+61,y+42),Vec2(x+75,y+58)),
                0x90224466,listOf(BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER,BrushType.ROUND_BRUSH)[i%4],12f)
        }
        DiskVectorStrokeStore.create(File(dir.root,"shared-dense.avdb"),lineartOnly=true,compactPayload=true).use { store->
            records.chunked(128).forEach(store::append)
            val old=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=true,
                plannedColdPages=true,sharedColdPairPages=false)
            val fast=DiskVectorViewport(store,cacheTiles=0,prefetchColdTiles=false,parallelColdTiles=true,
                plannedColdPages=true,sharedColdPairPages=true)
            fun read(v:DiskVectorViewport)=v.render("v",0,0,768,512,1024,1024).let { b ->
                try { IntArray(768*512).also { NativeRasterPixels.read(b,it,768) } } finally { b.recycle() }
            }
            assertArrayEquals(read(old),read(fast))
            assertEquals(0,old.lastSharedPlanTiles);assertEquals(4,fast.lastSharedPlanTiles)
            assertEquals(6,fast.lastParallelTiles);assertEquals(6,fast.lastPlannedTiles)
        }
    }

    @Test fun parallelColdPairsAlsoMatchAdmittedPrefetchedUnion() {
        val records=List(180) { i->
            val x=30f+(i%15)*28;val y=30f+(i/15)*31
            stroke("prefetch-par-$i",listOf(Vec2(x,y),Vec2(x+50,y+40)),0x80334455,BrushType.PENCIL,9f)
        }
        DiskVectorStrokeStore.create(File(dir.root,"parallel-union.avdb"),lineartOnly=true).use { store->
            store.append(records)
            val old=DiskVectorViewport(store,cacheTiles=0,parallelColdTiles=false)
            val fast=DiskVectorViewport(store,cacheTiles=0,parallelColdTiles=true)
            fun read(v:DiskVectorViewport)=v.render("v",0,0,512,512,1024,1024).let { b->
                try { IntArray(512*512).also {NativeRasterPixels.read(b,it,512)} } finally { b.recycle() }
            }
            assertArrayEquals(read(old),read(fast))
            assertEquals(180,fast.lastPrefetchedRecords);assertEquals(4,fast.lastParallelTiles)
        }
    }

    @Test fun boundVectorSnapshotReopenRestoresExactTilesAndInvalidatesOnMutation() {
        val path=File(dir.root,"snapshot-source.avdb");val snapshot=File(dir.root,"snapshot.vtc")
        val id=java.util.UUID.randomUUID()
        val records=List(320) {i->
            val x=15f+(i%20)*25;val y=15f+(i/20)*27
            stroke("snapshot-$i",listOf(Vec2(x,y),Vec2(x+61,y+42),Vec2(x+75,y+58)),
                0x90224466,listOf(BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER,BrushType.ROUND_BRUSH)[i%4],12f)
        }
        fun read(v:DiskVectorViewport)=v.render("v",0,0,512,512,1024,1024).let { b->
            try { IntArray(512*512).also {NativeRasterPixels.read(b,it,512)} } finally { b.recycle() }
        }
        lateinit var expected:IntArray
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            s.append(records)
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            expected=read(v);assertEquals(4,v.lastRenderedTiles);assertTrue(v.persistCurrentTiles())
        }
        val cacheBytes=snapshot.readBytes()
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            assertArrayEquals(expected,read(v));assertEquals(4,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
            s.append(listOf(stroke("changed",listOf(Vec2(0f,0f),Vec2(400f,400f)),0xffff0000)))
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            val fresh=DiskVectorViewport(s,cacheTiles=0)
            assertArrayEquals(read(fresh),read(v));assertEquals(0,v.lastRestoredSnapshotTiles);assertTrue(v.lastRenderedTiles>0)
            assertArrayEquals(cacheBytes,snapshot.readBytes())
        }
    }

    @Test fun lazyBoundSnapshotRestoresOnlyRequestedTilesAndFallsBackOnCorruptPayload() {
        val path=File(dir.root,"lazy-source.avdb");val snapshot=File(dir.root,"lazy.vtc");val id=java.util.UUID.randomUUID()
        val records=List(240) {i->
            val x=15f+(i%20)*25;val y=15f+(i/20)*35
            stroke("lazy-$i",listOf(Vec2(x,y),Vec2(x+61,y+42)),0x90224466,BrushType.INK_PEN,12f)
        }
        fun read(v:DiskVectorViewport,x:Int,y:Int,w:Int,h:Int)=v.render("v",x,y,w,h,1024,1024).let {b->
            try {IntArray(w*h).also{NativeRasterPixels.read(b,it,w)}} finally { b.recycle() }
        }
        lateinit var expected:IntArray
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            s.append(records)
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            expected=read(v,0,0,512,512);assertTrue(v.persistCurrentTiles())
        }
        val cacheBefore=snapshot.readBytes()
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            read(v,0,0,256,256);assertEquals(1,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
            assertTrue(v.persistCurrentTiles());assertArrayEquals(cacheBefore,snapshot.readBytes()) // no rewrite on merely restored view
            assertArrayEquals(expected,read(v,0,0,512,512));assertEquals(4,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
        }
        java.io.RandomAccessFile(snapshot,"rw").use { f->f.seek(f.length()-100);val b=f.readByte();f.seek(f.length()-100);f.writeByte(b.toInt() xor 1)}
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snapshot)
            assertArrayEquals(expected,read(v,0,0,512,512));assertEquals(3,v.lastRestoredSnapshotTiles);assertEquals(1,v.lastRenderedTiles)
        }
    }
    @Test fun lazySnapshotRetainsUnvisitedTilesAfterNewViewAndRefreshesIndex() {
        val path=File(dir.root,"retain.avdb");val snapshot=File(dir.root,"retain.vtc");val id=java.util.UUID.randomUUID()
        fun read(v:DiskVectorViewport,x:Int)=v.render("v",x,0,256,256,2048,1024).let {b->
            try {IntArray(256*256).also{NativeRasterPixels.read(b,it,256)}} finally {b.recycle()}
        }
        lateinit var old:IntArray
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            s.append(listOf(stroke("first",listOf(Vec2(12f,12f),Vec2(180f,180f)),0xff112233L),
                stroke("second",listOf(Vec2(530f,12f),Vec2(730f,180f)),0xff332211L)))
            val v=DiskVectorViewport(s,cacheTiles=4,snapshotFile=snapshot)
            old=read(v,0);read(v,512);assertTrue(v.persistCurrentTiles())
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            val v=DiskVectorViewport(s,cacheTiles=4,snapshotFile=snapshot)
            // Neither old tile was visited; add a new tile at the same receipt.
            read(v,1024);assertEquals(1,v.lastRenderedTiles);assertTrue(v.persistCurrentTiles())
            assertArrayEquals(old,read(v,0));assertEquals(0,v.lastRenderedTiles)
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            val v=DiskVectorViewport(s,cacheTiles=4,snapshotFile=snapshot)
            assertArrayEquals(old,read(v,0));read(v,512);read(v,1024)
            assertEquals(3,v.lastRestoredSnapshotTiles);assertEquals(0,v.lastRenderedTiles)
        }
    }

    @Test fun boundSnapshotRetainsProvedUnchangedTilesAcrossLocalEditAndReopen() {
        val source=File(dir.root,"edit-retain.avdb");val snapshot=File(dir.root,"edit-retain.vtc")
        val id=java.util.UUID.randomUUID()
        val positions=listOf(0,4096,8192,12288)
        fun read(v:DiskVectorViewport,x:Int)=v.render("v",x,0,256,256,16384,1024).let {b->
            try {IntArray(256*256).also{NativeRasterPixels.read(b,it,256)}} finally {b.recycle()}
        }
        DiskVectorStrokeStore.create(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            s.append(positions.mapIndexed {i,x->stroke("original-$i",listOf(Vec2(x+16f,20f),Vec2(x+180f,180f)),0xff112233L)})
            val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=snapshot)
            positions.forEach { read(v,it) };assertTrue(v.persistCurrentTiles())
        }
        DiskVectorStrokeStore.open(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=snapshot)
            read(v,0);assertEquals(1,v.lastRestoredSnapshotTiles)
            s.append(listOf(stroke("modified",listOf(Vec2(45f,20f),Vec2(180f,130f)),0xffff5500L)))
            val fresh=DiskVectorViewport(s,cacheTiles=0)
            assertArrayEquals(read(fresh,4096),read(v,4096));assertEquals(0,v.lastRenderedTiles)
            assertEquals(2,v.lastRestoredSnapshotTiles)
            // Two unvisited far tiles and one visited far tile are provably unchanged.
            // The dirty tile 0 was not rerendered and must NOT be persisted.
            assertTrue(v.persistCurrentTiles())
        }
        DiskVectorStrokeStore.open(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            val v=DiskVectorViewport(s,cacheTiles=8,snapshotFile=snapshot)
            val fresh=DiskVectorViewport(s,cacheTiles=0)
            positions.drop(1).forEach { x->
                assertArrayEquals(read(fresh,x),read(v,x));assertEquals(0,v.lastRenderedTiles)
            }
            assertEquals(3,v.lastRestoredSnapshotTiles)
            assertArrayEquals(read(fresh,0),read(v,0));assertEquals(1,v.lastRenderedTiles)
        }
    }

    @Test fun boundSnapshotDoesNotCarryTilesAcrossExpiredDirtyProof() {
        val source=File(dir.root,"expired.avdb");val snapshot=File(dir.root,"expired.vtc")
        val id=java.util.UUID.randomUUID()
        fun read(v:DiskVectorViewport,x:Int)=v.render("v",x,0,256,256,8192,1024).let {b->
            try {IntArray(256*256).also{NativeRasterPixels.read(b,it,256)}} finally {b.recycle()}
        }
        DiskVectorStrokeStore.create(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            s.append(listOf(stroke("first",listOf(Vec2(12f,12f),Vec2(180f,180f)),0xff112233L),
                stroke("far",listOf(Vec2(4110f,12f),Vec2(4270f,180f)),0xff332211L)))
            val v=DiskVectorViewport(s,cacheTiles=4,snapshotFile=snapshot)
            read(v,0);read(v,4096);assertTrue(v.persistCurrentTiles())
        }
        DiskVectorStrokeStore.open(source,lineartOnly=true,historyEnabled=true,boundIdentity=id).use {s->
            val v=DiskVectorViewport(s,cacheTiles=4,snapshotFile=snapshot)
            read(v,0);assertEquals(1,v.lastRestoredSnapshotTiles)
            repeat(33){i->s.append(listOf(stroke("expire-$i",listOf(Vec2(15f,15f),Vec2(100f,100f)),0xff112233L)))}
            // Runtime dirty-log retention is 32 edits; no proof of the far tile now.
            assertFalse(v.persistCurrentTiles())
            val fresh=DiskVectorViewport(s,cacheTiles=0)
            assertArrayEquals(read(fresh,4096),read(v,4096))
            assertEquals(1,v.lastRestoredSnapshotTiles);assertEquals(1,v.lastRenderedTiles)
        }
    }

}
