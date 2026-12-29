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
class DiskVectorCompactStyleProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualColdVectorTiles() {
        val rng=Random(891)
        val n=System.getProperty("artium.parallel.count","100000").toInt();val pointCount=24
        val samples=System.getProperty("artium.parallel.samples","8").toInt()
        require(n in 100_000..10_000_000 && samples in 4..12)
        val budgetGiB=System.getProperty("artium.compact.dbGiB","3").toInt()
        require(budgetGiB in 3..8)
        val hotspot=minOf(n/10,10_000)
        val unique=System.getProperty("artium.style.unique","false").toBooleanStrict()
        val types=listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.MARKER,BrushType.PENCIL)
        fun record(i:Int):StrokeRecord {
            val hot=i<hotspot
            val x=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val y=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(pointCount) { j ->Vec2(x+j*4*kotlin.math.cos(angle),y+j*4*kotlin.math.sin(angle)) }
            return StrokeRecord("v-$i","v",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.8f,.3f,.4f,StylusToolType.STYLUS) },
                pts,StrokeStyle(types[i%4].name,types[i%4],brushVersion=if(i%4==3) 1 else 2,
                    colorArgb=if(unique) (0xff000000L or ((i*2654435761L) and 0xffffffL)) else 0xff223344,sizePx=6f),isVector=true,createdAtMs=i.toLong())
        }
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled=true
        fun alloc()=bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val ta=ArrayList<Double>();val tb=ArrayList<Double>();var aa=0L;var ab=0L
        DiskVectorStrokeStore.create(File(folder.root,"plan.avdb"),diskBudget=budgetGiB.toLong() shl 30,lineartOnly=true,compactPayload=true).use { s->
            val start=System.nanoTime()
            for(i in 0 until n step 128) {
                s.append((i until minOf(n,i+128)).map(::record))
                if(i%102400==0 && i>0) {
                    println("compact scale stored $i elapsedSec=${(System.nanoTime()-start)/1e9} bytes=${File(folder.root,"plan.avdb").length()}")
                    require(folder.root.usableSpace>300L*1024*1024) { "Host scratch space safety reserve" }
                }
            }
            println("scale stored distinct=$n elapsedSec=${(System.nanoTime()-start)/1e9} bytes=${File(folder.root,"plan.avdb").length()}")
            val old=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=true,plannedColdPages=true,reuseCompactDecoder=true,cacheCompactStyles=false)
            val fast=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=true,plannedColdPages=true,reuseCompactDecoder=true,cacheCompactStyles=true)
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
                assertArrayEquals(a,b);assertTrue(fast.lastParallelTiles>0 && old.lastParallelTiles>0)
                assertTrue(fast.lastPlannedTiles>0 && old.lastPlannedTiles>0)
            }
            // Isolate storage paging from actual paint (same fixture, same decode).
            val qa=ArrayList<Double>();val qb=ArrayList<Double>()
            val box=DiskVectorStrokeStore.Box(19_400,19_400,19_912,19_912)
            fun query(reuse:Boolean,out:MutableList<Double>):Triple<Int,Long,Long> {
                val t=System.nanoTime()
                val before=alloc();val plan=checkNotNull(s.planColdPages("v",box))
                var token:DiskVectorStrokeStore.PageToken?=null
                var count=0;var digest=0L
                do {
                    val page=s.readPlanned(plan,token,pageByteBudget=1024*1024,reuseCompactDecoder=true,cacheCompactStyles=reuse)
                    for(r in page.records) { count++;digest=digest*31+r.strokeId.hashCode()+r.renderedPoints.size }
                    token=page.next
                } while(token!=null)
                out+=(System.nanoTime()-t)/1e6
                return Triple(count,digest,alloc()-before)
            }
            var qaa=0L;var qab=0L
            repeat(6) { i->
                val a:Triple<Int,Long,Long>;val b:Triple<Int,Long,Long>
                if(i%2==0) { a=query(false,qa);b=query(true,qb) } else { b=query(true,qb);a=query(false,qa) }
                assertEquals(a.first,b.first);assertEquals(a.second,b.second);assertTrue(a.first>512);qaa+=a.third;qab+=b.third
            }
            println("Paged decode isolated p50 ${qa.sorted()[2]} -> ${qb.sorted()[2]} p95 ${qa.max()} -> ${qb.max()} owner allocations $qaa -> $qab")
        }
        android.database.sqlite.SQLiteDatabase.openDatabase(File(folder.root,"plan.avdb").absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use {db->
            db.rawQuery("SELECT COUNT(*) FROM strokes",null).use {c->assertTrue(c.moveToFirst());assertEquals(n.toLong(),c.getLong(0))}
            db.rawQuery("PRAGMA quick_check",null).use {c->assertTrue(c.moveToFirst());assertEquals("ok",c.getString(0))}
        }
        fun stat(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("Compact style A/B unique=$unique $n records, 24 points, $hotspot hotspot, exact $samples frames p50 ${stat(ta,.5)} -> ${stat(tb,.5)} p95 ${stat(ta,.95)} -> ${stat(tb,.95)} owner-thread only allocated $aa -> $ab")
    }
}
