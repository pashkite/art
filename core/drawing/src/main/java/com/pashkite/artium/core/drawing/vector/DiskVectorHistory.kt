package com.pashkite.artium.core.drawing.vector

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/**
 * Bounded private undo/redo log in the same transaction as the stroke rows.
 * Stores the original sequence and exact compressed record on either side
 * of an edit. No full-document snapshot or unbounded in-memory history.
 * All methods are called with the owning store's monitor held.
 */
internal class DiskVectorHistory(private val db: SQLiteDatabase) {
    data class Snapshot(val seq: Long, val packed: VectorRecordCodec.Packed)
    data class Step(val seq: Long, val before: VectorRecordCodec.Packed?, val after: VectorRecordCodec.Packed?)

    companion object {
        const val MAX_ACTIONS = 128
        const val MAX_BYTES = 64L * 1024 * 1024
        fun createSchema(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE vector_history_state(singleton INTEGER PRIMARY KEY CHECK(singleton=1),cursor INTEGER NOT NULL CHECK(cursor>=0))")
            db.execSQL("INSERT INTO vector_history_state VALUES(1,0)")
            db.execSQL("CREATE TABLE vector_history_actions(id INTEGER PRIMARY KEY,bytes INTEGER NOT NULL CHECK(bytes>=0))")
            db.execSQL("CREATE TABLE vector_history_steps(action INTEGER NOT NULL REFERENCES vector_history_actions(id) ON DELETE CASCADE,seq INTEGER NOT NULL,before_raw INTEGER,before_payload BLOB,after_raw INTEGER,after_payload BLOB,PRIMARY KEY(action,seq)) WITHOUT ROWID")
        }
    }

    private fun cursor(): Long = db.rawQuery("SELECT cursor FROM vector_history_state WHERE singleton=1", null).use {
        check(it.moveToFirst())
        it.getLong(0)
    }

    private fun setCursor(id: Long) {
        db.execSQL("UPDATE vector_history_state SET cursor=? WHERE singleton=1", arrayOf<Any>(id))
    }

    fun snapshot(id: String): Snapshot {
        return db.rawQuery("SELECT seq,raw,payload FROM strokes WHERE id=?", arrayOf(id)).use {
            require(it.moveToFirst()) { "Unknown stroke" }
            Snapshot(it.getLong(0), checkNotNull(packed(it, 1, 2)))
        }
    }

    fun atSequence(seq: Long): VectorRecordCodec.Packed? =
        db.rawQuery("SELECT raw,payload FROM strokes WHERE seq=?", arrayOf(seq.toString())).use {
            if (it.moveToFirst()) checkNotNull(packed(it,0,1)) else null
        }

    private fun packed(c: Cursor, raw: Int, payload: Int): VectorRecordCodec.Packed? {
        if (c.isNull(raw)) {
            require(c.isNull(payload))
            return null
        }
        val n = c.getInt(raw)
        val bytes = c.getBlob(payload)
        require(n in 1..VectorRecordCodec.MAX_RAW && bytes.size in VectorRecordCodec.HEADER+1..VectorRecordCodec.HEADER+VectorRecordCodec.MAX_RAW)
        return VectorRecordCodec.Packed(bytes, n)
    }

    fun begin(): Long {
        val previous = cursor()
        check(previous < Long.MAX_VALUE)
        val action = previous + 1
        // New edit after undo forks the history, atomically with the new drawing.
        db.delete("vector_history_actions", "id>?", arrayOf(previous.toString()))
        db.execSQL("INSERT INTO vector_history_actions(id,bytes) VALUES(?,0)", arrayOf<Any>(action))
        return action
    }

    fun record(action: Long, seq: Long, before: VectorRecordCodec.Packed?, after: VectorRecordCodec.Packed?) {
        require(seq > 0 && (before != null || after != null))
        db.insertOrThrow("vector_history_steps", null, ContentValues().apply {
            put("action", action); put("seq", seq)
            if (before == null) { putNull("before_raw"); putNull("before_payload") }
            else { put("before_raw", before.rawBytes); put("before_payload", before.bytes) }
            if (after == null) { putNull("after_raw"); putNull("after_payload") }
            else { put("after_raw", after.rawBytes); put("after_payload", after.bytes) }
        })
        // Count both compressed and decoded lengths conservatively.
        val bytes = listOfNotNull(before, after).sumOf { it.rawBytes.toLong()+it.bytes.size }
        db.execSQL("UPDATE vector_history_actions SET bytes=bytes+? WHERE id=?", arrayOf<Any>(bytes,action))
    }

    fun finish(action: Long) {
        setCursor(action)
        while (true) {
            val budget = db.rawQuery("SELECT COUNT(*),COALESCE(SUM(bytes),0),MIN(id) FROM vector_history_actions",null).use {
                check(it.moveToFirst()); Triple(it.getInt(0),it.getLong(1),it.getLong(2))
            }
            if (budget.first <= MAX_ACTIONS && budget.second <= MAX_BYTES) break
            check(budget.first > 1) { "Single undo action exceeds budget" }
            check(db.delete("vector_history_actions","id=?",arrayOf(budget.third.toString())) == 1)
        }
    }

    fun next(redo: Boolean): Long? {
        val op=if(redo) ">" else "<="
        val order=if(redo) "ASC" else "DESC"
        return db.rawQuery("SELECT id FROM vector_history_actions WHERE id$op? ORDER BY id $order LIMIT 1",arrayOf(cursor().toString())).use {
            if(it.moveToFirst()) it.getLong(0) else null
        }
    }

    /** Stream one bounded edit. Stroke-table changes and cursor update are one transaction. */
    fun replay(action: Long, redo: Boolean, apply: (Step) -> Unit) {
        var count = 0
        var bytes = 0L
        db.rawQuery("SELECT seq,before_raw,before_payload,after_raw,after_payload FROM vector_history_steps WHERE action=? ORDER BY seq",arrayOf(action.toString())).use {
            while (it.moveToNext()) {
                val before=packed(it,1,2)
                val after=packed(it,3,4)
                require(++count <= 512 && (before != null || after != null))
                bytes+=listOfNotNull(before,after).sumOf { p->p.rawBytes.toLong()+p.bytes.size }
                require(bytes<=MAX_BYTES)
                apply(Step(it.getLong(0),before,after))
            }
        }
        check(count>0) { "Empty vector history action" }
        setCursor(if(redo) action else action-1)
    }

    fun requireUnchanged(seq: Long, expected: VectorRecordCodec.Packed?) {
        val actual=atSequence(seq)
        require(if(expected==null) actual==null else actual!=null &&
            actual.rawBytes==expected.rawBytes && actual.bytes.contentEquals(expected.bytes)) {
            "Vector history no longer matches the drawing"
        }
    }
}
