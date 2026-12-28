package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.VectorRecordCodec
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test

class VectorRecordCodecTest {
    private fun record(i: Int,x: Float,y: Float)=StrokeRecord(
        "stroke-$i","v",listOf(RawStylusPoint(x,y,i.toLong(),.42f,.18f,.1f,StylusToolType.STYLUS),
            RawStylusPoint(x+5,y+2,i+1L,.85f,.32f,.05f,StylusToolType.STYLUS)),
        listOf(Vec2(x,y),Vec2(x+5,y+2)),StrokeStyle("round",BrushType.ROUND_BRUSH,colorArgb=0xff123456,sizePx=5f),
        isVector=true,vectorWidths=listOf(2f,4f),createdAtMs=i.toLong())

    @Test fun compressedPayloadPreservesRawAndRenderedDataAndDetectsCorruption() {
        val original=record(1,20f,40f)
        val p=VectorRecordCodec.encode(original)
        assertEquals(original,VectorRecordCodec.decode(p.bytes,p.rawBytes))
        assertTrue(p.bytes.size < p.rawBytes)
        val bad=p.bytes.clone(); bad[9]=(bad[9].toInt() xor 1).toByte()
        assertTrue(runCatching { VectorRecordCodec.decode(bad,p.rawBytes) }.isFailure)
        assertTrue(runCatching { VectorRecordCodec.decode(p.bytes,p.rawBytes+1) }.isFailure)
        assertTrue(runCatching { VectorRecordCodec.decode(p.bytes.copyOf(p.bytes.size-1),p.rawBytes) }.isFailure)
        assertTrue(runCatching { VectorRecordCodec.decode(p.bytes+byteArrayOf(1),p.rawBytes) }.isFailure)
    }

    @Test fun thousandsOfRealRecordsRoundTripWithoutWastingStorage() {
        var originalBytes=0L
        var encodedBytes=0L
        repeat(10_000) { i ->
            val original=record(i,(i*119%40_000).toFloat(),(i*173%40_000).toFloat())
            val packed=VectorRecordCodec.encode(original)
            originalBytes+=packed.rawBytes; encodedBytes+=packed.bytes.size
            assertEquals(original,VectorRecordCodec.decode(packed.bytes,packed.rawBytes))
        }
        println("10,000 distinct vector records: raw=$originalBytes packed=$encodedBytes")
        assertTrue(encodedBytes<originalBytes)
    }
}
