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
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import com.pashkite.artium.core.drawing.engine.DocumentCommandApplier
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.DocumentCommandHistory
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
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

    /**
     * Commands that build the finished artwork, in order: undone commands are dropped (and redone
     * ones kept) so the replay ends on exactly the canvas the user sees, then private/reference
     * commands are removed (T03).
     */
    fun filterReplayableCommands(commands: List<DocumentCommand>): List<DocumentCommand> =
        DocumentCommandHistory.effectiveCommands(commands).filterNot { it.isPrivateOrReference }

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
    /** Evenly samples at most [targetBodyFrames] steps from an ascending list of eligible steps. */
    fun sampleSteps(eligibleSteps: List<Int>, targetBodyFrames: Int): List<Int> {
        if (eligibleSteps.isEmpty()) return emptyList()
        val frames = max(1, targetBodyFrames)
        if (eligibleSteps.size <= frames) return eligibleSteps
        return (0 until frames).map { i ->
            eligibleSteps[(((i + 1).toDouble() / frames) * eligibleSteps.size).roundToInt().coerceIn(1, eligibleSteps.size) - 1]
        }.distinct()
    }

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
 * Encoded frame size for a requested output size.
 *
 * The requested size is used exactly whenever the encoder supports it (1920x1080 is standard for
 * AVC encoders, which pad macroblocks internally). Only if it is unsupported is each side rounded
 * **up** to the encoder's alignment, and the frame is then letterboxed inside — never shrunk or
 * stretched — so the requested picture stays intact.
 */
data class EncoderFrameSize(val encodedWidth: Int, val encodedHeight: Int, val contentWidth: Int, val contentHeight: Int) {
    val contentLeft: Int get() = (encodedWidth - contentWidth) / 2
    val contentTop: Int get() = (encodedHeight - contentHeight) / 2

    companion object {
        fun choose(
            requestedWidth: Int,
            requestedHeight: Int,
            widthAlignment: Int = 16,
            heightAlignment: Int = 16,
            isSupported: (Int, Int) -> Boolean,
        ): EncoderFrameSize {
            if (isSupported(requestedWidth, requestedHeight)) {
                return EncoderFrameSize(requestedWidth, requestedHeight, requestedWidth, requestedHeight)
            }
            fun up(v: Int, a: Int) = ((v + a - 1) / a) * a
            val w = up(requestedWidth, max(1, widthAlignment))
            val h = up(requestedHeight, max(1, heightAlignment))
            return EncoderFrameSize(w, h, requestedWidth, requestedHeight)
        }
    }
}

/**
 * Renders bitmaps into a MediaCodec input surface with OpenGL ES 2.0 through EGL.
 *
 * `MediaCodec.createInputSurface()` must be fed by a hardware-accelerated API; `Surface.lockCanvas`
 * may fail or misbehave there (MediaCodec docs). EGL also lets each frame carry its presentation
 * time (`eglPresentationTimeANDROID`), so video timing follows the export timeline, not wall clock.
 */
private class EglFrameRenderer(surface: android.view.Surface, private val size: EncoderFrameSize) {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val context: EGLContext
    private val eglSurface: EGLSurface
    private val program: Int
    private val texture: Int
    private val posLoc: Int
    private val texLoc: Int
    private val quadPos: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    // Bitmap rows are uploaded top first, so the top of the quad samples t = 0.
    private val quadTex: FloatBuffer = floatBuffer(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))

    init {
        check(display != EGL14.EGL_NO_DISPLAY) { "EGL display unavailable" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No recordable EGL config" }
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) { "eglMakeCurrent failed" }

        program = linkProgram(
            "attribute vec4 aPos; attribute vec2 aTex; varying vec2 vTex; void main() { gl_Position = aPos; vTex = aTex; }",
            "precision mediump float; varying vec2 vTex; uniform sampler2D uTex; void main() { gl_FragColor = texture2D(uTex, vTex); }",
        )
        posLoc = GLES20.glGetAttribLocation(program, "aPos")
        texLoc = GLES20.glGetAttribLocation(program, "aTex")
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        texture = tex[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun draw(frame: Bitmap, presentationTimeNs: Long) {
        GLES20.glViewport(0, 0, size.encodedWidth, size.encodedHeight)
        GLES20.glClearColor(1f, 1f, 1f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        // GL viewport origin is bottom-left.
        val bottom = size.encodedHeight - (size.contentTop + size.contentHeight)
        GLES20.glViewport(size.contentLeft, bottom, size.contentWidth, size.contentHeight)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, frame, 0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadPos)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, quadTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(display, eglSurface, presentationTimeNs)
        check(EGL14.eglSwapBuffers(display, eglSurface)) { "eglSwapBuffers failed" }
    }

    fun release() {
        runCatching { GLES20.glDeleteTextures(1, intArrayOf(texture), 0) }
        runCatching { GLES20.glDeleteProgram(program) }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, eglSurface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        EGL14.eglTerminate(display)
    }

    private fun linkProgram(vertex: String, fragment: String): Int {
        fun compile(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}" }
            return shader
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, compile(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(prog, compile(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(prog)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}" }
        return prog
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142

        fun floatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(values)
                position(0)
            }
    }
}

/**
 * Android MediaCodec H.264 (AVC) + MediaMuxer MP4 streaming encoder.
 * Frames are rendered into the codec's input surface with OpenGL ES ([EglFrameRenderer]) and
 * carry their own presentation timestamps. Must be used from a single thread (EGL context).
 */
class Mp4VideoEncoder(
    private val outputFile: File,
    width: Int,
    height: Int,
    private val fps: Int,
    bitRate: Int = (width * height * 4).coerceIn(1_500_000, 16_000_000),
) : VideoFrameSink {

    /** Encoded size: exactly the requested size when supported (see [EncoderFrameSize]). */
    val frameSize: EncoderFrameSize = chooseFrameSize(width, height)
    private val alignedWidth: Int get() = frameSize.encodedWidth
    private val alignedHeight: Int get() = frameSize.encodedHeight

    private val codec: MediaCodec
    private val inputSurface: android.view.Surface
    private val renderer: EglFrameRenderer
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
        renderer = EglFrameRenderer(inputSurface, frameSize)
        codec.start()
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long) {
        val monotonicPts = if (presentationTimeUs <= lastPtsUs) lastPtsUs + (1_000_000L / max(1, fps)) else presentationTimeUs
        lastPtsUs = monotonicPts

        renderer.draw(frameBitmap, monotonicPts * 1_000L)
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
            runCatching { renderer.release() }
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
        private fun avcVideoCapabilities(): List<MediaCodecInfo.VideoCapabilities> = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
                .mapNotNull { runCatching { it.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities }.getOrNull() }
        }.getOrDefault(emptyList())

        fun chooseFrameSize(width: Int, height: Int): EncoderFrameSize {
            val caps = avcVideoCapabilities().firstOrNull()
            return EncoderFrameSize.choose(
                requestedWidth = width,
                requestedHeight = height,
                widthAlignment = caps?.widthAlignment ?: 16,
                heightAlignment = caps?.heightAlignment ?: 16,
                isSupported = { w, h -> caps == null || runCatching { caps.isSizeSupported(w, h) }.getOrDefault(false) },
            )
        }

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
        /**
         * Sequence ids of the commands made while recording (STUDIO_SPEC T01). Null = the whole process.
         * Edits outside the recorded intervals are still applied, so the artwork stays complete, but no
         * frame is sampled for them: a paused stretch appears as one jump, never as replayed drawing.
         */
        recordedSequenceIds: Set<Long>? = null,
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
        val sampledSteps = if (recordedSequenceIds == null) {
            TimelapsePlayer.computeSampledStepIndices(replayable.size, bodyFrames)
        } else {
            val eligible = replayable.indices.filter { replayable[it].sequenceId in recordedSequenceIds }.map { it + 1 }
            TimelapsePlayer.sampleSteps(eligible, bodyFrames)
        }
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

            // Edits after the last sampled step (e.g. made while paused) still belong to the artwork.
            if (!isCancelled() && appliedCount < replayable.size) {
                while (appliedCount < replayable.size) {
                    DocumentCommandApplier.applyInPlace(layers, replayable[appliedCount], canvasWidthPx, canvasHeightPx)
                    appliedCount++
                }
                val finalComposite = LayerCompositor.composite(
                    widthPx = canvasWidthPx,
                    heightPx = canvasHeightPx,
                    layers = layers,
                    backgroundColorArgb = Color.WHITE,
                    excludePrivateAndRef = true,
                )
                lastRenderedScaled?.recycle()
                lastRenderedScaled = letterboxToResolution(finalComposite, effectiveRes.widthPx, effectiveRes.heightPx)
                finalComposite.recycle()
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

/**
 * Playback speed chosen when saving a timelapse (owner request 2026-12-06): "N배속" means the video
 * lasts the drawing time divided by N. Drawing time is the time between edits with long breaks cut
 * to [IDLE_CAP_MS], so a coffee break does not stretch the video.
 */
object TimelapseSpeed {
    const val IDLE_CAP_MS = 10_000L
    const val AUTO_SECONDS = 15

    /** Speeds offered in the save panel; null = automatic (15 s, as before). */
    val OPTIONS: List<Int?> = listOf(null, 10, 30, 60, 120, 300)

    fun label(speed: Int?): String = if (speed == null) "자동 (${AUTO_SECONDS}초)" else "${speed}배속"

    /** Drawing time of edits stamped at [timestampsMs] (any order), with breaks capped. */
    fun activeDrawingMs(timestampsMs: List<Long>, idleCapMs: Long = IDLE_CAP_MS): Long {
        if (timestampsMs.size < 2) return 0L
        val sorted = timestampsMs.sorted()
        var total = 0L
        for (i in 1 until sorted.size) total += minOf(sorted[i] - sorted[i - 1], idleCapMs)
        return total
    }

    /** Video length in whole seconds for [speed], kept inside the exporter's 5..300 s range. */
    fun durationSeconds(activeMs: Long, speed: Int?): Int {
        if (speed == null) return AUTO_SECONDS
        val seconds = kotlin.math.ceil(activeMs / 1000.0 / speed.coerceAtLeast(1)).toInt()
        return seconds.coerceIn(5, 300)
    }
}
