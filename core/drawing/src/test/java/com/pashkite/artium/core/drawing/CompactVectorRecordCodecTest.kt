package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.CompactVectorRecordCodec
import com.pashkite.artium.core.drawing.vector.VectorRecordCodec
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Inflater
import kotlin.random.Random

class CompactVectorRecordCodecTest {
    private fun record(i:Int,count:Int=24,same:Boolean=false):StrokeRecord {
        val random=Random(i);val points=List(count){j->
            RawStylusPoint(j*.125f+i,j*.25f,Long.MIN_VALUE+j,random.nextFloat(),random.nextFloat(),
                random.nextFloat(),StylusToolType.entries[j%StylusToolType.entries.size],j%2==0,j%3==0,j%4==0)
        }
        val rendered=points.map {Vec2(it.x+if(same)0f else .25f,it.y)}
        return StrokeRecord("획-$i","층-$i",points,rendered,
            StrokeStyle("custom",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=0x80123456,sizePx=9f,
                opacity=.66f,stabilization=23,pressureSensitivity=.7f,baseBrushId="base",spacingRatio=.4f,
                pressureSizeInfluence=.3f,pressureOpacityInfluence=.5f,pressureGamma=1.6f,tiltWidthInfluence=.7f,wetness=.2f),
            isAutoCorrected=true,isVector=true,vectorWidths=List(rendered.size){random.nextFloat()*8},
            createdAtMs=Long.MAX_VALUE-i,clipPolygon=listOf(Vec2(-0f,0f),Vec2(1f,2f),Vec2(3f,4f)))
    }
    @Test fun compactRawTelemetryAndIndependentRenderedPointsExact() {
        repeat(300){i->
            val original=record(i,count=if(i%2==0)24 else 96,same=i%3==0)
            val p=checkNotNull(CompactVectorRecordCodec.tryEncode(original))
            assertEquals(original,CompactVectorRecordCodec.decode(p.bytes,p.rawBytes))
            assertEquals(VectorRecordCodec.decode(VectorRecordCodec.encode(original).bytes,VectorRecordCodec.encode(original).rawBytes),
                CompactVectorRecordCodec.decode(p.bytes,p.rawBytes))
        }
        val original=record(0).copy(rawPoints=listOf(RawStylusPoint(-0f,0f,0,0f,-0f,0f,StylusToolType.STYLUS)),
            renderedPoints=listOf(Vec2(-0f,0f)),vectorWidths=emptyList())
        val packed=checkNotNull(CompactVectorRecordCodec.tryEncode(original))
        val decoded=CompactVectorRecordCodec.decode(packed.bytes,packed.rawBytes)
        assertEquals((-0f).toRawBits(),decoded.rawPoints.single().x.toRawBits())
        assertEquals((-0f).toRawBits(),decoded.rawPoints.single().tilt.toRawBits())
        assertEquals((-0f).toRawBits(),decoded.renderedPoints.single().x.toRawBits())
    }

    @Test fun reusableEncoderPreservesExactWireBytesAndIndependentResults() {
        val workspace=CompactVectorRecordCodec.Encoder()
        val retained=ArrayList<Pair<ByteArray,ByteArray>>()
        workspace.use { encoder ->
            repeat(240) { i ->
                val r=record(i,count=listOf(1,24,96,300)[i%4],same=i%3==0)
                val old=checkNotNull(CompactVectorRecordCodec.tryEncode(r))
                val fast=checkNotNull(encoder.tryEncode(r))
                assertEquals(old.rawBytes,fast.rawBytes)
                assertArrayEquals(old.bytes,fast.bytes)
                assertEquals(r,CompactVectorRecordCodec.decode(fast.bytes,fast.rawBytes))
                if(i%10==0) retained+=fast.bytes to fast.bytes.clone()
            }
            val tooLarge=record(400,2000,same=true).copy(vectorWidths=emptyList(),clipPolygon=emptyList())
            assertNull(encoder.tryEncode(tooLarge))
            val small=record(401,1,same=true)
            assertArrayEquals(checkNotNull(CompactVectorRecordCodec.tryEncode(small)).bytes,
                checkNotNull(encoder.tryEncode(small)).bytes)
        }
        retained.forEach { (bytes,expected)->assertArrayEquals(expected,bytes) }
        assertThrows(IllegalStateException::class.java) { workspace.tryEncode(record(0)) }
    }

    @Test fun reusableDecoderRetainsExactIndependentPointsAndRecoversAfterCorruption() {
        val d=CompactVectorRecordCodec.Decoder()
        val retained=ArrayList<Pair<StrokeRecord,StrokeRecord>>()
        d.use { decoder->
            repeat(240){i->
                val base=record(i,count=listOf(1,24,96,300)[i%4],same=i%3==0)
                val r=when(i%5){
                    0->base.copy(renderedPoints=base.renderedPoints+List(17){Vec2(-0f,0f)},vectorWidths=emptyList())
                    1->base.copy(rawPoints=emptyList(),renderedPoints=emptyList(),vectorWidths=emptyList())
                    else->base
                }
                val p=checkNotNull(CompactVectorRecordCodec.tryEncode(r))
                val encoded=if(i%2==0)p.bytes else stored(raw(p.bytes))
                val actual=decoder.decode(encoded,p.rawBytes)
                assertEquals(r,actual)
                assertEquals(CompactVectorRecordCodec.decode(encoded,p.rawBytes),actual)
                if(i%10==0)retained+=actual to r
                for(b in listOf(encoded.copyOf(encoded.size-1),encoded+byteArrayOf(9),
                    encoded.clone().apply{this[9]=(this[9].toInt() xor 1).toByte()})) {
                    assertTrue(runCatching{decoder.decode(b,p.rawBytes)}.isFailure)
                    assertEquals(r,decoder.decode(encoded,p.rawBytes))
                }
                assertTrue(runCatching{decoder.decode(encoded,p.rawBytes+1)}.isFailure)
                val legacy=VectorRecordCodec.encode(r)
                assertEquals(r,decoder.decode(legacy.bytes,legacy.rawBytes))
            }
        }
        retained.forEach{(actual,expected)->assertEquals(expected,actual)}
        val p=checkNotNull(CompactVectorRecordCodec.tryEncode(record(0)))
        assertThrows(IllegalStateException::class.java){d.decode(p.bytes,p.rawBytes)}
    }

    @Test fun repeatedImmutableStyleCacheDistinguishesExactContentAndKeepsBounds() {
        CompactVectorRecordCodec.Decoder(true).use { fast->
            CompactVectorRecordCodec.Decoder(false).use { old->
                val base=record(0)
                repeat(160){i->
                    val style=if(i%3==0) base.style else base.style.copy(brushId="unique-$i",colorArgb=0xff000000L+i,
                        tiltWidthInfluence=if(i%2==0) -0f else 0f,tip=BrushTip(flow=(i%10)/10f))
                    val r=base.copy(strokeId="style-$i",style=style)
                    val p=checkNotNull(CompactVectorRecordCodec.tryEncode(r))
                    assertEquals(r,fast.decode(p.bytes,p.rawBytes));assertEquals(old.decode(p.bytes,p.rawBytes),fast.decode(p.bytes,p.rawBytes))
                }
                // Malformed style text must still be rejected after repeated hits.
                val packed=checkNotNull(CompactVectorRecordCodec.tryEncode(base))
                val body=raw(packed.bytes);val cursor=ByteBuffer.wrap(body)
                repeat(2){val n=cursor.int;cursor.position(cursor.position()+n)}
                assertTrue(cursor.int>0);body[cursor.position()]=0x7f
                assertTrue(runCatching{fast.decode(stored(body),packed.rawBytes)}.isFailure)
                assertEquals(base,fast.decode(packed.bytes,packed.rawBytes))
            }
        }
    }

    private fun raw(p:ByteArray):ByteArray {
        val b=ByteBuffer.wrap(p);b.int;val flag=b.get().toInt();val size=b.int;b.int
        if(flag==0)return p.copyOfRange(VectorRecordCodec.HEADER,p.size)
        val d=Inflater();val out=ByteArray(size)
        try{d.setInput(p,VectorRecordCodec.HEADER,p.size-VectorRecordCodec.HEADER);var at=0
            while(at<size&&!d.finished()){val n=d.inflate(out,at,size-at);assertTrue(n>0);at+=n}
            assertEquals(size,at);assertTrue(d.finished());return out
        }finally{d.end()}
    }
    private fun stored(raw:ByteArray):ByteArray=ByteBuffer.allocate(VectorRecordCodec.HEADER+raw.size)
        .putInt(0x41565232).put(0.toByte()).putInt(raw.size).putInt(CRC32().apply{update(raw)}.value.toInt()).put(raw).array()

    @Test fun rejectsCorruptionUnknownFlagTrailingDataAndBudgetTampering() {
        val original=record(43)
        val p=checkNotNull(CompactVectorRecordCodec.tryEncode(original))
        val body=raw(p.bytes)
        assertEquals(original,CompactVectorRecordCodec.decode(stored(body),p.rawBytes))
        // Pin the durable raw-byte format, not just two mutually agreeing codecs.
        val view=ByteBuffer.wrap(body)
        repeat(3){val n=view.int;view.position(view.position()+n)}
        view.long;view.get();view.get()
        assertEquals(original.rawPoints.size,view.int)
        view.position(view.position()+28*original.rawPoints.size)
        val stableCodes=listOf(StylusToolType.STYLUS,StylusToolType.ERASER,StylusToolType.FINGER,StylusToolType.MOUSE,StylusToolType.UNKNOWN)
        original.rawPoints.forEach {point->assertEquals(stableCodes.indexOf(point.toolType),view.get().toInt() and 7)}
        assertEquals(body.size+192*original.rawPoints.size+64*original.renderedPoints.size+
            16*original.vectorWidths.size+64*original.clipPolygon.size+512,p.rawBytes)
        val invalid=listOf(p.bytes.copyOf(p.bytes.size-1),p.bytes+byteArrayOf(1),
            p.bytes.clone().apply{this[9]=(this[9].toInt() xor 1).toByte()},
            p.bytes.clone().apply{this[0]=0},
            p.bytes.clone().apply{this[4]=2})
        for(b in invalid)assertTrue(runCatching{CompactVectorRecordCodec.decode(b,p.rawBytes)}.isFailure)
        assertTrue(runCatching{CompactVectorRecordCodec.decode(p.bytes,p.rawBytes+1)}.isFailure)
        val raw=raw(p.bytes);val header=ByteBuffer.wrap(raw)
        repeat(3){val n=header.int;header.position(header.position()+n)}
        header.long;header.get();header.get()
        header.putInt(8193) // Recompute CRC: malformed count still rejected.
        assertTrue(runCatching{CompactVectorRecordCodec.decode(stored(raw),p.rawBytes)}.isFailure)
        val legacy=VectorRecordCodec.encode(original)
        assertEquals(original,CompactVectorRecordCodec.decode(legacy.bytes,legacy.rawBytes))
        assertTrue(runCatching{VectorRecordCodec.decode(p.bytes,p.rawBytes)}.isFailure)
    }
    @Test fun conservativeChargeFallsBackForOversizedShape() {
        val long=record(0,2000,same=true).copy(vectorWidths=emptyList(),clipPolygon=emptyList())
        assertNull(CompactVectorRecordCodec.tryEncode(long))
        val legacy=VectorRecordCodec.encode(long)
        assertEquals(long,CompactVectorRecordCodec.decode(legacy.bytes,legacy.rawBytes))
    }
}
