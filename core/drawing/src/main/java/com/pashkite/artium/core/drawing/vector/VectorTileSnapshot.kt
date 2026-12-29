package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.UUID

/**
 * Optional derived cache of exact canonical tiles, never source artwork.
 * Bound durable receipt and renderer ABI must match; a checked small index
 * binds each key to an individual tile SHA-256. Only requested tiles are read.
 * This is not authentication against a hostile raw DB writer without receipts.
 */
internal object VectorTileSnapshot {
    private const val MAGIC=0x41565443 // AVTC
    private const val LEGACY_FORMAT=1
    private const val FORMAT=2
    const val MAX_TILES=32
    private const val SIDE=256
    private const val PIXELS=SIDE*SIDE
    private const val TILE_BYTES=PIXELS*4
    private const val MAX_LAYER_BYTES=1024
    private const val HASH_BYTES=32
    private const val HEADER_BYTES=88
    private const val MAX_INDEX_BYTES=MAX_TILES*(MAX_LAYER_BYTES+20+HASH_BYTES)
    private const val MAX_BYTES=HEADER_BYTES+MAX_INDEX_BYTES+HASH_BYTES+MAX_TILES.toLong()*TILE_BYTES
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
    internal data class Descriptor(val offset:Long,val hash:ByteArray)
    private fun regular(path:File)=Files.isRegularFile(path.toPath(),LinkOption.NOFOLLOW_LINKS)
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun readOwner(input:DataInputStream,allowLegacy:Boolean=false):UUID {
        require(input.readInt()==MAGIC)
        val format=input.readInt();require(format==FORMAT || allowLegacy && format==LEGACY_FORMAT)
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
    private fun readKey(input:DataInputStream):Key {
        val size=input.readInt();require(size in 1..MAX_LAYER_BYTES)
        val bytes=ByteArray(size).also(input::readFully)
        val layer=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        return Key(layer,input.readInt(),input.readInt(),input.readInt(),input.readInt())
    }

    /** A valid index is small. Each raw tile is independently verified after
     * a positional read; no file descriptor remains alive between requests. */
    internal class Index internal constructor(private val path:File,
                                               private val descriptors:Map<Key,Descriptor>) {
        val keys:Set<Key> get()=descriptors.keys
        fun contains(key:Key)=key in descriptors
        fun read(key:Key,isCurrent:()->Boolean):Entry? {
            val descriptor=descriptors[key] ?: return null
            if(!isCurrent())throw java.util.concurrent.CancellationException("Superseded tile snapshot")
            val raw=ByteArray(TILE_BYTES)
            FileChannel.open(path.toPath(),StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS).use { channel->
                val destination=ByteBuffer.wrap(raw)
                while(destination.hasRemaining()) {
                    if(!isCurrent())throw java.util.concurrent.CancellationException("Superseded tile snapshot")
                    check(channel.read(destination,descriptor.offset+destination.position())>0) { "Incomplete tile snapshot" }
                }
            }
            require(digest(raw).contentEquals(descriptor.hash)) { "Tile snapshot checksum" }
            if(!isCurrent())throw java.util.concurrent.CancellationException("Superseded tile snapshot")
            return Entry(key,IntArray(PIXELS).also{ByteBuffer.wrap(raw).asIntBuffer().get(it)})
        }
    }

    fun readIndex(path:File,stamp:Stamp):Index {
        require(regular(path))
        val length=Files.size(path.toPath())
        require(length in HEADER_BYTES+HASH_BYTES+TILE_BYTES.toLong()..MAX_BYTES)
        Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).buffered().use { source ->
            val input=DataInputStream(source)
            val header=ByteArray(HEADER_BYTES).also(input::readFully)
            val h=DataInputStream(ByteArrayInputStream(header))
            readStamp(h,stamp)
            val count=h.readInt();val tableBytes=h.readInt()
            require(count in 1..MAX_TILES && tableBytes in count*(21+HASH_BYTES)..MAX_INDEX_BYTES)
            val payloadStart=HEADER_BYTES.toLong()+tableBytes+HASH_BYTES
            require(length==payloadStart+count.toLong()*TILE_BYTES)
            val table=ByteArray(tableBytes).also(input::readFully)
            val check=ByteArray(HASH_BYTES).also(input::readFully)
            val hash=MessageDigest.getInstance("SHA-256")
            hash.update(header);hash.update(table)
            require(hash.digest().contentEquals(check)) { "Tile snapshot index checksum" }
            val descriptors=LinkedHashMap<Key,Descriptor>(count)
            val body=DataInputStream(ByteArrayInputStream(table))
            repeat(count) { i->
                val key=readKey(body)
                val tileHash=ByteArray(HASH_BYTES).also(body::readFully)
                require(descriptors.put(key,Descriptor(payloadStart+i.toLong()*TILE_BYTES,tileHash))==null)
            }
            require(body.read()==-1)
            return Index(path,descriptors)
        }
    }

    /** Complete validation useful for checks/tests. Renderer uses readIndex
     * and verifies individual requested tiles; corrupt tiles fall back. */
    fun load(path:File,stamp:Stamp,isCurrent:()->Boolean):List<Entry> {
        val index=readIndex(path,stamp)
        return index.keys.map { checkNotNull(index.read(it,isCurrent)) }
    }

    /** Same source's v1 derived cache may be replaced (v1 read ignored).
     * New publication is exclusive, foreign/unknown paths stay untouched. */
    fun save(path:File,stamp:Stamp,entries:List<Entry>) {
        require(entries.size in 1..MAX_TILES && entries.map { it.key }.toSet().size==entries.size)
        fun recognized():Boolean = regular(path) && try {
            Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).use { readOwner(DataInputStream(it),allowLegacy=true)==stamp.identity }
        } catch(_:Exception) { false }
        fun serialize(raw:OutputStream) {
            val scratch=ByteArray(TILE_BYTES);val ints=ByteBuffer.wrap(scratch).asIntBuffer()
            val tableStream=ByteArrayOutputStream();val table=DataOutputStream(tableStream)
            for(entry in entries) {
                val k=entry.key;val layer=k.layer.toByteArray(Charsets.UTF_8)
                table.writeInt(layer.size);table.write(layer);table.writeInt(k.col);table.writeInt(k.row);table.writeInt(k.docW);table.writeInt(k.docH)
                ints.position(0);ints.put(entry.pixels);table.write(digest(scratch))
            }
            table.flush()
            val metadata=tableStream.toByteArray();require(metadata.size<=MAX_INDEX_BYTES)
            val headerStream=ByteArrayOutputStream(HEADER_BYTES);val header=DataOutputStream(headerStream)
            writeStamp(header,stamp);header.writeInt(entries.size);header.writeInt(metadata.size);header.flush()
            val headerBytes=headerStream.toByteArray();check(headerBytes.size==HEADER_BYTES)
            val hash=MessageDigest.getInstance("SHA-256");hash.update(headerBytes);hash.update(metadata)
            val output=BufferedOutputStream(raw)
            output.write(headerBytes);output.write(metadata);output.write(hash.digest())
            for(entry in entries) { ints.position(0);ints.put(entry.pixels);output.write(scratch) }
            output.flush()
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
