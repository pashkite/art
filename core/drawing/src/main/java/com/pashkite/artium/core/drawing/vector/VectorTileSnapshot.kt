package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Optional derived cache of exact canonical tiles, never source artwork.
 * Bound durable receipt and renderer ABI must match; no partial publication
 * to the in-memory cache on invalid envelope. The private store/layout owner
 * excludes supported concurrent mutations. This is not authentication
 * against a process changing a raw SQLite file without its durable receipt.
 */
internal object VectorTileSnapshot {
    private const val MAGIC=0x41565443 // AVTC
    private const val FORMAT=1
    const val MAX_TILES=32
    private const val SIDE=256
    private const val PIXELS=SIDE*SIDE
    private const val TILE_BYTES=PIXELS*4
    private const val MAX_LAYER_BYTES=1024
    private const val HASH_BYTES=32
    private const val MAX_BYTES=MAX_TILES.toLong()*(TILE_BYTES+MAX_LAYER_BYTES+24)+128
    data class Stamp(val identity:UUID,val sequence:Long,val nonce:UUID,val renderer:ByteArray) {
        init { require(sequence>=0 && renderer.size==HASH_BYTES) }
    }
    data class Key(val layer:String,val col:Int,val row:Int,val docW:Int,val docH:Int) {
        init {
            require(layer.isNotBlank() && layer.toByteArray(Charsets.UTF_8).size in 1..MAX_LAYER_BYTES)
            require(docW in 1..65_536 && docH in 1..65_536)
            require(col in 0..(docW-1)/SIDE && row in 0..(docH-1)/SIDE)
        }
    }
    data class Entry(val key:Key,val pixels:IntArray) {
        init { require(pixels.size==PIXELS) }
    }
    private fun regular(path:File)=Files.isRegularFile(path.toPath(),LinkOption.NOFOLLOW_LINKS)
    private fun readOwner(input:DataInputStream):UUID {
        require(input.readInt()==MAGIC && input.readInt()==FORMAT)
        return UUID(input.readLong(),input.readLong())
    }
    private fun readStamp(input:DataInputStream,expected:Stamp) {
        require(readOwner(input)==expected.identity)
        require(input.readLong()==expected.sequence && UUID(input.readLong(),input.readLong())==expected.nonce)
        require(ByteArray(HASH_BYTES).also(input::readFully).contentEquals(expected.renderer))
    }
    private fun writeStamp(out:DataOutputStream,stamp:Stamp) {
        out.writeInt(MAGIC);out.writeInt(FORMAT)
        out.writeLong(stamp.identity.mostSignificantBits);out.writeLong(stamp.identity.leastSignificantBits)
        out.writeLong(stamp.sequence);out.writeLong(stamp.nonce.mostSignificantBits);out.writeLong(stamp.nonce.leastSignificantBits)
        out.write(stamp.renderer)
    }
    private class BoundedInput(private val source:InputStream,private var remaining:Long):InputStream() {
        override fun read():Int {
            if(remaining==0L) return -1
            val b=source.read();if(b>=0) remaining--;return b
        }
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(len==0)return 0
            if(remaining==0L)return -1
            val n=source.read(b,off,minOf(len.toLong(),remaining).toInt());if(n>0)remaining-=n;return n
        }
    }

    fun load(path:File,stamp:Stamp,isCurrent:()->Boolean):List<Entry> {
        require(regular(path))
        val length=Files.size(path.toPath())
        require(length in 112L..MAX_BYTES)
        Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).buffered().use { source ->
            val hash=MessageDigest.getInstance("SHA-256")
            val input=DataInputStream(BufferedInputStream(DigestInputStream(BoundedInput(source,length-HASH_BYTES),hash)))
            readStamp(input,stamp)
            val count=input.readInt();require(count in 1..MAX_TILES)
            val result=ArrayList<Entry>(count);val seen=HashSet<Key>()
            val raw=ByteArray(TILE_BYTES)
            val ints=ByteBuffer.wrap(raw).asIntBuffer()
            repeat(count) {
                if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded tile snapshot")
                val size=input.readInt();require(size in 1..MAX_LAYER_BYTES)
                val bytes=ByteArray(size).also(input::readFully)
                val layer=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
                val key=Key(layer,input.readInt(),input.readInt(),input.readInt(),input.readInt())
                require(seen.add(key))
                input.readFully(raw)
                ints.position(0)
                result+=Entry(key,IntArray(PIXELS).also { ints.get(it) })
            }
            require(input.read()==-1)
            val expected=ByteArray(HASH_BYTES).also(DataInputStream(source)::readFully)
            require(source.read()==-1 && hash.digest().contentEquals(expected)) { "Tile snapshot checksum" }
            return result
        }
    }

    /** Exact receipt may be stale, but only the same recognizable derived owner
     * slot may be replaced. Unknown/foreign/missing owner headers stay intact. */
    fun save(path:File,stamp:Stamp,entries:List<Entry>) {
        require(entries.size in 1..MAX_TILES && entries.map { it.key }.toSet().size==entries.size)
        fun recognized():Boolean = regular(path) && try {
            Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).use { readOwner(DataInputStream(it))==stamp.identity }
        } catch(_:Exception) { false }
        fun serialize(raw:OutputStream) {
            val hash=MessageDigest.getInstance("SHA-256")
            val output=DataOutputStream(BufferedOutputStream(DigestOutputStream(raw,hash)))
            writeStamp(output,stamp);output.writeInt(entries.size)
            val scratch=ByteArray(TILE_BYTES);val ints=ByteBuffer.wrap(scratch).asIntBuffer()
            for(entry in entries) {
                val k=entry.key;val layer=k.layer.toByteArray(Charsets.UTF_8)
                output.writeInt(layer.size);output.write(layer);output.writeInt(k.col);output.writeInt(k.row);output.writeInt(k.docW);output.writeInt(k.docH)
                ints.position(0);ints.put(entry.pixels);output.write(scratch)
            }
            output.flush();raw.write(hash.digest())
        }
        if(Files.exists(path.toPath(),LinkOption.NOFOLLOW_LINKS)) {
            require(recognized()) { "Foreign tile snapshot collision" }
            writeDocumentAtomically(path,publish={ staged,destination->
                require(recognized()) { "Foreign tile snapshot collision" }
                Files.move(staged.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            },write=::serialize)
        } else {
            FileChannel.open(path.toPath(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE).use { channel->
                serialize(Channels.newOutputStream(channel));channel.force(true)
            }
        }
    }
}
