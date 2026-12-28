package com.pashkite.artium.core.drawing.layer

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileLock
import java.nio.file.Files
import java.util.UUID
import java.util.zip.CRC32

/**
 * Private single-store action coordinator. An intent is fsynced BEFORE the
 * selected store is allowed to mutate, and that store atomically records its
 * operation receipt. A later intent carries the observed predecessor receipt
 * pair; after restart the final intent is resolved against both actual stores.
 * This avoids a second coordinator fsync per action. No multi-store transaction,
 * global undo, migration or checkpoint claim. Layout owner lock must be held.
 */
internal class MixedActionIntentLog private constructor(
    private val file:RandomAccessFile,
    private val lock:FileLock,
    private val identity:Identity,
    private var last:Intent?,
    private var current:State,
    private val diskBudget:Long,
):Closeable {
    data class Identity(val document:UUID,val raster:UUID,val vector:UUID) {
        init { require(setOf(document,raster,vector).size==3) }
    }
    data class Receipt(val sequence:Long,val nonce:UUID) {
        init { require(sequence>=0) }
        fun after(op:UUID):Receipt {
            require(sequence<Long.MAX_VALUE && op!=nonce)
            return Receipt(sequence+1,op)
        }
    }
    data class State(val raster:Receipt,val vector:Receipt)
    enum class Target { RASTER,VECTOR }
    data class Intent(val before:State,val target:Target,val operation:UUID) {
        fun after():State=when(target) {
            Target.RASTER -> before.copy(raster=before.raster.after(operation))
            Target.VECTOR -> before.copy(vector=before.vector.after(operation))
        }
        fun resolve(observed:State):Boolean {
            require(observed==before || observed==after()) { "Mixed intent does not match actual store receipts" }
            return observed!=before
        }
    }
    private var closed=false
    private var poisoned=false
    private var awaiting=false
    private fun ensureReady()=check(!closed && !poisoned)
    /** A new action cannot start until the previous in-process action returned
     * and its actual receipt pair was verified. A crash leaves a single final
     * unresolved intent, never a second ambiguous one. */
    fun begin(observed:State,target:Target,operation:UUID=UUID.randomUUID()):Intent {
        ensureReady();check(!awaiting)
        require(observed==current) { "Mixed store changed outside coordinator" }
        val plan=Intent(observed,target,operation)
        plan.after() // validate sequence and nonce before any write
        val start=file.length()
        require(start<=diskBudget-RECORD_BYTES) { "Mixed intent disk budget exceeded" }
        val bytes=encodeIntent(plan)
        try {
            file.seek(start);file.write(bytes);file.fd.sync()
        } catch(t:Throwable) {
            try { file.setLength(start);file.fd.sync() } catch(rollback:Throwable) {
                poisoned=true;t.addSuppressed(rollback)
            }
            throw t
        }
        last=plan;awaiting=true
        return plan
    }
    /** No extra disk write: the next intent's predecessor includes the
     * observed result. On reopen the last intent is resolved directly. */
    fun finish(plan:Intent,observed:State):Boolean {
        ensureReady();check(awaiting && last==plan)
        val committed=try { plan.resolve(observed) } catch(t:Throwable) { poisoned=true;throw t }
        current=observed;awaiting=false
        return committed
    }
    fun observedState():State { ensureReady();check(!awaiting);return current }
    override fun close() {
        if(closed) return
        closed=true
        try { lock.release() } finally { file.close() }
    }

    companion object {
        private const val MAGIC=0x414d4a31 // AMJ1
        private const val RECORD=0x494e5431 // INT1
        private const val DONE=0x444f4e45
        private const val HEADER_BYTES=104
        private const val RECORD_BYTES=80
        private const val DEFAULT_BUDGET=1L shl 30
        private data class Scan(val initial:State,val latest:Intent?,val validEnd:Long,val fileLength:Long)
        private fun ByteBuffer.putUuid(id:UUID) { putLong(id.mostSignificantBits);putLong(id.leastSignificantBits) }
        private fun ByteBuffer.uuid()=UUID(long,long)
        private fun ByteBuffer.putReceipt(r:Receipt) { putLong(r.sequence);putUuid(r.nonce) }
        private fun ByteBuffer.receipt()=Receipt(long,uuid())
        private fun ByteBuffer.putState(s:State) { putReceipt(s.raster);putReceipt(s.vector) }
        private fun ByteBuffer.state()=State(receipt(),receipt())
        private fun crc(bytes:ByteArray,n:Int)=CRC32().apply { update(bytes,0,n) }.value.toInt()

        private fun encodeHeader(identity:Identity,state:State):ByteArray {
            val b=ByteBuffer.allocate(HEADER_BYTES)
            b.putInt(MAGIC);b.putUuid(identity.document);b.putUuid(identity.raster);b.putUuid(identity.vector)
            b.putState(state);b.putInt(crc(b.array(),HEADER_BYTES-4))
            return b.array()
        }
        private fun encodeIntent(intent:Intent):ByteArray {
            val b=ByteBuffer.allocate(RECORD_BYTES)
            b.putInt(RECORD);b.putInt(intent.target.ordinal);b.putState(intent.before);b.putUuid(intent.operation)
            b.putInt(crc(b.array(),RECORD_BYTES-8));b.putInt(DONE)
            return b.array()
        }
        private fun scan(file:RandomAccessFile,id:Identity,budget:Long):Scan {
            val size=file.length()
            require(size in HEADER_BYTES.toLong()..budget) { "Mixed intent missing, incomplete or over budget" }
            file.seek(0)
            val header=ByteArray(HEADER_BYTES).also(file::readFully);val h=ByteBuffer.wrap(header)
            require(h.int==MAGIC && Identity(h.uuid(),h.uuid(),h.uuid())==id) { "Wrong mixed intent identity or format" }
            val initial=h.state()
            require(h.int==crc(header,HEADER_BYTES-4)) { "Mixed intent header checksum" }
            var at=HEADER_BYTES.toLong()
            var latest:Intent?=null
            val record=ByteArray(RECORD_BYTES)
            while(size-at>=RECORD_BYTES) {
                file.readFully(record)
                val b=ByteBuffer.wrap(record)
                require(b.int==RECORD) { "Invalid mixed intent record" }
                val target=Target.entries.getOrNull(b.int) ?: error("Invalid mixed intent target")
                val plan=Intent(b.state(),target,b.uuid())
                require(b.int==crc(record,RECORD_BYTES-8) && b.int==DONE) { "Corrupt mixed intent record" }
                plan.after()
                if(latest==null) require(plan.before==initial) { "Wrong initial mixed receipt" }
                else latest.resolve(plan.before)
                latest=plan;at+=RECORD_BYTES
            }
            // A short suffix is possible only before the selected store is
            // called. Never truncate it before validating the actual pair.
            return Scan(initial,latest,at,size)
        }
        private fun validatePath(path:File) {
            require(path.isFile && !Files.isSymbolicLink(path.toPath())) { "Mixed intent file missing or unsafe" }
        }
        /** Read-only format/chain check before opening the two writable stores. */
        fun preflight(path:File,id:Identity,diskBudget:Long=DEFAULT_BUDGET) {
            validatePath(path);RandomAccessFile(path,"r").use { scan(it,id,diskBudget) }
        }
        fun create(path:File,id:Identity,initial:State,diskBudget:Long=DEFAULT_BUDGET):MixedActionIntentLog {
            require(diskBudget>=HEADER_BYTES+RECORD_BYTES.toLong())
            require(path.absoluteFile.parentFile?.isDirectory==true && !Files.isSymbolicLink(path.toPath()))
            require(path.createNewFile()) { "Mixed intent already exists" }
            RandomAccessFile(path,"rw").use { f -> f.write(encodeHeader(id,initial));f.fd.sync() }
            return open(path,id,initial,diskBudget)
        }
        fun open(path:File,id:Identity,actual:State,diskBudget:Long=DEFAULT_BUDGET):MixedActionIntentLog {
            require(diskBudget>=HEADER_BYTES+RECORD_BYTES.toLong())
            preflight(path,id,diskBudget)
            val f=RandomAccessFile(path,"rw")
            var lock:FileLock?=null
            try {
                lock=f.channel.tryLock() ?: error("Mixed action log already open")
                val scan=scan(f,id,diskBudget)
                if(scan.latest==null) require(actual==scan.initial) { "Mixed store changed without intent" }
                else scan.latest.resolve(actual)
                if(scan.validEnd!=scan.fileLength) { f.setLength(scan.validEnd);f.fd.sync() }
                return MixedActionIntentLog(f,lock,id,scan.latest,actual,diskBudget)
            } catch(t:Throwable) {
                try { lock?.release() } finally { f.close() }
                throw t
            }
        }
    }
}
