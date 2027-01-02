package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * ADR-0117: pre-rendered grain for version-3 pencil and texture strokes. Version 2 drew up to 48
 * (pencil) or 24 (texture) small circles per stamp; version 3 draws the stamp's oval once with a
 * repeating grain tile as its alpha, so a stamp costs one or two draw calls whatever its size.
 *
 * Both tiles are made once per process and only read afterwards.
 */
internal object GrainTiles {
    /** Paper tile size in document pixels. The tooth repeats with this period. */
    const val PAPER_PERIOD = 255

    /** Pressure steps of the paper tiles: the graphite threshold moves 1/32 of its range per step. */
    const val PRESSURE_LEVELS = 32

    // Cell sizes divide the period exactly (150 and 50 cells), so the tile has no seam.
    private const val FINE_CELLS = 150
    private const val COARSE_CELLS = 50

    private fun hash(ix: Int, iy: Int): Float {
        var h = ix * 374761393 + iy * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun periodicNoise(x: Float, y: Float, cells: Int): Float {
        val cell = PAPER_PERIOD.toFloat() / cells
        val gx = x / cell
        val gy = y / cell
        val fx0 = floor(gx)
        val fy0 = floor(gy)
        val ix = Math.floorMod(fx0.toInt(), cells)
        val iy = Math.floorMod(fy0.toInt(), cells)
        val ix1 = (ix + 1) % cells
        val iy1 = (iy + 1) % cells
        val fx = gx - fx0
        val fy = gy - fy0
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val top = hash(ix, iy) + (hash(ix1, iy) - hash(ix, iy)) * sx
        val bottom = hash(ix, iy1) + (hash(ix1, iy1) - hash(ix, iy1)) * sx
        return top + (bottom - top) * sy
    }

    /**
     * The paper's tooth for version-3 pencil: the same two octaves as [PaperGrain.tooth] (cells 1.7 px
     * and 5.1 px instead of 5.3 px), wrapped every [PAPER_PERIOD] px. Fixed to the document, so
     * overlapping strokes meet the same bumps.
     */
    fun periodicTooth(x: Float, y: Float): Float =
        0.72f * periodicNoise(x, y, FINE_CELLS) + 0.28f * periodicNoise(x + 31.7f, y - 12.3f, COARSE_CELLS)

    /** Tooth at each texel centre, row by row. */
    private val tooth: FloatArray by lazy {
        FloatArray(PAPER_PERIOD * PAPER_PERIOD) { i ->
            periodicTooth((i % PAPER_PERIOD) + 0.5f, (i / PAPER_PERIOD) + 0.5f)
        }
    }

    /** Pressure step for [pressure] (0..1). */
    fun pressureLevel(pressure: Float): Int = (pressure.coerceIn(0f, 1f) * (PRESSURE_LEVELS - 1)).roundToInt()

    private val paperTiles = arrayOfNulls<Bitmap>(PRESSURE_LEVELS)

    /**
     * Alpha tile of where graphite sticks at pressure step [level]: [PaperGrain.coverage] of the tooth
     * against [PaperGrain.threshold], as 0..255.
     */
    fun paperTile(level: Int): Bitmap = synchronized(paperTiles) {
        paperTiles[level] ?: run {
            val threshold = PaperGrain.threshold(level / (PRESSURE_LEVELS - 1f))
            val t = tooth
            val bmp = Bitmap.createBitmap(PAPER_PERIOD, PAPER_PERIOD, Bitmap.Config.ALPHA_8)
            val stride = bmp.rowBytes
            val bytes = ByteArray(stride * PAPER_PERIOD)
            for (row in 0 until PAPER_PERIOD) for (col in 0 until PAPER_PERIOD) {
                bytes[row * stride + col] = (PaperGrain.coverage(t[row * PAPER_PERIOD + col], threshold) * 255f).roundToInt().toByte()
            }
            bmp.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
            paperTiles[level] = bmp
            bmp
        }
    }

    /** Speckle tile size in pixels; it is scaled to the dot size of each stamp. */
    const val SPECKLE_SIZE = 256

    /** Dot radius in the speckle tile. */
    const val SPECKLE_DOT_RADIUS = 4f

    /** Sum of dot areas over tile area: how much of the tile one layer of dots covers. */
    const val SPECKLE_COVER = 1f

    /**
     * Random dots with the version-2 texture grain's alpha spread (0.35..0.90), wrapped at the edges so
     * the tile repeats without a seam. Fixed seed, so every run makes the same tile.
     */
    val speckleTile: Bitmap by lazy {
        val size = SPECKLE_SIZE
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val r = SPECKLE_DOT_RADIUS
        val count = (SPECKLE_COVER * size * size / (Math.PI * r * r)).roundToInt()
        val rng = java.util.Random(0x5EED_6A41L)
        repeat(count) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            paint.color = Color.argb(((0.35f + rng.nextFloat() * 0.55f) * 255f).roundToInt(), 255, 255, 255)
            for (dx in -1..1) for (dy in -1..1) {
                val cx = x + dx * size
                val cy = y + dy * size
                if (cx + r >= 0f && cx - r <= size && cy + r >= 0f && cy - r <= size) canvas.drawCircle(cx, cy, r, paint)
            }
        }
        bmp
    }
}

/**
 * Draws the grain of one version-3 pencil or texture stroke. One per stroke render: it owns its paint,
 * shaders and matrix, and only reads the shared tiles.
 */
internal class GrainStamper(baseColor: Int, alphaLock: Boolean, private val seedBase: Long) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        style = Paint.Style.FILL
        // The tile gives the alpha; the stroke colour replaces whatever colour the tile has.
        colorFilter = PorterDuffColorFilter(baseColor or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN)
        if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val paperShaders = arrayOfNulls<BitmapShader>(GrainTiles.PRESSURE_LEVELS)
    private var speckleShader: BitmapShader? = null
    private val local = Matrix()

    private fun paperShader(level: Int): BitmapShader = paperShaders[level]
        ?: BitmapShader(GrainTiles.paperTile(level), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also { paperShaders[level] = it }

    private fun speckle(): BitmapShader = speckleShader
        ?: BitmapShader(GrainTiles.speckleTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also { speckleShader = it }

    /**
     * Fills the oval (x, y, [majorR], [minorR], [angleDeg]) with [shader], whose tile is placed in
     * document space by [tileToDoc] (tile pixels → document pixels).
     */
    private fun oval(canvas: Canvas, x: Float, y: Float, majorR: Float, minorR: Float, angleDeg: Float, shader: BitmapShader, tileToDoc: Matrix?) {
        paint.shader = shader
        if (abs(majorR - minorR) < 0.25f) {
            if (tileToDoc == null) local.reset() else local.set(tileToDoc)
            shader.setLocalMatrix(local)
            canvas.drawCircle(x, y, majorR, paint)
            return
        }
        // The canvas is moved to the stamp and turned; undo that for the tile so it stays put on the
        // document: local = (translate(x, y) · rotate(angle))⁻¹ · tileToDoc.
        if (tileToDoc == null) local.reset() else local.set(tileToDoc)
        local.postTranslate(-x, -y)
        local.postRotate(-angleDeg)
        shader.setLocalMatrix(local)
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angleDeg)
        canvas.drawOval(-majorR, -minorR, majorR, minorR, paint)
        canvas.restore()
    }

    /**
     * Graphite on paper (version-2 pencil's grains, averaged): the stamp's whole footprint takes the
     * paper tile for this pressure, at the alpha that version 2's random dots left on average.
     */
    fun paper(canvas: Canvas, x: Float, y: Float, fp: TiltFootprint, clampedAlpha: Int, pressure: Float) {
        val a = fp.majorRadiusPx
        val b = fp.minorRadiusPx
        val ab = max(a * b, 0.01f)
        // Version 2: n dots of mean area π·0.363 px² at mean alpha 0.475 inside an ellipse of area π·a·b.
        val n = (ab * 1.1f).roundToInt().coerceIn(4, 48)
        val share = (n * 0.3633f / ab).coerceAtMost(1f)
        val alpha = (clampedAlpha * 0.475f * share).roundToInt()
        if (alpha < 1) return
        paint.alpha = alpha.coerceAtMost(255)
        // The paper tile is drawn 1:1 on the document: nearest sampling keeps each pixel on its own
        // tooth value, so tiled and whole renders and both sides of a rounding error agree.
        paint.isFilterBitmap = false
        oval(canvas, x, y, a, b, fp.rotationDegrees, paperShader(GrainTiles.pressureLevel(pressure)), null)
    }

    private val tileToDoc = Matrix()

    /**
     * Texture brush grain (version-2 dots of radius max(0.8, 0.26·minor) scattered in the footprint):
     * the speckle tile scaled to that dot size, at an offset fixed by the stamp's position, drawn once,
     * or twice when version 2's dots covered the footprint more than once.
     */
    fun speckle(canvas: Canvas, x: Float, y: Float, fp: TiltFootprint, clampedAlpha: Int) {
        val a = fp.majorRadiusPx
        val b = fp.minorRadiusPx
        val ab = max(a * b, 0.01f)
        val dotR = max(0.8f, b * 0.26f)
        val n = max(3, ((a + b) * 0.65f).roundToInt().coerceAtMost(24))
        // Dot area over footprint area in version 2, and passes of the tile needed to reach it.
        val cover = n * dotR * dotR / ab
        val passes = ceil(cover / GrainTiles.SPECKLE_COVER).toInt().coerceIn(1, 2)
        val alpha = (clampedAlpha * (cover / (passes * GrainTiles.SPECKLE_COVER)).coerceAtMost(1f)).roundToInt()
        if (alpha < 1) return
        paint.alpha = alpha.coerceAtMost(255)
        val scale = dotR / GrainTiles.SPECKLE_DOT_RADIUS
        // The speckle tile is scaled to the dot size, so it is filtered.
        paint.isFilterBitmap = true
        val shader = speckle()
        for (pass in 0 until passes) {
            // Offset from the stamp's position and the stroke seed: the same stamp gets the same grain
            // however the stroke is split up, without drawing on the stroke's random generator.
            val h = mix(seedBase, x.toRawBits(), y.toRawBits(), pass)
            val ox = ((h ushr 8) and 0xFFFFL).toFloat() / 65536f * GrainTiles.SPECKLE_SIZE
            val oy = ((h ushr 32) and 0xFFFFL).toFloat() / 65536f * GrainTiles.SPECKLE_SIZE
            tileToDoc.setTranslate(-ox, -oy)
            tileToDoc.postScale(scale, scale)
            tileToDoc.postTranslate(x, y)
            oval(canvas, x, y, a, b, fp.rotationDegrees, shader, tileToDoc)
        }
    }

    private fun mix(seed: Long, xBits: Int, yBits: Int, pass: Int): Long {
        var h = seed xor (xBits.toLong() * -0x61c8864680b583ebL) xor (yBits.toLong() * 0x5851F42D4C957F2DL) xor (pass.toLong() shl 56)
        h = (h xor (h ushr 33)) * -0xae502812aa7333L
        h = (h xor (h ushr 33)) * -0x3b314601e57a13adL
        return h xor (h ushr 33)
    }
}
