package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Optional, derived recovery metadata, never artwork or source authority.
 * An exact source-prefix digest is independently verified by the journal.
 * This envelope bounds and checks the serialized index itself. It is not an
 * authentication mechanism against a hostile process modifying both files.
 */
internal object RasterRecoveryIndex {
    private const val MAGIC=0x41524931 // ARI1
    private const val ATP3=0x41545033
    private const val ATP4=0x41545034
    private const val HASH_BYTES=32
    private const val HEADER_BYTES=72L
    private const val MAX_FILE_BYTES=64L*1024*1024
    data class Binding(val id:UUID,val width:Int,val height:Int,val orderedReceipts:Boolean=false)
    data class Header(val prefixBytes:Long,val prefixHash:ByteArray)
    data class Loaded<T>(val header:Header,val state:T)

    internal fun digest()=MessageDigest.getInstance("SHA-256")
    private fun regular(path:File)=Files.isRegularFile(path.toPath(),LinkOption.NOFOLLOW_LINKS)
    private fun readHeader(input:DataInputStream,binding:Binding):Header {
        require(input.readInt()==MAGIC && input.readInt()==(if(binding.orderedReceipts) ATP4 else ATP3))
        require(UUID(input.readLong(),input.readLong())==binding.id)
        require(input.readInt()==binding.width && input.readInt()==binding.height)
        val bytes=input.readLong()
        require(bytes>=32)
        return Header(bytes,ByteArray(HASH_BYTES).also(input::readFully))
    }
    private fun writeHeader(out:DataOutputStream,binding:Binding,header:Header) {
        require(header.prefixBytes>=32 && header.prefixHash.size==HASH_BYTES)
        out.writeInt(MAGIC);out.writeInt(if(binding.orderedReceipts) ATP4 else ATP3)
        out.writeLong(binding.id.mostSignificantBits);out.writeLong(binding.id.leastSignificantBits)
        out.writeInt(binding.width);out.writeInt(binding.height)
        out.writeLong(header.prefixBytes);out.write(header.prefixHash)
    }

    private class BoundedInput(private val source:InputStream,private var remaining:Long):InputStream() {
        override fun read():Int {
            if(remaining==0L) return -1
            val b=source.read()
            if(b>=0) remaining--
            return b
        }
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(len==0) return 0
            if(remaining==0L) return -1
            val n=source.read(b,off,minOf(remaining,len.toLong()).toInt())
            if(n>0) remaining-=n
            return n
        }
    }
    private class BoundedOutput(private val target:OutputStream,private var remaining:Long):OutputStream() {
        override fun write(b:Int) {
            require(remaining>0) { "Recovery index exceeds budget" }
            target.write(b);remaining--
        }
        override fun write(b:ByteArray,off:Int,len:Int) {
            require(len.toLong()<=remaining) { "Recovery index exceeds budget" }
            target.write(b,off,len);remaining-=len
        }
        override fun flush()=target.flush()
    }

    fun <T> load(path:File,binding:Binding,read:(DataInputStream,Header)->T):Loaded<T> {
        require(regular(path)) { "Missing or unsafe recovery index" }
        val length=Files.size(path.toPath())
        require(length in HEADER_BYTES+HASH_BYTES..MAX_FILE_BYTES)
        Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).buffered().use { source ->
            val checksum=digest()
            val body=DataInputStream(BufferedInputStream(DigestInputStream(BoundedInput(source,length-HASH_BYTES),checksum)))
            val header=readHeader(body,binding)
            val value=read(body,header)
            require(body.read()==-1) { "Unexpected recovery metadata" }
            val expected=ByteArray(HASH_BYTES).also(DataInputStream(source)::readFully)
            require(source.read()==-1 && checksum.digest().contentEquals(expected)) { "Recovery index checksum" }
            return Loaded(header,value)
        }
    }

    /** Only overwrite a recognizable cache belonging to this exact source.
     * A new file uses exclusive CREATE_NEW publication; an arbitrary collision,
     * link, or foreign/unknown header is never replaced. Failure can just fall
     * back to full source replay. */
    fun save(path:File,binding:Binding,header:Header,write:(DataOutputStream)->Unit) {
        fun recognized():Boolean {
            if(!regular(path)) return false
            return try {
                Files.newInputStream(path.toPath(),LinkOption.NOFOLLOW_LINKS).use { readHeader(DataInputStream(it),binding);true }
            } catch(_:Exception) { false }
        }
        fun serialize(raw:OutputStream) {
            val checksum=digest()
            val data=DataOutputStream(BufferedOutputStream(DigestOutputStream(BoundedOutput(raw,MAX_FILE_BYTES-HASH_BYTES),checksum)))
            writeHeader(data,binding,header)
            write(data)
            data.flush()
            raw.write(checksum.digest())
        }
        if(Files.exists(path.toPath(),LinkOption.NOFOLLOW_LINKS)) {
            require(recognized()) { "Unrecognized recovery index collision" }
            writeDocumentAtomically(path,publish={ staged,destination ->
                require(recognized()) { "Unrecognized recovery index collision" }
                Files.move(staged.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            },write=::serialize)
        } else {
            // Android SELinux forbids app-data hard links. A derived cache may
            // be incomplete after interruption: its envelope checksum rejects
            // incomplete data. CREATE_NEW never overwrites any collision.
            // The source journal's exclusive owner lock covers all readers
            // and writers; this is not an authoritative artwork file.
            FileChannel.open(path.toPath(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE).use { channel ->
                serialize(Channels.newOutputStream(channel))
                channel.force(true)
            }
        }
    }
}
