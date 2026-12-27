package com.pashkite.artium.core.drawing.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.pashkite.artium.core.drawing.timelapse.Mp4VideoEncoder
import com.pashkite.artium.core.drawing.timelapse.VideoFrameSink
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.Balloon
import com.pashkite.artium.core.model.BalloonShape
import com.pashkite.artium.core.model.PanelSpec
import com.pashkite.artium.core.model.TextLook
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.Vec2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ==================== WEBTOON ENGINE (STUDIO_SPEC S17; B19) ====================

@Serializable
enum class ScreentonePattern {
    DOT_GRID,
    HORIZONTAL_LINES,
    DIAGONAL_HATCH,
    CROSSHATCH,
}

@Serializable
enum class SpeechBubbleStyle {
    ELLIPSE,
    ROUNDED_RECT,
    SHOUT_SPIKY,
    THOUGHT_CLOUD,
}

@Serializable
data class WebtoonPanel(
    val id: String = ArtiumId.newUuid(),
    val bounds: RectFModel,
    val borderWidthPx: Float = 4f,
    val borderColorArgb: Long = 0xFF1A1A1A,
    val backgroundColorArgb: Long = 0xFFFFFFFF,
    val screentone: ScreentonePattern? = null,
    val screentoneDensityPx: Int = 12,
)

@Serializable
data class SpeechBubble(
    val id: String = ArtiumId.newUuid(),
    val bounds: RectFModel,
    val tailTip: Vec2? = null,
    val style: SpeechBubbleStyle = SpeechBubbleStyle.ELLIPSE,
    val textKo: String = "",
    val fontSizePx: Float = 28f,
    val textColorArgb: Long = 0xFF111111,
)

@Serializable
data class WebtoonDocument(
    val widthPx: Int = 800,
    val heightPx: Int = 6400,
    val sliceHeightPx: Int = 1280,
    val panels: List<WebtoonPanel> = emptyList(),
    val bubbles: List<SpeechBubble> = emptyList(),
)

/**
 * Webtoon panel frame renderer, procedural screentone generator, Korean speech bubble renderer,
 * and vertical scroll sliced PNG exporter (STUDIO_SPEC S17; B19).
 */
object WebtoonEngine {

    fun renderOverlayToBitmap(doc: WebtoonDocument, baseArtwork: Bitmap? = null): Bitmap {
        val out = Bitmap.createBitmap(doc.widthPx, doc.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        // Draw panels with clipping & optional procedural screentones
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        for (panel in doc.panels) {
            val rectF = RectF(panel.bounds.left, panel.bounds.top, panel.bounds.right, panel.bounds.bottom)
            fillPaint.color = panel.backgroundColorArgb.toInt()
            canvas.drawRect(rectF, fillPaint)

            canvas.save()
            canvas.clipRect(rectF)
            if (baseArtwork != null) {
                canvas.drawBitmap(baseArtwork, 0f, 0f, null)
            }
            if (panel.screentone != null) {
                drawScreentone(canvas, rectF, panel.screentone, panel.screentoneDensityPx.coerceIn(6, 48))
            }
            canvas.restore()

            borderPaint.color = panel.borderColorArgb.toInt()
            borderPaint.strokeWidth = panel.borderWidthPx
            canvas.drawRect(rectF, borderPaint)
        }

        if (doc.panels.isEmpty() && baseArtwork != null) {
            canvas.drawBitmap(baseArtwork, 0f, 0f, null)
        }

        // Draw Korean speech bubbles + tails
        for (bubble in doc.bubbles) {
            drawSpeechBubble(canvas, bubble)
        }
        return out
    }

    /**
     * Transparent layer with the panel layout for drawing under: white gutters outside the panels,
     * panel borders and screentones. Put it above the drawing layers.
     */
    fun renderFrameLayer(doc: WebtoonDocument): Bitmap {
        val out = Bitmap.createBitmap(doc.widthPx, doc.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (doc.panels.isEmpty()) return out
        // Gutters: everything outside the panels is white; the panels are cut back out.
        canvas.drawColor(Color.WHITE)
        val clear = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) }
        for (p in doc.panels) canvas.drawRect(p.bounds.left, p.bounds.top, p.bounds.right, p.bounds.bottom, clear)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (panel in doc.panels) {
            val rectF = RectF(panel.bounds.left, panel.bounds.top, panel.bounds.right, panel.bounds.bottom)
            if (panel.screentone != null) {
                canvas.save()
                canvas.clipRect(rectF)
                drawScreentone(canvas, rectF, panel.screentone, panel.screentoneDensityPx.coerceIn(6, 48))
                canvas.restore()
            }
            borderPaint.color = panel.borderColorArgb.toInt()
            borderPaint.strokeWidth = panel.borderWidthPx
            canvas.drawRect(rectF, borderPaint)
        }
        return out
    }

    /** The layout on white, [width] pixels wide. */
    fun renderPreview(doc: WebtoonDocument, width: Int): Bitmap {
        val k = width / doc.widthPx.toFloat()
        val out = Bitmap.createBitmap(width, max(1, (doc.heightPx * k).roundToInt()), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.scale(k, k)
        for (p in doc.panels) p.screentone?.let {
            val r = RectF(p.bounds.left, p.bounds.top, p.bounds.right, p.bounds.bottom)
            canvas.save(); canvas.clipRect(r); drawScreentone(canvas, r, it, p.screentoneDensityPx.coerceIn(6, 48)); canvas.restore()
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (p in doc.panels) canvas.drawRect(p.bounds.left, p.bounds.top, p.bounds.right, p.bounds.bottom, line.apply { strokeWidth = p.borderWidthPx; color = p.borderColorArgb.toInt() })
        for (b in doc.bubbles) drawSpeechBubble(canvas, b)
        return out
    }

    /** Transparent layer with only the speech bubbles. */
    fun renderBubbleLayer(doc: WebtoonDocument): Bitmap {
        val out = Bitmap.createBitmap(doc.widthPx, doc.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        for (bubble in doc.bubbles) drawSpeechBubble(canvas, bubble)
        return out
    }

    /** Cuts a tall picture into slices of at most [sliceHeightPx] (the last one may be shorter). */
    fun sliceBitmaps(rendered: Bitmap, sliceHeightPx: Int): List<Bitmap> {
        val safe = max(64, sliceHeightPx)
        val out = ArrayList<Bitmap>()
        var y = 0
        while (y < rendered.height) {
            val h = min(safe, rendered.height - y)
            out += Bitmap.createBitmap(rendered, 0, y, rendered.width, h)
            y += h
        }
        return out
    }

    fun exportVerticalSlices(
        renderedWebtoon: Bitmap,
        outputDir: File,
        sliceHeightPx: Int = 1280,
        prefix: String = "webtoon_slice",
    ): List<File> {
        outputDir.mkdirs()
        val files = mutableListOf<File>()
        val safeSliceH = max(64, sliceHeightPx)
        var y = 0
        var index = 1
        while (y < renderedWebtoon.height) {
            val h = min(safeSliceH, renderedWebtoon.height - y)
            val slice = Bitmap.createBitmap(renderedWebtoon, 0, y, renderedWebtoon.width, h)
            val file = File(outputDir, "${prefix}_${"%03d".format(index)}.png")
            FileOutputStream(file).use { fos ->
                slice.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            slice.recycle()
            files += file
            y += h
            index++
        }
        return files
    }

    private fun drawScreentone(canvas: Canvas, rect: RectF, pattern: ScreentonePattern, spacing: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 20, 20, 20)
            strokeWidth = 1.5f
        }
        val x0 = rect.left.roundToInt()
        val x1 = rect.right.roundToInt()
        val y0 = rect.top.roundToInt()
        val y1 = rect.bottom.roundToInt()
        when (pattern) {
            ScreentonePattern.DOT_GRID -> {
                paint.style = Paint.Style.FILL
                val r = max(1.2f, spacing * 0.22f)
                var y = y0
                while (y <= y1) {
                    var x = x0
                    while (x <= x1) {
                        canvas.drawCircle(x.toFloat(), y.toFloat(), r, paint)
                        x += spacing
                    }
                    y += spacing
                }
            }
            ScreentonePattern.HORIZONTAL_LINES -> {
                var y = y0
                while (y <= y1) {
                    canvas.drawLine(rect.left, y.toFloat(), rect.right, y.toFloat(), paint)
                    y += spacing
                }
            }
            ScreentonePattern.DIAGONAL_HATCH -> {
                var offset = -(y1 - y0)
                while (offset < (x1 - x0) + (y1 - y0)) {
                    canvas.drawLine(x0 + offset.toFloat(), y0.toFloat(), x0 + offset - (y1 - y0).toFloat(), y1.toFloat(), paint)
                    offset += spacing
                }
            }
            ScreentonePattern.CROSSHATCH -> {
                drawScreentone(canvas, rect, ScreentonePattern.DIAGONAL_HATCH, spacing)
                var offset = -(y1 - y0)
                while (offset < (x1 - x0) + (y1 - y0)) {
                    canvas.drawLine(x0 + offset.toFloat(), y0.toFloat(), x0 + offset + (y1 - y0).toFloat(), y1.toFloat(), paint)
                    offset += spacing
                }
            }
        }
    }

    private fun drawSpeechBubble(canvas: Canvas, bubble: SpeechBubble) = com.pashkite.artium.core.drawing.tools.Lettering.draw(canvas, lettering(bubble))

    /** The bubble as a text layer has it, so that it can be changed after it is on the canvas. */
    fun lettering(b: SpeechBubble): com.pashkite.artium.core.drawing.layer.TextLayerContent {
        val shape = when (b.style) {
            SpeechBubbleStyle.ELLIPSE -> BalloonShape.OVAL
            SpeechBubbleStyle.ROUNDED_RECT -> BalloonShape.ROUND
            SpeechBubbleStyle.SHOUT_SPIKY -> BalloonShape.SHOUT
            SpeechBubbleStyle.THOUGHT_CLOUD -> BalloonShape.THOUGHT
        }
        return com.pashkite.artium.core.drawing.layer.TextLayerContent(
            text = b.textKo, position = Vec2((b.bounds.left + b.bounds.right) / 2, (b.bounds.top + b.bounds.bottom) / 2), fontSizePx = b.fontSizePx, colorArgb = b.textColorArgb,
            look = TextLook(lineSpacing = 1.25f, balloon = Balloon(shape, (b.bounds.right - b.bounds.left) / 2, (b.bounds.bottom - b.bounds.top) / 2, b.tailTip, lineWidthPx = 3f)),
        )
    }

    fun panels(doc: WebtoonDocument) = PanelSpec(
        frames = doc.panels.map { p -> com.pashkite.artium.core.drawing.tools.Panels.box(p.bounds.left, p.bounds.top, p.bounds.right, p.bounds.bottom) },
        borderPx = doc.panels.firstOrNull()?.borderWidthPx ?: 4f, borderArgb = doc.panels.firstOrNull()?.borderColorArgb ?: 0xFF1A1A1A,
    )
}

// ==================== FRAME-BY-FRAME ANIMATION (STUDIO_SPEC S18; UI20) ====================
// Strictly separate from TimelapseController per PROJECT.md & STUDIO_SPEC!

data class AnimationFrame(
    val id: String = ArtiumId.newUuid(),
    val bitmap: Bitmap,
    val label: String = "",
)

data class AnimationTimelineState(
    val widthPx: Int = 512,
    val heightPx: Int = 512,
    val frames: List<AnimationFrame> = emptyList(),
    val currentFrameIndex: Int = 0,
    val fps: Int = 12,
    val onionSkinEnabled: Boolean = true,
    val onionSkinPrevAlpha: Float = 0.30f,
    val onionSkinNextAlpha: Float = 0.20f,
    val isPlaying: Boolean = false,
)

/**
 * Independent frame-by-frame animation timeline controller supporting >=24 frames,
 * 1-24 fps, onion skinning, PNG sequence export, pure-Kotlin GIF89a export, and MP4 export.
 */
class AnimationTimelineController(
    widthPx: Int = 512,
    heightPx: Int = 512,
    initialFrameCount: Int = 1,
    private val onEdited: () -> Unit = {},
    private val onRejected: (String) -> Unit = {},
) {
    private fun fits(width: Int, height: Int, count: Int): Boolean {
        val limit = Runtime.getRuntime().maxMemory().coerceIn(128L * 1024 * 1024, 512L * 1024 * 1024)
        return width in 1..8192 && height in 1..8192 && width.toLong() * height <= 4096L * 4096 &&
            count in 1..240 && width.toLong() * height * count * 4 <= limit
    }

    private fun rejectFrame() { onRejected("현재 프레임 크기와 개수로는 기기 메모리가 부족합니다. 프레임 수 또는 크기를 줄여 주세요.") }

    private val _state = MutableStateFlow(
        AnimationTimelineState(
            widthPx = widthPx,
            heightPx = heightPx,
            frames = List(max(1, initialFrameCount)) { idx ->
                AnimationFrame(
                    bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888),
                    label = "프레임 ${idx + 1}",
                )
            },
        ),
    )
    val state: StateFlow<AnimationTimelineState> = _state.asStateFlow()

    fun addFrame(afterIndex: Int = _state.value.currentFrameIndex): Int {
        val s = _state.value
        if (!fits(s.widthPx, s.heightPx, s.frames.size + 1)) { rejectFrame(); return s.currentFrameIndex }
        val insertAt = (afterIndex + 1).coerceIn(0, s.frames.size)
        val mutable = s.frames.toMutableList()
        mutable.add(
            insertAt,
            AnimationFrame(
                bitmap = Bitmap.createBitmap(s.widthPx, s.heightPx, Bitmap.Config.ARGB_8888),
                label = "프레임 ${mutable.size + 1}",
            ),
        )
        _state.value = s.copy(frames = mutable, currentFrameIndex = insertAt)
        onEdited()
        return insertAt
    }

    fun duplicateCurrentFrame(): Int {
        val s = _state.value
        if (s.frames.isEmpty() || !fits(s.widthPx, s.heightPx, s.frames.size + 1)) { rejectFrame(); return s.currentFrameIndex }
        val current = s.frames[s.currentFrameIndex]
        val copyBmp = current.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val insertAt = s.currentFrameIndex + 1
        val mutable = s.frames.toMutableList()
        mutable.add(insertAt, AnimationFrame(bitmap = copyBmp, label = "${current.label} 복사"))
        _state.value = s.copy(frames = mutable, currentFrameIndex = insertAt)
        onEdited()
        return insertAt
    }

    fun deleteFrame(index: Int) {
        val s = _state.value
        if (s.frames.size <= 1 || index !in s.frames.indices) return
        val mutable = s.frames.toMutableList()
        mutable.removeAt(index)
        _state.value = s.copy(
            frames = mutable,
            currentFrameIndex = s.currentFrameIndex.coerceIn(0, mutable.lastIndex),
        )
        onEdited()
    }

    fun selectFrame(index: Int) {
        val s = _state.value
        if (index in s.frames.indices) {
            _state.value = s.copy(currentFrameIndex = index)
        }
    }

    fun setFps(fps: Int) {
        val next = fps.coerceIn(1, 24)
        if (_state.value.fps != next) { _state.value = _state.value.copy(fps = next); onEdited() }
    }

    /** Replaces a frame's picture (scaled to the frame size if needed). */
    fun setFrameBitmap(index: Int, bitmap: Bitmap) {
        val s = _state.value
        if (index !in s.frames.indices) return
        val fitted = if (bitmap.width == s.widthPx && bitmap.height == s.heightPx) {
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createScaledBitmap(bitmap, s.widthPx, s.heightPx, true)
        }
        val frames = s.frames.toMutableList()
        frames[index] = frames[index].copy(bitmap = fitted)
        _state.value = s.copy(frames = frames)
        onEdited()
    }

    /** Replaces the whole timeline (used when an artwork with saved frames is opened). */
    fun restore(widthPx: Int, heightPx: Int, frames: List<AnimationFrame>, fps: Int, onionSkin: Boolean) {
        if (frames.isEmpty()) return
        _state.value = AnimationTimelineState(
            widthPx = widthPx,
            heightPx = heightPx,
            frames = frames,
            currentFrameIndex = 0,
            fps = fps.coerceIn(1, 24),
            onionSkinEnabled = onionSkin,
        )
    }

    /** Changes the frame size, scaling every existing frame. */
    fun resize(widthPx: Int, heightPx: Int): Boolean {
        val s = _state.value
        if (s.widthPx == widthPx && s.heightPx == heightPx) return true
        if (!fits(widthPx, heightPx, s.frames.size)) { rejectFrame(); return false }
        _state.value = s.copy(
            widthPx = widthPx,
            heightPx = heightPx,
            frames = s.frames.map { it.copy(bitmap = Bitmap.createScaledBitmap(it.bitmap, widthPx, heightPx, true)) },
        )
        onEdited()
        return true
    }

    fun setOnionSkin(enabled: Boolean) {
        if (_state.value.onionSkinEnabled != enabled) { _state.value = _state.value.copy(onionSkinEnabled = enabled); onEdited() }
    }

    /**
     * Renders the current frame with optional red-tinted previous frame and blue-tinted next frame onion skin.
     */
    fun renderCurrentWithOnionSkin(): Bitmap {
        val s = _state.value
        val out = Bitmap.createBitmap(s.widthPx, s.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        if (s.onionSkinEnabled) {
            if (s.currentFrameIndex > 0) {
                val prevPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (s.onionSkinPrevAlpha * 255f).roundToInt().coerceIn(0, 255)
                }
                canvas.drawBitmap(s.frames[s.currentFrameIndex - 1].bitmap, 0f, 0f, prevPaint)
            }
            if (s.currentFrameIndex + 1 < s.frames.size) {
                val nextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (s.onionSkinNextAlpha * 255f).roundToInt().coerceIn(0, 255)
                }
                canvas.drawBitmap(s.frames[s.currentFrameIndex + 1].bitmap, 0f, 0f, nextPaint)
            }
        }
        canvas.drawBitmap(s.frames[s.currentFrameIndex].bitmap, 0f, 0f, null)
        return out
    }

    fun exportPngSequence(outputDir: File, prefix: String = "frame"): List<File> {
        outputDir.mkdirs()
        return _state.value.frames.mapIndexed { idx, frame ->
            val file = File(outputDir, "${prefix}_${"%04d".format(idx + 1)}.png")
            val flat = flattenOnWhite(frame.bitmap)
            FileOutputStream(file).use { fos -> flat.compress(Bitmap.CompressFormat.PNG, 100, fos) }
            flat.recycle()
            file
        }
    }

    fun exportAnimatedGif(outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        val s = _state.value
        val delayCs = max(4, (100f / s.fps).roundToInt())
        val flattened = s.frames.map { flattenOnWhite(it.bitmap) }
        try {
            SimpleGif89aEncoder.encode(flattened, delayCentiseconds = delayCs, outputFile = outputFile)
        } finally {
            flattened.forEach { it.recycle() }
        }
        return outputFile
    }

    fun exportMp4(
        outputFile: File,
        sinkFactory: (File, Int, Int, Int) -> VideoFrameSink = { f, w, h, fps -> Mp4VideoEncoder(f, w, h, fps) },
    ): File {
        val s = _state.value
        val frameUs = 1_000_000L / s.fps.toLong()
        sinkFactory(outputFile, s.widthPx, s.heightPx, s.fps).use { sink ->
            s.frames.forEachIndexed { idx, frame ->
                val flat = flattenOnWhite(frame.bitmap)
                sink.writeFrame(flat, idx * frameUs)
                flat.recycle()
            }
            sink.finish()
        }
        return outputFile
    }

    private fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }
}

/**
 * Pure-Kotlin GIF89a animated encoder using a 6x6x6 web-safe 216-color palette
 * and uncompressed-reset LZW blocks for zero external dependencies and deterministic output.
 */
object SimpleGif89aEncoder {
    fun encode(frames: List<Bitmap>, delayCentiseconds: Int, outputFile: File) {
        require(frames.isNotEmpty()) { "At least 1 frame required for GIF export" }
        val w = frames.first().width
        val h = frames.first().height

        BufferedOutputStream(FileOutputStream(outputFile)).use { out ->
            // Header
            out.write("GIF89a".toByteArray(Charsets.US_ASCII))
            // Logical Screen Descriptor
            writeShortLE(out, w)
            writeShortLE(out, h)
            out.write(0xF7) // Global Color Table Flag (1), Color Res (7), Sort (0), Size (7 -> 256 colors)
            out.write(0) // Background color index
            out.write(0) // Pixel aspect ratio

            // 256-entry Global Color Table (6x6x6 RGB cube + 40 grayscale)
            for (r in 0 until 6) {
                for (g in 0 until 6) {
                    for (b in 0 until 6) {
                        out.write(r * 51)
                        out.write(g * 51)
                        out.write(b * 51)
                    }
                }
            }
            for (i in 216 until 256) {
                val v = ((i - 216) * 255) / 39
                out.write(v); out.write(v); out.write(v)
            }

            // NETSCAPE2.0 looping extension (infinite loop)
            out.write(0x21); out.write(0xFF); out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3); out.write(1); writeShortLE(out, 0); out.write(0)

            val pixels = IntArray(w * h)
            for (frame in frames) {
                val src = if (frame.width == w && frame.height == h) frame else Bitmap.createScaledBitmap(frame, w, h, true)
                src.getPixels(pixels, 0, w, 0, 0, w, h)
                if (src !== frame) src.recycle()

                // Graphic Control Extension
                out.write(0x21); out.write(0xF9); out.write(4)
                out.write(0x04) // disposal method = 1
                writeShortLE(out, delayCentiseconds.coerceIn(2, 65535))
                out.write(0) // transparent index
                out.write(0)

                // Image Descriptor
                out.write(0x2C)
                writeShortLE(out, 0); writeShortLE(out, 0)
                writeShortLE(out, w); writeShortLE(out, h)
                out.write(0) // no local color table

                // Image Data (LZW min code size = 8)
                out.write(8)
                writeLzwClearCoded(out, pixels)
                out.write(0) // block terminator
            }
            out.write(0x3B) // Trailer
        }
    }

    private fun writeLzwClearCoded(out: BufferedOutputStream, pixels: IntArray) {
        val clearCode = 256
        val endCode = 257
        val block = ByteArray(255)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        fun emit9Bit(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += 9
            while (bitCount >= 8) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
                if (blockLen == 254) flushBlock()
            }
        }

        emit9Bit(clearCode)
        var emittedSinceClear = 0
        for (p in pixels) {
            val r = (((p shr 16) and 0xFF) * 5 + 127) / 255
            val g = (((p shr 8) and 0xFF) * 5 + 127) / 255
            val b = ((p and 0xFF) * 5 + 127) / 255
            val idx = r * 36 + g * 6 + b
            emit9Bit(idx)
            emittedSinceClear++
            if (emittedSinceClear == 250) {
                emit9Bit(clearCode)
                emittedSinceClear = 0
            }
        }
        emit9Bit(endCode)
        if (bitCount > 0) {
            block[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushBlock()
    }

    private fun writeShortLE(out: BufferedOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }
}

/** Animation timeline settings and frame list as saved inside an .artium file (frame pictures are separate PNG parts). */
@Serializable
data class SavedAnimationMeta(
    val widthPx: Int,
    val heightPx: Int,
    val fps: Int,
    val onionSkin: Boolean,
    val frames: List<SavedAnimationFrame>,
)

@Serializable
data class SavedAnimationFrame(val id: String, val label: String)

/** Byte encodings of the webtoon layout and animation settings for the document's extra parts. */
object DocumentExtrasCodec {
    fun encodeWebtoon(doc: WebtoonDocument): ByteArray =
        com.pashkite.artium.core.model.ArtiumJson.encodeToString(WebtoonDocument.serializer(), doc).toByteArray(Charsets.UTF_8)

    fun decodeWebtoon(bytes: ByteArray): WebtoonDocument? = runCatching {
        com.pashkite.artium.core.model.ArtiumJson.decodeFromString(WebtoonDocument.serializer(), bytes.toString(Charsets.UTF_8))
    }.getOrNull()

    /** Prepare all frame pixels before the editor replaces its current document. */
    fun prepareAnimation(extras: Map<String, ByteArray>, width: Int, height: Int): AnimationTimelineState {
        val raw = extras["animation.json"]
        if (raw == null) {
            return AnimationTimelineState(widthPx = width, heightPx = height, frames = listOf(
                AnimationFrame(bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888), label = "프레임 1"),
            ))
        }
        val meta = decodeAnimation(raw) ?: error("애니메이션 정보가 손상되었습니다")
        require(meta.frames.isNotEmpty()) { "애니메이션 프레임 목록이 비어 있습니다" }
        val frames = mutableListOf<AnimationFrame>()
        try {
            val options = android.graphics.BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            for (frame in meta.frames) {
                val bytes = extras["animation/${frame.id}.png"] ?: error("애니메이션 프레임 누락: ${frame.id}")
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    ?: error("애니메이션 프레임 디코딩 실패: ${frame.id}")
                frames += AnimationFrame(frame.id, bitmap, frame.label)
                require(bitmap.width == meta.widthPx && bitmap.height == meta.heightPx) { "애니메이션 프레임 크기 불일치" }
            }
            return AnimationTimelineState(widthPx = meta.widthPx, heightPx = meta.heightPx, frames = frames,
                fps = meta.fps, onionSkinEnabled = meta.onionSkin)
        } catch (t: Throwable) {
            frames.forEach { it.bitmap.recycle() }
            throw t
        }
    }

    fun encodeAnimation(meta: SavedAnimationMeta): ByteArray =
        com.pashkite.artium.core.model.ArtiumJson.encodeToString(SavedAnimationMeta.serializer(), meta).toByteArray(Charsets.UTF_8)

    fun decodeAnimation(bytes: ByteArray): SavedAnimationMeta? = runCatching {
        com.pashkite.artium.core.model.ArtiumJson.decodeFromString(SavedAnimationMeta.serializer(), bytes.toString(Charsets.UTF_8))
    }.getOrNull()
}
