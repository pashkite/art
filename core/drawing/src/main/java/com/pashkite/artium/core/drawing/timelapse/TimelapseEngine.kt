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

data class Mp4ValidationReport(
    val isValid: Boolean,
    val fileSizeBytes: Long,
    val hasVideoTrack: Boolean,
    val mimeType: String? = null,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val durationMs: Long = 0L,
    val hasSamples: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Validates generated MP4 files using MediaExtractor and MediaMetadataRetriever
 * so we NEVER report export success for 0-byte, trackless, or corrupted containers.
 */
object Mp4VideoValidator {
    fun validate(file: File): Mp4ValidationReport {
        if (!file.exists() || file.length() <= 0L) {
            return Mp4ValidationReport(
                isValid = false,
                fileSizeBytes = if (file.exists()) file.length() else 0L,
                hasVideoTrack = false,
                errorMessage = "MP4 파일이 존재하지 않거나 0바이트입니다.",
            )
        }
        val extractor = android.media.MediaExtractor()
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            extractor.setDataSource(file.absolutePath)
            var videoTrackIndex = -1
            var videoMime: String? = null
            var trackW = 0
            var trackH = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoMime = mime
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH)) trackW = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) trackH = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    break
                }
            }
            var hasSamples = false
            if (videoTrackIndex >= 0) {
                extractor.selectTrack(videoTrackIndex)
                val probeBuf = java.nio.ByteBuffer.allocate(256 * 1024)
                hasSamples = extractor.readSampleData(probeBuf, 0) > 0
            }

            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val metaW = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: trackW
            val metaH = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: trackH

            val valid = videoTrackIndex >= 0 && hasSamples && durationMs > 0L && metaW > 0 && metaH > 0
            Mp4ValidationReport(
                isValid = valid,
                fileSizeBytes = file.length(),
                hasVideoTrack = videoTrackIndex >= 0,
                mimeType = videoMime,
                widthPx = metaW,
                heightPx = metaH,
                durationMs = durationMs,
                hasSamples = hasSamples,
                errorMessage = if (valid) null else "유효한 비디오 트랙/샘플 또는 재생 시간을 확인하지 못했습니다.",
            )
        } catch (t: Throwable) {
            Mp4ValidationReport(
                isValid = false,
                fileSizeBytes = file.length(),
                hasVideoTrack = false,
                errorMessage = "MP4 검증 오류: ${t.message}",
            )
        } finally {
            runCatching { extractor.release() }
            runCatching { retriever.release() }
        }
    }
}

/**
 * Hardware-universal Android MediaCodec H.264 (AVC) + MediaMuxer MP4 streaming encoder.
 * Uses COLOR_FormatSurface + createInputSurface() so Galaxy Tab / Phone hardware encoders
 * handle color conversion and stride alignment reliably without YUV buffer mismatches.
 */
class Mp4VideoEncoder(
    private val outputFile: File,
    width: Int,
    height: Int,
    private val fps: Int,
    bitRate: Int = (width * height * 4).coerceIn(1_500_000, 16_000_000),
) : VideoFrameSink {

    // Align to 16px macroblock boundaries required by hardware H.264 encoders
    private val alignedWidth: Int = max(64, width and 15.inv())
    private val alignedHeight: Int = max(64, height and 15.inv())

    private val codec: MediaCodec
    private val inputSurface: android.view.Surface
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex: Int = -1
    private var muxerStarted: Boolean = false
    private var finished: Boolean = false
    private var lastPtsUs: Long = -1L
    var writtenVideoSamples: Int = 0
        private set

    init {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, alignedWidth, alignedHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = codec.createInputSurface()
        codec.start()
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long) {
        val monotonicPts = if (presentationTimeUs <= lastPtsUs) lastPtsUs + (1_000_000L / max(1, fps)) else presentationTimeUs
        lastPtsUs = monotonicPts

        val surfaceCanvas = inputSurface.lockCanvas(null)
        try {
            surfaceCanvas.drawColor(Color.WHITE)
            surfaceCanvas.drawBitmap(
                frameBitmap,
                null,
                Rect(0, 0, alignedWidth, alignedHeight),
                null,
            )
        } finally {
            inputSurface.unlockCanvasAndPost(surfaceCanvas)
        }
        drainEncoder(endOfStream = false)
    }

    override fun finish() {
        if (finished) return
        finished = true
        codec.signalEndOfInputStream()
        drainEncoder(endOfStream = true)
    }

    override fun close() {
        var success = false
        try {
            finish()
            success = muxerStarted && writtenVideoSamples > 0
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { inputSurface.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
            if (!success && outputFile.exists()) {
                outputFile.delete()
            }
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        var tryAgainCount = 0
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    tryAgainCount++
                    if (tryAgainCount > 250) break // safety timeout ~2.5s
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    tryAgainCount = 0
                    val encodedData = codec.getOutputBuffer(outIndex)
                    val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (isCodecConfig) {
                        bufferInfo.size = 0
                    }
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        writtenVideoSamples++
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
