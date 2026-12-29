package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.model.StrokeRecord
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.UUID
import java.util.zip.CRC32

/**
 * Private experimental worker-owned pair. Fixed filenames, explicit bound IDs,
 * layout lock and immutable binding manifest; no cross-store transactional
 * guarantee. A failure during creation leaves an incomplete directory that
 * can never be automatically reset. Not a normal Studio document format.
 */
internal class BoundMixedDocument private constructor(
    private val raster:SparseTileJournal,
    private val vector:DiskVectorStrokeStore,
    private val layout:MixedLayerLayoutFile,
    binding:Binding,
    private val actionLog:MixedActionIntentLog?,
    parallelVectorColdTiles:Boolean=false,
    vectorSnapshotFile:File?=null,
):Closeable {
    private val owner=Thread.currentThread()
    private var closed=false
    private var poisoned=false
    private val viewport=CachedMixedViewport(raster,vector,verifiedStoreIds=binding.rasterId to binding.vectorId,parallelVectorColdTiles=parallelVectorColdTiles,vectorSnapshotFile=vectorSnapshotFile)
    private val brush=SparseTileBrushEngine(raster)
    // Worker-owned private pair: only this wrapper mutates either store. Cache
    // the verified receipts and inspect precisely the store that committed.
    private var orderedPair=if(binding.ordered) OrderedPair(raster.orderedState(),vector.orderedState().stamp) else null
    private data class OrderedPair(val raster:MixedOrdering.Stamp,val vector:MixedOrdering.Stamp) {
        val ordinal=MixedOrdering.validatePair(raster,vector)
    }
    internal fun orderedOrdinal():Long? { checkOwner();return orderedPair?.ordinal }
    internal fun restoredVectorTiles():Int { checkOwner();return viewport.restoredVectorTiles() }
    private fun checkOwner() { check(!closed && !poisoned && Thread.currentThread()===owner) }
    private fun receipts()=receiptState(raster,vector)

    /** Exactly one store per action, caller-owned worker. Intent is durable
     * before that store mutates. No second coordinator fsync after a known
     * result; it is recorded by the store receipt, reconciled on reopen. */
    private fun <T> edit(target:MixedActionIntentLog.Target,operationId:UUID?,change:(UUID?,MixedOrdering.Receipt?)->T):T {
        val order=orderedPair
        if(order!=null) {
            val rasterTarget=target==MixedActionIntentLog.Target.RASTER
            val before=if(rasterTarget) order.raster else order.vector
            val other=if(rasterTarget) order.vector.local else order.raster.local
            val rasterLength=if(rasterTarget) raster.bytesOnDisk else null
            val operation=operationId ?: UUID.randomUUID()
            require(operation!=before.local.nonce)
            val expected=MixedOrdering.next(if(rasterTarget) MixedOrdering.Store.RASTER else MixedOrdering.Store.VECTOR,before,other)
            fun observed()=if(rasterTarget) raster.orderedState() else vector.orderedState().stamp
            val result=try { change(operation,other) } catch(t:Throwable) {
                try { if(observed()!=before || rasterLength!=null && raster.bytesOnDisk!=rasterLength) poisoned=true } catch(check:Throwable) { poisoned=true;t.addSuppressed(check) }
                throw t
            }
            try {
                val after=if(rasterTarget) raster.orderedState() else vector.committedOrderedState().stamp
                if(after==before && rasterLength!=null) require(raster.bytesOnDisk==rasterLength) { "Raster changed without ordered receipt" }
                if(after!=before) {
                    require(after.local==MixedOrdering.Receipt(Math.addExact(before.local.sequence,1L),operation) &&
                        after.link==expected) { "Ordered mutation diverged" }
                    val next=if(rasterTarget) OrderedPair(after,order.vector) else OrderedPair(order.raster,after)
                    require(next.ordinal==Math.addExact(order.ordinal,1L))
                    orderedPair=next
                }
            } catch(t:Throwable) { poisoned=true;throw t }
            return result
        }
        val log=actionLog ?: return change(operationId,null)
        val plan=log.begin(receipts(),target,operationId ?: UUID.randomUUID())
        val result=try { change(plan.operation,null) } catch(t:Throwable) {
            // A failed validation/rolled-back operation may leave receipts
            // unchanged. If committed or ambiguous after an exception,
            // stop this session: reopening resolves the durable intent.
            try { if(log.finish(plan,receipts())) poisoned=true }
            catch(recovery:Throwable) { poisoned=true;t.addSuppressed(recovery) }
            throw t
        }
        try { log.finish(plan,receipts()) } catch(t:Throwable) { poisoned=true;throw t }
        return result
    }

    fun snapshot():MixedLayerLayout { checkOwner();return layout.snapshot() }
    fun replaceLayout(expectedRevision:Long,entries:List<MixedLayerLayout.Entry>):MixedLayerLayout {
        checkOwner();require(orderedPair==null) { "Ordered layout editing not implemented" };return layout.replace(expectedRevision,entries)
    }
    fun render(left:Int,top:Int,width:Int,height:Int,background:Int=0,isCurrent:()->Boolean={true}):Bitmap {
        checkOwner();return viewport.render(layout.snapshot().forViewport(),left,top,width,height,background,isCurrent)
    }
    /** Individual durable store edits, NOT an atomic mixed edit or global undo. */
    fun rasterCommitReceipt():SparseTileJournal.CommitReceipt? { checkOwner();return raster.commitReceipt() }
    fun commitRaster(edits:List<SparseTileJournal.Edit>,operationId:UUID?=null) {
        checkOwner()
        val ids=layout.snapshot().entries.flatMap { listOfNotNull(it.rasterId,it.maskRasterId) }.toSet()
        require(edits.all { it.key.layer in ids }) { "Raster source is not in bound layout" }
        if(edits.isEmpty()) return
        edit(MixedActionIntentLog.Target.RASTER,operationId) { operation,other -> raster.commit(edits,operation,other) }
    }
    fun paintRaster(layerId:Long,stroke:StrokeRecord,operationId:UUID?=null):Int {
        checkOwner()
        require(layout.snapshot().entries.any { it.rasterId==layerId }) { "Raster source is not in bound layout" }
        require(!stroke.isVector)
        return edit(MixedActionIntentLog.Target.RASTER,operationId) { operation,other ->
            brush.paint(layerId,stroke.copy(layerId=layerId.toString()),operationId=operation,counterpart=other)
        }
    }
    fun vectorCommitReceipt():DiskVectorStrokeStore.CommitReceipt? { checkOwner();return vector.commitReceipt() }
    fun appendVector(records:List<StrokeRecord>,operationId:UUID?=null) {
        checkOwner()
        val ids=layout.snapshot().entries.mapNotNull { it.vectorId }.toSet()
        require(records.all { it.layerId in ids }) { "Vector source is not in bound layout" }
        require(records.isNotEmpty())
        edit(MixedActionIntentLog.Target.VECTOR,operationId) { operation,other -> vector.append(records,operation,other) }
    }
    override fun close() {
        check(!closed && Thread.currentThread()===owner);closed=true
        try {
            if(poisoned) raster.abandonRecoveryIndexWrite() else viewport.persistVectorTiles()
        } finally {
            try { actionLog?.close() } finally { try { vector.close() } finally { try { raster.close() } finally { layout.close() } } }
        }
    }

    private data class Binding(val documentId:UUID,val rasterId:UUID,val vectorId:UUID,val width:Int,val height:Int,val format:Int) {
        val receiptEnabled get()=format>=2
        val coordinated get()=format==3
        val ordered get()=format==4 || format==5
        val compactVectorPayload get()=format==5
        val indexed get()=format>=3
        fun actionIdentity()=MixedActionIntentLog.Identity(documentId,rasterId,vectorId)
        init { require(setOf(documentId,rasterId,vectorId).size==3 && width in 1..65_536 && height in 1..65_536) }
    }

    companion object {
        private const val MAGIC=0x414d4231 // AMB1
        private const val RECEIPT_MAGIC=0x414d4232 // AMB2
        private const val INTENT_MAGIC=0x414d4233 // AMB3
        private const val ORDERED_MAGIC=0x414d4234 // AMB4
        private const val COMPACT_ORDERED_MAGIC=0x414d4235 // AMB5, compact vector
        private fun receiptState(raster:SparseTileJournal,vector:DiskVectorStrokeStore):MixedActionIntentLog.State {
            val r=checkNotNull(raster.commitReceipt());val v=checkNotNull(vector.commitReceipt())
            return MixedActionIntentLog.State(MixedActionIntentLog.Receipt(r.sequence,r.nonce),
                MixedActionIntentLog.Receipt(v.sequence,v.nonce))
        }
        private const val BYTES=64
        private fun ByteBuffer.putUuid(id:UUID) { putLong(id.mostSignificantBits);putLong(id.leastSignificantBits) }
        private fun ByteBuffer.uuid()=UUID(long,long)
        private fun directory(path:File) {
            require(path.extension=="mixlab" && path.isDirectory && !Files.isSymbolicLink(path.toPath()))
        }
        private fun fixed(path:File,name:String):File=File(path,name).also {
            require(!Files.isSymbolicLink(it.toPath())) { "Bound document source may not be a symlink" }
        }
        private fun readBinding(path:File):Binding {
            require(path.isFile && path.length()==BYTES.toLong()) { "Binding absent or incomplete" }
            val bytes=java.io.RandomAccessFile(path,"r").use { input ->
                require(input.length()==BYTES.toLong())
                ByteArray(BYTES).also(input::readFully)
            }
            val buffer=ByteBuffer.wrap(bytes)
            val magic=buffer.int
            val format=when(magic) { MAGIC->1;RECEIPT_MAGIC->2;INTENT_MAGIC->3;ORDERED_MAGIC->4;COMPACT_ORDERED_MAGIC->5;else->error("Wrong mixed binding version") }
            val binding=Binding(buffer.uuid(),buffer.uuid(),buffer.uuid(),buffer.int,buffer.int,format)
            require(buffer.int==CRC32().apply { update(bytes,0,BYTES-4) }.value.toInt()) { "Binding checksum" }
            return binding
        }
        private fun publishBinding(path:File,binding:Binding) {
            require(path.createNewFile()) { "Binding already exists" }
            val buffer=ByteBuffer.allocate(BYTES)
            buffer.putInt(when(binding.format) { 1->MAGIC;2->RECEIPT_MAGIC;3->INTENT_MAGIC;4->ORDERED_MAGIC;5->COMPACT_ORDERED_MAGIC;else->error("Wrong mixed binding format") });buffer.putUuid(binding.documentId);buffer.putUuid(binding.rasterId);buffer.putUuid(binding.vectorId)
            buffer.putInt(binding.width);buffer.putInt(binding.height)
            buffer.putInt(CRC32().apply { update(buffer.array(),0,BYTES-4) }.value.toInt())
            writeDocumentAtomically(path) { it.write(buffer.array()) }
        }

        /** Only a new caller-owned directory; binding published last. */
        fun create(path:File,width:Int,height:Int,coordinated:Boolean=true,ordered:Boolean=false,parallelVectorColdTiles:Boolean=false,persistVectorTiles:Boolean=false,compactVectorPayload:Boolean=false):BoundMixedDocument {
            require(!compactVectorPayload || ordered)
            require(path.extension=="mixlab" && !path.exists() && !Files.isSymbolicLink(path.toPath()))
            require(path.absoluteFile.parentFile?.isDirectory==true)
            val binding=Binding(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),width,height,if(compactVectorPayload) 5 else if(ordered) 4 else if(coordinated) 3 else 2)
            require(path.mkdir()) { "Cannot reserve new mixed directory" }
            directory(path)
            var raster:SparseTileJournal?=null;var vector:DiskVectorStrokeStore?=null;var layout:MixedLayerLayoutFile?=null
            var actions:MixedActionIntentLog?=null
            try {
                val r=SparseTileJournal.open(fixed(path,"paint.atj"),width,height,premultiplied=true,
                    boundIdentity=binding.rasterId,createBound=true,receiptEnabled=true,recoveryIndex=binding.indexed,orderedReceipts=binding.ordered)
                raster=r
                val paint=r.addLayer("채색")
                val v=DiskVectorStrokeStore.create(fixed(path,"ink.avdb"),lineartOnly=true,historyEnabled=true,boundIdentity=binding.vectorId,orderedReceipts=binding.ordered,compactPayload=binding.compactVectorPayload)
                vector=v
                val l=MixedLayerLayoutFile.create(path,MixedLayerLayout(binding.documentId.toString(),width,height,entries=listOf(
                    MixedLayerLayout.Entry("paint","채색",rasterId=paint),
                    MixedLayerLayout.Entry("line","선화",vectorId="lineart"))))
                layout=l
                if(binding.coordinated) actions=MixedActionIntentLog.create(fixed(path,"actions.amj"),binding.actionIdentity(),receiptState(r,v))
                val result=BoundMixedDocument(r,v,l,binding,actions,parallelVectorColdTiles,if(persistVectorTiles) File(path,"vector.vtc") else null)
                publishBinding(fixed(path,"binding.amb"),binding)
                return result
            } catch(t:Throwable) {
                raster?.abandonRecoveryIndexWrite()
                try { actions?.close() } finally { try { vector?.close() } finally { try { raster?.close() } finally { layout?.close() } } }
                throw t
            }
        }

        /** Validate both identities under the layout lock before either writable
         * store is opened; a wrong pair cannot trigger raster tail recovery. */
        fun open(path:File,parallelVectorColdTiles:Boolean=false,persistVectorTiles:Boolean=false,expectedCompactMode:Boolean?=null):BoundMixedDocument {
            directory(path)
            val bindingPath=fixed(path,"binding.amb")
            val binding=readBinding(bindingPath)
            require(expectedCompactMode==null || binding.compactVectorPayload==expectedCompactMode) { "Unexpected private compact mode" }
            val paint=fixed(path,"paint.atj");val ink=fixed(path,"ink.avdb")
            val layout=MixedLayerLayoutFile.open(path)
            var raster:SparseTileJournal?=null;var vector:DiskVectorStrokeStore?=null
            var actions:MixedActionIntentLog?=null
            try {
                require(readBinding(bindingPath)==binding) { "Binding changed while acquiring owner lock" }
                val meta=layout.snapshot()
                require(meta.documentId==binding.documentId.toString() && meta.width==binding.width && meta.height==binding.height)
                val header=SparseTileJournal.inspectBoundHeader(paint)
                require(header.identity==binding.rasterId && header.width==binding.width && header.height==binding.height && header.receiptEnabled==binding.receiptEnabled && header.orderedReceipts==binding.ordered)
                val vectorBefore=if(binding.ordered) DiskVectorStrokeStore.inspectOrderedState(ink,binding.vectorId,compactPayload=binding.compactVectorPayload).stamp else null
                if(!binding.ordered) require(DiskVectorStrokeStore.inspectBoundIdentity(ink,requireReceipt=binding.receiptEnabled)==binding.vectorId)
                val actionPath=fixed(path,"actions.amj")
                if(binding.coordinated) MixedActionIntentLog.preflight(actionPath,binding.actionIdentity())
                else require(!actionPath.exists()) { "Unexpected mixed action log" }
                val r=SparseTileJournal.open(paint,binding.width,binding.height,premultiplied=true,boundIdentity=binding.rasterId,receiptEnabled=binding.receiptEnabled,recoveryIndex=binding.indexed,orderedReceipts=binding.ordered,deferTailRepair=binding.ordered)
                raster=r
                require(r.isManaged && meta.entries.flatMap { listOfNotNull(it.rasterId,it.maskRasterId) }.all(r::hasLayer))
                if(binding.ordered) MixedOrdering.validatePair(r.orderedState(),checkNotNull(vectorBefore))
                val v=DiskVectorStrokeStore.open(ink,lineartOnly=true,historyEnabled=true,boundIdentity=binding.vectorId,orderedReceipts=binding.ordered,compactPayload=binding.compactVectorPayload)
                vector=v
                if(binding.ordered) {
                    require(v.orderedState().stamp==vectorBefore) { "Ordered vector changed during preflight" }
                    MixedOrdering.validatePair(r.orderedState(),v.orderedState().stamp)
                    r.acceptRecoveredTail()
                }
                if(binding.coordinated) actions=MixedActionIntentLog.open(actionPath,binding.actionIdentity(),receiptState(r,v))
                return BoundMixedDocument(r,v,layout,binding,actions,parallelVectorColdTiles,if(persistVectorTiles) File(path,"vector.vtc") else null)
            } catch(t:Throwable) {
                raster?.abandonRecoveryIndexWrite()
                try { actions?.close() } finally { try { vector?.close() } finally { try { raster?.close() } finally { layout.close() } } }
                throw t
            }
        }
    }
}
