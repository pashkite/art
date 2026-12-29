package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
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
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DiskVectorSnapshotReopenProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualReopenPinnedTiles() {
        val n=System.getProperty("artium.snapshot.count","100000").toInt()
        require(n in 10_000..100_000)
        val rng=Random(891);val types=listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.MARKER,BrushType.PENCIL)
        val path=File(folder.root,"source.avdb");val snap=File(folder.root,"vector.vtc");val id=UUID.randomUUID()
        fun record(i:Int):StrokeRecord {
            val hot=i<n/10
            val x=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val y=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(24) { j->Vec2(x+j*4*kotlin.math.cos(angle),y+j*4*kotlin.math.sin(angle)) }
            return StrokeRecord("v-$i","v",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.8f,.3f,.4f,StylusToolType.STYLUS) },
                pts,StrokeStyle(types[i%4].name,types[i%4],brushVersion=if(i%4==3) 1 else 2,colorArgb=0xff223344,sizePx=6f),
                isVector=true,createdAtMs=i.toLong())
        }
        val views=listOf(19_456 to 19_456,19_968 to 19_456,19_456 to 19_968,19_968 to 19_968)
        fun read(v:DiskVectorViewport,view:Pair<Int,Int>):Pair<IntArray,Double>{
            val t=System.nanoTime()
            val b=v.render("v",view.first,view.second,512,512,40_000,40_000)
            val ms=(System.nanoTime()-t)/1e6
            return try {IntArray(512*512).also{NativeRasterPixels.read(b,it,512)} to ms} finally {b.recycle()}
        }
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
            for(i in 0 until n step 128) s.append((i until minOf(n,i+128)).map(::record))
            val v=DiskVectorViewport(s,cacheTiles=32,compactCache=true,snapshotFile=snap,parallelColdTiles=true)
            for(view in views) read(v,view)
            val t=System.nanoTime();assertTrue(v.persistCurrentTiles())
            println("snapshot save ms=${(System.nanoTime()-t)/1e6} bytes=${snap.length()}")
        }
        repeat(3) { round->
            // Both renderers reopen the same actual durable source; baseline has
            // same memory cache budget but no persisted tiles, four unique views.
            DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { s->
                val old=DiskVectorViewport(s,cacheTiles=32,compactCache=true,parallelColdTiles=true)
                val fast=DiskVectorViewport(s,cacheTiles=32,compactCache=true,parallelColdTiles=true,snapshotFile=snap)
                val a=ArrayList<Double>();val b=ArrayList<Double>()
                for((i,view) in views.withIndex()) {
                    lateinit var pa:IntArray;lateinit var pb:IntArray
                    fun baseline(){val r=read(old,view);pa=r.first;a+=r.second}
                    fun restore(){val r=read(fast,view);pb=r.first;b+=r.second;assertEquals(0,fast.lastRenderedTiles)}
                    if((i+round)%2==0){baseline();restore()}else{restore();baseline()}
                    assertArrayEquals(pa,pb)
                }
                assertTrue(fast.lastRestoredSnapshotTiles>=16)
                println("actual $n distinct snapshot round=$round exact4 cold baseline ms=$a restored ms=$b total ${a.sum()} -> ${b.sum()}")
            }
        }
    }
}
