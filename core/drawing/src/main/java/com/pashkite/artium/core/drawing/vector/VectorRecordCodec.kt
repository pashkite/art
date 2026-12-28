package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.StrokeRecord
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Private versioned payload. Both compressed and uncompressed lengths are bounded.
 * Does not alter the normal .artium format or discard raw pen telemetry. */
internal object VectorRecordCodec {
    const val MAX_RAW = 512 * 1024
    const val HEADER = 13
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = false }
    data class Packed(val bytes: ByteArray, val rawBytes: Int)

    fun encode(record: StrokeRecord): Packed {
        val raw = json.encodeToString(StrokeRecord.serializer(), record).encodeToByteArray()
        require(raw.size in 1..MAX_RAW) { "Vector record exceeds size budget" }
        val deflater = Deflater(Deflater.BEST_SPEED)
        val compressed = ByteArray(raw.size)
        val n: Int
        val useCompressed: Boolean
        try {
            deflater.setInput(raw)
            deflater.finish()
            n = deflater.deflate(compressed)
            useCompressed = deflater.finished() && n < raw.size
        } finally { deflater.end() }
        val data = if (useCompressed) compressed.copyOf(n) else raw
        val crc = CRC32().apply { update(raw) }.value.toInt()
        val packed = ByteBuffer.allocate(HEADER + data.size)
            .putInt(0x41565231).put(if (useCompressed) 1.toByte() else 0.toByte())
            .putInt(raw.size).putInt(crc).put(data).array()
        return Packed(packed, raw.size)
    }

    fun decode(packed: ByteArray, expectedRawBytes: Int): StrokeRecord {
        require(packed.size in HEADER+1..HEADER+MAX_RAW)
        val buffer = ByteBuffer.wrap(packed)
        require(buffer.int == 0x41565231) { "Unknown vector payload" }
        val flag = buffer.get().toInt()
        val size = buffer.int
        val crc = buffer.int
        require(size in 1..MAX_RAW && size == expectedRawBytes)
        val payload = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val raw = when (flag) {
            0 -> payload.also { require(it.size == size) }
            1 -> {
                require(payload.size < size)
                val inflater = Inflater()
                try {
                    inflater.setInput(payload)
                    val output = ByteArray(size)
                    var offset = 0
                    while (offset < size && !inflater.finished()) {
                        val n = inflater.inflate(output, offset, size-offset)
                        require(n > 0) { "Truncated or invalid vector payload" }
                        offset += n
                    }
                    // If output filled exactly, require end-of-stream without extra bytes.
                    require(offset == size && inflater.finished() && inflater.remaining == 0)
                    output
                } finally { inflater.end() }
            }
            else -> error("Unknown vector compression")
        }
        require(CRC32().apply { update(raw) }.value.toInt() == crc) { "Vector checksum mismatch" }
        return json.decodeFromString(StrokeRecord.serializer(), raw.decodeToString())
    }
}
