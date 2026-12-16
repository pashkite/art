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
 * (its moving average), and only the newly added segments are rasterized on each update. The preview
 * renders the stroke-so-far under [strokeId] — the id the committed stroke must reuse — so stamp
 * positions and the pencil's grain are the ones the committed stroke gets; stamping by distance makes
 * the ink independent of how densely the stabilizer later subdivides the line. The committed stroke
 * still pulls its end point to the pen and rounds curves at high stabilization, so its outline can
 * differ from the preview by a fraction of a pixel there.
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

    /** Id of the stroke being previewed; pass it to the committed [StrokeRecord] (same grain). */
    var strokeId: String = ""
        private set

    /** Incremented whenever [bitmap] changes, so a view can redraw. */
    var version: Long = 0L
        private set

    val isActive: Boolean get() = style != null

    fun begin(
        style: StrokeStyle,
        stabilization: Int,
        clipPolygon: List<Vec2> = emptyList(),
        strokeId: String = java.util.UUID.randomUUID().toString(),
    ) {
        this.strokeId = strokeId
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
        // Stamp only the segments added since the last update; the rasterizer walks the stroke from
        // its start so the pieces join exactly as in a one-shot render.
        val from = (renderedUpTo - 1).coerceAtLeast(0)
        val to = smoothed.size
        if (to - from < 2) return // a single point is stamped once the second one arrives (as in the committed stroke)
        StrokeRasterizer.renderStroke(
            target = bitmap,
            stroke = StrokeRecord(
                strokeId = strokeId,
                layerId = "",
                rawPoints = raw,
                renderedPoints = smoothed,
                style = st,
                createdAtMs = 0L,
            ),
            clipPolygon = clip,
            segmentFrom = from,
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
        fun supports(style: StrokeStyle): Boolean =
            !style.isEraser &&
                style.brushType != com.pashkite.artium.core.model.BrushType.SMUDGE &&
                style.brushType != com.pashkite.artium.core.model.BrushType.OIL_STYLE &&
                !style.brushType.name.startsWith("ERASER")
    }
}
