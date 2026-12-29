package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutput
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.UUID
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Durable, disk-backed store for the next canvas engine. Canvas dimensions do not
 * allocate pixels. A tile is a fixed 256x256 ARGB rectangle, missing tiles are clear,
 * and edits to multiple layers publish together after the commit footer reaches disk.
 * Undo/redo replay immutable file offsets, with a small durable action marker instead
 * of re-encoding tiles; the most recent 64 edits can survive a process restart.
 *
 * This is a private staging format, not the existing .artium format. Optional managed
 * raster layer metadata and order are part of the same durable edit history.
 * One document writer; the cache bounds decoded pixels,
 * not the caller's viewport, index metadata or OS file cache. No automatic garbage
 * collection in-place: a checked compact checkpoint can be published to a different
 * file; a configured disk quota makes exhaustion explicit.
 */
internal class SparseTileJournal private constructor(
    private val file: RandomAccessFile,
    private val sourcePath: File,
    private val lock: FileLock,
    val width: Int,
    val height: Int,
    /** True for exact native premultiplied raster pixels, false for straight ARGB. */
    val premultiplied: Boolean,
    private val cacheSlots: Int,
    private val diskBudget: Long,
    private val maxTiles: Int,
    private val primeCommittedTile:Boolean,
    internal val boundIdentity:java.util.UUID?,
    private val receiptEnabled:Boolean,
    private val memoryStage:Boolean,
    private val reuseEncoder:Boolean,
    private val reuseDecoder:Boolean,
    private val packedValidation:Boolean,
    private val recoveryIndex:Boolean,
    private val recoveryIndexMinBytes:Long,
    private val orderedReceipts:Boolean,
    private val deferTailRepair:Boolean,
    private val borrowEncodedPrefix:Boolean,
    private val fastDenseStorage:Boolean,
    private val reuseStageMemory:Boolean,
    private val denseMemoryStage:Boolean,
) : Closeable {
    data class Key(val layer: Long, val col: Int, val row: Int)
    data class Edit(val key: Key, val argb: IntArray?) // null deletes; transparent canonicalized

    private data class Ref(val offset: Long, val length: Int, val crc: Int)
    data class RasterLayer(val id: Long, val name: String, val opacity: Float = 1f, val visible: Boolean = true)
    private data class Placement(val position: Int, val layer: RasterLayer)
    private sealed interface Step { val offset: Long }
    private data class TileStep(override val offset: Long, val before: Map<Key, Ref?>, val after: Map<Key, Ref?>) : Step
    private data class LayerStep(override val offset: Long, val id: Long, val before: Placement?, val after: Placement?) : Step
    private val orderedLayers = ArrayList<RasterLayer>()
    private val layerById = HashMap<Long, RasterLayer>()
    private var managed = false
    private var nextLayerId = 0L
    private val past = ArrayDeque<Step>()
    private val future = ArrayDeque<Step>()
    private var sawEdit = false
    private val index = HashMap<Key, Ref>()
    // Secondary sparse occupancy index: visible-region admission need not decode or
    // visit pixel buffers of unrelated layers. Only existing tile addresses are indexed.
    private val occupancy = HashMap<TileKey, MutableSet<Long>>()
    private val cache = LinkedHashMap<Key, IntArray>(16, 0.75f, true)
    private var closed = false
    // Derived ARI1 cache only for an explicitly opened ATP3 private source.
    private var rollingPrefix:MessageDigest?=null
    private var recoveryIndexDirty=false
    private var recoveryPublicationPending=false
    internal var recoveredPrefixBytes=0L
        private set
    private fun indexPath()=File(sourcePath.parentFile,sourcePath.name+".recovery-v1")
    private fun indexBinding()=RasterRecoveryIndex.Binding(checkNotNull(boundIdentity),width,height,orderedReceipts)
    // Runtime-only committed tile address journal, bounded to 32 x 128 keys.
    // A metadata change (including its undo/redo) breaks continuity.
    internal data class TileDamage(val key:Key,val left:Int=0,val top:Int=0,
                                   val right:Int=SIDE,val bottom:Int=SIDE)
    private data class DirtyTiles(val before:Long,val after:Long,val damage:List<TileDamage>)
    private val recentTiles=ArrayDeque<DirtyTiles>()
    private fun recordDirtyTiles(before:Long,damage:Collection<TileDamage>?) {
        if(damage==null) recentTiles.clear()
        else {
            recentTiles.addLast(DirtyTiles(before,file.length(),damage.toList()))
            while(recentTiles.size>32) recentTiles.removeFirst()
        }
    }

    @Synchronized internal fun dirtyTilesSince(length:Long):List<TileDamage>? {
        ensureOpen()
        val current=file.length()
        if(length==current) return emptyList()
        val tail=recentTiles.dropWhile { it.before<length }
        if(tail.isEmpty() || tail.first().before!=length || tail.last().after!=current ||
            tail.zipWithNext().any { (a,b)->a.after!=b.before }) return null
        return tail.flatMap { it.damage }
    }
    internal data class CommitReceipt(val sequence:Long,val nonce:UUID)
    private var receipt:CommitReceipt?=if(receiptEnabled) CommitReceipt(0,checkNotNull(boundIdentity)) else null
    internal data class OrderedEvent(val link:MixedOrdering.Link,val historyOffset:Long,val kind:Int)
    private var orderedEvent:OrderedEvent?=null
    // While opening an ordered pair, a torn suffix is only noted. The
    // coordinator accepts it after validating the counterpart and layout.
    private var pendingTail:Pair<Long,Long>?=null
    @Synchronized internal fun acceptRecoveredTail() {
        ensureOpen();require(deferTailRepair)
        val (end,original)=pendingTail ?: return
        require(file.length()==original) { "Raster tail changed while validating pair" }
        file.setLength(end);file.fd.sync();pendingTail=null
    }
    private val orderedLink get()=orderedEvent?.link
    @Synchronized internal fun lastOrderedEvent():OrderedEvent? {
        ensureOpen();require(orderedReceipts);return orderedEvent
    }
    private fun publishOrder(link:MixedOrdering.Link?,offset:Long,kind:Int) {
        orderedEvent=link?.let { OrderedEvent(it,offset,kind) }
    }
    private val transactionHeaderBytes=TX_HEADER + (if(receiptEnabled) RECEIPT_BYTES else 0L) + (if(orderedReceipts) ORDER_LINK_BYTES else 0L)
    @Synchronized internal fun orderedState():MixedOrdering.Stamp {
        ensureOpen();require(orderedReceipts)
        val r=checkNotNull(receipt)
        return MixedOrdering.Stamp(MixedOrdering.Receipt(r.sequence,r.nonce),orderedLink).also {
            MixedOrdering.localValid(MixedOrdering.Store.RASTER,it)
        }
    }
    @Synchronized internal fun orderedHistoryTarget(redo:Boolean):Long? {
        ensureOpen();require(orderedReceipts)
        val step=if(redo) future.lastOrNull() else past.lastOrNull()
        return step?.takeUnless(::isOrderedBootstrap)?.offset
    }
    private fun isOrderedBootstrap(step:Step)=orderedReceipts && step is LayerStep &&
        step.offset==BOUND_HEADER_BYTES && step.id==0L && step.before==null
    private fun nextOrder(counterpart:MixedOrdering.Receipt?,bootstrap:Boolean=false):MixedOrdering.Link? {
        check(pendingTail==null) { "Unaccepted raster recovery" }
        if(!orderedReceipts) { require(counterpart==null);return null }
        val r=checkNotNull(receipt)
        if(r.sequence==0L) {
            require(bootstrap && counterpart==null) { "Ordered raster must bootstrap its first layer" }
            return null
        }
        require(!bootstrap)
        return MixedOrdering.next(MixedOrdering.Store.RASTER,
            MixedOrdering.Stamp(MixedOrdering.Receipt(r.sequence,r.nonce),orderedLink),checkNotNull(counterpart))
    }
    @Synchronized internal fun commitReceipt():CommitReceipt? { ensureOpen();return receipt }
    private fun nextReceipt(operationId:UUID?):CommitReceipt? {
        val before=receipt
        require(operationId==null || before!=null) { "Durable raster receipt not enabled" }
        if(before==null) return null
        val nonce=operationId ?: UUID.randomUUID()
        require(before.sequence<Long.MAX_VALUE && nonce!=before.nonce) { "Invalid or repeated raster operation" }
        return CommitReceipt(before.sequence+1,nonce)
    }
    private fun writeReceipt(out:DataOutput,crc:CRC32,next:CommitReceipt?,link:MixedOrdering.Link?=null) {
        if(next!=null) {
            writeLong(out,crc,next.sequence)
            writeLong(out,crc,next.nonce.mostSignificantBits)
            writeLong(out,crc,next.nonce.leastSignificantBits)
            if(orderedReceipts) {
                writeLong(out,crc,link?.ordinal ?:0L)
                writeLong(out,crc,link?.other?.sequence ?:-1L)
                writeLong(out,crc,link?.other?.nonce?.mostSignificantBits ?:0L)
                writeLong(out,crc,link?.other?.nonce?.leastSignificantBits ?:0L)
            }
        }
    }
    private fun readReceipt(crc:CRC32):CommitReceipt? {
        if(!receiptEnabled) return null
        val next=CommitReceipt(readLong(crc),UUID(readLong(crc),readLong(crc)))
        require(next==nextReceipt(next.nonce)) { "Invalid raster receipt sequence" }
        return next
    }
    private fun readOrder(crc:CRC32,kind:Int):MixedOrdering.Link? {
        if(!orderedReceipts) return null
        val ordinal=readLong(crc);val otherSequence=readLong(crc);val nonce=UUID(readLong(crc),readLong(crc))
        if(ordinal==0L) {
            require(receipt!!.sequence==0L && kind==META && otherSequence==-1L && nonce==UUID(0,0)) { "Invalid ordered raster bootstrap" }
            return null
        }
        val candidate=MixedOrdering.Link(ordinal,MixedOrdering.Receipt(otherSequence,nonce))
        require(candidate==nextOrder(candidate.other)) { "Invalid raster ordered link" }
        return candidate
    }
    val tileCount @Synchronized get() = index.size
    val cachedPixelBytes @Synchronized get() = cache.size.toLong() * BYTES
    val bytesOnDisk @Synchronized get() = file.length()
    val isManaged @Synchronized get() = managed
    val canUndo @Synchronized get() = past.lastOrNull()?.let { !isOrderedBootstrap(it) } ?: false
    val canRedo @Synchronized get() = future.isNotEmpty()

    companion object {
        const val SIDE = 256
        const val PIXELS = SIDE * SIDE
        const val BYTES = PIXELS * 4
        const val MAX_TRANSACTION_TILES = 128
        private const val MAGIC = 0x41544A31 // ATJ1, straight ARGB
        private const val PREMUL_MAGIC = 0x41545031 // ATP1, premultiplied ARGB
        private const val BOUND_PREMUL_MAGIC = 0x41545032 // ATP2, private bound store
        private const val BOUND_RECEIPT_MAGIC = 0x41545033 // ATP3, receipts in transaction headers
        private const val BOUND_ORDERED_MAGIC=0x41545034 // ATP4, atomic mixed ordering
        private const val TX = 0x54583131
        private const val BASE = 0x42415345 // checkpoint baseline, not undoable
        private const val UNDO = 0x554E444F
        private const val REDO = 0x5245444F
        private const val HISTORY_LIMIT = 64
        private const val META = 0x4D455441
        private const val META_BASE = 0x4D424153
        private const val META_FIXED = 32L
        private const val MAX_NAME_BYTES = 512
        private const val MAX_LAYERS = 100_000
        private const val MAX_RECOVERY_TILES=250_000
        private const val DONE = 0x444F4E45
        private const val HEADER_BYTES = 12L
        private const val BOUND_HEADER_BYTES = 32L
        private const val TX_HEADER = 20L // marker, count, payload length, header CRC
        private const val RECEIPT_BYTES = 24L
        private const val ORDER_LINK_BYTES=32L
        private const val TX_FOOTER = 8L // CRC32, commit marker
        private const val ENTRY_HEADER = 24L // layer, col, row, encoded length, pixel CRC32
        private const val MEMORY_STAGE_LIMIT=1024*1024
        private const val MAX_ENCODED = BYTES + 1024 // conservative zlib overhead bound
        private const val MAX_PAYLOAD = MAX_TRANSACTION_TILES * (ENTRY_HEADER + MAX_ENCODED)

        /** On-disk raw bytes are big-endian ARGB, independent of host endian.
         * Packed reads skip only mathematically valid transparent black or
         * fully opaque pixels; every partial-alpha channel is still checked. */
        internal fun validatePremultiplied(raw:ByteArray,packed:Boolean=true) {
            require(raw.size%4==0)
            if(packed) {
                val ints=java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.BIG_ENDIAN).asIntBuffer()
                for(i in 0 until ints.limit()) {
                    val pixel=ints.get(i);val alpha=pixel ushr 24
                    if(pixel==0 || alpha==255) continue
                    require((pixel ushr 16 and 255)<=alpha && (pixel ushr 8 and 255)<=alpha &&
                        (pixel and 255)<=alpha) { "Invalid premultiplied pixel" }
                }
            } else for(at in raw.indices step 4) {
                val alpha=raw[at].toInt() and 255
                require((raw[at+1].toInt() and 255)<=alpha && (raw[at+2].toInt() and 255)<=alpha &&
                    (raw[at+3].toInt() and 255)<=alpha) { "Invalid premultiplied pixel" }
            }
        }

        internal fun dimensions(path: File, premultiplied: Boolean = false): Pair<Int, Int> = RandomAccessFile(path, "r").use { input ->
            require(input.readInt() == if (premultiplied) PREMUL_MAGIC else MAGIC) { "Wrong tile document version" }
            val w = input.readInt()
            val h = input.readInt()
            require(w in 1..65_536 && h in 1..65_536)
            w to h
        }

        internal data class BoundHeader(val width:Int,val height:Int,val identity:java.util.UUID,val receiptEnabled:Boolean,val orderedReceipts:Boolean)
        private fun boundHeaderBytes(width:Int,height:Int,id:java.util.UUID,receiptEnabled:Boolean,orderedReceipts:Boolean):ByteArray {
            val header=java.nio.ByteBuffer.allocate(BOUND_HEADER_BYTES.toInt())
            header.putInt(if(orderedReceipts) BOUND_ORDERED_MAGIC else if(receiptEnabled) BOUND_RECEIPT_MAGIC else BOUND_PREMUL_MAGIC).putInt(width).putInt(height)
                .putLong(id.mostSignificantBits).putLong(id.leastSignificantBits)
            val crc=CRC32().apply { update(header.array(),0,28) }.value.toInt()
            return header.putInt(crc).array()
        }
        private fun readBoundHeader(input:RandomAccessFile):BoundHeader {
            require(input.length()>=BOUND_HEADER_BYTES) { "Incomplete bound raster header" }
            input.seek(0)
            val bytes=ByteArray(BOUND_HEADER_BYTES.toInt()).also(input::readFully)
            val header=java.nio.ByteBuffer.wrap(bytes)
            val magic=header.int
            require(magic==BOUND_PREMUL_MAGIC || magic==BOUND_RECEIPT_MAGIC || magic==BOUND_ORDERED_MAGIC) { "Wrong bound raster version" }
            val w=header.int;val h=header.int
            require(w in 1..65_536 && h in 1..65_536)
            val id=java.util.UUID(header.long,header.long)
            require(header.int==CRC32().apply { update(bytes,0,28) }.value.toInt()) { "Bound raster header checksum" }
            return BoundHeader(w,h,id,magic!=BOUND_PREMUL_MAGIC,magic==BOUND_ORDERED_MAGIC)
        }
        internal fun inspectBoundHeader(path:File):BoundHeader {
            require(path.isFile && !java.nio.file.Files.isSymbolicLink(path.toPath()))
            return RandomAccessFile(path,"r").use(::readBoundHeader)
        }

        /** Opens a private, single-owner file; never modifies a complete, corrupt transaction. */
        fun open(
            path: File,
            width: Int,
            height: Int,
            cacheBytes: Long = 16L * BYTES,
            diskBudget: Long = 8L shl 30,
            maxTiles: Int = 1_000_000,
            premultiplied: Boolean = false,
            primeCommittedTile:Boolean=true,
            boundIdentity:java.util.UUID?=null,
            createBound:Boolean=false,
            receiptEnabled:Boolean=false,
            memoryStage:Boolean=true,
            reuseEncoder:Boolean=true,
            reuseDecoder:Boolean=true,
            packedValidation:Boolean=true,
            recoveryIndex:Boolean=false,
            recoveryIndexMinBytes:Long=4L*1024*1024,
            orderedReceipts:Boolean=false,
            deferTailRepair:Boolean=false,
            borrowEncodedPrefix:Boolean=true,
            // Explicit private opt-in: trade disk space for faster high-entropy tile saves.
            fastDenseStorage:Boolean=false,
            reuseStageMemory:Boolean=true,
            denseMemoryStage:Boolean=false,
            createUnbound:Boolean=false,
        ): SparseTileJournal {
            require(width in 1..65_536 && height in 1..65_536)
            require(cacheBytes in BYTES.toLong()..(256L shl 20))
            require(!createBound || boundIdentity!=null)
            require(!createUnbound || boundIdentity==null)
            require(boundIdentity==null || premultiplied)
            require(!receiptEnabled || boundIdentity!=null)
            require(!orderedReceipts || receiptEnabled && boundIdentity!=null)
            require(!deferTailRepair || orderedReceipts && !createBound)
            require(!recoveryIndex || receiptEnabled && boundIdentity!=null)
            require(recoveryIndexMinBytes>=0)
            require(diskBudget >= (if(boundIdentity==null) HEADER_BYTES else BOUND_HEADER_BYTES) + TX_HEADER + (if(receiptEnabled) RECEIPT_BYTES else 0L) + (if(orderedReceipts) ORDER_LINK_BYTES else 0L) + TX_FOOTER)
            require(maxTiles in 1..1_000_000)
            val createdUnbound=if(boundIdentity==null) {
                path.absoluteFile.parentFile?.mkdirs()
                require(!java.nio.file.Files.isSymbolicLink(path.toPath()))
                path.createNewFile().also { if(createUnbound) require(it) { "Raster already exists" } }
            } else {
                require(path.absoluteFile.parentFile?.isDirectory==true)
                require(!java.nio.file.Files.isSymbolicLink(path.toPath()))
                if(createBound) require(path.createNewFile()) { "Bound raster already exists" }
                else {
                    val header=inspectBoundHeader(path)
                    require(header.identity==boundIdentity && header.width==width && header.height==height && header.receiptEnabled==receiptEnabled && header.orderedReceipts==orderedReceipts) { "Wrong bound raster identity, dimensions or format" }
                }
                false
            }
            val f = RandomAccessFile(path, "rw")
            var lock: FileLock? = null
            try {
                lock = f.channel.tryLock() ?: throw IOException("Tile document already open")
                val magic = if (premultiplied) PREMUL_MAGIC else MAGIC
                if(boundIdentity!=null) {
                    if(createBound) {
                        require(f.length()==0L) { "Bound raster reservation changed" }
                        f.write(boundHeaderBytes(width,height,boundIdentity,receiptEnabled,orderedReceipts));f.fd.sync()
                    }
                    val header=readBoundHeader(f)
                    require(header.identity==boundIdentity && header.width==width && header.height==height && header.receiptEnabled==receiptEnabled && header.orderedReceipts==orderedReceipts) { "Wrong bound raster identity, dimensions or format" }
                } else {
                    if(createdUnbound) {
                        require(f.length()==0L) { "Unbound raster reservation changed" }
                        f.writeInt(magic)
                        f.writeInt(width)
                        f.writeInt(height)
                        f.fd.sync()
                    }
                    require(f.length()>=HEADER_BYTES) { "Incomplete raster reservation" }
                    f.seek(0)
                    require(f.readInt() == magic && f.readInt() == width && f.readInt() == height) { "Wrong tile document dimensions or version" }
                }
                require(f.length() <= diskBudget) { "Tile document exceeds disk budget" }
                val journal=SparseTileJournal(f,path.canonicalFile,lock,width,height,premultiplied,(cacheBytes/BYTES).toInt(),diskBudget,maxTiles,primeCommittedTile,boundIdentity,receiptEnabled,memoryStage,reuseEncoder,reuseDecoder,packedValidation,recoveryIndex,recoveryIndexMinBytes,orderedReceipts,deferTailRepair,borrowEncodedPrefix,fastDenseStorage,reuseStageMemory,denseMemoryStage)
                try { journal.recover() } catch(t:Throwable) {
                    try { journal.releaseCodecWorkspaces() } catch(cleanup:Throwable) { t.addSuppressed(cleanup) }
                    throw t
                }
                return journal
            } catch (t: Throwable) {
                lock?.release()
                f.close()
                throw t
            }
        }
    }

    private fun ensureOpen() = check(!closed) { "Tile document closed" }

    internal fun requireSeparateOutput(destination: File) {
        ensureOpen()
        require(destination.canonicalFile != sourcePath) { "Output must not replace the tile document" }
    }

    private fun requireKey(key: Key) {
        require(key.layer >= 0 && key.col in 0..(width - 1) / SIDE && key.row in 0..(height - 1) / SIDE) { "Invalid tile key" }
        require(!managed || key.layer in layerById) { "Layer is not active" }
    }

    private data class RecoveryState(
        val receipt:CommitReceipt,
        val event:OrderedEvent?,
        val managed:Boolean,
        val nextLayerId:Long,
        val sawEdit:Boolean,
        val layers:List<RasterLayer>,
        val index:Map<Key,Ref?>,
        val past:List<Step>,
        val future:List<Step>,
    )

    private fun shaRange(from:Long,to:Long,vararg sinks:MessageDigest) {
        require(from in 0..to && to<=file.length())
        file.seek(from)
        val buffer=ByteArray(128*1024)
        var remaining=to-from
        while(remaining>0) {
            val n=minOf(buffer.size.toLong(),remaining).toInt()
            file.readFully(buffer,0,n)
            sinks.forEach { it.update(buffer,0,n) }
            remaining-=n
        }
    }

    /** The source is authoritative. A cache is associated only with bytes that
     * were validated under the owner lock. Appends update SHA with the actual
     * intended serialized bytes after writes; a failed append abandons that SHA.
     * A disk change makes the next prefix comparison fail, even if the state
     * cache was written after the change. */
    private fun recover() {
        val headerSize=if(boundIdentity==null) HEADER_BYTES else BOUND_HEADER_BYTES
        if(!recoveryIndex) { recoverFrom(headerSize);return }
        val original=file.length()
        val snapshot=try {
            RasterRecoveryIndex.load(indexPath(),indexBinding(),::readRecoveryState)
        } catch(_:Exception) { null }
        if(snapshot!=null && snapshot.header.prefixBytes<=original) {
            val prefix=snapshot.header.prefixBytes
            val check=RasterRecoveryIndex.digest();val rolling=RasterRecoveryIndex.digest()
            val verified=try {
                shaRange(0,prefix,check,rolling)
                check.digest().contentEquals(snapshot.header.prefixHash)
            } catch(_:Exception) { false }
            if(verified) {
                try {
                    restoreRecoveryState(snapshot.state)
                    // The top of each history branch must match the installed
                    // live state before any tail replay.
                    past.lastOrNull()?.takeUnless(::isOrderedBootstrap)?.let { historyStep(UNDO,it.offset) }
                    future.lastOrNull()?.let { historyStep(REDO,it.offset) }
                    recoveredPrefixBytes=prefix
                } catch(_:Exception) {
                    resetRecoveryState()
                }
                if(recoveredPrefixBytes!=0L) {
                    if(prefix==original) { rollingPrefix=rolling;return }
                    val before=try {
                        RasterRecoveryIndex.digest().also { shaRange(prefix,original,it) }.digest()
                    } catch(_:Exception) { null }
                    recoverFrom(prefix)
                    if(before!=null && pendingTail==null && file.length()==original) try {
                        val after=RasterRecoveryIndex.digest()
                        shaRange(prefix,original,rolling,after)
                        if(before.contentEquals(after.digest())) rollingPrefix=rolling
                    } catch(_:Exception) { rollingPrefix=null }
                    recoveryIndexDirty=true
                    return
                }
            }
        }
        // No cache, changed prefix, malformed state, or incompatible budgets:
        // exactly the old full-validation path. The two independent source
        // hashes bind the state to stable bytes without trusting file mtime.
        val before=try {
            RasterRecoveryIndex.digest().also { shaRange(0,original,it) }.digest()
        } catch(_:Exception) { null }
        recoverFrom(headerSize)
        if(before!=null && pendingTail==null && file.length()==original) try {
            val after=RasterRecoveryIndex.digest();val rolling=RasterRecoveryIndex.digest()
            shaRange(0,original,after,rolling)
            if(before.contentEquals(after.digest())) rollingPrefix=rolling
        } catch(_:Exception) { rollingPrefix=null }
        recoveryIndexDirty=true
    }

    private fun resetRecoveryState() {
        index.clear();occupancy.clear();cache.clear()
        orderedLayers.clear();layerById.clear();past.clear();future.clear();recentTiles.clear()
        managed=false;nextLayerId=0;sawEdit=false
        receipt=CommitReceipt(0,checkNotNull(boundIdentity));orderedEvent=null
        recoveredPrefixBytes=0
    }

    private fun restoreRecoveryState(state:RecoveryState) {
        managed=state.managed;nextLayerId=state.nextLayerId;sawEdit=state.sawEdit
        receipt=state.receipt;orderedEvent=state.event
        for(layer in state.layers) { orderedLayers.add(layer);layerById[layer.id]=layer }
        publish(state.index)
        past.addAll(state.past);future.addAll(state.future)
    }

    private fun readRecoveryState(input:DataInputStream,header:RasterRecoveryIndex.Header):RecoveryState {
        val prefix=header.prefixBytes
        require(prefix<=file.length() && prefix>=BOUND_HEADER_BYTES)
        // Historic admission may have used a different cap. Never skip a
        // previously verified history if this caller's budget is tighter.
        val historicCap=input.readInt()
        require(historicCap in 1..maxTiles)
        val r=CommitReceipt(input.readLong(),UUID(input.readLong(),input.readLong()))
        val link=if(orderedReceipts && readFlag(input)) MixedOrdering.Link(input.readLong(),
            MixedOrdering.Receipt(input.readLong(),UUID(input.readLong(),input.readLong()))) else null
        val event=link?.let {
            val offset=input.readLong();val kind=input.readInt()
            require(offset in (BOUND_HEADER_BYTES+transactionHeaderBytes+TX_FOOTER) until prefix && kind in 0..2)
            OrderedEvent(it,offset,kind)
        }
        if(orderedReceipts && r.sequence>0) MixedOrdering.localValid(MixedOrdering.Store.RASTER,
            MixedOrdering.Stamp(MixedOrdering.Receipt(r.sequence,r.nonce),link))
        else require(link==null)
        val managedFlag=readFlag(input);val high=input.readLong();val saw=readFlag(input)
        require(r.sequence>=0 && r.sequence<=(prefix-BOUND_HEADER_BYTES)/transactionHeaderBytes)
        require(saw==(r.sequence>0))
        require(high>=0 && (if(managedFlag) high>0 else high==0L))
        fun readLayer():RasterLayer {
            val id=input.readLong();val opacity=Float.fromBits(input.readInt());val visible=readFlag(input)
            val n=input.readInt();require(n in 1..MAX_NAME_BYTES)
            val bytes=ByteArray(n).also(input::readFully)
            val name=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
            val layer=RasterLayer(id,name,opacity,visible)
            requireLayer(layer);require(managedFlag && id<high)
            return layer
        }
        fun readKey():Key {
            val key=Key(input.readLong(),input.readInt(),input.readInt())
            require(key.layer>=0 && (!managedFlag || key.layer<high) &&
                key.col in 0..(width-1)/SIDE && key.row in 0..(height-1)/SIDE)
            return key
        }
        fun readRef():Ref {
            val ref=Ref(input.readLong(),input.readInt(),input.readInt())
            require(ref.length in 1..MAX_ENCODED && ref.offset>=BOUND_HEADER_BYTES+transactionHeaderBytes+ENTRY_HEADER &&
                ref.offset<=prefix-ref.length-TX_FOOTER)
            return ref
        }
        val layerCount=input.readInt();require(layerCount in 0..MAX_LAYERS && (managedFlag || layerCount==0))
        val layers=ArrayList<RasterLayer>();val layerIds=HashSet<Long>()
        repeat(layerCount) { val layer=readLayer();require(layerIds.add(layer.id));layers.add(layer) }
        val count=input.readInt();require(count in 0..minOf(MAX_RECOVERY_TILES,historicCap))
        val entries=HashMap<Key,Ref?>()
        repeat(count) { val key=readKey();require(!entries.containsKey(key));entries[key]=readRef() }
        fun readPlacement(id:Long):Placement? {
            if(!readFlag(input)) return null
            val pos=input.readInt();require(pos in 0 until MAX_LAYERS)
            val layer=readLayer();require(layer.id==id)
            return Placement(pos,layer)
        }
        fun readHistory(max:Int):List<Step> {
            val n=input.readInt();require(n in 0..max)
            return List(n) {
                val kind=input.readUnsignedByte()
                val offset=input.readLong();require(offset in BOUND_HEADER_BYTES until prefix)
                when(kind) {
                    1 -> {
                        val k=input.readInt();require(k in 1..MAX_TRANSACTION_TILES)
                        val before=LinkedHashMap<Key,Ref?>();val after=LinkedHashMap<Key,Ref?>()
                        repeat(k) {
                            val key=readKey();require(!before.containsKey(key))
                            val old=if(readFlag(input)) readRef() else null
                            val new=if(readFlag(input)) readRef() else null
                            require(old==null || old.offset<offset)
                            require(new==null || new.offset>=offset+transactionHeaderBytes+ENTRY_HEADER)
                            before[key]=old;after[key]=new
                        }
                        TileStep(offset,before,after)
                    }
                    2 -> {
                        val id=input.readLong();require(managedFlag && id in 0 until high)
                        val before=readPlacement(id);val after=readPlacement(id)
                        require(before!=null || after!=null)
                        LayerStep(offset,id,before,after)
                    }
                    else -> error("Unknown recovery history step")
                }
            }
        }
        val past=readHistory(HISTORY_LIMIT);val future=readHistory(HISTORY_LIMIT-past.size)
        require(past.size+future.size<=r.sequence)
        require(past.zipWithNext().all { (a,b)->a.offset<b.offset })
        require(future.zipWithNext().all { (a,b)->a.offset>b.offset })
        require(past.isEmpty() || future.isEmpty() || past.last().offset<future.last().offset)
        if(orderedReceipts && r.sequence>0) {
            require(managedFlag && high>=1)
            if(event!=null) {
                val target=if(event.kind==1) future.lastOrNull() else past.lastOrNull()
                require(target?.offset==event.historyOffset && !isOrderedBootstrap(checkNotNull(target)))
            } else require(r.sequence==1L && past.size==1 && isOrderedBootstrap(past.single()) && future.isEmpty())
        }
        require(r.sequence>0 || prefix==BOUND_HEADER_BYTES && !managedFlag && entries.isEmpty() && layers.isEmpty())
        return RecoveryState(r,event,managedFlag,high,saw,layers,entries,past,future)
    }

    private fun readFlag(input:DataInputStream):Boolean {
        val value=input.readUnsignedByte();require(value in 0..1);return value==1
    }

    private fun writeRecoveryState(out:DataOutputStream) {
        val receipt=checkNotNull(receipt)
        out.writeInt(maxTiles)
        out.writeLong(receipt.sequence);out.writeLong(receipt.nonce.mostSignificantBits);out.writeLong(receipt.nonce.leastSignificantBits)
        if(orderedReceipts) {
            val link=orderedLink;out.writeBoolean(link!=null)
            if(link!=null) { out.writeLong(link.ordinal);out.writeLong(link.other.sequence)
                out.writeLong(link.other.nonce.mostSignificantBits);out.writeLong(link.other.nonce.leastSignificantBits);out.writeLong(orderedEvent!!.historyOffset);out.writeInt(orderedEvent!!.kind) }
        }
        out.writeBoolean(managed);out.writeLong(nextLayerId);out.writeBoolean(sawEdit)
        fun writeLayer(layer:RasterLayer) {
            out.writeLong(layer.id);out.writeInt(layer.opacity.toBits());out.writeBoolean(layer.visible)
            val bytes=layer.name.toByteArray(Charsets.UTF_8);out.writeInt(bytes.size);out.write(bytes)
        }
        fun writeKey(key:Key) { out.writeLong(key.layer);out.writeInt(key.col);out.writeInt(key.row) }
        fun writeRef(ref:Ref) { out.writeLong(ref.offset);out.writeInt(ref.length);out.writeInt(ref.crc) }
        out.writeInt(orderedLayers.size);orderedLayers.forEach(::writeLayer)
        out.writeInt(index.size);for((key,ref) in index) { writeKey(key);writeRef(ref) }
        fun writePlacement(p:Placement?) {
            out.writeBoolean(p!=null)
            if(p!=null) { out.writeInt(p.position);writeLayer(p.layer) }
        }
        fun writeOptional(ref:Ref?) { out.writeBoolean(ref!=null);if(ref!=null) writeRef(ref) }
        fun writeHistory(history:List<Step>) {
            out.writeInt(history.size)
            for(step in history) when(step) {
                is TileStep -> {
                    out.writeByte(1);out.writeLong(step.offset);out.writeInt(step.before.size)
                    for((key,old) in step.before) { writeKey(key);writeOptional(old);writeOptional(step.after[key]) }
                }
                is LayerStep -> {
                    out.writeByte(2);out.writeLong(step.offset);out.writeLong(step.id)
                    writePlacement(step.before);writePlacement(step.after)
                }
            }
        }
        writeHistory(past);writeHistory(future)
    }

    /** Batch the small header/entry/footer writes and SHA updates for the
     * optional index rather than hashing each primitive separately. This
     * buffer is reset or discarded on failures, and flushed before fsync. */
    private class HashedAppend(private val file:RandomAccessFile):OutputStream() {
        private val buffer=ByteArray(8192)
        private var count=0
        private var hash:MessageDigest?=null
        val data=DataOutputStream(this)
        fun begin(digest:MessageDigest) { check(count==0 && hash==null);hash=digest }
        override fun write(b:Int) {
            if(count==buffer.size) flush()
            buffer[count++]=b.toByte()
        }
        override fun write(b:ByteArray,off:Int,len:Int) {
            require(off>=0 && len>=0 && off<=b.size-len)
            if(len>=buffer.size) {
                flush()
                file.write(b,off,len)
                checkNotNull(hash).update(b,off,len)
            } else {
                if(len>buffer.size-count) flush()
                b.copyInto(buffer,count,off,off+len);count+=len
            }
        }
        override fun flush() {
            if(count==0) return
            file.write(buffer,0,count)
            checkNotNull(hash).update(buffer,0,count)
            count=0
        }
        fun discard() { count=0;hash=null }
    }
    private var appendBuffer:HashedAppend?=null
    private var activeAppend:HashedAppend?=null
    private fun appendDataOutput():DataOutput {
        if(recoveryPublicationPending) rollingPrefix=null
        recoveryPublicationPending=true
        val hash=rollingPrefix ?: return file
        val out=appendBuffer ?: HashedAppend(file).also { appendBuffer=it }
        out.begin(hash);activeAppend=out
        return out.data
    }
    private fun flushAppend() {
        activeAppend?.let { out -> out.flush();out.discard() }
        activeAppend=null
    }

    private fun saveRecoveryIndex() {
        val hash=rollingPrefix ?: return
        if(pendingTail!=null || recoveryPublicationPending || !recoveryIndexDirty || index.size>MAX_RECOVERY_TILES || file.length()<recoveryIndexMinBytes) return
        val prefix=file.length()
        // The digest is over the known validated starting bytes + successfully
        // serialized append bytes, not a newly trusted copy of a damaged file.
        RasterRecoveryIndex.save(indexPath(),indexBinding(),RasterRecoveryIndex.Header(prefix,hash.digest()),::writeRecoveryState)
    }

    @Synchronized internal fun abandonRecoveryIndexWrite() { rollingPrefix=null }

    /** Scan committed records with one bounded buffer, retain only latest tile locations. */
    private fun recoverFrom(begin:Long) {
        var start=begin
        val size = file.length()
        while (start < size) {
            // A crash may leave a short header or a transaction without its commit footer.
            if (size - start < transactionHeaderBytes) break
            file.seek(start)
            val headerCrc = CRC32()
            val kind = readInt(headerCrc)
            require(kind in setOf(TX, BASE, UNDO, REDO, META, META_BASE)) { "Invalid tile transaction header" }
            val count = readInt(headerCrc)
            val payload = readLong(headerCrc)
            val next=readReceipt(headerCrc)
            val link=readOrder(headerCrc,kind)
            require(file.readInt() == headerCrc.value.toInt()) { "Invalid tile transaction header checksum" }
            require(!receiptEnabled || kind!=BASE && kind!=META_BASE) { "Bound checkpoint unsupported" }
            val historyMarker = kind == UNDO || kind == REDO
            val metadata = kind == META || kind == META_BASE
            if (historyMarker) require(count == 1 && payload == 8L)
            else if (metadata) require(count == 1 && payload in META_FIXED..META_FIXED + MAX_NAME_BYTES)
            else require(count in 1..MAX_TRANSACTION_TILES && payload in count * ENTRY_HEADER..MAX_PAYLOAD)
            val end = start + transactionHeaderBytes + payload + TX_FOOTER
            if (end > size) break
            if (historyMarker) {
                val crc = CRC32()
                val target = readLong(crc)
                require(file.readInt() == crc.value.toInt() && file.readInt() == DONE) { "Corrupt history marker" }
                val step = historyStep(kind, target)
                applyHistory(kind, step)
                receipt=next;publishOrder(link,target,if(kind==UNDO) 1 else 2)
                start = end
                continue
            }
            if (metadata) {
                val crc = CRC32()
                val id = readLong(crc)
                val position = readInt(crc)
                val highWater = readLong(crc)
                val opacity = Float.fromBits(readInt(crc))
                val visibility = readInt(crc)
                val nameBytes = readInt(crc)
                require(visibility in 0..1 && nameBytes in 0..MAX_NAME_BYTES && payload == META_FIXED + nameBytes)
                val nameRaw = ByteArray(nameBytes).also(file::readFully)
                crc.update(nameRaw)
                require(file.readInt() == crc.value.toInt() && file.readInt() == DONE) { "Corrupt layer metadata" }
                val name = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(nameRaw)).toString()
                val placement = if (position == -1) {
                    require(name.isEmpty() && opacity == 0f && visibility == 0)
                    null
                } else Placement(position, RasterLayer(id, name, opacity, visibility == 1).also(::requireLayer))
                if(orderedReceipts && receipt!!.sequence==0L)
                    require(kind==META && id==0L && position==0 && highWater==1L && placement!=null && !managed && index.isEmpty())
                if (kind == META_BASE) {
                    require(!sawEdit && index.isEmpty()) { "Layer checkpoint after edits or tile records" }
                    if (!managed) {
                        managed = true
                        require(highWater >= 0)
                        nextLayerId = highWater
                    }
                    require(highWater == nextLayerId)
                    if (id == -1L) require(placement == null && orderedLayers.isEmpty())
                    else {
                        require(id in 0 until nextLayerId && id !in layerById && placement != null && placement.position == orderedLayers.size)
                        require(orderedLayers.size < MAX_LAYERS)
                        place(id, placement)
                    }
                } else {
                    validateMetadata(id, placement, highWater)
                    recordMetadata(start, id, placement, highWater)
                }
                receipt=next;publishOrder(link,start,0)
                start = end
                continue
            }
            require(kind != BASE || !sawEdit) { "Checkpoint baseline after editing began" }
            val staged = LinkedHashMap<Key, Ref?>()
            val transactionCrc = CRC32()
            val payloadEnd = end - TX_FOOTER
            repeat(count) {
                require(payloadEnd - file.filePointer >= ENTRY_HEADER)
                val key = Key(readLong(transactionCrc), readInt(transactionCrc), readInt(transactionCrc))
                requireKey(key)
                require(!staged.containsKey(key))
                val length = readInt(transactionCrc)
                val crc = readInt(transactionCrc)
                require(length in 0..MAX_ENCODED && length.toLong() <= payloadEnd - file.filePointer)
                if (length == 0) {
                    require(crc == 0)
                    staged[key] = null
                } else {
                    val offset = file.filePointer
                    val encoded = ByteArray(length).also(file::readFully)
                    transactionCrc.update(encoded)
                    // Validate the compressed payload and pixel checksum before admitting its index.
                    decodeRaw(encoded, crc)
                    staged[key] = Ref(offset, length, crc)
                }
            }
            require(file.filePointer == payloadEnd && file.readInt() == transactionCrc.value.toInt() && file.readInt() == DONE) {
                "Corrupt committed tile transaction"
            }
            admit(staged)
            if (kind == TX) recordEdit(start, staged) else publish(staged)
            receipt=next;publishOrder(link,start,0)
            start = end
        }
        if (start != size) {
            if(deferTailRepair) pendingTail=start to size
            else { file.setLength(start);file.fd.sync() }
        }
    }

    private fun admit(staged: Map<Key, Ref?>) {
        var total = index.size
        for ((key, ref) in staged) {
            if (ref == null && key in index) total--
            if (ref != null && key !in index) total++
        }
        require(total in 0..maxTiles) { "Tile index budget exceeded" }
    }

    private fun publish(staged: Map<Key, Ref?>) {
        for ((key, ref) in staged) {
            val address = TileKey(key.col, key.row)
            if (ref == null) {
                if (index.remove(key) != null) {
                    occupancy[address]?.let { layers ->
                        layers.remove(key.layer)
                        if (layers.isEmpty()) occupancy.remove(address)
                    }
                }
            } else {
                if (index.put(key, ref) == null) occupancy.getOrPut(address) { hashSetOf() }.add(key.layer)
            }
            cache.remove(key)
        }
    }

    private fun recordEdit(offset: Long, staged: Map<Key, Ref?>) {
        val prior = staged.keys.associateWith { index[it] }
        val step = TileStep(offset, prior, staged)
        publish(staged)
        pushHistory(step)
    }

    private fun pushHistory(step: Step) {
        sawEdit = true
        future.clear()
        past.addLast(step)
        if (past.size > HISTORY_LIMIT) past.removeFirst()
    }

    private fun historyStep(kind: Int, target: Long): Step {
        val step = (if (kind == UNDO) past.lastOrNull() else future.lastOrNull())
            ?: error("History marker has no matching edit")
        require(step.offset == target && !isOrderedBootstrap(step)) { "History marker points to the wrong edit or bootstrap" }
        when (step) {
            is TileStep -> {
                val expected = if (kind == UNDO) step.after else step.before
                require(expected.all { (key, ref) -> index[key] == ref }) { "History state diverged" }
                admit(if (kind == UNDO) step.before else step.after)
            }
            is LayerStep -> {
                require(placement(step.id) == if (kind == UNDO) step.after else step.before) { "Layer history diverged" }
                validatePlacement(step.id, if (kind == UNDO) step.before else step.after)
            }
        }
        return step
    }

    private fun applyHistory(kind: Int, step: Step) {
        when (step) {
            is TileStep -> publish(if (kind == UNDO) step.before else step.after)
            is LayerStep -> place(step.id, if (kind == UNDO) step.before else step.after)
        }
        if (kind == UNDO) {
            past.removeLast()
            future.addLast(step)
        } else {
            future.removeLast()
            past.addLast(step)
        }
    }

    /** Managed layer ordering is bottom to top; callers cannot mutate the stored list. */
    @Synchronized
    fun layers(): List<RasterLayer> { ensureOpen(); return orderedLayers.toList() }

    @Synchronized
    fun hasLayer(id: Long): Boolean { ensureOpen(); return id in layerById }

    /** Candidate raster IDs with at least one stored tile intersecting the region.
     * Includes hidden/zero-opacity metadata and possible edge-tile false positives.
     */
    @Synchronized
    internal fun occupiedLayersInRegion(left: Int, top: Int, w: Int, h: Int, restrictTo:Set<Long>?=null): Set<Long> {
        ensureOpen()
        require(w in 1..width && h in 1..height && left in 0..width - w && top in 0..height - h)
        val occupied = hashSetOf<Long>()
        for (row in top / SIDE..(top + h - 1) / SIDE) for (col in left / SIDE..(left + w - 1) / SIDE) {
            val ids=occupancy[TileKey(col,row)] ?: continue
            if(restrictTo==null) occupied.addAll(ids)
            else if(ids.size<=restrictTo.size) ids.forEach { if(it in restrictTo) occupied.add(it) }
            else restrictTo.forEach { if(it in ids) occupied.add(it) }
        }
        return occupied
    }

    @Synchronized
    fun visibleLayersInRegion(left: Int, top: Int, w: Int, h: Int): List<RasterLayer> {
        val occupied=occupiedLayersInRegion(left,top,w,h)
        if (occupied.isEmpty()) return emptyList()
        return orderedLayers.filter { it.id in occupied && it.visible && it.opacity > 0f }
    }

    private fun requireLayer(layer: RasterLayer) {
        require(layer.id >= 0 && layer.name.isNotBlank() &&
            layer.name.toByteArray(Charsets.UTF_8).size in 1..MAX_NAME_BYTES &&
            layer.name.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == layer.name &&
            layer.opacity in 0f..1f) { "Invalid raster layer metadata" }
    }

    private fun placement(id: Long): Placement? =
        layerById[id]?.let { Placement(orderedLayers.indexOfFirst { layer -> layer.id == id }, it) }

    private fun validatePlacement(id: Long, new: Placement?) {
        if (new == null) return
        require(new.layer.id == id)
        requireLayer(new.layer)
        val remaining = orderedLayers.size - if (id in layerById) 1 else 0
        require(remaining < MAX_LAYERS && new.position in 0..remaining)
    }

    private fun place(id: Long, new: Placement?) {
        if (id in layerById) {
            orderedLayers.removeAt(orderedLayers.indexOfFirst { it.id == id })
            layerById.remove(id)
        }
        if (new != null) {
            orderedLayers.add(new.position, new.layer)
            layerById[id] = new.layer
        } else cache.keys.removeAll { it.layer == id }
    }

    private fun validateMetadata(id: Long, new: Placement?, highWater: Long) {
        require(id >= 0)
        // A raw tile-only staging file is not silently converted into a managed document.
        require(managed || (index.isEmpty() && !sawEdit && orderedLayers.isEmpty()))
        validatePlacement(id, new)
        if (id in layerById) require(highWater == nextLayerId)
        else require(new != null && id == nextLayerId && nextLayerId < Long.MAX_VALUE && highWater == nextLayerId + 1)
    }

    private fun recordMetadata(offset: Long, id: Long, new: Placement?, highWater: Long) {
        val step = LayerStep(offset, id, placement(id), new)
        managed = true
        nextLayerId = highWater
        place(id, new)
        pushHistory(step)
    }

    /** IDs monotonically increase, including after undo and layer removal. */
    @Synchronized
    fun addLayer(name: String, position: Int = orderedLayers.size,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null): Long {
        ensureOpen()
        require(nextLayerId < Long.MAX_VALUE)
        val id = nextLayerId
        editLayer(id, Placement(position, RasterLayer(id, name)), id + 1,operationId,counterpart)
        return id
    }

    @Synchronized
    fun updateLayer(layer: RasterLayer,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        ensureOpen()
        val old = checkNotNull(placement(layer.id)) { "Layer is not active" }
        if (old.layer != layer) editLayer(layer.id, old.copy(layer = layer), nextLayerId,operationId,counterpart)
    }

    @Synchronized
    fun moveLayer(id: Long, position: Int,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        ensureOpen()
        val old = checkNotNull(placement(id)) { "Layer is not active" }
        if (old.position != position) editLayer(id, old.copy(position = position), nextLayerId,operationId,counterpart)
    }

    /** Removed tile locations stay available for undo; compact checkpoints omit them. */
    @Synchronized
    fun removeLayer(id: Long,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        ensureOpen()
        checkNotNull(placement(id)) { "Layer is not active" }
        editLayer(id, null, nextLayerId,operationId,counterpart)
    }

    private fun writeMetadata(out: DataOutput, kind: Int, id: Long, new: Placement?, highWater: Long,next:CommitReceipt?=null,link:MixedOrdering.Link?=null) {
        val name = new?.layer?.name?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val headerCrc = CRC32()
        writeInt(out, headerCrc, kind)
        writeInt(out, headerCrc, 1)
        writeLong(out, headerCrc, META_FIXED + name.size)
        writeReceipt(out,headerCrc,next,link)
        out.writeInt(headerCrc.value.toInt())
        val crc = CRC32()
        writeLong(out, crc, id)
        writeInt(out, crc, new?.position ?: -1)
        writeLong(out, crc, highWater)
        writeInt(out, crc, new?.layer?.opacity?.toBits() ?: 0)
        writeInt(out, crc, if (new?.layer?.visible == true) 1 else 0)
        writeInt(out, crc, name.size)
        out.write(name)
        crc.update(name)
        out.writeInt(crc.value.toInt())
        out.writeInt(DONE)
    }

    private fun editLayer(id: Long, new: Placement?, highWater: Long,operationId:UUID?,counterpart:MixedOrdering.Receipt?) {
        val next=nextReceipt(operationId)
        val link=nextOrder(counterpart,bootstrap=orderedReceipts && receipt!!.sequence==0L &&
            id==0L && new?.position==0 && highWater==1L && !managed && index.isEmpty())
        validateMetadata(id, new, highWater)
        val start = file.length()
        val nameBytes = new?.layer?.name?.toByteArray(Charsets.UTF_8)?.size ?: 0
        require(start <= diskBudget - transactionHeaderBytes - META_FIXED - nameBytes - TX_FOOTER) { "Tile document disk budget exceeded" }
        try {
            file.seek(start)
            writeMetadata(appendDataOutput(), META, id, new, highWater,next,link)
            flushAppend();file.fd.sync()
        } catch (t: Throwable) {
            rollback(start, t)
            throw t
        }
        recordMetadata(start, id, new, highWater)
        receipt=next;publishOrder(link,start,0)
        recoveryIndexDirty=true
        recordDirtyTiles(start,null)
        recoveryPublicationPending=false
    }

    @Synchronized
    fun undo(operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null,expectedHistoryOffset:Long?=null): Boolean =
        moveHistory(UNDO,operationId,counterpart,expectedHistoryOffset)

    @Synchronized
    fun redo(operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null,expectedHistoryOffset:Long?=null): Boolean =
        moveHistory(REDO,operationId,counterpart,expectedHistoryOffset)

    private fun moveHistory(kind:Int,operationId:UUID?,counterpart:MixedOrdering.Receipt?,expectedHistoryOffset:Long?): Boolean {
        ensureOpen()
        require((counterpart!=null)==orderedReceipts && (expectedHistoryOffset!=null)==orderedReceipts)
        val step=if(kind==UNDO) past.lastOrNull() else future.lastOrNull()
        if(orderedReceipts) require(step?.offset==expectedHistoryOffset && !isOrderedBootstrap(checkNotNull(step))) { "Ordered raster history target mismatch" }
        if(step==null) return false
        historyStep(kind, step.offset)
        val next=nextReceipt(operationId);val link=nextOrder(counterpart)
        val start = file.length()
        require(start <= diskBudget - transactionHeaderBytes - 8L - TX_FOOTER) { "Tile document disk budget exceeded" }
        try {
            val headerCrc = CRC32()
            file.seek(start)
            val out=appendDataOutput()
            writeInt(out, headerCrc, kind)
            writeInt(out, headerCrc, 1)
            writeLong(out, headerCrc, 8)
            writeReceipt(out,headerCrc,next,link)
            out.writeInt(headerCrc.value.toInt())
            val crc = CRC32()
            writeLong(out, crc, step.offset)
            out.writeInt(crc.value.toInt())
            out.writeInt(DONE)
            flushAppend();file.fd.sync()
        } catch (t: Throwable) {
            rollback(start, t)
            throw t
        }
        applyHistory(kind, step)
        receipt=next;publishOrder(link,step.offset,if(kind==UNDO) 1 else 2)
        recoveryIndexDirty=true
        recordDirtyTiles(start,(step as? TileStep)?.before?.keys?.map { TileDamage(it) })
        recoveryPublicationPending=false
        return true
    }

    private fun rollback(start: Long, cause: Throwable) {
        activeAppend?.discard();activeAppend=null
        rollingPrefix=null // appended SHA may include bytes that are now rolled back
        try { file.setLength(start); file.fd.sync() } catch (rollback: Throwable) {
            cause.addSuppressed(rollback)
            close()
        }
    }

    /** Compare only against known canonical pixels, never guess from caller bounds.
     * Unknown old compressed tiles conservatively damage the whole tile.
     * Alpha-zero colors are normalized exactly as in encode().
     */
    private fun damageOf(key:Key,pixels:IntArray?):TileDamage? {
        val previous=cache[key]
        if(previous==null && index.containsKey(key)) return TileDamage(key)
        var l=SIDE;var t=SIDE;var r=0;var b=0
        for(i in 0 until PIXELS) {
            val raw=pixels?.get(i) ?: 0
            val value=if(raw ushr 24==0) 0 else raw
            if(value==(previous?.get(i) ?: 0)) continue
            val x=i%SIDE;val y=i/SIDE
            l=minOf(l,x);t=minOf(t,y);r=maxOf(r,x+1);b=maxOf(b,y+1)
        }
        return if(r>l && b>t) TileDamage(key,l,t,r,b) else null
    }

    /**
     * Stage compressed payload completely before appending (same durable bytes).
     * Most small strokes never need a temporary file; a hard 1 MiB payload
     * limit spills to the existing staged-file path. No extra fsync, no change
     * to publication, rollback, checksums, or caller pixel ownership.
     */
    private class StageBuffer(initialCapacity:Int=8192):ByteArrayOutputStream(initialCapacity) {
        val capacity:Int get()=buf.size
    }
    private var stageMemory:StageBuffer?=null

    private class TransactionStage(private val parent:File,private val limit:Int,
                                   val buffer:StageBuffer):OutputStream() {
        private var memory:ByteArrayOutputStream?=buffer
        private var temporary:File?=null
        private var output:OutputStream?=null
        private var finished=false
        private fun ensureSpace(n:Int) {
            check(!finished)
            val local=memory ?: return
            if(n<=limit-local.size()) return
            val path=File.createTempFile("artium-tile-", ".stage", parent)
            temporary=path
            val stream=path.outputStream().buffered()
            output=stream
            local.writeTo(stream)
            memory=null
        }
        override fun write(b:Int) {
            ensureSpace(1)
            (memory ?: checkNotNull(output)).write(b)
        }
        override fun write(b:ByteArray,off:Int,len:Int) {
            require(off>=0 && len>=0 && off<=b.size-len)
            ensureSpace(len)
            (memory ?: checkNotNull(output)).write(b,off,len)
        }
        override fun close() {
            if(!finished) {
                finished=true
                output?.close()
                output=null
            }
        }
        fun length():Long {
            check(finished)
            return memory?.size()?.toLong() ?: checkNotNull(temporary).length()
        }
        fun copyTo(destination:RandomAccessFile,buffered:OutputStream?=null):Long {
            check(finished)
            val local=memory
            if(local!=null) {
                local.writeTo(buffered ?: object:OutputStream() {
                    override fun write(b:Int)=destination.write(b)
                    override fun write(b:ByteArray,off:Int,len:Int)=destination.write(b,off,len)
                })
                return local.size().toLong()
            }
            val buffer=ByteArray(64*1024)
            return checkNotNull(temporary).inputStream().use { input ->
                var copied=0L
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    if(buffered!=null) buffered.write(buffer,0,n) else destination.write(buffer,0,n)
                    copied+=n
                }
                copied
            }
        }
        fun discard() {
            try { close() } finally { memory=null;temporary?.delete() }
        }
    }

    /** Cheap conservative admission for the optional larger transient stage.
     * Actual encoder still independently validates and samples each tile. */
    private fun likelyDenseStageTile(pixels:IntArray?):Boolean {
        if(pixels==null || pixels.size!=PIXELS) return false
        var changes=0
        for(i in 0 until 64) {
            val offset=i*(PIXELS-2)/63
            val first=pixels[offset]
            if(first ushr 24!=255) return false
            if(first!=pixels[offset+1]) changes++
        }
        return changes>=60
    }

    /**
     * A complete transaction is all-or-nothing. The caller retains ownership of arrays
     * and must not mutate them while this synchronous call is active.
     */
    @Synchronized
    fun commit(edits: List<Edit>,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        ensureOpen()
        if (edits.isEmpty()) return
        val next=nextReceipt(operationId);val link=nextOrder(counterpart)
        require(edits.size <= MAX_TRANSACTION_TILES)
        val staged = LinkedHashMap<Key, Ref?>()
        val damage=ArrayList<TileDamage>(edits.size)
        val start = file.length()
        // Do not choose a larger encoding if doing so could exhaust the quota.
        // Bound the entire transaction (not just the current entry) first.
        val denseAllowed = fastDenseStorage && start <= diskBudget - transactionHeaderBytes - TX_FOOTER -
            edits.size.toLong() * (ENTRY_HEADER + MAX_ENCODED)
        val crc = CRC32()
        // A separately opted-in dense save may stage a bounded 5–7 tile
        // payload wholly in memory, avoiding the extra temp-file traversal.
        // Reserve the exact worst-case encoded payload once; never retain
        // that larger buffer after the commit. For all other writes unchanged.
        val denseInMemory=denseAllowed && memoryStage && denseMemoryStage && edits.size in 5..7 &&
            edits.count { likelyDenseStageTile(it.argb) }>=5
        val stageLimit=if(denseInMemory) (edits.size*(ENTRY_HEADER+MAX_ENCODED)).toInt() else if(memoryStage) MEMORY_STAGE_LIMIT else 0
        val buffer=if(denseInMemory) StageBuffer(stageLimit)
            else if(memoryStage && reuseStageMemory) stageMemory ?: StageBuffer() else StageBuffer()
        // Only the synchronized stage borrows this buffer. A failed/spilled
        // transaction cannot publish retained bytes or leak its length.
        buffer.reset()
        stageMemory=null
        val temporary = TransactionStage(sourcePath.parentFile,stageLimit,buffer)
        var appendStarted = false
        var primed:Pair<Key,IntArray>?=null
        try {
            require(start <= diskBudget - transactionHeaderBytes - TX_FOOTER) { "Tile document disk budget exceeded" }
            var lengthOnDisk = 0L
            DataOutputStream(temporary.buffered()).use { stage ->
                for ((key, pixels) in edits) {
                    requireKey(key)
                    require(!staged.containsKey(key)) { "Duplicate tile edit" }
                    require(pixels == null || pixels.size == PIXELS)
                    damageOf(key,pixels)?.let(damage::add)
                    val encoded = if (pixels == null || pixels.none { it ushr 24 != 0 }) null else {
                        // One detached canonical copy at most, built before disk publication.
                        // Avoid an immediate decompress+validate of the hottest new tile.
                        val copy=if(primeCommittedTile && key==edits.last().key) IntArray(PIXELS) else null
                        encode(pixels,copy,denseAllowed).also { if(copy!=null) primed=key to copy }
                    }
                    val length = encoded?.length ?: 0
                    require(lengthOnDisk <= diskBudget - start - transactionHeaderBytes - TX_FOOTER - ENTRY_HEADER - length) { "Tile document disk budget exceeded" }
                    writeLong(stage, crc, key.layer)
                    writeInt(stage, crc, key.col)
                    writeInt(stage, crc, key.row)
                    writeInt(stage, crc, length)
                    writeInt(stage, crc, encoded?.crc ?: 0)
                    lengthOnDisk += ENTRY_HEADER
                    if (encoded == null) staged[key] = null
                    else {
                        staged[key] = Ref(start + transactionHeaderBytes + lengthOnDisk, length, encoded.crc)
                        stage.write(encoded.bytes,0,length)
                        crc.update(encoded.bytes,0,length)
                        lengthOnDisk += length
                    }
                }
            }
            admit(staged)
            check(temporary.length() == lengthOnDisk)
            val headerCrc = CRC32()
            appendStarted = true
            file.seek(start)
            val out=appendDataOutput()
            writeInt(out, headerCrc, TX)
            writeInt(out, headerCrc, edits.size)
            writeLong(out, headerCrc, lengthOnDisk)
            writeReceipt(out,headerCrc,next,link)
            out.writeInt(headerCrc.value.toInt())
            check(temporary.copyTo(file,activeAppend)==lengthOnDisk)
            out.writeInt(crc.value.toInt())
            out.writeInt(DONE)
            flushAppend();file.fd.sync()
        } catch (t: Throwable) {
            // No in-memory publication; remove the uncommitted suffix on ordinary write failures.
            if (appendStarted) rollback(start, t)
            throw t
        } finally {
            try { temporary.discard() } finally {
                buffer.reset()
                if(memoryStage && reuseStageMemory && buffer.capacity<=MEMORY_STAGE_LIMIT) stageMemory=buffer
            }
        }
        recordEdit(start, staged)
        receipt=next;publishOrder(link,start,0)
        recoveryIndexDirty=true
        recordDirtyTiles(start,damage)
        primed?.let { (key,pixels) ->
            while(cache.size>=cacheSlots) cache.remove(cache.entries.iterator().next().key)
            cache[key]=pixels
        }
        recoveryPublicationPending=false
    }

    private fun readTile(key: Key): IntArray? {
        cache[key]?.let { return it }
        val ref = index[key] ?: return null
        file.seek(ref.offset)
        val encoded = ByteArray(ref.length).also(file::readFully)
        // Evict before allocating a new decoded cache entry. Temporary codec buffers
        // are separate and bounded to one tile.
        while (cache.size >= cacheSlots) cache.remove(cache.entries.iterator().next().key)
        val pixels = decode(encoded, ref.crc)
        cache[key] = pixels
        return pixels
    }

    /** Copy a small viewport (not the document) into tightly packed caller-owned storage. */
    @Synchronized
    fun readRegion(layer: Long, left: Int, top: Int, w: Int, h: Int, out: IntArray,fastFullTile:Boolean=true) {
        ensureOpen()
        require(!managed || layer in layerById) { "Layer is not active" }
        require(layer >= 0 && w in 1..width && h in 1..height && left in 0..width - w && top in 0..height - h)
        require(w.toLong() * h == out.size.toLong())
        if(fastFullTile && w==SIDE && h==SIDE && left%SIDE==0 && top%SIDE==0) {
            val pixels=readTile(Key(layer,left/SIDE,top/SIDE))
            if(pixels==null) out.fill(0) else pixels.copyInto(out)
            return
        }
        out.fill(0)
        for (row in top / SIDE..(top + h - 1) / SIDE) for (col in left / SIDE..(left + w - 1) / SIDE) {
            val pixels = readTile(Key(layer, col, row)) ?: continue
            val ox = col * SIDE
            val oy = row * SIDE
            val x = maxOf(left, ox)
            val length = minOf(left + w, ox + SIDE) - x
            for (y in maxOf(top, oy) until minOf(top + h, oy + SIDE)) {
                val start = (y - oy) * SIDE + x - ox
                pixels.copyInto(out, (y - top) * w + x - left, start, start + length)
            }
        }
    }

    /**
     * Compact a consistent view of the live tile index to a new file. Only the current
     * compressed tile records are copied; no full bitmap and no history-sized payload.
     * The source remains open and intact, and the destination is never overwritten.
     */
    @Synchronized
    fun checkpoint(destination: File,preferHardLink:Boolean=true) {
        require(boundIdentity==null) { "Bound stores require paired checkpoint protocol" }
        requireSeparateOutput(destination)
        require(!destination.exists()) { "Use a new checkpoint path" }
        writeDocumentAtomically(destination, publish = { staged, target ->
            // Prefer the atomic no-replace hard link. Android app-private SELinux
            // may forbid link(2); use an exclusive fail-closed publication instead.
            if(preferHardLink) {
                try {
                    java.nio.file.Files.createLink(target.toPath(), staged.toPath())
                    return@writeDocumentAtomically
                } catch(exists:java.nio.file.FileAlreadyExistsException) { throw exists }
                catch(_:java.nio.file.FileSystemException) {
                    // CREATE_NEW below still rejects collisions, including symlinks.
                } catch(_:UnsupportedOperationException) {
                    // Filesystem has no link support.
                }
            }
            publishCheckpointExclusive(staged,target)
        }) { stream ->
            val out = DataOutputStream(stream.buffered())
            out.writeInt(if (premultiplied) PREMUL_MAGIC else MAGIC)
            out.writeInt(width)
            out.writeInt(height)
            if (managed) {
                if (orderedLayers.isEmpty()) writeMetadata(out, META_BASE, -1, null, nextLayerId)
                else for ((i, layer) in orderedLayers.withIndex())
                    writeMetadata(out, META_BASE, layer.id, Placement(i, layer), nextLayerId)
            }
            val entries = index.entries.asSequence().filter { !managed || it.key.layer in layerById }.iterator()
            while (entries.hasNext()) {
                val batch = ArrayList<Map.Entry<Key, Ref>>(MAX_TRANSACTION_TILES)
                repeat(MAX_TRANSACTION_TILES) { if (entries.hasNext()) batch += entries.next() }
                val headerCrc = CRC32()
                writeInt(out, headerCrc, BASE)
                writeInt(out, headerCrc, batch.size)
                writeLong(out, headerCrc, batch.sumOf { ENTRY_HEADER + it.value.length })
                out.writeInt(headerCrc.value.toInt())
                val crc = CRC32()
                for ((key, ref) in batch) {
                    file.seek(ref.offset)
                    val encoded = ByteArray(ref.length).also(file::readFully)
                    decodeRaw(encoded, ref.crc)
                    writeLong(out, crc, key.layer)
                    writeInt(out, crc, key.col)
                    writeInt(out, crc, key.row)
                    writeInt(out, crc, ref.length)
                    writeInt(out, crc, ref.crc)
                    out.write(encoded)
                    crc.update(encoded)
                }
                out.writeInt(crc.value.toInt())
                out.writeInt(DONE)
            }
            out.flush()
        }
    }

    /**
     * Publish into a newly created file, never a replaced destination. The
     * valid magic is written LAST, only after the rest of the complete
     * checkpoint is synced. A crash/failure leaves an invalid reservation,
     * not a partly valid journal whose suffix could be repaired as artwork.
     * Existing empty unbound paths are never auto-initialized on open.
     */
    private fun publishCheckpointExclusive(staged:File,target:File) {
        java.nio.channels.FileChannel.open(target.toPath(),java.nio.file.StandardOpenOption.CREATE_NEW,
            java.nio.file.StandardOpenOption.WRITE).use { destination ->
            RandomAccessFile(staged,"r").use { source ->
                val magic=source.readInt()
                require(magic==if(premultiplied) PREMUL_MAGIC else MAGIC)
                val input=source.channel
                val buffer=java.nio.ByteBuffer.allocate(64*1024)
                // Offset 0..3 remains zero (invalid magic) until the payload is durable.
                destination.position(4L)
                while(input.position()<input.size()) {
                    buffer.clear()
                    val n=input.read(buffer)
                    check(n>0) { "Incomplete staged checkpoint" }
                    buffer.flip()
                    while(buffer.hasRemaining()) check(destination.write(buffer)>0)
                }
                check(destination.size()==input.size())
                destination.force(true)
                val header=java.nio.ByteBuffer.allocate(4).putInt(magic).apply { flip() }
                destination.position(0L)
                while(header.hasRemaining()) check(destination.write(header)>0)
                destination.force(true)
            }
        }
    }

    /** Synchronized store owner uses at most one detached encoder workspace.
     * The compressed prefix is borrowed until the next encode; the commit
     * synchronously copies it into its stage and updates CRC before reuse. Every raw byte is rewritten
     * before use, and zlib state is reset even after an exception.
     */
    private class TileEncoder:Closeable {
        val raw=ByteArray(BYTES)
        val output=ByteArray(MAX_ENCODED)
        val deflater=Deflater(Deflater.BEST_SPEED)
        private var stored:Deflater?=null
        private var sample:ByteArray?=null
        fun fasterForHighEntropy():Deflater {
            // Sample 8 dispersed contiguous chunks. A trial compressed prefix
            // at least 85% of raw size suggests saving CPU may be worthwhile.
            // This is a performance heuristic, never a correctness assumption.
            // Reject sampled transparency/flat areas cheaply before invoking zlib.
            // This mode targets opaque high-entropy tiles, not usual brush marks.
            var changes=0
            for(i in 0 until 8) {
                val offset=((PIXELS-128)*i/7)*4
                for(j in 0 until 512 step 16) {
                    val k=offset+j
                    if(raw[k]!=(-1).toByte()) return deflater
                    if(raw[k+1]!=raw[k+5] || raw[k+2]!=raw[k+6] || raw[k+3]!=raw[k+7]) changes++
                }
            }
            if(changes<230) return deflater
            val input=sample ?: ByteArray(4096).also { sample=it }
            for(i in 0 until 8) {
                val offset=((PIXELS-128)*i/7)*4
                raw.copyInto(input,i*512,offset,offset+512)
            }
            try {
                deflater.setInput(input);deflater.finish()
                var n=0
                while(!deflater.finished() && n<output.size) {
                    val written=deflater.deflate(output,n,output.size-n)
                    check(written>0 || deflater.finished())
                    n+=written
                }
                check(deflater.finished())
                if(n*100>=input.size*85) return stored ?: Deflater(Deflater.NO_COMPRESSION).also { stored=it }
                return deflater
            } finally { deflater.reset() }
        }
        fun reset() { deflater.reset();stored?.reset() }
        override fun close() { try { deflater.end() } finally { stored?.end() } }
    }
    private var encoder:TileEncoder?=null

    private data class EncodedTile(val bytes:ByteArray,val length:Int,val crc:Int)

    private fun encode(pixels: IntArray, canonical:IntArray?=null,denseAllowed:Boolean=false): EncodedTile {
        val scratch=if(reuseEncoder) encoder ?: TileEncoder().also { encoder=it } else TileEncoder()
        try {
            val raw=scratch.raw
            for (i in pixels.indices) {
                val value = if (pixels[i] ushr 24 == 0) 0 else pixels[i]
                canonical?.set(i,value)
                if (premultiplied && (!packedValidation || value!=0 && value ushr 24!=255)) {
                    val alpha = value ushr 24
                    require((value ushr 16 and 255) <= alpha && (value ushr 8 and 255) <= alpha && (value and 255) <= alpha) { "Invalid premultiplied pixel" }
                }
                val at = 4 * i
                raw[at] = (value ushr 24).toByte()
                raw[at + 1] = (value ushr 16).toByte()
                raw[at + 2] = (value ushr 8).toByte()
                raw[at + 3] = value.toByte()
            }
            val crc = CRC32().apply { update(raw) }.value.toInt()
            val deflater=if(denseAllowed) scratch.fasterForHighEntropy() else scratch.deflater
            deflater.setInput(raw); deflater.finish()
            val out=scratch.output
            var n=0
            while (!deflater.finished() && n<out.size) {
                val written=deflater.deflate(out,n,out.size-n)
                check(written>0 || deflater.finished())
                n+=written
            }
            check(deflater.finished())
            return EncodedTile(if(borrowEncodedPrefix) out else out.copyOf(n),n,crc)
        } finally {
            if(reuseEncoder) scratch.reset() else scratch.close()
        }
    }

    /** Recovery validates every compressed historical tile. Reuse one
     * 256KiB raw array and inflater under the same store monitor; decoded
     * cache entries remain detached IntArrays. No checksum is skipped. */
    private class TileDecoder:Closeable {
        val raw=ByteArray(BYTES)
        val inflater=Inflater()
        override fun close()=inflater.end()
    }
    private var decoder:TileDecoder?=null
    private fun releaseCodecWorkspaces() {
        stageMemory=null
        try { encoder?.close() } finally { encoder=null;try { decoder?.close() } finally { decoder=null } }
    }

    private fun decodeRaw(encoded: ByteArray, expected: Int): ByteArray {
        val scratch=if(reuseDecoder) decoder ?: TileDecoder().also { decoder=it } else TileDecoder()
        val inflater=scratch.inflater
        val raw=scratch.raw
        try {
            inflater.setInput(encoded)
            var n = 0
            while (!inflater.finished() && n < raw.size) {
                val read = inflater.inflate(raw, n, raw.size - n)
                if (read == 0) break
                n += read
            }
            require(n == raw.size && inflater.finished() && inflater.remaining == 0) { "Invalid tile expanded size" }
            require(CRC32().apply { update(raw) }.value.toInt() == expected) { "Tile checksum mismatch" }
            if(premultiplied) validatePremultiplied(raw,packedValidation)
            return raw
        } finally {
            if(reuseDecoder) inflater.reset() else scratch.close()
        }
    }

    private fun decode(encoded: ByteArray, expected: Int): IntArray {
        val raw = decodeRaw(encoded, expected)
        return IntArray(PIXELS) { i ->
            val at = i * 4
            ((raw[at].toInt() and 255) shl 24) or ((raw[at + 1].toInt() and 255) shl 16) or
                ((raw[at + 2].toInt() and 255) shl 8) or (raw[at + 3].toInt() and 255)
        }
    }

    private fun updateInt(crc: CRC32, value: Int) {
        for (shift in 24 downTo 0 step 8) crc.update(value ushr shift and 255)
    }
    private fun readInt(crc: CRC32): Int = file.readInt().also { updateInt(crc, it) }
    private fun writeInt(out: DataOutput, crc: CRC32, value: Int) { out.writeInt(value); updateInt(crc, value) }
    private fun readLong(crc: CRC32): Long = (readInt(crc).toLong() shl 32) or (readInt(crc).toLong() and 0xffffffffL)
    private fun writeLong(out: DataOutput, crc: CRC32, value: Long) { writeInt(out, crc, (value ushr 32).toInt()); writeInt(out, crc, value.toInt()) }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        cache.clear()
        try { try { saveRecoveryIndex() } catch(_:Exception) { /* derived cache is never required */ } }
        finally {
            rollingPrefix=null;activeAppend?.discard();activeAppend=null;appendBuffer=null
            try { releaseCodecWorkspaces() } finally { try { lock.release() } finally { file.close() } }
        }
    }
}
