package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.layer.*
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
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
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class MixedLayerLayoutFileTest {
    @get:Rule val folder=TemporaryFolder()
    private fun directory(name:String)=File(folder.root,"$name.mixlab").apply { check(mkdir()) }
    private fun example(entries:List<MixedLayerLayout.Entry>)=MixedLayerLayout(
        UUID.randomUUID().toString(),40_000,40_000,entries=entries,
    )
    private fun sample()=example(listOf(MixedLayerLayout.Entry("r1","채색",rasterId=0,maskRasterId=1),
        MixedLayerLayout.Entry("v1","선화",vectorId="editable 벡터",opacity=.8f,blend=BlendModeType.MULTIPLY,clipping=true)))
    private fun pixels(b:Bitmap):IntArray = try {
        IntArray(b.width*b.height).also { NativeRasterPixels.read(b,it,b.width) }
    } finally { b.recycle() }

    @Test fun revisionOrderMetadataAreRecoveredAndRejectedEditsPreserveBytes() {
        val d=directory("layout")
        val original=sample()
        val path=File(d,"layout.aml")
        MixedLayerLayoutFile.create(d,original).use { store->
            assertEquals(original,store.snapshot())
            val unchanged=path.readBytes()
            // Second owner and duplicate create do not reset the file.
            assertTrue(runCatching { MixedLayerLayoutFile.open(d) }.isFailure)
            assertTrue(runCatching { MixedLayerLayoutFile.create(d,original) }.isFailure)
            assertTrue(runCatching { store.replace(1,original.entries) }.isFailure)
            assertTrue(runCatching { store.replace(0,original.entries.dropLast(1)) }.isFailure)
            assertTrue(runCatching { store.replace(0,original.entries.map {
                if(it.id=="v1") it.copy(vectorId="another-vector") else it }) }.isFailure)
            assertTrue(runCatching { store.replace(0,original.entries.map {
                if(it.id=="r1") it.copy(maskRasterId=2) else it }) }.isFailure)
            assertArrayEquals(unchanged,path.readBytes())
            val next=original.entries.reversed().map {
                it.copy(name=it.name+" 편집",opacity=.33f,visible=false,blend=BlendModeType.SCREEN,clipping=false)
            }
            val updated=store.replace(0,next)
            assertEquals(1,updated.revision.toInt())
            assertEquals(next,updated.entries)
            // Mutating a detached snapshot cannot change the stored state.
            (updated.entries as? MutableList<MixedLayerLayout.Entry>)?.clear()
            assertEquals(next,store.snapshot().entries)
        }
        MixedLayerLayoutFile.open(d).use { store ->
            val reopened=store.snapshot()
            assertEquals(1L,reopened.revision)
            assertEquals(listOf("v1","r1"),reopened.entries.map { it.id })
            assertTrue(reopened.entries.all { !it.visible && it.opacity==.33f && it.blend==BlendModeType.SCREEN })
            assertTrue(runCatching { store.replace(0,original.entries) }.isFailure)
        }
    }

    @Test fun corruptTruncatedOrInvalidLayoutIsNeverSilentlyRecreated() {
        val d=directory("corrupt")
        val original=sample()
        MixedLayerLayoutFile.create(d,original).use {}
        val path=File(d,"layout.aml")
        val bytes=path.readBytes()
        for(damaged in listOf(ByteArray(0),bytes.copyOf(bytes.size-1),
            bytes.copyOf().apply { this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte() },
            bytes+byteArrayOf(7),bytes.copyOf().apply { this[0]=0 })) {
            path.writeBytes(damaged)
            assertTrue(runCatching { MixedLayerLayoutFile.open(d) }.isFailure)
            assertTrue(runCatching { MixedLayerLayoutFile.create(d,original) }.isFailure)
            assertArrayEquals(damaged,path.readBytes())
        }
        path.writeBytes(bytes)
        MixedLayerLayoutFile.open(d).use { assertEquals(original,it.snapshot()) }
        assertTrue(runCatching { original.copy(entries=original.entries+original.entries.first()) }.isFailure)
        assertTrue(runCatching { original.copy(entries=original.entries+
            MixedLayerLayout.Entry("duplicate","duplicate source",vectorId="editable 벡터")) }.isFailure)
        assertTrue(runCatching { MixedLayerLayout.Entry("bad","bad",rasterId=2,vectorId="both") }.isFailure)
        assertTrue(runCatching { MixedLayerLayout.Entry("bad","bad",rasterId=2,opacity=Float.NaN) }.isFailure)
        assertTrue(runCatching { MixedLayerLayoutFile.open(File(folder.root,"not-layout")) }.isFailure)
    }

    @Test fun reopenedMetadataRendersSameMixedPixelsOnSameTwoExplicitlyBoundStores() {
        val d=directory("render")
        val rp=File(d,"raster.atj")
        val vp=File(d,"vector.avdb")
        var expected:IntArray?=null
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { raster->
            val paint=raster.addLayer("paint")
            val mask=raster.addLayer("mask")
            raster.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(paint,0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffccbbaa.toInt() }),
                SparseTileJournal.Edit(SparseTileJournal.Key(mask,0,0),
                    IntArray(SparseTileJournal.PIXELS) { if(it%256<180) 0xff000000.toInt() else 0x80000000.toInt() })))
            DiskVectorStrokeStore.create(vp,lineartOnly=true,historyEnabled=true).use { vector->
                val pts=listOf(Vec2(40f,40f),Vec2(210f,210f))
                vector.append(listOf(StrokeRecord("line","v1",pts.mapIndexed { i,p ->
                    RawStylusPoint(p.x,p.y,i.toLong(),.65f,0f,0f,StylusToolType.STYLUS)
                },pts,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=14f),
                    isVector=true,createdAtMs=0)))
                val layout=example(listOf(MixedLayerLayout.Entry("paint","채색",rasterId=paint,maskRasterId=mask),
                    MixedLayerLayout.Entry("line","선화",vectorId="v1",blend=BlendModeType.MULTIPLY,clipping=true)))
                val viewport=MixedLargeViewport(raster,vector)
                MixedLayerLayoutFile.create(d,layout).use { f ->
                    val first=pixels(viewport.render(f.snapshot(),0,0,512,512))
                    val revised=f.replace(0,layout.entries.reversed().map {
                        if(it.id=="paint") it.copy(opacity=.45f) else it.copy(clipping=false)
                    })
                    expected=pixels(viewport.render(revised,0,0,512,512))
                    assertFalse(first.contentEquals(expected))
                }
            }
        }
        SparseTileJournal.open(rp,40_000,40_000,premultiplied=true).use { raster ->
            DiskVectorStrokeStore.open(vp,lineartOnly=true,historyEnabled=true).use { vector ->
                MixedLayerLayoutFile.open(d).use { layout ->
                    val viewport=MixedLargeViewport(raster,vector)
                    assertArrayEquals(checkNotNull(expected),pixels(viewport.render(layout.snapshot(),0,0,512,512)))
                    assertTrue(runCatching { viewport.render(layout.snapshot().copy(width=39_000),0,0,512,512) }.isFailure)
                }
            }
        }
    }
}
