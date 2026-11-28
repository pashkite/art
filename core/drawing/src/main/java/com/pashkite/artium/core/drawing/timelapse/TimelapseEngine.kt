package com.pashkite.artium.core.drawing.timelapse

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import com.pashkite.artium.core.drawing.engine.DocumentCommandApplier
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.DocumentCommand
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
enum class TimelapseResolution(val widthPx: Int, val heightPx: Int, val labelKo: String, val isConditional: Boolean = false) {
    HD_720P(1280, 720, "720p HD", false),
    FHD_1080P(1920, 1080, "1080p Full HD", false),
    UHD_4K(3840, 2160, "4K UHD (기기 지원 시)", true),
}

@Serializable
data class TimelapseBookmark(
    val id: String,
    val sequenceId: Long,
    val labelKo: String,
    val createdAtMs: Long,
)

@Serializable
data class TimelapseExportConfig(
    val resolution: TimelapseResolution = TimelapseResolution.FHD_1080P,
    val fps: Int = 30,
    val targetDurationSeconds: Int = 30,
    val finalHoldSeconds: Float = 1.5f, // STUDIO_SPEC T06: >= 1s final hold
    val includeWatermark: Boolean = false, // STUDIO_SPEC T06: zero watermark default
) {
    init {
        require(fps in 12..60) { "fps must be in 12..60, got $fps" }
        require(targetDurationSeconds in 5..300) { "targetDurationSeconds must be in 5..300" }
        require(finalHoldSeconds >= 1.0f) { "finalHoldSeconds must be >= 1.0s per T06" }
    }
}

data class TimelapseExportResult(
    val outputFile: File,
    val renderedFrames: Int,
    val finalHoldFrames: Int,
    val resolution: TimelapseResolution,
    val usedFallbackFrom4K: Boolean = false,
)

/**
 * Append-only edit-log timelapse recorder (STUDIO_SPEC T01, T02, T04).
 * Enforces storage budget (default 512 MB) and safely pauses recording without
 * ever corrupting or blocking the user's drawing session.
 */
class TimelapseRecorder(
    private val logFile: File,
    private val storageBudgetBytes: Long = 512L * 1024L * 1024L,
) {
    var isEnabled: Boolean = true
    var isPausedDueToBudget: Boolean = false
        private set

    private val bookmarks = mutableListOf<TimelapseBookmark>()

    fun record(command: DocumentCommand): Boolean {
        if (!isEnabled || isPausedDueToBudget) return false
        // T03: Never record private or reference-layer commands into timelapse log
        if (command.isPrivateOrReference) return false

        val currentSize = if (logFile.exists()) logFile.length() else 0L
        val line = ArtiumJson.encodeToString(DocumentCommand.serializer(), command) + "\n"
        val lineBytes = line.toByteArray(Charsets.UTF_8)

        if (currentSize + lineBytes.size > storageBudgetBytes) {
            isPausedDueToBudget = true
            return false
        }

        logFile.parentFile?.mkdirs()
        FileOutputStream(logFile, true).use { fos ->
            fos.write(lineBytes)
            fos.flush()
        }
        return true
    }

    fun addBookmark(bookmark: TimelapseBookmark) {
        bookmarks += bookmark
    }

    fun getBookmarks(): List<TimelapseBookmark> = bookmarks.toList()

    fun currentLogSizeBytes(): Long = if (logFile.exists()) logFile.length() else 0L

    fun loadCommands(): List<DocumentCommand> {
        if (!logFile.exists()) return emptyList()
        return logFile.readLines(Charsets.UTF_8)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                runCatching { ArtiumJson.decodeFromString(DocumentCommand.serializer(), line) }.getOrNull()
            }
            .filterNot { it.isPrivateOrReference }
    }
}

/**
 * Deterministic canvas-only timelapse replay engine (STUDIO_SPEC T03, T05).
 * Strictly sets `excludePrivateAndRef = true` so reference images, private layers,
 * grids, and UI chrome are NEVER included in replay or exported video.
 */
object TimelapsePlayer {

    fun filterReplayableCommands(commands: List<DocumentCommand>): List<DocumentCommand> =
        commands.filterNot { it.isPrivateOrReference }

    fun renderFrameAtStep(
        canvasWidthPx: Int,
        canvasHeightPx: Int,
        commands: List<DocumentCommand>,
        upToExclusiveIndex: Int,
        backgroundColorArgb: Int = Color.WHITE,
    ): Bitmap {
        val replayable = filterReplayableCommands(commands)
        val clamped = upToExclusiveIndex.coerceIn(0, replayable.size)
        val layers = mutableListOf<DrawingLayer>()
        for (i in 0 until clamped) {
            DocumentCommandApplier.applyInPlace(
                layers = layers,
                command = replayable[i],
                canvasWidthPx = canvasWidthPx,
                canvasHeightPx = canvasHeightPx,
            )
        }
        return LayerCompositor.composite(
            widthPx = canvasWidthPx,
            heightPx = canvasHeightPx,
            layers = layers,
            backgroundColorArgb = backgroundColorArgb,
            excludePrivateAndRef = true, // T03 hard guarantee
        )
    }

    /**
     * Computes sampled step indices to fit [commandCount] cleanly into [targetBodyFrames],
     * always including the final completed step.
     */
    fun computeSampledStepIndices(commandCount: Int, targetBodyFrames: Int): List<Int> {
        if (commandCount <= 0) return listOf(0)
        val frames = max(1, targetBodyFrames)
        if (commandCount <= frames) return (1..commandCount).toList()
        val out = ArrayList<Int>(frames)
        for (i in 0 until frames) {
            val step = (((i + 1).toDouble() / frames.toDouble()) * commandCount).roundToInt()
                .coerceIn(1, commandCount)
            out += step
        }
        if (out.last() != commandCount) out[out.lastIndex] = commandCount
        return out
    }
}

/**
 * Abstract video frame sink so both hardware MediaCodec MP4 encoding and
 * deterministic JVM/Robolectric tests share the exact same streaming pipeline.
 */
interface VideoFrameSink : AutoCloseable {
    fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long)
    fun finish()
}

/**
 * Hardware/Software Android MediaCodec H.264 (AVC) + MediaMuxer MP4 streaming encoder.
 * Shared by TimelapseMp4Exporter and AnimationTimelineController (PROJECT.md §Interface Contracts).
 */
class Mp4VideoEncoder(
    private val outputFile: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val bitRate: Int = width * height * 4,
) : VideoFrameSink {

    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex: Int = -1
    private var muxerStarted: Boolean = false
    private var finished: Boolean = false

    init {
        outputFile.parentFile?.mkdirs()
        val alignedW = width and 1.inv()
        val alignedH = height and 1.inv()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, alignedW, alignedH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long) {
        val alignedW = width and 1.inv()
        val alignedH = height and 1.inv()
        val yuv = argbToNv12(frameBitmap, alignedW, alignedH)
        val inputIndex = codec.dequeueInputBuffer(10_000L)
        if (inputIndex >= 0) {
            val inputBuffer = codec.getInputBuffer(inputIndex)
            inputBuffer?.clear()
            inputBuffer?.put(yuv)
            codec.queueInputBuffer(inputIndex, 0, yuv.size, presentationTimeUs, 0)
        }
        drainEncoder(endOfStream = false)
    }

    override fun finish() {
        if (finished) return
        finished = true
        val inputIndex = codec.dequeueInputBuffer(10_000L)
        if (inputIndex >= 0) {
            codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        drainEncoder(endOfStream = true)
    }

    override fun close() {
        runCatching { finish() }
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxerStarted) {
            runCatching { muxer.stop() }
        }
        runCatching { muxer.release() }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIndex)
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    companion object {
        fun is4KSupported(): Boolean = runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
                    runCatching {
                        val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                        caps.isSizeSupported(3840, 2160)
                    }.getOrDefault(false)
            }
        }.getOrDefault(false)

        internal fun argbToNv12(bitmap: Bitmap, w: Int, h: Int): ByteArray {
            val scaled = if (bitmap.width == w && bitmap.height == h) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
            val argb = IntArray(w * h)
            scaled.getPixels(argb, 0, w, 0, 0, w, h)
            val yuv = ByteArray(w * h * 3 / 2)
            var yIdx = 0
            var uvIdx = w * h
            for (j in 0 until h) {
                for (i in 0 until w) {
                    val p = argb[j * w + i]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                    yuv[yIdx++] = y.coerceIn(0, 255).toByte()
                    if (j % 2 == 0 && i % 2 == 0) {
                        val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                        val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                        yuv[uvIdx++] = u.coerceIn(0, 255).toByte()
                        yuv[uvIdx++] = v.coerceIn(0, 255).toByte()
                    }
                }
            }
            if (scaled !== bitmap) scaled.recycle()
            return yuv
        }
    }
}

/**
 * Streaming Timelapse MP4 exporter (STUDIO_SPEC T06, T07, T08).
 * - Mandatory 720p & 1080p; conditional 4K with automatic graceful fallback to 1080p
 * - Zero watermark
 * - >= 1s final completed artwork hold
 * - Streams frame-by-frame without buffering all frames in RAM
 */
object TimelapseMp4Exporter {

    fun export(
        canvasWidthPx: Int,
        canvasHeightPx: Int,
        commands: List<DocumentCommand>,
        config: TimelapseExportConfig,
        outputFile: File,
        onProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        sinkFactory: (File, Int, Int, Int) -> VideoFrameSink = { f, w, h, fps -> Mp4VideoEncoder(f, w, h, fps) },
    ): TimelapseExportResult {
        var effectiveRes = config.resolution
        var fallbackFrom4K = false
        if (effectiveRes == TimelapseResolution.UHD_4K && !Mp4VideoEncoder.is4KSupported()) {
            effectiveRes = TimelapseResolution.FHD_1080P
            fallbackFrom4K = true
        }

        val replayable = TimelapsePlayer.filterReplayableCommands(commands)
        val holdFrames = max(config.fps, (config.finalHoldSeconds * config.fps).roundToInt())
        val bodyFrames = max(1, config.targetDurationSeconds * config.fps - holdFrames)
        val sampledSteps = TimelapsePlayer.computeSampledStepIndices(replayable.size, bodyFrames)
        val totalFrames = sampledSteps.size + holdFrames
        val frameDurationUs = 1_000_000L / config.fps.toLong()

        val layers = mutableListOf<DrawingLayer>()
        var appliedCount = 0
        var writtenFrames = 0

        sinkFactory(outputFile, effectiveRes.widthPx, effectiveRes.heightPx, config.fps).use { sink ->
            var lastRenderedScaled: Bitmap? = null

            for ((frameIdx, targetStep) in sampledSteps.withIndex()) {
                if (isCancelled()) break
                while (appliedCount < targetStep && appliedCount < replayable.size) {
                    DocumentCommandApplier.applyInPlace(
                        layers = layers,
                        command = replayable[appliedCount],
                        canvasWidthPx = canvasWidthPx,
                        canvasHeightPx = canvasHeightPx,
                    )
                    appliedCount++
                }
                val rawComposite = LayerCompositor.composite(
                    widthPx = canvasWidthPx,
                    heightPx = canvasHeightPx,
                    layers = layers,
                    backgroundColorArgb = Color.WHITE,
                    excludePrivateAndRef = true,
                )
                val letterboxed = letterboxToResolution(rawComposite, effectiveRes.widthPx, effectiveRes.heightPx)
                rawComposite.recycle()

                sink.writeFrame(letterboxed, writtenFrames * frameDurationUs)
                writtenFrames++
                lastRenderedScaled?.recycle()
                lastRenderedScaled = letterboxed
                onProgress((frameIdx + 1).toFloat() / totalFrames.toFloat())
            }

            // Final completed artwork hold (>= 1s per T06)
            val holdBmp = lastRenderedScaled ?: Bitmap.createBitmap(
                effectiveRes.widthPx,
                effectiveRes.heightPx,
                Bitmap.Config.ARGB_8888,
            ).apply { eraseColor(Color.WHITE) }

            var actualHoldFrames = 0
            for (h in 0 until holdFrames) {
                if (isCancelled()) break
                sink.writeFrame(holdBmp, writtenFrames * frameDurationUs)
                writtenFrames++
                actualHoldFrames++
                onProgress(writtenFrames.toFloat() / totalFrames.toFloat())
            }
            holdBmp.recycle()
            sink.finish()

            return TimelapseExportResult(
                outputFile = outputFile,
                renderedFrames = writtenFrames,
                finalHoldFrames = actualHoldFrames,
                resolution = effectiveRes,
                usedFallbackFrom4K = fallbackFrom4K,
            )
        }
    }

    internal fun letterboxToResolution(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(245, 245, 247))
        val scale = minOf(targetW.toFloat() / source.width, targetH.toFloat() / source.height)
        val drawW = (source.width * scale).roundToInt()
        val drawH = (source.height * scale).roundToInt()
        val left = (targetW - drawW) / 2
        val top = (targetH - drawH) / 2
        canvas.drawBitmap(source, null, Rect(left, top, left + drawW, top + drawH), null)
        return out
    }
}
