package com.pashkite.artium.core.drawing.layer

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
class CompactOrderedMixedProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualOrderedPairReopensExact() {
        val n=System.getProperty("artium.compact.bound.count","100000").toInt()
        require(n in 10_000..1_000_000)
        val hotspot=minOf(n/10,10_000)
        val old=File(folder.root,"legacy.mixlab");val compact=File(folder.root,"compact.mixlab")
        val rng=Random(891);val types=listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.MARKER,BrushType.PENCIL)
        fun record(i:Int):StrokeRecord {
            val hot=i<hotspot
            val x=if(hot)19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val y=if(hot)19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(24){j->Vec2(x+j*4*kotlin.math.cos(angle),y+j*4*kotlin.math.sin(angle))}
            return StrokeRecord("v-$i","lineart",pts.mapIndexed{j,p->RawStylusPoint(p.x,p.y,j*8L,.8f,.3f,.4f,StylusToolType.STYLUS)},
                pts,StrokeStyle(types[i%4].name,types[i%4],brushVersion=if(i%4==3)1 else 2,colorArgb=0xff223344,sizePx=6f),
                isVector=true,createdAtMs=i.toLong())
        }
        val views=listOf(19_456 to 19_456,19_968 to 19_456,19_456 to 19_968,19_968 to 19_968)
        fun read(d:BoundMixedDocument,view:Pair<Int,Int>):IntArray {
            val b=d.render(view.first,view.second,512,512)
            return try{IntArray(512*512).also{NativeRasterPixels.read(b,it,512)}}finally{b.recycle()}
        }
        val raster=SparseTileJournal.Edit(SparseTileJournal.Key(0,76,76),
            IntArray(SparseTileJournal.PIXELS){0xffcdd0da.toInt()})
        var writeA=0L;var writeB=0L;lateinit var expected:List<IntArray>
        BoundMixedDocument.create(old,40000,40000,ordered=true,parallelVectorColdTiles=true,persistVectorTiles=true).use{a->
          BoundMixedDocument.create(compact,40000,40000,ordered=true,parallelVectorColdTiles=true,
              persistVectorTiles=true,compactVectorPayload=true).use{b->
            a.commitRaster(listOf(raster));b.commitRaster(listOf(raster))
            for(i in 0 until n step 128){
                val rows=(i until minOf(i+128,n)).map(::record)
                fun aw(){val t=System.nanoTime();a.appendVector(rows);writeA+=System.nanoTime()-t}
                fun bw(){val t=System.nanoTime();b.appendVector(rows);writeB+=System.nanoTime()-t}
                if(i/128%2==0){aw();bw()}else{bw();aw()}
            }
            assertEquals(a.orderedOrdinal(),b.orderedOrdinal())
            val fa=views.map{read(a,it)};val fb=views.map{read(b,it)}
            fa.zip(fb).forEach{(x,y)->assertArrayEquals(x,y)}
            expected=fb
          }
        }
        for(dir in listOf(old,compact)){
            android.database.sqlite.SQLiteDatabase.openDatabase(File(dir,"ink.avdb").absolutePath,null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use{db->
                db.rawQuery("SELECT COUNT(*) FROM strokes",null).use{c->assertTrue(c.moveToFirst());assertEquals(n.toLong(),c.getLong(0))}
                db.rawQuery("PRAGMA quick_check",null).use{c->assertTrue(c.moveToFirst());assertEquals("ok",c.getString(0))}
                db.rawQuery("SELECT COUNT(*),COALESCE(SUM(bytes),0) FROM vector_history_actions",null).use{c->
                    assertTrue(c.moveToFirst());assertTrue(c.getLong(0)<=128);assertTrue(c.getLong(1)<=64L*1024*1024)
                    println("${dir.name} retained history actions=${c.getLong(0)} accounted bytes=${c.getLong(1)}")
                }
            }
        }
        BoundMixedDocument.open(old,parallelVectorColdTiles=true,persistVectorTiles=true).use{a->
          BoundMixedDocument.open(compact,parallelVectorColdTiles=true,persistVectorTiles=true).use{b->
            assertEquals(a.orderedOrdinal(),b.orderedOrdinal())
            views.forEachIndexed{i,v->assertArrayEquals(expected[i],read(a,v));assertArrayEquals(expected[i],read(b,v))}
          }
        }
        println("ordered bound $n distinct 24-point strokes exact 4+8 composites, ink DB ${File(old,"ink.avdb").length()} -> ${File(compact,"ink.avdb").length()} append ms ${writeA/1e6} -> ${writeB/1e6}; concurrent-load timing not controlled")
    }
}
