package com.pashkite.artium.core.drawing.vector

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.drawing.layer.MixedOrdering
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlin.math.floor
import kotlin.math.ceil

/**
 * Experimental disk-resident vector mutation/query engine. Not yet used by the
 * normal Studio, nor a substitute for its undo journal. Bounds are CENTERLINE
 * bounds, NOT brush footprints; rendering callers must expand their query using
 * a proven brush margin (or read the full layer). Unknown geometry always passes.
 * Use one worker and one store instance per private .avdb file.
 */
internal class DiskVectorStrokeStore private constructor(private val db: SQLiteDatabase, internal val lineartOnly: Boolean, historyEnabled: Boolean,
    internal val viewportIndexed:Boolean,internal val boundIdentity:UUID?,private val receiptEnabled:Boolean,private val orderedReceipts:Boolean,private val compactPayload:Boolean) : Closeable {
    /** Durable bound-only change receipt; runtime revision is still used by
     * render caches and must not be confused with a persisted operation ID. */
    internal data class CommitReceipt(val sequence:Long,val nonce:UUID)
    @Synchronized internal fun commitReceipt():CommitReceipt? {
        check(db.isOpen)
        return if(receiptEnabled) readReceiptRow(db) else null
    }

    internal data class OrderedEvent(val link:MixedOrdering.Link,val historyAction:Long,val kind:Int)
    internal data class OrderedState(val stamp:MixedOrdering.Stamp,val event:OrderedEvent?)
    // The same immutable values written in the SQL transaction, published
    // only after endTransaction succeeds. An uncertain failure still reads
    // the actual database; this is not a replacement for open-time proof.
    private var lastCommittedOrder:OrderedState?=null
    @Synchronized internal fun committedOrderedState():OrderedState {
        check(db.isOpen && orderedReceipts)
        return checkNotNull(lastCommittedOrder)
    }
    @Synchronized internal fun orderedState():OrderedState {
        check(db.isOpen && orderedReceipts)
        return readOrderedState(db)
    }
    /** Durable local history ID must match the global coordinator target. */
    @Synchronized internal fun orderedHistoryTarget(redo:Boolean):Long? {
        check(db.isOpen && orderedReceipts)
        return checkNotNull(history).next(redo)
    }
    private val history = if(historyEnabled) DiskVectorHistory(db) else null
    private fun encodeRecord(record:StrokeRecord):VectorRecordCodec.Packed=
        (if(compactPayload) CompactVectorRecordCodec.tryEncode(record) else null) ?: VectorRecordCodec.encode(record)
    private fun decodeRecord(bytes:ByteArray,raw:Int,decoder:CompactVectorRecordCodec.Decoder?=null):StrokeRecord=
        if(compactPayload) decoder?.decode(bytes,raw) ?: CompactVectorRecordCodec.decode(bytes,raw) else VectorRecordCodec.decode(bytes,raw)
    private fun pageDecoder(reuse:Boolean,cacheStyles:Boolean)=if(compactPayload && reuse) CompactVectorRecordCodec.Decoder(cacheStyles) else null
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        init { require(left <= right && top <= bottom) }
    }
    class PageToken internal constructor(val session: String, val revision: Long, val layer: String,
                                               val box: Box?, val after: Long)
    data class Page(val records: List<StrokeRecord>, val next: PageToken?)
    private val session = UUID.randomUUID().toString()
    private var revision = 0L
    internal val supportsHistoryState get()=history!=null
    // Process-local identities of exact history states, never reused on a fork.
    // Revisions still monotonically increase for paging and dirty journal checks.
    private data class StateEdge(val before:Long,val after:Long)
    private val stateEdges=LinkedHashMap<Long,StateEdge>()
    private var renderState=0L
    @Synchronized internal fun currentRenderState():Long { check(db.isOpen);return renderState }

    private fun advanceRenderState(action:Long?,replaying:Boolean?) {
        val old=renderState
        if(action==null) { stateEdges.clear();renderState=revision;return }
        if(replaying==null) {
            // Durable action numbers may be reused after undo + branch.
            stateEdges.keys.removeAll { it>=action }
            stateEdges[action]=StateEdge(old,revision)
            renderState=revision
        } else {
            val edge=stateEdges[action]
            val expected=edge?.let { if(replaying) it.before else it.after }
            if(expected==old) {
                renderState=if(replaying) checkNotNull(edge).after else checkNotNull(edge).before
            } else {
                // Unknown or disconnected history: introduce a never-used state ID.
                // Don't infer identity from the durable cursor or count.
                if(edge!=null) stateEdges.clear()
                renderState=revision
                stateEdges[action]=if(replaying) StateEdge(old,revision) else StateEdge(revision,old)
            }
        }
        while(stateEdges.size>DiskVectorHistory.MAX_ACTIONS) stateEdges.remove(stateEdges.keys.first())
    }

    /**
     * Local to one synchronized viewport request. Stable seq + store session
     * + revision identifies a payload; never retained across edits/renders.
     * Raw JSON length is conservative accounting input, not a JVM heap byte
     * measurement. Both the retained input length and entry count are bounded.
     */
    internal class DecodeMemo internal constructor(
        val session: String, val revision: Long, private val budget: Int,
    ) {
        private data class Entry(val raw: Int, val record: StrokeRecord)
        private val cache=HashMap<Long,Entry>()
        var retainedBytes=0
            private set
        var decoded=0
            private set
        var reused=0
            private set
        val size get()=cache.size

        internal fun resolve(seq:Long,raw:Int,load:()->StrokeRecord):StrokeRecord {
            cache[seq]?.let {
                check(it.raw==raw) { "Vector record changed within a read revision" }
                reused++
                return it.record
            }
            val record=load()
            decoded++
            if(cache.size<1024 && raw<=budget-retainedBytes) {
                cache[seq]=Entry(raw,record)
                retainedBytes+=raw
            }
            return record
        }
    }

    @Synchronized internal fun newDecodeMemo(bytes:Int=4*1024*1024):DecodeMemo {
        require(bytes in 0..8*1024*1024)
        return DecodeMemo(session,revision,bytes)
    }

    /** Conservative painted bounds, including old and new footprints for replacement. */
    internal data class DirtyRegion(val layer: String, val box: Box?)
    private data class Edit(val revision: Long, val regions: List<DirtyRegion>, val appendAfter: Long?)
    // Ephemeral, bounded journal. A lagging reader falls back to invalidating everything.
    // This is neither a persistent undo journal nor a change to the on-disk schema.
    private val edits = ArrayDeque<Edit>()
    private var oldestCoveredRevision = 0L

    companion object {
        private const val VERSION = 1
        // Optional covering index on new private lineart stores. Existing stores are
        // never silently rebuilt or migrated; old readers ignore the extra index.
        private const val VIEWPORT_INDEX_SQL="CREATE INDEX cells_viewport ON cells(level,x,y,layer,seq)"
        private const val VIEWPORT_ROW_CAP=16_384
        private const val LINEART_APP_ID = 0x41564c31
        private const val COMPACT_LINEART_APP_ID = 0x41564c32
        private const val HISTORY_APP_ID = 0x41564831
        private const val BOUND_HISTORY_APP_ID = 0x41564832 // AVH2, old bound without receipt
        private const val BOUND_RECEIPT_APP_ID = 0x41564833 // AVH3, reject downgrade writers
        private const val BOUND_ORDERED_APP_ID = 0x41564834 // AVH4, atomic ordered link
        private const val COMPACT_BOUND_ORDERED_APP_ID = 0x41564835 // AVH5, compact ordered vector payload
        private const val MIN_LEVEL = 8
        private const val MAX_LEVEL = 18
        private const val UNKNOWN = -1
        private const val MAX_BATCH = 512
        private const val MAX_DIRTY_EDITS = 32
        private const val PAGE_LIMIT = 128
        private const val PAGE_BYTES = 8 * 1024 * 1024
        private const val MAX_QUERY_CELLS = 128
        private const val MAX_COORD = 131_072
        // Bounds remain integer and outward-rounded.
        fun create(path: File, diskBudget: Long = 8L shl 30, lineartOnly: Boolean = false, historyEnabled: Boolean = false, viewportIndex:Boolean=lineartOnly, boundIdentity:UUID?=null,orderedReceipts:Boolean=false,compactPayload:Boolean=false): DiskVectorStrokeStore {
            require(!compactPayload || lineartOnly && ((!historyEnabled && boundIdentity==null && !orderedReceipts) ||
                (historyEnabled && boundIdentity!=null && orderedReceipts)))
            require(boundIdentity==null || lineartOnly && historyEnabled)
            require(!orderedReceipts || boundIdentity!=null)
            require(!viewportIndex || lineartOnly)
            require(!historyEnabled || lineartOnly) { "History mode requires a lineart store" }
            require(path.extension == "avdb" && diskBudget >= 1024*1024)
            if(boundIdentity!=null) require(!java.nio.file.Files.isSymbolicLink(path.toPath()))
            require(path.createNewFile()) { "Cannot replace an existing vector document" }
            val db = SQLiteDatabase.openDatabase(path.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                configure(db,diskBudget)
                db.beginTransaction()
                try {
                    db.execSQL("CREATE TABLE strokes(seq INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,layer TEXT NOT NULL,l INTEGER,t INTEGER,r INTEGER,b INTEGER,raw INTEGER NOT NULL,payload BLOB NOT NULL)")
                    db.execSQL("CREATE INDEX stroke_layer_seq ON strokes(layer,seq)")
                    db.execSQL("CREATE TABLE cells(layer TEXT NOT NULL,level INTEGER NOT NULL,x INTEGER NOT NULL,y INTEGER NOT NULL,seq INTEGER NOT NULL REFERENCES strokes(seq) ON DELETE CASCADE,PRIMARY KEY(layer,level,x,y,seq)) WITHOUT ROWID")
                    db.execSQL("CREATE INDEX cells_seq ON cells(seq)")
                    if(viewportIndex) db.execSQL(VIEWPORT_INDEX_SQL)
                    db.version=VERSION
                    if (lineartOnly) {
                        db.execSQL("PRAGMA application_id=${if(compactPayload && orderedReceipts) COMPACT_BOUND_ORDERED_APP_ID else if(compactPayload) COMPACT_LINEART_APP_ID else if(orderedReceipts) BOUND_ORDERED_APP_ID else if(boundIdentity!=null) BOUND_RECEIPT_APP_ID else if(historyEnabled) HISTORY_APP_ID else LINEART_APP_ID}")
                        db.execSQL("CREATE TABLE lineart_reach(layer TEXT PRIMARY KEY,margin INTEGER NOT NULL) WITHOUT ROWID")
                    }
                    if(historyEnabled) DiskVectorHistory.createSchema(db)
                    if(boundIdentity!=null) {
                        db.execSQL("CREATE TABLE mixed_identity(singleton INTEGER PRIMARY KEY CHECK(singleton=1),uuid TEXT NOT NULL)")
                        db.execSQL("INSERT INTO mixed_identity(singleton,uuid) VALUES(1,?)",arrayOf(boundIdentity.toString()))
                        db.execSQL("CREATE TABLE mixed_commit_receipt(singleton INTEGER PRIMARY KEY CHECK(singleton=1),sequence INTEGER NOT NULL CHECK(sequence>=0),nonce TEXT NOT NULL)")
                        db.execSQL("INSERT INTO mixed_commit_receipt VALUES(1,0,?)",arrayOf(UUID.randomUUID().toString()))
                        if(orderedReceipts) db.execSQL("CREATE TABLE mixed_ordered_link(singleton INTEGER PRIMARY KEY CHECK(singleton=1),ordinal INTEGER NOT NULL CHECK(ordinal>0),other_sequence INTEGER NOT NULL CHECK(other_sequence>=1),other_nonce TEXT NOT NULL,history_action INTEGER NOT NULL CHECK(history_action>0),kind INTEGER NOT NULL CHECK(kind IN(0,1,2)))")
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
                return DiskVectorStrokeStore(db, lineartOnly, historyEnabled,viewportIndex,boundIdentity,boundIdentity!=null,orderedReceipts,compactPayload)
            } catch (t: Throwable) { db.close(); throw t }
        }

        private fun readBoundIdentity(db:SQLiteDatabase,ordered:Boolean=false,compactPayload:Boolean=false):UUID {
            require(!compactPayload || ordered)
            require(db.version==VERSION)
            val mode=db.rawQuery("PRAGMA application_id",null).use { require(it.moveToFirst());it.getInt(0) }
            require(if(ordered) mode==(if(compactPayload) COMPACT_BOUND_ORDERED_APP_ID else BOUND_ORDERED_APP_ID) else mode==BOUND_HISTORY_APP_ID || mode==BOUND_RECEIPT_APP_ID) { "Wrong bound vector mode" }
            require((readBoundReceipt(db)!=null)==(mode!=BOUND_HISTORY_APP_ID)) { "Bound receipt format mismatch" }
            require(tablePresent(db,"mixed_ordered_link")==ordered) { "Bound ordered format mismatch" }
            if(ordered) readOrderedState(db)
            return db.rawQuery("SELECT singleton,uuid FROM mixed_identity",null).use {
                require(it.moveToFirst() && it.getInt(0)==1)
                val raw=it.getString(1);val id=UUID.fromString(raw)
                require(id.toString()==raw && !it.moveToNext())
                id
            }
        }
        /** Old AVH2 files remain readable/editable, but have no durable
         * change receipt. Never create or migrate this table during open. */
        private fun tablePresent(db:SQLiteDatabase,name:String):Boolean =
            db.rawQuery("SELECT type,tbl_name FROM sqlite_master WHERE name=?",arrayOf(name)).use {
                if(!it.moveToFirst()) false else {
                    require(it.getString(0)=="table" && it.getString(1)==name && !it.moveToNext())
                    true
                }
            }
        private fun readBoundReceipt(db:SQLiteDatabase):CommitReceipt? =
            if(tablePresent(db,"mixed_commit_receipt")) readReceiptRow(db) else null

        private fun readOrderedEvent(db:SQLiteDatabase):OrderedEvent? =
            db.rawQuery("SELECT singleton,ordinal,other_sequence,other_nonce,history_action,kind,typeof(ordinal),typeof(other_sequence),typeof(history_action),typeof(kind) FROM mixed_ordered_link",null).use {
                if(!it.moveToFirst()) return@use null
                require(it.getLong(0)==1L && (6..9).all { i->it.getString(i)=="integer" })
                val ordinal=it.getLong(1);val sequence=it.getLong(2);val raw=it.getString(3)
                val nonce=UUID.fromString(raw);val action=it.getLong(4);val kind=it.getLong(5)
                require(nonce.toString()==raw && action>0 && kind in 0L..2L && !it.moveToNext())
                OrderedEvent(MixedOrdering.Link(ordinal,MixedOrdering.Receipt(sequence,nonce)),action,kind.toInt())
            }
        private fun readOrderedState(db:SQLiteDatabase):OrderedState {
            val local=readReceiptRow(db);val event=readOrderedEvent(db)
            val stamp=MixedOrdering.Stamp(MixedOrdering.Receipt(local.sequence,local.nonce),event?.link)
            MixedOrdering.localValid(MixedOrdering.Store.VECTOR,stamp)
            if(event!=null) require(db.rawQuery("SELECT id FROM vector_history_actions WHERE id=?",arrayOf(event.historyAction.toString())).use {
                it.moveToFirst() && it.getLong(0)==event.historyAction && !it.moveToNext()
            }) { "Ordered link history action absent" }
            return OrderedState(stamp,event)
        }
        private fun readReceiptRow(db:SQLiteDatabase):CommitReceipt =
            db.rawQuery("SELECT singleton,sequence,nonce,typeof(sequence) FROM mixed_commit_receipt",null).use {
                require(it.moveToFirst() && it.getInt(0)==1 && it.getString(3)=="integer")
                val seq=it.getLong(1);val raw=it.getString(2);val nonce=UUID.fromString(raw)
                require(seq>=0 && nonce.toString()==raw && !it.moveToNext())
                CommitReceipt(seq,nonce)
            }

        internal fun inspectBoundIdentity(path:File,requireReceipt:Boolean=false,orderedReceipts:Boolean=false,compactPayload:Boolean=false):UUID {
            require(path.extension=="avdb" && path.isFile && !java.nio.file.Files.isSymbolicLink(path.toPath()))
            return SQLiteDatabase.openDatabase(path.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use { db ->
                val identity=readBoundIdentity(db,orderedReceipts,compactPayload)
                require(!requireReceipt || readBoundReceipt(db)!=null) { "Bound vector receipt required" }
                identity
            }
        }
        internal fun inspectOrderedState(path:File,expectedIdentity:UUID,compactPayload:Boolean=false):OrderedState {
            require(path.extension=="avdb" && path.isFile && !java.nio.file.Files.isSymbolicLink(path.toPath()))
            return SQLiteDatabase.openDatabase(path.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use { db ->
                require(readBoundIdentity(db,ordered=true,compactPayload=compactPayload)==expectedIdentity) { "Wrong ordered vector identity" }
                readOrderedState(db)
            }
        }

        fun open(path: File, diskBudget: Long = 8L shl 30, lineartOnly: Boolean = false, historyEnabled: Boolean = false,
                 boundIdentity:UUID?=null,orderedReceipts:Boolean=false,compactPayload:Boolean=false): DiskVectorStrokeStore {
            require(!compactPayload || lineartOnly && ((!historyEnabled && boundIdentity==null && !orderedReceipts) ||
                (historyEnabled && boundIdentity!=null && orderedReceipts)))
            require(!orderedReceipts || boundIdentity!=null)
            require(!historyEnabled || lineartOnly) { "History mode requires a lineart store" }
            require(path.extension == "avdb" && path.isFile && path.length() <= diskBudget)
            if(boundIdentity!=null) require(lineartOnly && historyEnabled && !java.nio.file.Files.isSymbolicLink(path.toPath()))
            val expectedMode=when { compactPayload && orderedReceipts -> COMPACT_BOUND_ORDERED_APP_ID; compactPayload -> COMPACT_LINEART_APP_ID; orderedReceipts -> BOUND_ORDERED_APP_ID; boundIdentity!=null -> BOUND_HISTORY_APP_ID; historyEnabled -> HISTORY_APP_ID; lineartOnly -> LINEART_APP_ID; else -> 0 }
            fun verifyMode(candidate:SQLiteDatabase) {
                require(candidate.version==VERSION) { "Unknown vector database version" }
                val mode=candidate.rawQuery("PRAGMA application_id",null).use { check(it.moveToFirst());it.getInt(0) }
                require(if(boundIdentity!=null && !orderedReceipts) mode==BOUND_HISTORY_APP_ID || mode==BOUND_RECEIPT_APP_ID else mode==expectedMode) { "Wrong vector store mode" }
                if(boundIdentity!=null) {
                    require(readBoundIdentity(candidate,orderedReceipts,compactPayload)==boundIdentity) { "Wrong bound vector identity" }
                }
            }
            // Opening the wrong mode read-write can itself change SQLite WAL
            // header bytes before we inspect application_id. Preflight all
            // private store formats read-only, then recheck the opened handle.
            SQLiteDatabase.openDatabase(path.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use(::verifyMode)
            val db = SQLiteDatabase.openDatabase(path.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                verifyMode(db)
                configure(db,diskBudget)
                // Recognize only our exact optional schema, never build on open.
                val indexed=lineartOnly && db.rawQuery(
                    "SELECT sql FROM sqlite_master WHERE type='index' AND name='cells_viewport' AND tbl_name='cells'",null
                ).use { it.moveToFirst() && it.getString(0)==VIEWPORT_INDEX_SQL }
                return DiskVectorStrokeStore(db,lineartOnly,historyEnabled,indexed,boundIdentity,
                    boundIdentity!=null && readBoundReceipt(db)!=null,orderedReceipts,compactPayload)
            } catch (t: Throwable) { db.close(); throw t }
        }

        private fun configure(db: SQLiteDatabase,budget: Long) {
            db.setForeignKeyConstraintsEnabled(true)
            // SQLite rounds the cap to pages; WAL sidecars are outside this main-file quota.
            db.setMaximumSize(budget)
            db.enableWriteAheadLogging()
            db.execSQL("PRAGMA synchronous=FULL")
            db.rawQuery("PRAGMA journal_size_limit=8388608", null).use { it.moveToFirst() }
        }

        private fun bounds(record: StrokeRecord): Box? {
            val b = StrokeBounds.of(record.renderedPoints) ?: return null
            return Box(floor(b.left).toInt(),floor(b.top).toInt(),ceil(b.right).toInt(),ceil(b.bottom).toInt())
        }

        private fun grid(b: Box): Int {
            for (level in MIN_LEVEL..MAX_LEVEL) {
                val size = 1 shl level
                if (Math.floorDiv(b.right,size)-Math.floorDiv(b.left,size)<=1 &&
                    Math.floorDiv(b.bottom,size)-Math.floorDiv(b.top,size)<=1) return level
            }
            return UNKNOWN
        }
    }

    private fun values(record: StrokeRecord, payload: VectorRecordCodec.Packed, box: Box?): ContentValues =
        ContentValues().apply {
            put("id",record.strokeId); put("layer",record.layerId); put("raw",payload.rawBytes); put("payload",payload.bytes)
            if (box == null) { putNull("l"); putNull("t"); putNull("r"); putNull("b") }
            else { put("l",box.left); put("t",box.top); put("r",box.right); put("b",box.bottom) }
        }

    private inline fun visitCells(box:Box?,emit:(Int,Int,Int)->Unit) {
        val level=box?.let(::grid) ?: UNKNOWN
        if(level==UNKNOWN) emit(level,0,0)
        else {
            val b=checkNotNull(box);val size=1 shl level
            for(x in Math.floorDiv(b.left,size)..Math.floorDiv(b.right,size))
                for(y in Math.floorDiv(b.top,size)..Math.floorDiv(b.bottom,size)) emit(level,x,y)
        }
    }

    private fun index(seq:Long,layer:String,box:Box?)=visitCells(box) { level,x,y ->
        db.insertOrThrow("cells",null,ContentValues().apply {
            put("layer",layer);put("level",level);put("x",x);put("y",y);put("seq",seq)
        })
    }

    /** The same INSERT statements and transaction, compiled once per append batch.
     * Every parameter is rewritten for each row; no statement or payload survives
     * the transaction. Constraint failures still propagate and roll back the batch. */
    private inner class AppendWriter:Closeable {
        private val stroke=db.compileStatement(
            "INSERT INTO strokes(id,layer,l,t,r,b,raw,payload) VALUES (?,?,?,?,?,?,?,?)")
        private val cell=try { db.compileStatement(
            "INSERT INTO cells(layer,level,x,y,seq) VALUES (?,?,?,?,?)") }
            catch(t:Throwable) { stroke.close();throw t }
        fun insert(record:StrokeRecord,payload:VectorRecordCodec.Packed,box:Box?):Long {
            stroke.bindString(1,record.strokeId);stroke.bindString(2,record.layerId)
            if(box==null) for(i in 3..6) stroke.bindNull(i)
            else {
                stroke.bindLong(3,box.left.toLong());stroke.bindLong(4,box.top.toLong())
                stroke.bindLong(5,box.right.toLong());stroke.bindLong(6,box.bottom.toLong())
            }
            stroke.bindLong(7,payload.rawBytes.toLong());stroke.bindBlob(8,payload.bytes)
            val seq=stroke.executeInsert()
            check(seq>0)
            return seq
        }
        fun index(seq:Long,layer:String,box:Box?) {
            cell.bindString(1,layer);cell.bindLong(5,seq)
            visitCells(box) { level,x,y ->
                cell.bindLong(2,level.toLong());cell.bindLong(3,x.toLong());cell.bindLong(4,y.toLong())
                cell.execute()
            }
        }
        override fun close() { try { cell.close() } finally { stroke.close() } }
    }

    private inline fun change(dirty: List<DirtyRegion>? = null, appendAfter: () -> Long? = { null },
                              historyAction: () -> Long? = { null }, replaying:Boolean?=null,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null, block: () -> Unit) {
        require(operationId==null || receiptEnabled) { "Durable operation receipts not enabled" }
        require((counterpart!=null)==orderedReceipts) { "Ordered mutation counterpart required only in AVH4" }
        var committedOrder:OrderedState?=null
        db.beginTransaction()
        try {
            val before=if(receiptEnabled) readReceiptRow(db) else null
            val nonce=if(before!=null) operationId ?: UUID.randomUUID() else null
            if(before!=null) require(before.sequence<Long.MAX_VALUE && nonce!=before.nonce)
            val ordered=if(orderedReceipts) {
                val local=checkNotNull(before)
                MixedOrdering.next(MixedOrdering.Store.VECTOR,MixedOrdering.Stamp(
                    MixedOrdering.Receipt(local.sequence,local.nonce),readOrderedEvent(db)?.link),checkNotNull(counterpart))
            } else null
            block()
            if(before!=null) {
                check(db.update("mixed_commit_receipt",ContentValues().apply {
                    put("sequence",before.sequence+1);put("nonce",checkNotNull(nonce).toString())
                },"singleton=1 AND sequence=? AND nonce=?",arrayOf(before.sequence.toString(),before.nonce.toString()))==1)
            }
            if(ordered!=null) {
                val action=checkNotNull(historyAction())
                require(action>0)
                val kind=when(replaying) { null->0;false->1;true->2 }
                db.execSQL("INSERT OR REPLACE INTO mixed_ordered_link VALUES(1,?,?,?,?,?)",
                    arrayOf<Any>(ordered.ordinal,ordered.other.sequence,ordered.other.nonce.toString(),action,kind))
                val event=OrderedEvent(ordered,action,kind)
                committedOrder=OrderedState(MixedOrdering.Stamp(MixedOrdering.Receipt(checkNotNull(before).sequence+1,
                    checkNotNull(nonce)),ordered),event)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if(committedOrder!=null) lastCommittedOrder=committedOrder
        revision++
        advanceRenderState(historyAction(),replaying)
        if (dirty == null) {
            edits.clear()
            oldestCoveredRevision = revision
        } else {
            edits.addLast(Edit(revision, dirty.toList(), appendAfter()))
            while (edits.size > MAX_DIRTY_EDITS) oldestCoveredRevision = edits.removeFirst().revision
        }
    }

    /** Null means full invalidation is required. Only successful commits are observable. */
    @Synchronized internal fun dirtySince(previous: Long): List<DirtyRegion>? {
        if (previous == revision) return emptyList()
        if (previous < oldestCoveredRevision || previous > revision) return null
        return edits.asSequence().filter { it.revision > previous }.flatMap { it.regions.asSequence() }.toList()
    }

    /** Only uninterrupted committed AUTOINCREMENT appends can replay on old pixels.
     * Return a revision-bound first page cursor; replace/remove/history and expiry
     * fail closed. The store monitor is held across the full render.
     */
    @Synchronized internal fun appendCursorSince(previous: Long, layer: String, box: Box?): PageToken? {
        if(previous < oldestCoveredRevision || previous >= revision) return null
        val suffix=edits.filter { it.revision > previous }
        if(suffix.isEmpty() || suffix.any { it.appendAfter==null }) return null
        return PageToken(session,revision,layer,box,checkNotNull(suffix.first().appendAfter))
    }

    private fun inflated(box: Box?, margin: Int): Box? = box?.let {
        Box((it.left.toLong()-margin).coerceAtLeast(Int.MIN_VALUE.toLong()).toInt(),
            (it.top.toLong()-margin).coerceAtLeast(Int.MIN_VALUE.toLong()).toInt(),
            (it.right.toLong()+margin).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            (it.bottom.toLong()+margin).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    /** Use the old layer's conservative maximum reach, including its former brush settings. */
    private fun oldDirty(id: String): DirtyRegion {
        val old = db.rawQuery("SELECT layer,l,t,r,b FROM strokes WHERE id=?", arrayOf(id)).use {
            require(it.moveToFirst()) { "Unknown stroke" }
            it.getString(0) to if (it.isNull(1)) null else Box(it.getInt(1),it.getInt(2),it.getInt(3),it.getInt(4))
        }
        return DirtyRegion(old.first, inflated(old.second, lineartMargin(old.first)))
    }

    @Synchronized fun append(records: List<StrokeRecord>,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null,
                             preparedWrites:Boolean=compactPayload,reuseCompactEncoder:Boolean=compactPayload) {
        require(records.size in 1..MAX_BATCH)
        var bytes=0
        val layerMargins=HashMap<String,Int>()
        val dirty=if(lineartOnly) ArrayList<DirtyRegion>(records.size) else null
        var firstSeq:Long?=null
        var committedAction:Long?=null
        change(dirty, appendAfter={ firstSeq?.minus(1) }, historyAction={ committedAction },operationId=operationId,counterpart=counterpart) {
            val action=history?.begin().also { committedAction=it }
            val writer=if(preparedWrites) AppendWriter() else null
            try {
                val encoder=if(compactPayload && reuseCompactEncoder) CompactVectorRecordCodec.Encoder() else null
                try {
                for (record in records) {
                    require(record.isVector && record.layerId.isNotBlank() && record.strokeId.isNotBlank())
                    val margin=if (lineartOnly) VectorViewportAdmission.requireSupported(record) else null
                    if (margin!=null) layerMargins[record.layerId]=maxOf(layerMargins[record.layerId] ?: 0,margin)
                    val p=if(encoder!=null) encoder.tryEncode(record) ?: VectorRecordCodec.encode(record) else encodeRecord(record)
                    bytes+=p.rawBytes
                    require(bytes<=PAGE_BYTES) { "Batch exceeds decoded byte budget" }
                    val box=bounds(record)
                    if (margin!=null) dirty?.add(DirtyRegion(record.layerId,inflated(box,margin)))
                    val seq=writer?.insert(record,p,box) ?: db.insertOrThrow("strokes",null,values(record,p,box))
                    if(firstSeq==null) firstSeq=seq
                    if(writer!=null) writer.index(seq,record.layerId,box) else index(seq,record.layerId,box)
                    if(action!=null) history?.record(action,seq,null,p)
                }
                } finally { encoder?.close() }
            } finally { writer?.close() }
            layerMargins.forEach(::raiseLineartMargin)
            if(action!=null) history?.finish(action)
        }
    }

    private fun raiseLineartMargin(layer:String,margin:Int) {
        db.execSQL("INSERT OR IGNORE INTO lineart_reach(layer,margin) VALUES(?,?)",arrayOf<Any>(layer,margin))
        db.execSQL("UPDATE lineart_reach SET margin=? WHERE layer=? AND margin<?",arrayOf<Any>(margin,layer,margin))
    }

    @Synchronized internal fun lineartMargin(layer:String):Int {
        require(lineartOnly)
        return db.rawQuery("SELECT margin FROM lineart_reach WHERE layer=?",arrayOf(layer)).use {
            if(it.moveToFirst()) it.getInt(0).also { m->require(m in 1..VectorViewportAdmission.MARGIN) }
            else 1 // empty layer
        }
    }

    @Synchronized fun replace(record: StrokeRecord,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        require(record.isVector && record.layerId.isNotBlank() && record.strokeId.isNotBlank())
        val margin=if(lineartOnly) VectorViewportAdmission.requireSupported(record) else null
        val p=encodeRecord(record); val box=bounds(record)
        val dirty=if(lineartOnly) ArrayList<DirtyRegion>(2) else null
        var committedAction:Long?=null
        change(dirty, historyAction={ committedAction },operationId=operationId,counterpart=counterpart) {
            val previous=history?.snapshot(record.strokeId)
            val action=history?.begin().also { committedAction=it }
            if (margin!=null) {
                dirty?.add(oldDirty(record.strokeId))
                dirty?.add(DirtyRegion(record.layerId,inflated(box,margin)))
            }
            val seq=db.rawQuery("SELECT seq FROM strokes WHERE id=?",arrayOf(record.strokeId)).use {
                require(it.moveToFirst()) { "Unknown stroke" }; it.getLong(0)
            }
            db.delete("cells","seq=?",arrayOf(seq.toString()))
            check(db.update("strokes",values(record,p,box),"seq=?",arrayOf(seq.toString()))==1)
            index(seq,record.layerId,box)
            if(margin!=null) raiseLineartMargin(record.layerId,margin)
            if(action!=null) {
                check(previous?.seq==seq)
                history?.record(action,seq,checkNotNull(previous).packed,p)
                history?.finish(action)
            }
        }
    }

    @Synchronized fun remove(id: String,operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null) {
        val dirty=if(lineartOnly) ArrayList<DirtyRegion>(1) else null
        var committedAction:Long?=null
        change(dirty, historyAction={ committedAction },operationId=operationId,counterpart=counterpart) {
            val previous=history?.snapshot(id)
            val action=history?.begin().also { committedAction=it }
            if (dirty!=null) dirty.add(oldDirty(id))
            require(db.delete("strokes","id=?",arrayOf(id))==1) { "Unknown stroke" }
            if(action!=null) {
                val old=checkNotNull(previous)
                history?.record(action,old.seq,old.packed,null)
                history?.finish(action)
            }
        }
    }

    @Synchronized fun undo(operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null,expectedHistoryAction:Long?=null): Boolean =
        replay(false,operationId,counterpart,expectedHistoryAction)
    @Synchronized fun redo(operationId:UUID?=null,counterpart:MixedOrdering.Receipt?=null,expectedHistoryAction:Long?=null): Boolean =
        replay(true,operationId,counterpart,expectedHistoryAction)

    private fun replay(redo:Boolean,operationId:UUID?,counterpart:MixedOrdering.Receipt?,expectedHistoryAction:Long?):Boolean {
        require(operationId==null || receiptEnabled)
        require((counterpart!=null)==orderedReceipts && (expectedHistoryAction!=null)==orderedReceipts)
        val log=checkNotNull(history) { "Undo history was not enabled for this document" }
        val action=log.next(redo)
        if(orderedReceipts) require(action==expectedHistoryAction) { "Ordered vector history target mismatch" }
        if(action==null) return false
        val dirty=ArrayList<DirtyRegion>()
        change(dirty, historyAction={ action }, replaying=redo,operationId=operationId,counterpart=counterpart) {
            log.replay(action,redo) { step ->
                val expected=if(redo) step.before else step.after
                val target=if(redo) step.after else step.before
                log.requireUnchanged(step.seq,expected)
                if(expected!=null) {
                    val record=decodeRecord(expected.bytes,expected.rawBytes)
                    dirty.add(oldDirty(record.strokeId))
                    check(db.delete("strokes","seq=?",arrayOf(step.seq.toString()))==1)
                }
                if(target!=null) {
                    val record=decodeRecord(target.bytes,target.rawBytes)
                    val margin=VectorViewportAdmission.requireSupported(record)
                    val box=bounds(record)
                    val values=values(record,target,box).apply { put("seq",step.seq) }
                    check(db.insertOrThrow("strokes",null,values)==step.seq)
                    index(step.seq,record.layerId,box)
                    raiseLineartMargin(record.layerId,margin)
                    dirty.add(DirtyRegion(record.layerId,inflated(box,margin)))
                }
            }
        }
        return true
    }

    private fun requested(box: Box): List<Triple<Int,Int,Int>>? {
        if (box.left < -MAX_COORD || box.right > MAX_COORD || box.top < -MAX_COORD || box.bottom > MAX_COORD) return null
        val result=mutableListOf(Triple(UNKNOWN,0,0))
        for (level in MIN_LEVEL..MAX_LEVEL) {
            val size=1 shl level
            val left=Math.floorDiv(box.left,size); val right=Math.floorDiv(box.right,size)
            val top=Math.floorDiv(box.top,size); val bottom=Math.floorDiv(box.bottom,size)
            if ((right-left+1L)*(bottom-top+1L)>MAX_QUERY_CELLS-result.size) return null
            for (x in left..right) for(y in top..bottom) result+=Triple(level,x,y)
        }
        return result
    }

    private data class ReadQuery(val sql:String,val args:Array<String>)
    private fun candidateQuery(layer:String,box:Box?,after:Long,withPayload:Boolean):ReadQuery {
        val columns=if(withPayload) "s.seq,s.raw,s.payload" else "s.seq,s.raw"
        val cells=box?.let(::requested)
        val args=mutableListOf<String>()
        val prefix=if(cells!=null) {
            // Android rawQuery binds selectionArgs as TEXT. CTE VALUES have no
            // column affinity: make integer grid keys explicit before joining.
            val placeholders=cells.joinToString(",") { "(CAST(? AS INTEGER),CAST(? AS INTEGER),CAST(? AS INTEGER))" }
            cells.forEach { (level,x,y)->args+=listOf(level.toString(),x.toString(),y.toString()) }
            args+=layer; args+=after.toString()
            "WITH requested(level,x,y) AS (VALUES $placeholders),candidate AS (SELECT DISTINCT c.seq FROM requested q CROSS JOIN cells c WHERE c.layer=? AND c.level=q.level AND c.x=q.x AND c.y=q.y AND c.seq>?) SELECT $columns FROM candidate c CROSS JOIN strokes s WHERE s.seq=c.seq"
        } else {
            args+=layer; args+=after.toString()
            "SELECT $columns FROM strokes s WHERE s.layer=? AND s.seq>?"
        }
        val filtered=if(box!=null) {
            args+=listOf(box.right.toString(), box.bottom.toString(),box.left.toString(),box.top.toString())
            " AND (s.l IS NULL OR (s.l<=? AND s.t<=? AND s.r>=? AND s.b>=?))"
        } else ""
        return ReadQuery(prefix+filtered+" ORDER BY s.seq",args.toTypedArray())
    }

    /** Metadata-only admission first: no payload inflate until the complete
     * contiguous union is proven to fit the existing raw budget and conservative
     * 256-entry threshold (densely populated unions use regular paging).
     * The two cursors run under the same store monitor/revision.
     */
    @Synchronized internal fun readColdUnion(layer:String,box:Box,budget:Int,reuseCompactDecoder:Boolean=true,cacheCompactStyles:Boolean=true,isCurrent:()->Boolean):List<StrokeRecord>? {
        require(layer.isNotBlank() && budget in 1..8*1024*1024)
        require(lineartOnly)
        var n=0
        var bytes=0L
        val meta=candidateQuery(layer,box,0,withPayload=false)
        db.rawQuery(meta.sql+" LIMIT 257",meta.args).use { c ->
            while(c.moveToNext()) {
                if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded cold union")
                val raw=c.getInt(1)
                require(raw in 1..VectorRecordCodec.MAX_RAW)
                bytes+=raw
                if(++n>256 || bytes>budget) return null
            }
        }
        val result=ArrayList<StrokeRecord>(n)
        if(n==0) return result
        val full=candidateQuery(layer,box,0,withPayload=true)
        pageDecoder(reuseCompactDecoder,cacheCompactStyles).use { decoder ->
            db.rawQuery(full.sql+" LIMIT 257",full.args).use { c ->
                var decodedBytes=0L
                while(c.moveToNext()) {
                    if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded cold union")
                    val raw=c.getInt(1)
                    require(raw in 1..VectorRecordCodec.MAX_RAW)
                    decodedBytes+=raw
                    check(result.size<n && decodedBytes<=budget)
                    result+=decodeRecord(c.getBlob(2),raw,decoder)
                }
                check(result.size==n && decodedBytes==bytes)
            }
        }
        return result
    }

    internal data class ColdLayer(val margin:Int,val records:List<StrokeRecord>)

    /** One complete spatial metadata scan across cold layers, then bounded
     * payload batches in sequence order. No partial result on overflow. */
    @Synchronized internal fun readMixedColdUnion(layers:Set<String>,box:Box,budget:Int,
                                                    reuseCompactDecoder:Boolean=true,cacheCompactStyles:Boolean=true,isCurrent:()->Boolean):Map<String,ColdLayer>? {
        require(lineartOnly && layers.size<=4096 && budget in 1..8*1024*1024)
        if(!viewportIndexed || layers.isEmpty()) return null
        val cells=requested(box) ?: return null
        val placeholders=cells.joinToString(",") { "(CAST(? AS INTEGER),CAST(? AS INTEGER),CAST(? AS INTEGER))" }
        val args=cells.flatMap { (level,x,y)->listOf(level.toString(),x.toString(),y.toString()) }
        val sql="""
            WITH requested(level,x,y) AS (VALUES $placeholders)
            SELECT s.seq,s.layer,s.raw,lr.margin,s.l,s.t,s.r,s.b
            FROM requested q CROSS JOIN cells c INDEXED BY cells_viewport CROSS JOIN strokes s
            LEFT JOIN lineart_reach lr ON lr.layer=s.layer
            WHERE c.level=q.level AND c.x=q.x AND c.y=q.y AND s.seq=c.seq
            LIMIT ${VIEWPORT_ROW_CAP+1}
        """.trimIndent()
        data class Meta(val layer:String,val raw:Int,val margin:Int)
        val found=HashMap<Long,Meta>()
        var bytes=0L;var rows=0
        fun current() { if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded mixed cold union") }
        current()
        db.rawQuery(sql,args.toTypedArray()).use { cursor ->
            while(cursor.moveToNext()) {
                current()
                if(++rows>VIEWPORT_ROW_CAP) return null
                val layer=cursor.getString(1)
                if(layer !in layers) continue
                if(!cursor.isNull(4) && (cursor.getInt(4)>box.right || cursor.getInt(5)>box.bottom ||
                    cursor.getInt(6)<box.left || cursor.getInt(7)<box.top)) continue
                val seq=cursor.getLong(0)
                if(seq in found) continue
                val raw=cursor.getInt(2)
                val margin=if(cursor.isNull(3)) return null else cursor.getInt(3)
                require(raw in 1..VectorRecordCodec.MAX_RAW && margin in 1..VectorViewportAdmission.MARGIN)
                bytes+=raw
                if(found.size>=2048 || bytes>budget) return null
                found[seq]=Meta(layer,raw,margin)
            }
        }
        val records=LinkedHashMap<String,MutableList<StrokeRecord>>()
        val margins=HashMap<String,Int>()
        var count=0
        pageDecoder(reuseCompactDecoder,cacheCompactStyles).use { decoder ->
            for(batch in found.keys.sorted().chunked(64)) {
                current()
                val marks=batch.joinToString(",") { "?" }
                db.rawQuery("SELECT seq,raw,payload FROM strokes WHERE seq IN ($marks) ORDER BY seq",batch.map { it.toString() }.toTypedArray()).use { cursor ->
                    while(cursor.moveToNext()) {
                        current()
                        val meta=checkNotNull(found[cursor.getLong(0)])
                        check(cursor.getInt(1)==meta.raw)
                        val stroke=decodeRecord(cursor.getBlob(2),meta.raw,decoder)
                        check(stroke.layerId==meta.layer)
                        check(margins.put(meta.layer,meta.margin).let { it==null || it==meta.margin })
                        records.getOrPut(meta.layer) { ArrayList() }.add(stroke)
                        count++
                    }
                }
            }
        }
        check(count==found.size)
        current()
        // Missing layers take the existing path; absence is never used as an
        // optimization proof unless a layer has a verified persisted margin.
        return records.mapValues { (layer,items)->ColdLayer(checkNotNull(margins[layer]),items) }
    }

    /** Request-local metadata plan: collect at most 16K ordered sequence IDs
     * and raw charges once, never payloads. A dense tile otherwise rebuilds
     * and sorts the spatial candidate CTE for every 128-record page.
     * A plan cannot cross a mutation, store session, layer, or query bounds. */
    internal class ColdPagePlan internal constructor(
        internal val session:String, internal val revision:Long, internal val layer:String, internal val box:Box,
        private val sequences:LongArray, private val charges:IntArray, internal val size:Int,
    ) {
        internal fun indexAfter(after:Long):Int {
            if(after==0L) return 0
            val i=java.util.Arrays.binarySearch(sequences,0,size,after)
            require(i>=0) { "Invalid vector plan token" }
            return i+1
        }
        internal fun seq(i:Int):Long=sequences[i]
        internal fun raw(i:Int):Int=charges[i]
    }

    @Synchronized internal fun planColdPages(layer:String,box:Box,isCurrent:()->Boolean={true},
                                               rowLimit:Int=VIEWPORT_ROW_CAP):ColdPagePlan? {
        require(lineartOnly && layer.isNotBlank() && rowLimit in 1..VIEWPORT_ROW_CAP)
        if(requested(box)==null) return null
        var sequences=LongArray(minOf(PAGE_LIMIT,rowLimit));var charges=IntArray(sequences.size)
        var count=0
        val query=candidateQuery(layer,box,0,withPayload=false)
        fun current() { if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded cold page plan") }
        current()
        db.rawQuery(query.sql+" LIMIT "+(rowLimit+1),query.args).use { cursor ->
            while(cursor.moveToNext()) {
                current()
                if(count==rowLimit) return null
                val seq=cursor.getLong(0);val raw=cursor.getInt(1)
                require(raw in 1..VectorRecordCodec.MAX_RAW && seq>0 && (count==0 || seq>sequences[count-1]))
                if(count==sequences.size) {
                    val capacity=minOf(rowLimit,sequences.size*2)
                    sequences=sequences.copyOf(capacity);charges=charges.copyOf(capacity)
                }
                sequences[count]=seq;charges[count]=raw;count++
            }
        }
        current()
        return ColdPagePlan(session,revision,layer,box,sequences,charges,count)
    }

    /** Fetch only the admitted next IDs, sorted exactly in document order.
     * Bound bytes before fetching blobs, check the stored raw charges and
     * returned sequence IDs, and keep the legacy paging fallback on overflow. */
    @Synchronized internal fun readPlanned(plan:ColdPagePlan,token:PageToken?=null,memo:DecodeMemo?=null,
                                           pageByteBudget:Int=PAGE_BYTES,reuseCompactDecoder:Boolean=true,cacheCompactStyles:Boolean=true):Page {
        require(pageByteBudget in VectorRecordCodec.MAX_RAW..PAGE_BYTES)
        require(plan.session==session && plan.revision==revision) { "Vector page plan is stale" }
        if(memo!=null) require(memo.session==session && memo.revision==revision) { "Vector decode memo is stale" }
        if(token!=null) require(token.session==session && token.revision==revision && token.layer==plan.layer && token.box==plan.box) {
            "Vector page token is stale"
        }
        val first=plan.indexAfter(token?.after ?: 0)
        var end=first;var bytes=0
        while(end<plan.size && end-first<PAGE_LIMIT) {
            val raw=plan.raw(end)
            if(bytes+raw>pageByteBudget) break
            bytes+=raw;end++
        }
        if(first==end) { check(first==plan.size);return Page(emptyList(),null) }
        val marks=(first until end).joinToString(",") { "?" }
        val args=(first until end).map { plan.seq(it).toString() }.toTypedArray()
        val result=ArrayList<StrokeRecord>(end-first)
        pageDecoder(reuseCompactDecoder,cacheCompactStyles).use { decoder ->
            db.rawQuery("SELECT seq,raw,payload FROM strokes WHERE seq IN ($marks) ORDER BY seq",args).use { cursor ->
                while(cursor.moveToNext()) {
                    val i=first+result.size
                    check(i<end && cursor.getLong(0)==plan.seq(i) && cursor.getInt(1)==plan.raw(i)) {
                        "Vector plan metadata no longer matches its rows"
                    }
                    val seq=plan.seq(i);val raw=plan.raw(i)
                    result+=if(memo==null) decodeRecord(cursor.getBlob(2),raw,decoder)
                        else memo.resolve(seq,raw) { decodeRecord(cursor.getBlob(2),raw,decoder) }
                }
            }
        }
        check(result.size==end-first)
        return Page(result,if(end<plan.size) PageToken(session,revision,plan.layer,plan.box,plan.seq(end-1)) else null)
    }

    /** Stable document order, byte-bounded pages. Cursor results are invalid after a mutation. */
    @Synchronized fun read(layer: String,box: Box?=null, token: PageToken?=null, memo: DecodeMemo?=null,
                           pageByteBudget:Int=PAGE_BYTES,reuseCompactDecoder:Boolean=true,cacheCompactStyles:Boolean=true): Page {
        require(pageByteBudget in VectorRecordCodec.MAX_RAW..PAGE_BYTES)
        require(layer.isNotBlank())
        if(memo!=null) require(memo.session==session && memo.revision==revision) { "Vector decode memo is stale" }
        if(token!=null) require(token.session==session && token.revision==revision && token.layer==layer && token.box==box) {
            "Vector page token is stale"
        }
        val after=token?.after ?: 0
        val query=candidateQuery(layer,box,after,withPayload=true)
        val records=ArrayList<StrokeRecord>(PAGE_LIMIT)
        var last=after
        var bytes=0
        var more=false
        pageDecoder(reuseCompactDecoder,cacheCompactStyles).use { decoder ->
            db.rawQuery(query.sql+" LIMIT "+(PAGE_LIMIT+1),query.args).use { cursor ->
                while(cursor.moveToNext()) {
                    val raw=cursor.getInt(1)
                    require(raw in 1..VectorRecordCodec.MAX_RAW)
                    if(records.size==PAGE_LIMIT || bytes+raw>pageByteBudget) { more=true; break }
                    val seq=cursor.getLong(0)
                    records+=if(memo==null) decodeRecord(cursor.getBlob(2),raw,decoder)
                        else memo.resolve(seq,raw) { decodeRecord(cursor.getBlob(2),raw,decoder) }
                    last=seq; bytes+=raw
                }
            }
        }
        return Page(records,if(more) PageToken(session,revision,layer,box,last) else null)
    }
    /**
     * Batched existence-only version of the indexed centerline read. The caller
     * supplies a conservative expanded box, not an uninflated brush footprint.
     * Null means the grid budget cannot prove coverage; callers must fall back.
     * No payload decoding or retained per-layer cache, bounded binds per query.
     */
    internal data class LayerAdmission(val candidates:Set<String>,val paintedBounds:Map<String,Box>)
    @Synchronized internal fun layersWithCandidates(
        layers:Set<String>,box:Box,useViewportIndex:Boolean=true,isCurrent:()->Boolean={true},
    ):Set<String>? = layerAdmission(layers,box,useViewportIndex,false,isCurrent)?.candidates

    @Synchronized internal fun layerAdmission(
        layers:Set<String>,box:Box,useViewportIndex:Boolean=true,withBounds:Boolean=false,isCurrent:()->Boolean={true},
    ):LayerAdmission? {
        require(lineartOnly && layers.size<=4096 && layers.none { it.isBlank() })
        lastViewportFirst=false
        if(layers.isEmpty()) return LayerAdmission(emptySet(),emptyMap())
        val cells=requested(box) ?: return null
        if(useViewportIndex && viewportIndexed && layers.size>=128) {
            // Bound the raw candidate rows, not just distinct matched layers.
            // Large cells may contain many unrelated/dense strokes; never turn
            // overflow into false negatives. Fall back to layer-first EXISTS.
            val result=viewportFirstCandidates(layers,box,cells,withBounds,isCurrent)
            if(result!=null) { lastViewportFirst=true;return result }
        }
        val cellPlaceholders=cells.joinToString(",") { "(CAST(? AS INTEGER),CAST(? AS INTEGER),CAST(? AS INTEGER))" }
        val cellArgs=cells.flatMap { (level,x,y) -> listOf(level.toString(),x.toString(),y.toString()) }
        val result=HashSet<String>()
        for(batch in layers.chunked(64)) {
            if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded vector admission")
            val wanted=batch.joinToString(",") { "(?)" }
            // Match the per-layer read's typed cell join and its exact bounding-box
            // filter. UNKNOWN is in every requested list. EXISTS avoids payloads,
            // duplicate seqs, or scanning every candidate after the first match.
            // CASE short-circuits globally empty layers via the layer/seq index.
            val sql="""
                WITH wanted(layer) AS (VALUES $wanted), requested(level,x,y) AS (VALUES $cellPlaceholders)
                SELECT w.layer FROM wanted w WHERE CASE
                    WHEN EXISTS (SELECT 1 FROM strokes e WHERE e.layer=w.layer LIMIT 1)
                    THEN EXISTS (
                    SELECT 1 FROM requested q CROSS JOIN cells c CROSS JOIN strokes s
                    WHERE c.layer=w.layer AND c.level=q.level AND c.x=q.x AND c.y=q.y
                    AND s.seq=c.seq
                    AND (s.l IS NULL OR (s.l<=? AND s.t<=? AND s.r>=? AND s.b>=?))
                    )
                    ELSE 0 END
            """.trimIndent()
            val args=(batch+cellArgs+listOf(box.right.toString(),box.bottom.toString(),box.left.toString(),box.top.toString())).toTypedArray()
            db.rawQuery(sql,args).use { cursor ->
                while(cursor.moveToNext()) result.add(cursor.getString(0))
            }
        }
        if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded vector admission")
        return LayerAdmission(result,emptyMap())
    }

    internal var lastViewportFirst=false
        private set

    private fun viewportFirstCandidates(layers:Set<String>,box:Box,cells:List<Triple<Int,Int,Int>>,withBounds:Boolean,
                                        isCurrent:()->Boolean):LayerAdmission? {
        if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded vector admission")
        val placeholders=cells.joinToString(",") { "(CAST(? AS INTEGER),CAST(? AS INTEGER),CAST(? AS INTEGER))" }
        val args=cells.flatMap { (level,x,y)->listOf(level.toString(),x.toString(),y.toString()) }.toTypedArray()
        // Index is spatial-first; use the same typed grid keys including UNKNOWN.
        // Exact centerline overlap after joining stroke ID, no payload columns.
        // SQL LIMIT is on raw rows before Kotlin filters, so even a pathological
        // crowded cell cannot grow the result or be mistaken for complete coverage.
        val reachColumn=if(withBounds) ",lr.margin" else ""
        val reachJoin=if(withBounds) "LEFT JOIN lineart_reach lr ON lr.layer=c.layer" else ""
        val sql="""
            WITH requested(level,x,y) AS (VALUES $placeholders)
            SELECT c.layer,s.l,s.t,s.r,s.b$reachColumn
            FROM requested q CROSS JOIN cells c INDEXED BY cells_viewport CROSS JOIN strokes s $reachJoin
            WHERE c.level=q.level AND c.x=q.x AND c.y=q.y AND s.seq=c.seq
            LIMIT ${VIEWPORT_ROW_CAP+1}
        """.trimIndent()
        val result=HashSet<String>()
        val painted=HashMap<String,Box>()
        val unknown=HashSet<String>()
        var rows=0
        db.rawQuery(sql,args).use { cursor ->
            while(cursor.moveToNext()) {
                if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded vector admission")
                if(++rows>VIEWPORT_ROW_CAP) return null
                val layer=cursor.getString(0)
                if(layer !in layers || (!withBounds && layer in result)) continue
                val bounds=if(cursor.isNull(1)) null else Box(cursor.getInt(1),cursor.getInt(2),cursor.getInt(3),cursor.getInt(4))
                if(bounds==null || (bounds.left<=box.right && bounds.top<=box.bottom &&
                            bounds.right>=box.left && bounds.bottom>=box.top)) {
                    result.add(layer)
                    if(!withBounds && result.size==layers.size) return LayerAdmission(result,emptyMap())
                    if(withBounds && layer !in unknown) {
                        val margin=if(cursor.isNull(5)) 0 else cursor.getInt(5)
                        if(bounds==null || margin !in 1..VectorViewportAdmission.MARGIN) {
                            unknown.add(layer);painted.remove(layer)
                        } else {
                            val rect=checkNotNull(inflated(bounds,margin))
                            val old=painted[layer]
                            painted[layer]=if(old==null) rect else Box(minOf(old.left,rect.left),minOf(old.top,rect.top),
                                maxOf(old.right,rect.right),maxOf(old.bottom,rect.bottom))
                        }
                    }
                }
            }
        }
        if(!isCurrent()) throw java.util.concurrent.CancellationException("Superseded vector admission")
        return LayerAdmission(result,painted)
    }

    /** Global existence only, not viewport coverage. Uses the existing layer/seq index. */
    @Synchronized internal fun hasAnyStroke(layer:String):Boolean {
        require(layer.isNotBlank())
        return db.rawQuery("SELECT 1 FROM strokes WHERE layer=? LIMIT 1",arrayOf(layer)).use { it.moveToFirst() }
    }

    @Synchronized internal fun currentRevision(): Long { check(db.isOpen) { "Vector store closed" }; return revision }
    @Synchronized override fun close() = db.close()
}
