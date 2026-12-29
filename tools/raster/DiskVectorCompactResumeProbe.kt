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
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DiskVectorCompactResumeProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualColdVectorTiles() {
        val rng=Random(891)
        val n=System.getProperty("artium.parallel.count","5000000").toInt();val pointCount=24
        val samples=System.getProperty("artium.parallel.samples","4").toInt()
        require(n in 10_000..10_000_000 && samples in 4..12)
        val budgetGiB=System.getProperty("artium.compact.dbGiB","3").toInt()
        require(budgetGiB in 3..8)
        val hotspot=minOf(n/10,10_000)
        val types=listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.MARKER,BrushType.PENCIL)
        fun record(i:Int):StrokeRecord {
            val hot=i<hotspot
            val x=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val y=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(pointCount) { j ->Vec2(x+j*4*kotlin.math.cos(angle),y+j*4*kotlin.math.sin(angle)) }
            return StrokeRecord("v-$i","v",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.8f,.3f,.4f,StylusToolType.STYLUS) },
                pts,StrokeStyle(types[i%4].name,types[i%4],brushVersion=if(i%4==3) 1 else 2,
                    colorArgb=0xff223344,sizePx=6f),isVector=true,createdAtMs=i.toLong())
        }
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled=true
        fun alloc()=bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val ta=ArrayList<Double>();val tb=ArrayList<Double>();var aa=0L;var ab=0L
        // Explicit caller-owned synthetic checkpoint only. Never choose an
        // existing file automatically; the caller must ensure no live writer.
        val path=File(checkNotNull(System.getProperty("artium.compact.resumePath"))).absoluteFile
        require(path.name=="scale.avdb" && path.parentFile?.isDirectory==true &&
            path.canonicalFile==path && !java.nio.file.Files.isSymbolicLink(path.toPath()))
        val target=System.getProperty("artium.compact.checkpointCount",n.toString()).toInt()
        require(target in 1..n)
        var prefix=0
        val anchors=HashMap<Int,StrokeRecord>()
        if(path.exists()){
            android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use{db->
                db.rawQuery("PRAGMA application_id",null).use{c->assertTrue(c.moveToFirst());assertEquals(0x41564c32,c.getInt(0))}
                db.rawQuery("SELECT COUNT(*),COALESCE(MIN(seq),0),COALESCE(MAX(seq),0),COALESCE(SUM(CASE WHEN id != 'v-'||(seq-1) OR layer!='v' THEN 1 ELSE 0 END),0) FROM strokes",null).use{c->
                    assertTrue(c.moveToFirst());prefix=c.getInt(0);require(prefix in 0..target)
                    assertEquals(if(prefix==0)0L else 1L,c.getLong(1));assertEquals(prefix.toLong(),c.getLong(2));assertEquals(0L,c.getLong(3))
                }
                db.rawQuery("PRAGMA quick_check",null).use{c->assertTrue(c.moveToFirst());assertEquals("ok",c.getString(0))}
                if(prefix>0)for(i in setOf(0,prefix/2,prefix-1)){
                    db.rawQuery("SELECT payload,raw FROM strokes WHERE seq=?",arrayOf((i+1).toString())).use{c->
                        assertTrue(c.moveToFirst());anchors[i]=CompactVectorRecordCodec.decode(c.getBlob(0),c.getInt(1))
                    }
                }
            }
        }
        // Deterministic generation consumes the same random sequence as an
        // uninterrupted run. Check decoded anchors before appending.
        repeat(prefix){i->val row=record(i);anchors[i]?.let{assertEquals(it,row)}}
        val opened=if(path.exists())DiskVectorStrokeStore.open(path,diskBudget=budgetGiB.toLong() shl 30,lineartOnly=true,compactPayload=true)
            else DiskVectorStrokeStore.create(path,diskBudget=budgetGiB.toLong() shl 30,lineartOnly=true,compactPayload=true)
        opened.use { s->
            val start=System.nanoTime()
            for(i in prefix until target step 128) {
                s.append((i until minOf(target,i+128)).map(::record))
                if(i%102400==0 && i>0) {
                    println("compact scale stored $i elapsedSec=${(System.nanoTime()-start)/1e9} bytes=${path.length()}")
                    require(path.parentFile.usableSpace>300L*1024*1024) { "Host scratch space safety reserve" }
                }
            }
            println("resumed scale prefix=$prefix current=$target elapsedSec=${(System.nanoTime()-start)/1e9} bytes=${path.length()}")
            if(target<n)return
            val old=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=false)
            val fast=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=true)
            repeat(samples) { i->
                val x=19_200+(i%3)*256;val y=19_200+(i/3)*256
                lateinit var a:IntArray;lateinit var b:IntArray
                fun timed(v:DiskVectorViewport,out:MutableList<Double>):Pair<IntArray,Long>{
                    val before=alloc();val t=System.nanoTime();val image=v.render("v",x,y,512,512,40_000,40_000)
                    out+=(System.nanoTime()-t)/1e6;val bytes=alloc()-before
                    return try { IntArray(512*512).also { NativeRasterPixels.read(image,it,512) } to bytes }
                    finally { image.recycle() }
                }
                fun baseline(){val r=timed(old,ta);a=r.first;aa+=r.second}
                fun optimize(){val r=timed(fast,tb);b=r.first;ab+=r.second}
                if(i%2==0){baseline();optimize()}else{optimize();baseline()}
                assertArrayEquals(a,b);assertTrue(fast.lastParallelTiles>0)
            }
        }
        android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use {db->
            db.rawQuery("SELECT COUNT(*) FROM strokes",null).use {c->assertTrue(c.moveToFirst());assertEquals(n.toLong(),c.getLong(0))}
            db.rawQuery("PRAGMA quick_check",null).use {c->assertTrue(c.moveToFirst());assertEquals("ok",c.getString(0))}
        }
        fun stat(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("Actual cold $n records, 24 points, $hotspot hotspot, exact $samples frames p50 ${stat(ta,.5)} -> ${stat(tb,.5)} p95 ${stat(ta,.95)} -> ${stat(tb,.95)} owner-thread only allocated $aa -> $ab")
    }
}
