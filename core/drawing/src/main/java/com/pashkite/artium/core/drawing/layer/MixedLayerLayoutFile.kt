package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import com.pashkite.artium.core.model.BlendModeType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.file.Files
import java.util.UUID
import java.util.zip.CRC32

/** Metadata only; neither a .artium replacement nor a cross-file transaction. */
@Serializable
internal data class MixedLayerLayout(
    val documentId:String,
    val width:Int,
    val height:Int,
    val revision:Long=0,
    /** Bottom to top. */
    val entries:List<Entry>,
) {
    @Serializable
    data class Entry(
        val id:String,
        val name:String,
        val rasterId:Long?=null,
        val vectorId:String?=null,
        val opacity:Float=1f,
        val visible:Boolean=true,
        val blend:BlendModeType=BlendModeType.NORMAL,
        val maskRasterId:Long?=null,
        val clipping:Boolean=false,
    ) {
        companion object { private val ID_PATTERN=Regex("[A-Za-z0-9_-]{1,128}") }
        init {
            require(id.matches(ID_PATTERN) && name.isNotBlank())
            val nameBytes=name.encodeToByteArray()
            require(nameBytes.size<=512 && nameBytes.decodeToString(throwOnInvalidSequence=true)==name && '\u0000' !in name)
            require((rasterId==null)!=(vectorId==null)) { "Exactly one layer source" }
            require(rasterId==null || rasterId>=0)
            if(vectorId!=null) {
                val bytes=vectorId.encodeToByteArray()
                require(vectorId.isNotBlank() && bytes.size<=256 && bytes.decodeToString(throwOnInvalidSequence=true)==vectorId && '\u0000' !in vectorId)
            }
            require(maskRasterId==null || maskRasterId>=0)
            require(opacity in 0f..1f)
        }

        internal fun sourceKey():Triple<Long?,String?,Long?> = Triple(rasterId,vectorId,maskRasterId)
        internal fun viewportLayer()=MixedLargeViewport.Layer(
            source=if(rasterId!=null) MixedLargeViewport.Source.Raster(rasterId)
                else MixedLargeViewport.Source.Vector(checkNotNull(vectorId)),
            opacity=opacity,visible=visible,blend=blend,maskRasterId=maskRasterId,clipping=clipping,
        )
    }
    init {
        require(UUID.fromString(documentId).toString()==documentId)
        require(width in 1..65_536 && height in 1..65_536 && revision>=0)
        require(entries.size in 1..4096)
        require(entries.map { it.id }.toSet().size==entries.size)
        val rasterIds=entries.mapNotNull { it.rasterId }
        val vectorIds=entries.mapNotNull { it.vectorId }
        val masks=entries.mapNotNull { it.maskRasterId }
        val rasterSet=rasterIds.toHashSet()
        require(rasterSet.size==rasterIds.size && vectorIds.toSet().size==vectorIds.size)
        require(masks.toSet().size==masks.size && masks.none { it in rasterSet })
    }

    internal fun detached()=copy(entries=entries.toList())
    internal fun forViewport()=entries.map { it.viewportLayer() }
}

/**
 * Independently persisted layer layout for an isolated experimental .mixlab
 * directory. No arbitrary source paths in metadata. The caller must still
 * own/bind the correct two stores: this does NOT authenticate their identity
 * or commit artwork changes with metadata. Only topology-preserving edits
 * (order/name/visibility/opacity/blend/clipping) may be saved. Adding/removing
 * layers or rebinding sources/masks requires a later cross-file recovery design.
 *
 * Single worker owns the lock and current revision. Exclusive creation/name reservation and atomic sibling replacement
 * never unlinks a good layout first; no recovery is attempted on corrupted data.
 */
internal class MixedLayerLayoutFile private constructor(
    private val path:File,
    private val lockFile:RandomAccessFile,
    private val lock:FileLock,
    initial:MixedLayerLayout,
):Closeable {
    private val owner=Thread.currentThread()
    private var closed=false
    private var current=initial.detached()

    companion object {
        private const val MAGIC=0x414d4c31 // AML1
        private const val VERSION=1
        private const val HEADER=16
        private const val MAX_RAW=2*1024*1024
        private val json=Json { ignoreUnknownKeys=false; encodeDefaults=true }

        fun create(directory:File,layout:MixedLayerLayout):MixedLayerLayoutFile {
            require(layout.revision==0L)
            val frozen=layout.detached()
            return acquire(directory,creating=true) { path ->
                write(path,frozen,creating=true)
                frozen
            }
        }

        fun open(directory:File):MixedLayerLayoutFile = acquire(directory,creating=false,load=::read)

        private fun acquire(directory:File,creating:Boolean,load:(File)->MixedLayerLayout):MixedLayerLayoutFile {
            require(directory.extension=="mixlab" && directory.isDirectory &&
                !Files.isSymbolicLink(directory.toPath())) { "Use an existing private .mixlab directory" }
            val path=File(directory,"layout.aml")
            val lockPath=File(directory,"layout.lock")
            require(!Files.isSymbolicLink(path.toPath()) && !Files.isSymbolicLink(lockPath.toPath()))
            require(if(creating) !path.exists() else path.isFile) { "Layout already exists or is missing" }
            val handle=RandomAccessFile(lockPath,"rw")
            try {
                val lock=checkNotNull(handle.channel.tryLock()) { "Layout already open" }
                try {
                    // Recheck after acquiring the exclusive lock.
                    require(if(creating) !path.exists() else path.isFile)
                    return MixedLayerLayoutFile(path,handle,lock,load(path))
                } catch(t:Throwable) { lock.release(); throw t }
            } catch(t:Throwable) { handle.close(); throw t }
        }

        private fun read(path:File):MixedLayerLayout {
            require(path.length() in (HEADER+1L)..(HEADER+MAX_RAW.toLong())) { "Layout length" }
            return DataInputStream(path.inputStream().buffered()).use { input ->
                require(input.readInt()==MAGIC && input.readInt()==VERSION) { "Wrong layout format" }
                val bytes=input.readInt()
                val crc=input.readInt()
                require(bytes in 1..MAX_RAW && path.length()==HEADER+bytes.toLong()) { "Layout payload length" }
                val payload=ByteArray(bytes)
                input.readFully(payload)
                require(input.read()==-1)
                require(CRC32().apply { update(payload) }.value.toInt()==crc) { "Layout checksum mismatch" }
                json.decodeFromString(MixedLayerLayout.serializer(),payload.decodeToString(throwOnInvalidSequence=true)).detached()
            }
        }

        private fun write(path:File,layout:MixedLayerLayout,creating:Boolean=false) {
            val payload=json.encodeToString(MixedLayerLayout.serializer(),layout).encodeToByteArray()
            require(payload.size in 1..MAX_RAW) { "Layout payload budget" }
            val crc=CRC32().apply { update(payload) }.value.toInt()
            // Android SELinux denies hard-link publication even in app-private
            // cache/files. Reserve a new name exclusively while holding the
            // layout lock, then atomically replace only that reservation.
            // A process stopped before publication leaves an empty, invalid
            // reservation; opening or creating again fails closed, never resets.
            if(creating) require(path.createNewFile()) { "Layout already exists" }
            writeDocumentAtomically(path) { stream ->
                val out=DataOutputStream(stream)
                out.writeInt(MAGIC);out.writeInt(VERSION);out.writeInt(payload.size);out.writeInt(crc)
                out.write(payload);out.flush()
            }
        }
    }

    private fun checkOwner() { check(Thread.currentThread()===owner && !closed) }
    fun snapshot():MixedLayerLayout { checkOwner();return current.detached() }

    fun replace(expectedRevision:Long,entries:List<MixedLayerLayout.Entry>):MixedLayerLayout {
        checkOwner()
        require(current.revision==expectedRevision && expectedRevision<Long.MAX_VALUE) { "Stale layout revision" }
        val next=current.copy(revision=expectedRevision+1,entries=entries.toList())
        require(next.entries.associate { it.id to it.sourceKey() }==current.entries.associate { it.id to it.sourceKey() }) {
            "Topology changes require a durable mixed-document edit protocol"
        }
        // If serialization/admission/publish fails, the previous in-memory state
        // and existing layout are retained. No normal artwork file is modified.
        write(path,next)
        current=next
        return next.detached()
    }

    override fun close() {
        checkOwner();closed=true
        try { lock.release() } finally { lockFile.close() }
    }
}
