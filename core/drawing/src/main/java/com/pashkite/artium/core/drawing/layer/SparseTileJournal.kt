package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.Closeable
import java.io.DataOutput
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Durable, disk-backed store for the next canvas engine. Canvas dimensions do not
 * allocate pixels. A tile is a fixed 256x256 ARGB rectangle, missing tiles are clear,
 * and edits to multiple layers publish together after the commit footer reaches disk.
 *
 * This is a private staging format, not the existing .artium format. A caller owns
 * layer metadata and order. One document writer; the cache bounds decoded pixels,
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
) : Closeable {
    data class Key(val layer: Long, val col: Int, val row: Int)
    data class Edit(val key: Key, val argb: IntArray?) // null deletes; transparent canonicalized

    private data class Ref(val offset: Long, val length: Int, val crc: Int)
    private val index = HashMap<Key, Ref>()
    private val cache = LinkedHashMap<Key, IntArray>(16, 0.75f, true)
    private var closed = false
    val tileCount @Synchronized get() = index.size
    val cachedPixelBytes @Synchronized get() = cache.size.toLong() * BYTES
    val bytesOnDisk @Synchronized get() = file.length()

    companion object {
        const val SIDE = 256
        const val PIXELS = SIDE * SIDE
        const val BYTES = PIXELS * 4
        const val MAX_TRANSACTION_TILES = 128
        private const val MAGIC = 0x41544A31 // ATJ1, straight ARGB
        private const val PREMUL_MAGIC = 0x41545031 // ATP1, premultiplied ARGB
        private const val TX = 0x54583131
        private const val DONE = 0x444F4E45
        private const val HEADER_BYTES = 12L
        private const val TX_HEADER = 20L // marker, count, payload length, header CRC
        private const val TX_FOOTER = 8L // CRC32, commit marker
        private const val ENTRY_HEADER = 24L // layer, col, row, encoded length, pixel CRC32
        private const val MAX_ENCODED = BYTES + 1024 // conservative zlib overhead bound
        private const val MAX_PAYLOAD = MAX_TRANSACTION_TILES * (ENTRY_HEADER + MAX_ENCODED)

        /** Opens a private, single-owner file; never modifies a complete, corrupt transaction. */
        fun open(
            path: File,
            width: Int,
            height: Int,
            cacheBytes: Long = 16L * BYTES,
            diskBudget: Long = 8L shl 30,
            maxTiles: Int = 1_000_000,
            premultiplied: Boolean = false,
        ): SparseTileJournal {
            require(width in 1..65_536 && height in 1..65_536)
            require(cacheBytes in BYTES.toLong()..(256L shl 20))
            require(diskBudget >= HEADER_BYTES + TX_HEADER + TX_FOOTER)
            require(maxTiles in 1..1_000_000)
            path.absoluteFile.parentFile?.mkdirs()
            val f = RandomAccessFile(path, "rw")
            var lock: FileLock? = null
            try {
                lock = f.channel.tryLock() ?: throw IOException("Tile document already open")
                val magic = if (premultiplied) PREMUL_MAGIC else MAGIC
                if (f.length() == 0L) {
                    f.writeInt(magic)
                    f.writeInt(width)
                    f.writeInt(height)
                    f.fd.sync()
                }
                f.seek(0)
                require(f.readInt() == magic && f.readInt() == width && f.readInt() == height) { "Wrong tile document dimensions or version" }
                require(f.length() <= diskBudget) { "Tile document exceeds disk budget" }
                return SparseTileJournal(f, path.canonicalFile, lock, width, height, premultiplied, (cacheBytes / BYTES).toInt(), diskBudget, maxTiles).also { it.recover() }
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
    }

    /** Scan committed records with one bounded buffer, retain only latest tile locations. */
    private fun recover() {
        var start = HEADER_BYTES
        val size = file.length()
        while (start < size) {
            // A crash may leave a short header or a transaction without its commit footer.
            if (size - start < TX_HEADER) break
            file.seek(start)
            val headerCrc = CRC32()
            require(readInt(headerCrc) == TX) { "Invalid tile transaction header" }
            val count = readInt(headerCrc)
            val payload = readLong(headerCrc)
            require(file.readInt() == headerCrc.value.toInt()) { "Invalid tile transaction header checksum" }
            require(count in 1..MAX_TRANSACTION_TILES && payload in count * ENTRY_HEADER..MAX_PAYLOAD)
            val end = start + TX_HEADER + payload + TX_FOOTER
            if (end > size) break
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
            publish(staged)
            start = end
        }
        if (start != size) {
            file.setLength(start)
            file.fd.sync()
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
            if (ref == null) index.remove(key) else index[key] = ref
            cache.remove(key)
        }
    }

    /**
     * A complete transaction is all-or-nothing. The caller retains ownership of arrays
     * and must not mutate them while this synchronous call is active.
     */
    @Synchronized
    fun commit(edits: List<Edit>) {
        ensureOpen()
        if (edits.isEmpty()) return
        require(edits.size <= MAX_TRANSACTION_TILES)
        val staged = LinkedHashMap<Key, Ref?>()
        val start = file.length()
        val crc = CRC32()
        val temporary = File.createTempFile("artium-tile-", ".stage", sourcePath.parentFile)
        var appendStarted = false
        try {
            require(start <= diskBudget - TX_HEADER - TX_FOOTER) { "Tile document disk budget exceeded" }
            var lengthOnDisk = 0L
            DataOutputStream(temporary.outputStream().buffered()).use { stage ->
                for ((key, pixels) in edits) {
                    requireKey(key)
                    require(!staged.containsKey(key)) { "Duplicate tile edit" }
                    require(pixels == null || pixels.size == PIXELS)
                    val encoded = if (pixels == null || pixels.none { it ushr 24 != 0 }) null else encode(pixels)
                    val length = encoded?.first?.size ?: 0
                    require(lengthOnDisk <= diskBudget - start - TX_HEADER - TX_FOOTER - ENTRY_HEADER - length) { "Tile document disk budget exceeded" }
                    writeLong(stage, crc, key.layer)
                    writeInt(stage, crc, key.col)
                    writeInt(stage, crc, key.row)
                    writeInt(stage, crc, length)
                    writeInt(stage, crc, encoded?.second ?: 0)
                    lengthOnDisk += ENTRY_HEADER
                    if (encoded == null) staged[key] = null
                    else {
                        staged[key] = Ref(start + TX_HEADER + lengthOnDisk, length, encoded.second)
                        stage.write(encoded.first)
                        crc.update(encoded.first)
                        lengthOnDisk += length
                    }
                }
            }
            admit(staged)
            check(temporary.length() == lengthOnDisk)
            val headerCrc = CRC32()
            appendStarted = true
            file.seek(start)
            writeInt(file, headerCrc, TX)
            writeInt(file, headerCrc, edits.size)
            writeLong(file, headerCrc, lengthOnDisk)
            file.writeInt(headerCrc.value.toInt())
            val buffer = ByteArray(64 * 1024)
            temporary.inputStream().use { input ->
                var copied = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    file.write(buffer, 0, n)
                    copied += n
                }
                check(copied == lengthOnDisk)
            }
            file.writeInt(crc.value.toInt())
            file.writeInt(DONE)
            file.fd.sync()
        } catch (t: Throwable) {
            // No in-memory publication; remove the uncommitted suffix on ordinary write failures.
            if (appendStarted) try { file.setLength(start); file.fd.sync() } catch (rollback: Throwable) {
                t.addSuppressed(rollback)
                close()
            }
            throw t
        } finally { temporary.delete() }
        publish(staged)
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
    fun readRegion(layer: Long, left: Int, top: Int, w: Int, h: Int, out: IntArray) {
        ensureOpen()
        require(layer >= 0 && w in 1..width && h in 1..height && left in 0..width - w && top in 0..height - h)
        require(w.toLong() * h == out.size.toLong())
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
    fun checkpoint(destination: File) {
        requireSeparateOutput(destination)
        require(!destination.exists()) { "Use a new checkpoint path" }
        writeDocumentAtomically(destination, publish = { staged, target ->
            // Same-directory hard link publishes the completed file without replacing an
            // existing destination, even if another writer raced us; then helper unlinks staged.
            java.nio.file.Files.createLink(target.toPath(), staged.toPath())
        }) { stream ->
            val out = DataOutputStream(stream.buffered())
            out.writeInt(if (premultiplied) PREMUL_MAGIC else MAGIC)
            out.writeInt(width)
            out.writeInt(height)
            val entries = index.entries.iterator()
            while (entries.hasNext()) {
                val batch = ArrayList<Map.Entry<Key, Ref>>(MAX_TRANSACTION_TILES)
                repeat(MAX_TRANSACTION_TILES) { if (entries.hasNext()) batch += entries.next() }
                val headerCrc = CRC32()
                writeInt(out, headerCrc, TX)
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

    private fun encode(pixels: IntArray): Pair<ByteArray, Int> {
        val raw = ByteArray(BYTES)
        for (i in pixels.indices) {
            val value = if (pixels[i] ushr 24 == 0) 0 else pixels[i]
            if (premultiplied) {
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
        val deflater = Deflater(Deflater.BEST_SPEED)
        try {
            deflater.setInput(raw); deflater.finish()
            val out = ByteArray(MAX_ENCODED)
            var n = 0
            while (!deflater.finished() && n < out.size) {
                val written = deflater.deflate(out, n, out.size - n)
                check(written > 0 || deflater.finished())
                n += written
            }
            check(deflater.finished())
            return out.copyOf(n) to crc
        } finally { deflater.end() }
    }

    private fun decodeRaw(encoded: ByteArray, expected: Int): ByteArray {
        val inflater = Inflater()
        val raw = ByteArray(BYTES)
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
            if (premultiplied) for (at in raw.indices step 4) {
                val alpha = raw[at].toInt() and 255
                require((raw[at + 1].toInt() and 255) <= alpha && (raw[at + 2].toInt() and 255) <= alpha &&
                    (raw[at + 3].toInt() and 255) <= alpha) { "Invalid premultiplied pixel" }
            }
        } finally { inflater.end() }
        return raw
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
        try { lock.release() } finally { file.close() }
    }
}
