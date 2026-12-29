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
class DiskVectorReusableEncoderProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualColdVectorTiles() {
        val rng=Random(891)
        val n=System.getProperty("artium.parallel.count","100000").toInt();val pointCount=24
        val samples=System.getProperty("artium.parallel.samples","8").toInt()
        val reverse=System.getProperty("artium.compact.reverse","false").toBoolean()
        require(n in 10_000..1_000_000 && samples in 4..12)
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
        val pathA=File(folder.root,"legacy-encoder.avdb");val pathB=File(folder.root,"reused-encoder.avdb")
        var writeA=0L;var writeB=0L;var allocA=0L;var allocB=0L
        val wa=ArrayList<Double>();val wb=ArrayList<Double>()
        DiskVectorStrokeStore.create(pathA,lineartOnly=true,compactPayload=true).use {a->
          DiskVectorStrokeStore.create(pathB,lineartOnly=true,compactPayload=true).use {b->
            for(i in 0 until n step 128){
                val records=(i until minOf(n,i+128)).map(::record)
                fun putA(){val before=alloc();val t=System.nanoTime();a.append(records,preparedWrites=true,reuseCompactEncoder=false);val ns=System.nanoTime()-t;writeA+=ns;wa+=ns/1e6;allocA+=alloc()-before}
                fun putB(){val before=alloc();val t=System.nanoTime();b.append(records,preparedWrites=true,reuseCompactEncoder=true);val ns=System.nanoTime()-t;writeB+=ns;wb+=ns/1e6;allocB+=alloc()-before}
                if((i/128+if(reverse)1 else 0)%2==0){putA();putB()}else{putB();putA()}
            }
          }
        }
        println("reused encoder store bytes ${pathA.length()} -> ${pathB.length()} total append ms ${writeA/1e6} -> ${writeB/1e6}; owner allocated ${allocA} -> ${allocB}; batch p50 ${wa.sorted()[wa.size/2]} -> ${wb.sorted()[wb.size/2]}, p95 ${wa.sorted()[(kotlin.math.ceil(wa.size*.95).toInt()-1)]} -> ${wb.sorted()[(kotlin.math.ceil(wb.size*.95).toInt()-1)]}")
        DiskVectorStrokeStore.open(pathA,lineartOnly=true,compactPayload=true).use {aStore->
          DiskVectorStrokeStore.open(pathB,lineartOnly=true,compactPayload=true).use {bStore->
            val old=DiskVectorViewport(aStore,cacheTiles=0,parallelColdTiles=true)
            val fast=DiskVectorViewport(bStore,cacheTiles=0,parallelColdTiles=true)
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
                if((i+if(reverse)1 else 0)%2==0){baseline();optimize()}else{optimize();baseline()}
                assertArrayEquals(a,b);assertTrue(fast.lastParallelTiles>0)
            }
            val box=DiskVectorStrokeStore.Box(19400,19400,20424,20424)
            // Pages can have different boundary counts because V2's charge is
            // deliberately conservative. Compare complete ordered records.
            fun read(s:DiskVectorStrokeStore):List<StrokeRecord>{
                val out=ArrayList<StrokeRecord>();var tok:DiskVectorStrokeStore.PageToken?=null
                do {val p=s.read("v",box,tok);out+=p.records;tok=p.next}while(tok!=null)
                return out
            }
            val ar=read(aStore);val br=read(bStore)
            assertEquals(ar,br);println("encoder exact durable queried records=${ar.size}")
          }
        }
        val mode=android.database.sqlite.SQLiteDatabase.OPEN_READONLY
        android.database.sqlite.SQLiteDatabase.openDatabase(pathA.absolutePath,null,mode).use { a ->
            android.database.sqlite.SQLiteDatabase.openDatabase(pathB.absolutePath,null,mode).use { b ->
                for(sql in listOf("SELECT seq,id,layer,l,t,r,b,raw,payload FROM strokes ORDER BY seq",
                    "SELECT layer,level,x,y,seq FROM cells ORDER BY layer,level,x,y,seq")) {
                    a.rawQuery(sql,null).use { x -> b.rawQuery(sql,null).use { y ->
                        var count=0
                        while(x.moveToNext()) {
                            assertTrue(y.moveToNext())
                            for(i in 0 until x.columnCount) {
                                assertEquals(x.getType(i),y.getType(i))
                                when(x.getType(i)) {
                                    android.database.Cursor.FIELD_TYPE_BLOB -> assertArrayEquals(x.getBlob(i),y.getBlob(i))
                                    android.database.Cursor.FIELD_TYPE_INTEGER -> assertEquals(x.getLong(i),y.getLong(i))
                                    android.database.Cursor.FIELD_TYPE_NULL -> assertTrue(y.isNull(i))
                                    else -> assertEquals(x.getString(i),y.getString(i))
                                }
                            }
                            count++
                        }
                        assertFalse(y.moveToNext());println("exact SQL rows=$count")
                    }}
                }
            }
        }
        for(path in listOf(pathA,pathB))android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use {db->
            db.rawQuery("SELECT COUNT(*) FROM strokes",null).use{c->assertTrue(c.moveToFirst());assertEquals(n.toLong(),c.getLong(0))}
            db.rawQuery("PRAGMA quick_check",null).use{c->assertTrue(c.moveToFirst());assertEquals("ok",c.getString(0))}
        }
        fun stat(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("Actual cold $n records, 24 points, $hotspot hotspot, exact $samples frames p50 ${stat(ta,.5)} -> ${stat(tb,.5)} p95 ${stat(ta,.95)} -> ${stat(tb,.95)} owner-thread only allocated $aa -> $ab")
    }
}
