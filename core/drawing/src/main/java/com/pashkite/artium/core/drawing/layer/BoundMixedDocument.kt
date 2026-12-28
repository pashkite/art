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
):Closeable {
    private val owner=Thread.currentThread()
    private var closed=false
    private val viewport=CachedMixedViewport(raster,vector,verifiedStoreIds=binding.rasterId to binding.vectorId)
    private val brush=SparseTileBrushEngine(raster)
    private fun checkOwner() { check(!closed && Thread.currentThread()===owner) }

    fun snapshot():MixedLayerLayout { checkOwner();return layout.snapshot() }
    fun replaceLayout(expectedRevision:Long,entries:List<MixedLayerLayout.Entry>):MixedLayerLayout {
        checkOwner();return layout.replace(expectedRevision,entries)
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
        raster.commit(edits,operationId)
    }
    fun paintRaster(layerId:Long,stroke:StrokeRecord,operationId:UUID?=null):Int {
        checkOwner()
        require(layout.snapshot().entries.any { it.rasterId==layerId }) { "Raster source is not in bound layout" }
        require(!stroke.isVector)
        return brush.paint(layerId,stroke.copy(layerId=layerId.toString()),operationId=operationId)
    }
    fun vectorCommitReceipt():DiskVectorStrokeStore.CommitReceipt? { checkOwner();return vector.commitReceipt() }
    fun appendVector(records:List<StrokeRecord>,operationId:UUID?=null) {
        checkOwner()
        val ids=layout.snapshot().entries.mapNotNull { it.vectorId }.toSet()
        require(records.all { it.layerId in ids }) { "Vector source is not in bound layout" }
        vector.append(records,operationId)
    }
    override fun close() {
        checkOwner();closed=true
        try { vector.close() } finally { try { raster.close() } finally { layout.close() } }
    }

    private data class Binding(val documentId:UUID,val rasterId:UUID,val vectorId:UUID,val width:Int,val height:Int,val receiptEnabled:Boolean) {
        init { require(setOf(documentId,rasterId,vectorId).size==3 && width in 1..65_536 && height in 1..65_536) }
    }

    companion object {
        private const val MAGIC=0x414d4231 // AMB1
        private const val RECEIPT_MAGIC=0x414d4232 // AMB2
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
            require(magic==MAGIC || magic==RECEIPT_MAGIC)
            val binding=Binding(buffer.uuid(),buffer.uuid(),buffer.uuid(),buffer.int,buffer.int,magic==RECEIPT_MAGIC)
            require(buffer.int==CRC32().apply { update(bytes,0,BYTES-4) }.value.toInt()) { "Binding checksum" }
            return binding
        }
        private fun publishBinding(path:File,binding:Binding) {
            require(path.createNewFile()) { "Binding already exists" }
            val buffer=ByteBuffer.allocate(BYTES)
            buffer.putInt(if(binding.receiptEnabled) RECEIPT_MAGIC else MAGIC);buffer.putUuid(binding.documentId);buffer.putUuid(binding.rasterId);buffer.putUuid(binding.vectorId)
            buffer.putInt(binding.width);buffer.putInt(binding.height)
            buffer.putInt(CRC32().apply { update(buffer.array(),0,BYTES-4) }.value.toInt())
            writeDocumentAtomically(path) { it.write(buffer.array()) }
        }

        /** Only a new caller-owned directory; binding published last. */
        fun create(path:File,width:Int,height:Int):BoundMixedDocument {
            require(path.extension=="mixlab" && !path.exists() && !Files.isSymbolicLink(path.toPath()))
            require(path.absoluteFile.parentFile?.isDirectory==true)
            val binding=Binding(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),width,height,true)
            require(path.mkdir()) { "Cannot reserve new mixed directory" }
            directory(path)
            var raster:SparseTileJournal?=null;var vector:DiskVectorStrokeStore?=null;var layout:MixedLayerLayoutFile?=null
            try {
                val r=SparseTileJournal.open(fixed(path,"paint.atj"),width,height,premultiplied=true,
                    boundIdentity=binding.rasterId,createBound=true,receiptEnabled=true)
                raster=r
                val paint=r.addLayer("채색")
                val v=DiskVectorStrokeStore.create(fixed(path,"ink.avdb"),lineartOnly=true,historyEnabled=true,boundIdentity=binding.vectorId)
                vector=v
                val l=MixedLayerLayoutFile.create(path,MixedLayerLayout(binding.documentId.toString(),width,height,entries=listOf(
                    MixedLayerLayout.Entry("paint","채색",rasterId=paint),
                    MixedLayerLayout.Entry("line","선화",vectorId="lineart"))))
                layout=l
                val result=BoundMixedDocument(r,v,l,binding)
                publishBinding(fixed(path,"binding.amb"),binding)
                return result
            } catch(t:Throwable) {
                try { vector?.close() } finally { try { raster?.close() } finally { layout?.close() } }
                throw t
            }
        }

        /** Validate both identities under the layout lock before either writable
         * store is opened; a wrong pair cannot trigger raster tail recovery. */
        fun open(path:File):BoundMixedDocument {
            directory(path)
            val bindingPath=fixed(path,"binding.amb")
            val binding=readBinding(bindingPath)
            val paint=fixed(path,"paint.atj");val ink=fixed(path,"ink.avdb")
            val layout=MixedLayerLayoutFile.open(path)
            var raster:SparseTileJournal?=null;var vector:DiskVectorStrokeStore?=null
            try {
                require(readBinding(bindingPath)==binding) { "Binding changed while acquiring owner lock" }
                val meta=layout.snapshot()
                require(meta.documentId==binding.documentId.toString() && meta.width==binding.width && meta.height==binding.height)
                val header=SparseTileJournal.inspectBoundHeader(paint)
                require(header.identity==binding.rasterId && header.width==binding.width && header.height==binding.height && header.receiptEnabled==binding.receiptEnabled)
                require(DiskVectorStrokeStore.inspectBoundIdentity(ink,requireReceipt=binding.receiptEnabled)==binding.vectorId)
                val r=SparseTileJournal.open(paint,binding.width,binding.height,premultiplied=true,boundIdentity=binding.rasterId,receiptEnabled=binding.receiptEnabled)
                raster=r
                val v=DiskVectorStrokeStore.open(ink,lineartOnly=true,historyEnabled=true,boundIdentity=binding.vectorId)
                vector=v
                require(r.isManaged && meta.entries.flatMap { listOfNotNull(it.rasterId,it.maskRasterId) }.all(r::hasLayer))
                return BoundMixedDocument(r,v,layout,binding)
            } catch(t:Throwable) {
                try { vector?.close() } finally { try { raster?.close() } finally { layout.close() } }
                throw t
            }
        }
    }
}
