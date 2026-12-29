package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Optional version-2 records are confined to an explicitly created private
 * compact lineart database. Version 1 records remain readable there and no
 * existing store is converted. Both formats retain full raw telemetry.
 * Stored rawBytes is a conservative decode-budget charge, not just the
 * compact byte length; version 2 verifies that charge on every decode. */
internal object CompactVectorRecordCodec {
    private const val MAGIC=0x41565232 // AVR2
    private const val LEGACY_MAGIC=0x41565231
    private const val MAX_COUNT=8192
    private const val MAX_RAW=VectorRecordCodec.MAX_RAW
    private const val HEADER=VectorRecordCodec.HEADER
    private val json=Json {ignoreUnknownKeys=false;encodeDefaults=false}

    private fun utf8(s:String):ByteArray? {
        val bytes=s.encodeToByteArray()
        return bytes.takeIf {it.size<=MAX_RAW && it.decodeToString(throwOnInvalidSequence=true)==s}
    }

    private fun charge(rawSize:Int,rawPoints:Int,rendered:Int,widths:Int,clip:Int):Long=
        rawSize.toLong()+192L*rawPoints+64L*rendered+16L*widths+64L*clip+512L

    private fun DataOutputStream.bytes(b:ByteArray) {writeInt(b.size);write(b)}
    private fun DataInputStream.text():String {
        val size=readInt()
        require(size in 0..MAX_RAW && size<=available())
        val b=ByteArray(size).also(::readFully)
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString()
    }
    private fun DataInputStream.count(bytesEach:Int):Int {
        val n=readInt()
        require(n in 0..MAX_COUNT && n.toLong()*bytesEach<=available())
        return n
    }
    private fun DataInputStream.flag():Boolean {
        val v=readUnsignedByte();require(v in 0..1);return v==1
    }
    private fun DataInputStream.finite():Float=Float.fromBits(readInt()).also {require(it.isFinite())}
    // Durable codes, deliberately independent of enum declaration order.
    private fun toolCode(tool:StylusToolType):Int=when(tool){
        StylusToolType.STYLUS->0;StylusToolType.ERASER->1;StylusToolType.FINGER->2
        StylusToolType.MOUSE->3;StylusToolType.UNKNOWN->4
    }
    private fun toolFromCode(code:Int):StylusToolType=when(code){
        0->StylusToolType.STYLUS;1->StylusToolType.ERASER;2->StylusToolType.FINGER
        3->StylusToolType.MOUSE;4->StylusToolType.UNKNOWN
        else->error("Unknown compact vector tool code")
    }

    /** Append-scoped reusable exact wire buffer and zlib state. All published
     * payloads are independently allocated; the scratch arrays never escape.
     * No global/thread-local native resource or persistent format change. */
    internal class Encoder:java.io.Closeable {
        private val owner=Thread.currentThread()
        private var closed=false
        private val sink=WireBuffer()
        private var compressed=ByteArray(0)
        private val codec=Deflater(Deflater.BEST_SPEED)
        private val crc=CRC32()
        private fun current()=check(!closed && owner===Thread.currentThread())
        internal fun start(size:Int):java.io.OutputStream {current();sink.reset(size);return sink}
        internal fun raw(size:Int):ByteArray {current();return sink.exact(size)}
        internal fun output(size:Int):ByteArray {
            current();require(size in 1..MAX_RAW)
            if(compressed.size<size) compressed=ByteArray(minOf(MAX_RAW,maxOf(size,compressed.size*2)))
            return compressed
        }
        internal fun compressor():Deflater {current();codec.reset();return codec}
        internal fun checksum(raw:ByteArray,size:Int):Int {current();crc.reset();crc.update(raw,0,size);return crc.value.toInt()}
        fun tryEncode(record:StrokeRecord):VectorRecordCodec.Packed? {
            current();return tryEncodeInternal(record,this)
        }
        override fun close() {check(owner===Thread.currentThread());if(!closed){closed=true;codec.end()}}
    }

    private class WireBuffer:java.io.OutputStream() {
        private var data=ByteArray(0)
        private var limit=0
        private var position=0
        fun reset(size:Int) {
            require(size in 1..MAX_RAW)
            if(data.size<size) data=ByteArray(minOf(MAX_RAW,maxOf(size,data.size*2)))
            limit=size;position=0
        }
        override fun write(value:Int) {check(position<limit);data[position++]=value.toByte()}
        override fun write(bytes:ByteArray,off:Int,len:Int) {
            require(off in 0..bytes.size && len in 0..bytes.size-off)
            check(len<=limit-position)
            bytes.copyInto(data,position,off,off+len);position+=len
        }
        fun exact(size:Int):ByteArray {check(size==limit && position==limit);return data}
    }

    /** Unsupported size/shape falls back to the proven legacy codec. */
    fun tryEncode(r:StrokeRecord):VectorRecordCodec.Packed?=tryEncodeInternal(r,null)
    private fun tryEncodeInternal(r:StrokeRecord,workspace:Encoder?):VectorRecordCodec.Packed? {
        val n=r.rawPoints.size;val m=r.renderedPoints.size;val w=r.vectorWidths.size;val c=r.clipPolygon.size
        if(listOf(n,m,w,c).any {it>MAX_COUNT})return null
        if(r.rawPoints.any {!it.x.isFinite()||!it.y.isFinite()||!it.pressure.isFinite()||!it.tilt.isFinite()||!it.orientation.isFinite()} ||
            r.renderedPoints.any {!it.x.isFinite()||!it.y.isFinite()} ||
            r.vectorWidths.any {!it.isFinite()} || r.clipPolygon.any {!it.x.isFinite()||!it.y.isFinite()})return null
        val id=utf8(r.strokeId) ?:return null;val layer=utf8(r.layerId) ?:return null
        val style=utf8(json.encodeToString(StrokeStyle.serializer(),r.style)) ?:return null
        val same=n==m && r.rawPoints.indices.all {i->
            r.rawPoints[i].x.toRawBits()==r.renderedPoints[i].x.toRawBits() &&
                r.rawPoints[i].y.toRawBits()==r.renderedPoints[i].y.toRawBits()
        }
        // Three string lengths, timestamp, two booleans, four count/flag
        // fields, explicit raw columns, optional rendered columns.
        val rawSize=12L+id.size+layer.size+style.size+8L+2+4+29L*n+1+
            (if(same)0L else 4L+8L*m)+4L+4L*w+4L+8L*c
        if(rawSize !in 1..MAX_RAW.toLong())return null
        val budget=charge(rawSize.toInt(),n,m,w,c)
        if(budget>MAX_RAW)return null
        val size=rawSize.toInt()
        val sink=workspace?.start(size) ?: ByteArrayOutputStream(size)
        DataOutputStream(sink).use {out->
            out.bytes(id);out.bytes(layer);out.bytes(style)
            out.writeLong(r.createdAtMs);out.writeBoolean(r.isAutoCorrected);out.writeBoolean(r.isVector)
            out.writeInt(n)
            for(p in r.rawPoints)out.writeInt(p.x.toRawBits())
            for(p in r.rawPoints)out.writeInt(p.y.toRawBits())
            for(p in r.rawPoints)out.writeLong(p.t)
            for(p in r.rawPoints)out.writeInt(p.pressure.toRawBits())
            for(p in r.rawPoints)out.writeInt(p.tilt.toRawBits())
            for(p in r.rawPoints)out.writeInt(p.orientation.toRawBits())
            for(p in r.rawPoints)out.writeByte(toolCode(p.toolType) or
                (if(p.pressureSupported)8 else 0) or (if(p.tiltSupported)16 else 0) or (if(p.orientationSupported)32 else 0))
            out.writeBoolean(same)
            if(!same) {
                out.writeInt(m)
                for(p in r.renderedPoints)out.writeInt(p.x.toRawBits())
                for(p in r.renderedPoints)out.writeInt(p.y.toRawBits())
            }
            out.writeInt(w);for(v in r.vectorWidths)out.writeInt(v.toRawBits())
            out.writeInt(c);for(p in r.clipPolygon){out.writeInt(p.x.toRawBits());out.writeInt(p.y.toRawBits())}
        }
        val raw=workspace?.raw(size) ?: (sink as ByteArrayOutputStream).toByteArray().also {check(it.size==size)}
        val output=workspace?.output(size) ?: ByteArray(size)
        val codec=workspace?.compressor() ?: Deflater(Deflater.BEST_SPEED)
        val len:Int;val compressed:Boolean
        try {codec.setInput(raw,0,size);codec.finish();len=codec.deflate(output,0,size);compressed=codec.finished()&&len<size}
        finally {if(workspace==null) codec.end()}
        val payload=if(compressed)output else raw
        val payloadLength=if(compressed)len else size
        val checksum=workspace?.checksum(raw,size) ?: CRC32().apply {update(raw,0,size)}.value.toInt()
        val bytes=ByteBuffer.allocate(HEADER+payloadLength).putInt(MAGIC)
            .put(if(compressed)1.toByte()else 0.toByte()).putInt(size).putInt(checksum)
            .put(payload,0,payloadLength).array()
        return VectorRecordCodec.Packed(bytes,budget.toInt())
    }

    /** Page/union-scoped scratch. Only immutable point/style values escape.
     * Lazily allocate native inflater and buffers on a compact cache miss. */
    internal class Decoder(private val cacheStyles:Boolean=true):java.io.Closeable {
        private val owner=Thread.currentThread()
        private var closed=false
        private var inflater:Inflater?=null
        private var raw=ByteArray(0)
        private var crc:CRC32?=null
        private var telemetry:Telemetry?=null
        // StrokeStyle and BrushTip contain only immutable values. Exact decoded
        // JSON keys avoid equality conflation and never bypass UTF-8/CRC checks.
        private var styles:MutableMap<String,StrokeStyle>?=null
        internal fun style(value:String):StrokeStyle {
            current()
            val eligible=cacheStyles && value.length<=4096
            if(eligible) styles?.get(value)?.let{return it}
            val parsed=json.decodeFromString(StrokeStyle.serializer(),value)
            if(eligible) {
                val map=styles ?: HashMap<String,StrokeStyle>().also{styles=it}
                // Admission only: at most 16 * 4096 UTF-16 chars retained.
                if(map.size<16)map[value]=parsed
            }
            return parsed
        }
        private fun current()=check(!closed && owner===Thread.currentThread())
        fun decode(packed:ByteArray,expectedCharge:Int):StrokeRecord {
            current();return decodeInternal(packed,expectedCharge,this)
        }
        internal fun buffer(size:Int):ByteArray {
            current();require(size in 1..MAX_RAW)
            if(raw.size<size) raw=ByteArray(minOf(MAX_RAW,maxOf(size,raw.size*2)))
            return raw
        }
        internal fun decompressor():Inflater {
            current()
            return (inflater ?: Inflater().also {inflater=it}).also {it.reset()}
        }
        internal fun checksum(bytes:ByteArray,size:Int):Int {
            current()
            return (crc ?: CRC32().also {crc=it}).let {it.reset();it.update(bytes,0,size);it.value.toInt()}
        }
        internal fun columns(size:Int):Telemetry {
            current();require(size in 0..MAX_COUNT)
            val old=telemetry
            if(old!=null && old.xs.size>=size) return old
            return Telemetry(minOf(MAX_COUNT,maxOf(size,(old?.xs?.size ?:0)*2))).also {telemetry=it}
        }
        override fun close() {
            check(owner===Thread.currentThread())
            if(!closed) {closed=true;inflater?.end();inflater=null;raw=ByteArray(0);telemetry=null;crc=null;styles=null}
        }
    }

    internal class Telemetry(size:Int) {
        val xs=FloatArray(size);val ys=FloatArray(size);val ts=LongArray(size)
        val pressure=FloatArray(size);val tilt=FloatArray(size);val orientation=FloatArray(size)
    }

    fun decode(packed:ByteArray,expectedCharge:Int):StrokeRecord=decodeInternal(packed,expectedCharge,null)
    private fun decodeInternal(packed:ByteArray,expectedCharge:Int,workspace:Decoder?):StrokeRecord {
        require(packed.size in HEADER+1..HEADER+MAX_RAW && expectedCharge in 1..MAX_RAW)
        val header=ByteBuffer.wrap(packed);val magic=header.int
        if(magic==LEGACY_MAGIC)return VectorRecordCodec.decode(packed,expectedCharge)
        require(magic==MAGIC)
        val flag=header.get().toInt();val size=header.int;val expectedCrc=header.int
        require(size in 1..expectedCharge)
        val len=packed.size-HEADER
        val raw=when(flag){
            0->{
                require(len==size)
                if(workspace==null) packed.copyOfRange(HEADER,packed.size)
                else workspace.buffer(size).also {packed.copyInto(it,0,HEADER,packed.size)}
            }
            1->{
                require(len<size)
                val decoder=workspace?.decompressor() ?: Inflater()
                try {
                    decoder.setInput(packed,HEADER,len);val output=workspace?.buffer(size) ?: ByteArray(size);var offset=0
                    while(offset<size && !decoder.finished()){
                        val got=decoder.inflate(output,offset,size-offset);require(got>0);offset+=got
                    }
                    require(offset==size && decoder.finished() && decoder.remaining==0);output
                }finally{if(workspace==null) decoder.end()}
            }
            else->error("Unknown compact vector compression")
        }
        require((workspace?.checksum(raw,size) ?: CRC32().apply {update(raw,0,size)}.value.toInt())==expectedCrc) { "Compact vector checksum mismatch" }
        val input=DataInputStream(ByteArrayInputStream(raw,0,size))
        val id=input.text();val layer=input.text()
        val styleJson=input.text()
        val style=workspace?.style(styleJson) ?: json.decodeFromString(StrokeStyle.serializer(),styleJson)
        val created=input.readLong();val auto=input.flag();val vector=input.flag()
        val n=input.count(29)
        val columns=workspace?.columns(n)
        val xs=columns?.xs ?: FloatArray(n);val ys=columns?.ys ?: FloatArray(n);val ts=columns?.ts ?: LongArray(n)
        val pressure=columns?.pressure ?: FloatArray(n);val tilt=columns?.tilt ?: FloatArray(n);val orientation=columns?.orientation ?: FloatArray(n)
        for(i in 0 until n)xs[i]=input.finite()
        for(i in 0 until n)ys[i]=input.finite()
        for(i in 0 until n)ts[i]=input.readLong()
        for(i in 0 until n)pressure[i]=input.finite()
        for(i in 0 until n)tilt[i]=input.finite()
        for(i in 0 until n)orientation[i]=input.finite()
        val points=List(n){i->
            val flags=input.readUnsignedByte()
            require(flags and 0xc0==0)
            RawStylusPoint(xs[i],ys[i],ts[i],pressure[i],tilt[i],orientation[i],toolFromCode(flags and 7),
                flags and 8!=0,flags and 16!=0,flags and 32!=0)
        }
        val rendered=if(input.flag())List(n){i->Vec2(xs[i],ys[i])} else {
            val m=input.count(8);val rx=workspace?.columns(m)?.xs ?: FloatArray(m)
            for(i in 0 until m)rx[i]=input.finite()
            List(m){i->Vec2(rx[i],input.finite())}
        }
        val widths=List(input.count(4)){input.finite()}
        val clip=List(input.count(8)){Vec2(input.finite(),input.finite())}
        require(input.read()==-1 && charge(size,n,rendered.size,widths.size,clip.size)==expectedCharge.toLong())
        return StrokeRecord(id,layer,points,rendered,style,auto,vector,widths,created,clip)
    }
}
