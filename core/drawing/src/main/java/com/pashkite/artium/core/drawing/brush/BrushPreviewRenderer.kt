package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.util.LruCache
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.sin

/**
 * Stroke previews for the brush pickers, drawn by the real brush engine (distance stamping and paper
 * grain, ADR-0012) into an offscreen bitmap, so a grainy pencil, a hard G-pen and a textured brush look
 * different in the list, as they will on the canvas.
 *
 * The sample stroke is an S-curve drawn light → hard → light, the same for every brush. Results are
 * cached by brush id + brush engine version + the preset's settings, so a changed custom brush or a new
 * engine version draws a new preview.
 */
object BrushPreviewRenderer {

    /** Pixel budget of the cache (a 288 × 104 preview is about 120 KB). */
    private const val CACHE_BYTES = 6 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Cache key: brush id and brush engine version, plus the settings hash so an edited custom brush redraws. */
    fun cacheKey(preset: BrushPreset, widthPx: Int, heightPx: Int, inkArgb: Int): String =
        "${preset.id}@v${StrokeRasterizer.CURRENT_BRUSH_VERSION}#${preset.hashCode()}:${widthPx}x$heightPx:$inkArgb"

    /** The cached preview, or null if it has not been drawn yet. */
    fun cached(preset: BrushPreset, widthPx: Int, heightPx: Int, inkArgb: Int): Bitmap? =
        cache.get(cacheKey(preset, widthPx, heightPx, inkArgb))

    /** Returns the preview from the cache, drawing it first if needed. Safe to call off the main thread. */
    fun preview(preset: BrushPreset, widthPx: Int, heightPx: Int, inkArgb: Int): Bitmap {
        val key = cacheKey(preset, widthPx, heightPx, inkArgb)
        cache.get(key)?.let { return it }
        val bmp = render(preset, widthPx, heightPx, inkArgb)
        cache.put(key, bmp)
        return bmp
    }

    /** Draws the sample stroke with [preset] on a transparent [widthPx] × [heightPx] bitmap (not cached). */
    fun render(preset: BrushPreset, widthPx: Int, heightPx: Int, inkArgb: Int): Bitmap {
        val w = widthPx.coerceAtLeast(8)
        val h = heightPx.coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // An eraser on a transparent strip would show nothing: preview its shape as a half-strength ink
        // line drawn with the eraser's own settings.
        val isEraser = preset.brushType == BrushType.ERASER_STROKE ||
            preset.brushType == BrushType.ERASER_PARTIAL ||
            preset.brushType == BrushType.ERASER_INTERSECTION
        var shown = if (isEraser) preset.copy(brushType = BrushType.INK_PEN) else preset
        // One or two far-flung marks would say little about the brush in a strip this small.
        shown.tip?.let { t -> if (t.scatter > 0.4f) shown = shown.copy(spacingRatio = shown.spacingRatio.coerceAtMost(0.7f), tip = t.copy(scatter = 0.4f)) }
        val ink = if (isEraser) (inkArgb and 0x00FFFFFF) or (0x80 shl 24) else inkArgb

        // Size: a thick-enough line to show texture, never thicker than the strip allows.
        val size = (h * 0.34f).coerceAtMost(preset.maxSizePx).coerceAtLeast(preset.minSizePx)
        val margin = size * 0.75f
        val n = 64
        val raw = (0 until n).map { i ->
            val t = i / (n - 1f)
            RawStylusPoint(
                x = margin + (w - 2 * margin) * t,
                y = h / 2f + (h / 2f - margin) * 0.75f * sin(t * 2f * PI.toFloat()),
                t = i * 8L,
                pressure = (0.12f + 0.88f * sin(t * PI.toFloat())).coerceIn(0.05f, 1f),
                tilt = 0f,
                orientation = 0f,
                toolType = StylusToolType.STYLUS,
                tiltSupported = false,
                orientationSupported = false,
            )
        }
        val stroke = StrokeRecord(
            strokeId = "brush-preview",
            layerId = "preview",
            rawPoints = raw,
            renderedPoints = raw.map { Vec2(it.x, it.y) },
            style = shown.toStrokeStyle(
                colorArgb = ink.toLong() and 0xFFFFFFFFL,
                sizePx = size,
                opacity = shown.defaultOpacity,
                stabilization = 0,
            ),
            createdAtMs = 0L,
        )
        if (shown.tip?.smudge == true) {
            // It has no colour of its own: give it bars of ink to drag.
            val c = android.graphics.Canvas(bmp)
            val p = android.graphics.Paint().apply { color = ink }
            for (k in 0..3) c.drawRect(w * (0.06f + 0.24f * k), h * 0.12f, w * (0.14f + 0.24f * k), h * 0.88f, p)
        }
        StrokeRasterizer.renderStroke(bmp, stroke, preset = shown, prngSeed = 7L)
        return bmp
    }

    /** Drops every cached preview (tests; memory pressure). */
    fun clear() = cache.evictAll()
}
