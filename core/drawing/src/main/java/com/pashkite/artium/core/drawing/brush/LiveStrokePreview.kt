package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.Vec2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Draws the stroke being made with the real brush while the pen is still down.
 *
 * What you see is what you get (ADR-0013, 2026-12-16): like Krita, Clip Studio Paint, ibisPaint
 * (real-time correction) and the Android front-buffer renderers, the stroke is stabilized once, while
 * it is drawn, and the points rendered here are the points that are committed — [committedRenderedPoints]
 * and [committedRawPoints]. Committing them under [strokeId] re-renders exactly the pixels shown, so
 * nothing changes when the pen is lifted. The only change at pen-up is the one the user asks for:
 * [finish] runs the lagging, stabilized end of the line up to the pen (Krita's "finish line"), and it
 * is drawn here first, too. Correcting the line after the pen is lifted ("나중에 보정", ibisPaint's
 * "After") is a separate, opt-in mode handled by the caller.
 *
 * With a [begin] target (the active layer's working copy from
 * [com.pashkite.artium.core.drawing.layer.LiveStrokeComposite]) the stamps go straight onto that copy,
 * with alpha lock as the layer has it, so they are the very draw calls the commit makes on the layer;
 * otherwise onto [bitmap], a transparent overlay.
 *
 * Points are smoothed with the causal part of [com.pashkite.artium.core.drawing.input.StrokeStabilizer]
 * (its moving average), and only the newly added segments are rasterized on each update; [dirtyRects]
 * says which document pixels the last update touched, so a view can recomposite just those.
 * Symmetry copies (one command with the stroke on commit) are drawn here as well, through [copies].
 *
 * Brushes that pick up colour from the canvas (smudge, oil) cannot be previewed faithfully on a
 * separate transparent layer; [supports] reports them so the caller can show an outline instead.
 */
class LiveStrokePreview(val widthPx: Int, val heightPx: Int) {
    private val overlay = lazy(LazyThreadSafetyMode.NONE) {
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    }
    val bitmap: Bitmap by overlay
    internal val overlayAllocated get() = overlay.isInitialized()

    private val raw = ArrayList<RawStylusPoint>()
    private val smoothed = ArrayList<Vec2>()
    private var style: StrokeStyle? = null
    private var alpha = 1f
    private var smoothX = 0f
    private var smoothY = 0f
    private var renderedUpTo = 0
    private var clip: List<Vec2> = emptyList()
    private var copies: ((StrokeRecord) -> List<StrokeRecord>)? = null
    private var margin = 4f
    private var externalTarget: Bitmap? = null
    private val target: Bitmap get() = externalTarget ?: bitmap
    private var alphaLock = false

    /** The stroke and its symmetry copies on the mark-by-mark engine, kept while the pen is down. */
    private var tipStrokes: List<TipStroke>? = null

    /** Id of the stroke being previewed; pass it to the committed [StrokeRecord] (same grain). */
    var strokeId: String = ""
        private set

    /** Incremented whenever [bitmap] changes, so a view can redraw. */
    var version: Long = 0L
        private set

    /** Document-pixel areas changed by the last [add] or [finish] (empty when nothing was drawn). */
    var dirtyRects: List<Rect> = emptyList()
        private set

    val isActive: Boolean get() = style != null

    /** Stylus points of the stroke as drawn, including the end added by [finish]; commit these. */
    val committedRawPoints: List<RawStylusPoint> get() = raw.toList()

    /** The stabilized path that was rendered; commit these as the stroke's rendered points. */
    val committedRenderedPoints: List<Vec2> get() = smoothed.toList()

    /**
     * @param copies maps the stroke-so-far to itself plus its symmetry copies (the same function the
     *   commit uses, e.g. `DrawingGuides.generateSymmetryStrokes`), so the copies appear while drawing.
     */
    fun begin(
        style: StrokeStyle,
        stabilization: Int,
        clipPolygon: List<Vec2> = emptyList(),
        strokeId: String = java.util.UUID.randomUUID().toString(),
        copies: ((StrokeRecord) -> List<StrokeRecord>)? = null,
        /** Stamp onto this bitmap (the active layer's working copy) instead of [bitmap]. */
        target: Bitmap? = null,
        /** Stamp with the layer's alpha lock (only with [target]). */
        alphaLock: Boolean = false,
    ) {
        this.strokeId = strokeId
        externalTarget = target
        this.alphaLock = target != null && alphaLock
        this.copies = copies
        clip = clipPolygon
        if (overlayAllocated) bitmap.eraseColor(Color.TRANSPARENT)
        raw.clear()
        smoothed.clear()
        renderedUpTo = 0
        tipStrokes = null
        this.style = style
        val level = stabilization.coerceIn(0, 100)
        alpha = if (level == 0) 1f else (1.0f - (level / 100f) * 0.82f).coerceIn(0.15f, 1.0f)
        val preset = DefaultBrushes.effectivePreset(style)
        // Widest footprint a stamp can have: full size, stretched by tilt (see BrushTiltDynamics).
        margin = style.sizePx * 0.5f * (1f + preset.tiltSizeScale.coerceAtLeast(0f)) * 1.5f + 4f
        dirtyRects = emptyList()
        version++
    }

    fun add(points: List<RawStylusPoint>) {
        if (style == null || points.isEmpty()) return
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
        renderNewSegments()
    }

    /**
     * Ends the stroke on the canvas before it is committed. With [finishLine], a stabilized line whose
     * end lags behind the pen is drawn on to where the pen left the screen. A single tap is stamped as
     * a dot, as the committed stroke will be.
     */
    fun finish(finishLine: Boolean = true) {
        if (style == null || raw.isEmpty()) return
        val pen = raw.last()
        val end = smoothed.last()
        if (finishLine && smoothed.size >= 2 && hypot(pen.x - end.x, pen.y - end.y) > 0.25f) {
            raw += pen
            smoothed += Vec2(pen.x, pen.y)
        }
        if (smoothed.size == 1) {
            val st = style ?: return
            val stroke = StrokeRecord(strokeId, "", raw, smoothed, st, createdAtMs = 0L)
            val all = copies?.invoke(stroke) ?: listOf(stroke)
            if (st.tip != null) {
                paintTips(all, st)
                renderedUpTo = 1
                return
            }
            val rects = ArrayList<Rect>(all.size)
            for (s in all) {
                StrokeRasterizer.renderStroke(target = target, stroke = s, alphaLock = alphaLock, clipPolygon = clip)
                boundsOf(s.renderedPoints, 0, 1)?.let { rects += it }
            }
            renderedUpTo = 1
            dirtyRects = rects
            version++
            return
        }
        renderNewSegments()
    }

    private fun renderNewSegments() {
        val st = style ?: return
        // Stamp only the segments added since the last update; the rasterizer walks the stroke from
        // its start so the pieces join exactly as in a one-shot render.
        val from = (renderedUpTo - 1).coerceAtLeast(0)
        val to = smoothed.size
        if (to - from < 2) { // a single point is stamped once the second one arrives (or by finish)
            dirtyRects = emptyList()
            return
        }
        val stroke = StrokeRecord(
            strokeId = strokeId,
            layerId = "",
            rawPoints = raw,
            renderedPoints = smoothed,
            style = st,
            createdAtMs = 0L,
        )
        val all = copies?.invoke(stroke) ?: listOf(stroke)
        if (st.tip != null) {
            paintTips(all, st)
            renderedUpTo = to
            return
        }
        val rects = ArrayList<Rect>(all.size)
        for (s in all) {
            StrokeRasterizer.renderStroke(target = target, stroke = s, alphaLock = alphaLock, clipPolygon = clip, segmentFrom = from)
            boundsOf(s.renderedPoints, from, to)?.let { rects += it }
        }
        renderedUpTo = to
        dirtyRects = rects
        version++
    }

    private fun paintTips(all: List<StrokeRecord>, st: StrokeStyle) {
        val preset = DefaultBrushes.effectivePreset(st)
        val tips = tipStrokes ?: TipStroke.Under(target).let { under -> all.map { TipStroke(target, it, preset, checkNotNull(st.tip), alphaLock, clip, 0L, under = under) } }.also { tipStrokes = it }
        dirtyRects = TipStroke.paint(tips, all)
        version++
    }

    /** Pixels the stamps on points [from, to) can reach, clamped to the canvas; null if outside. */
    private fun boundsOf(points: List<Vec2>, from: Int, to: Int): Rect? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (i in from until minOf(to, points.size)) {
            val p = points[i]
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        if (minX > maxX) return null
        val r = Rect(
            floor(minX - margin).toInt().coerceAtLeast(0),
            floor(minY - margin).toInt().coerceAtLeast(0),
            ceil(maxX + margin).toInt().coerceAtMost(widthPx),
            ceil(maxY + margin).toInt().coerceAtMost(heightPx),
        )
        return if (r.left < r.right && r.top < r.bottom) r else null
    }

    fun clear() {
        if (style == null && raw.isEmpty()) return
        if (overlayAllocated) bitmap.eraseColor(Color.TRANSPARENT)
        raw.clear()
        smoothed.clear()
        renderedUpTo = 0
        style = null
        copies = null
        externalTarget = null
        alphaLock = false
        tipStrokes = null
        dirtyRects = emptyList()
        version++
    }

    companion object {
        /**
         * Whether the stroke can be shown while drawing. An eraser only can when it is stamped onto the
         * layer's working copy ([inLayer]); smudge and oil of the earlier engine, which carry colour from
         * stamp to stamp, never.
         */
        fun supports(style: StrokeStyle, inLayer: Boolean = false, copies: Boolean = false): Boolean = style.tip?.let { tip ->
            // Mixing brushes read the layer, so they need it; with symmetry each copy reads what the others left.
            if (tip.mixes) inLayer && !copies else inLayer || !style.isEraser
        } ?: (
            (inLayer || (!style.isEraser && !style.brushType.name.startsWith("ERASER"))) &&
                style.brushType != com.pashkite.artium.core.model.BrushType.SMUDGE &&
                style.brushType != com.pashkite.artium.core.model.BrushType.OIL_STYLE)
    }
}
