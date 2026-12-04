package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.Vec2

/**
 * Draws the stroke being made with the real brush while the pen is still down, so the line looks
 * the same while drawing as after it is committed (before, a flat single-colour path was shown and
 * the brush texture only appeared on pen-up).
 *
 * Points are smoothed with the causal part of [com.pashkite.artium.core.drawing.input.StrokeStabilizer]
 * (its moving average), and only the newly added segment is rasterized on each update, so the cost
 * per input event does not grow with stroke length. The committed stroke additionally pulls its end
 * point to the pen and subdivides curves at high stabilization, so the final line can differ from the
 * preview by a fraction of a pixel there.
 *
 * Brushes that pick up colour from the canvas (smudge, oil) cannot be previewed faithfully on a
 * separate transparent layer; [supports] reports them so the caller can show an outline instead.
 */
class LiveStrokePreview(val widthPx: Int, val heightPx: Int) {
    val bitmap: Bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)

    private val raw = ArrayList<RawStylusPoint>()
    private val smoothed = ArrayList<Vec2>()
    private var style: StrokeStyle? = null
    private var alpha = 1f
    private var smoothX = 0f
    private var smoothY = 0f
    private var renderedUpTo = 0
    private var clip: List<Vec2> = emptyList()

    /** Incremented whenever [bitmap] changes, so a view can redraw. */
    var version: Long = 0L
        private set

    val isActive: Boolean get() = style != null

    fun begin(style: StrokeStyle, stabilization: Int, clipPolygon: List<Vec2> = emptyList()) {
        clip = clipPolygon
        bitmap.eraseColor(Color.TRANSPARENT)
        raw.clear()
        smoothed.clear()
        renderedUpTo = 0
        this.style = style
        val level = stabilization.coerceIn(0, 100)
        alpha = if (level == 0) 1f else (1.0f - (level / 100f) * 0.82f).coerceIn(0.15f, 1.0f)
        version++
    }

    fun add(points: List<RawStylusPoint>) {
        val st = style ?: return
        if (points.isEmpty()) return
        for (p in points) {
            if (smoothed.isEmpty()) {
                smoothX = p.x
                smoothY = p.y
            } else {
                smoothX += alpha * (p.x - smoothX)
                smoothY += alpha * (p.y - smoothY)
            }
            raw += p
            smoothed += Vec2(smoothX, smoothY)
        }
        // Re-draw from the last drawn point so consecutive chunks join without a gap.
        val from = (renderedUpTo - 1).coerceAtLeast(0)
        val to = smoothed.size
        if (to - from < 1) return
        StrokeRasterizer.renderStroke(
            target = bitmap,
            stroke = StrokeRecord(
                strokeId = PREVIEW_ID,
                layerId = "",
                rawPoints = raw.subList(from, to).toList(),
                renderedPoints = smoothed.subList(from, to).toList(),
                style = st,
                createdAtMs = 0L,
            ),
            clipPolygon = clip,
        )
        renderedUpTo = to
        version++
    }

    fun clear() {
        if (style == null && raw.isEmpty()) return
        bitmap.eraseColor(Color.TRANSPARENT)
        raw.clear()
        smoothed.clear()
        renderedUpTo = 0
        style = null
        version++
    }

    companion object {
        private const val PREVIEW_ID = "live-preview"

        fun supports(style: StrokeStyle): Boolean =
            !style.isEraser &&
                style.brushType != com.pashkite.artium.core.model.BrushType.SMUDGE &&
                style.brushType != com.pashkite.artium.core.model.BrushType.OIL_STYLE &&
                !style.brushType.name.startsWith("ERASER")
    }
}
