package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import com.pashkite.artium.core.model.LayerType
import kotlin.math.roundToInt

/**
 * The canvas as it will look once the stroke being drawn is committed, kept up to date while the pen
 * moves (ADR-0013).
 *
 * Painting apps put the stroke in progress into the layer it belongs to — Krita paints it on a
 * temporary device inside that layer and merges it on pen-up — so layers above cover it, and the
 * layer's opacity, blend mode, alpha lock, mask and clipping apply while drawing. Before, Artium drew
 * the stroke over everything and only showed those effects after the pen was lifted.
 *
 * [begin] copies the active layer into [strokeTarget] — the stroke is stamped straight onto that copy,
 * with the same draw calls (alpha lock and eraser included) the commit will make on the layer itself —
 * and caches the composite of the layers under it. Each [update] recomposites only the rectangles the
 * newest stamps touched: the cached pixels underneath, then the layer copy, then every layer above,
 * exactly as [LayerCompositor.composite] does for the whole canvas. After the stroke is committed,
 * [LayerCompositor.composite] gives the same pixels.
 */
class LiveStrokeComposite(val widthPx: Int, val heightPx: Int) {
    /** The canvas with the stroke in progress; valid while [isActive]. */
    val bitmap: Bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)

    var isActive: Boolean = false
        private set

    /** Incremented whenever [bitmap] changes, so a view can redraw. */
    var version: Long = 0L
        private set

    private class Entry(
        val source: Bitmap,
        val mask: Bitmap?,
        val clipping: Boolean,
        val alpha: Int,
        val blend: android.graphics.BlendMode,
    )

    /** Working copy of the active layer that the stroke in progress is stamped onto. */
    private var layerWork: Bitmap? = null

    /** Where to stamp the stroke in progress while [isActive]: the active layer's working copy. */
    val strokeTarget: Bitmap? get() = if (isActive) layerWork else null

    /** Whether the stroke must be stamped with alpha lock (the active raster layer's setting). */
    var strokeAlphaLock: Boolean = false
        private set

    private val tiles = LiveBackdropTiles(widthPx, heightPx)
    internal val backdropTileCount get() = tiles.size
    internal val backdropBytes get() = below?.allocationByteCount ?: tiles.bytes
    private var below: Bitmap? = null
    private var belowColor = Color.TRANSPARENT
    private var belowLayers: List<DrawingLayer>? = null
    private var belowActiveId: String? = null
    private var entries: List<Entry> = emptyList()

    /** Last visible non-clipping layer under the active one (the clipping base for clipped layers above). */
    private var baseUnder: Entry? = null

    /**
     * Starts a live stroke on [activeLayerId].
     *
     * @param current the composite of all layers as they are now (what the view shows), copied as the
     *   starting picture.
     * @return false if the stroke cannot be shown in place (no such layer, or a layer type that takes no
     *   strokes); the caller then falls back to drawing the stroke over the canvas.
     */
    fun begin(
        layers: List<DrawingLayer>,
        activeLayerId: String,
        current: Bitmap,
        vectorCache: VectorLayerCache? = null,
        backgroundColorArgb: Int = Color.WHITE,
    ): Boolean {
        end()
        val activeIdx = layers.indexOfFirst { it.id == activeLayerId }
        if (activeIdx < 0) return false
        val active = layers[activeIdx]
        if (active.type != LayerType.RASTER && active.type != LayerType.REFERENCE && active.type != LayerType.VECTOR) return false
        if (current.width != widthPx || current.height != heightPx) return false

        // Raster backdrops are evaluated on demand only where the preview changes.
        // Masks, clipping, vector and text below the pen retain the full compositor.
        val groupMap = layers.filter { it.type == LayerType.GROUP }.associateBy { it.id }
        val lower = layers.subList(0, activeIdx).filter {
            it.type != LayerType.GROUP && LayerCompositor.isEffectivelyVisible(it, groupMap)
        }
        val cached = if (activeIdx == layers.lastIndex && backgroundColorArgb == Color.WHITE &&
            LayerCompositor.canReuseBelowTop(layers)
        ) vectorCache?.backdrop(widthPx, heightPx, layers) else null
        if (cached != null) {
            tiles.clear()
            below = cached
            belowLayers = null
            belowActiveId = null
        } else if (lower.all { tiles.supports(it) }) {
            below = null
            belowLayers = null
            belowActiveId = null
            tiles.begin(lower, groupMap, backgroundColorArgb)
        } else {
            tiles.clear()
            if (below == null || belowLayers !== layers || belowActiveId != activeLayerId ||
                belowColor != backgroundColorArgb || below?.isRecycled == true
            ) {
                below = LayerCompositor.composite(
                    widthPx, heightPx, layers, backgroundColorArgb,
                    vectorCache = vectorCache, untilIndex = activeIdx,
                )
                belowLayers = layers
                belowActiveId = activeLayerId
                belowColor = backgroundColorArgb
            }
        }

        // The stroke is stamped onto a copy of the active layer, as the commit will stamp it onto the layer.
        val work = layerWork?.takeIf { !it.isRecycled }
            ?: Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { layerWork = it }
        work.eraseColor(Color.TRANSPARENT)
        val drawn = active.type == LayerType.VECTOR && vectorCache?.drawActive(Canvas(work), widthPx, heightPx, active) == true
        val activeSource = if (drawn) null else if (active.type == LayerType.VECTOR) {
            if (vectorCache != null) vectorCache.get(widthPx, heightPx, active) else LayerCompositor.renderLayerToBitmap(widthPx, heightPx, active)
        } else {
            active.rasterBitmap
        }
        if (activeSource != null) {
            Canvas(work).drawBitmap(activeSource, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) })
        }
        // Raster strokes honour alpha lock (DrawingEngineController); vector strokes do not.
        strokeAlphaLock = active.type != LayerType.VECTOR && active.props.alphaLock

        val list = ArrayList<Entry>()
        baseUnder = null
        // Only a clipped first visible entry can consume a base from below the active layer.
        val needsBase = (activeIdx..layers.lastIndex).any { layers[it].props.clippingMask }
        for ((index, layer) in layers.withIndex()) {
            if (index < activeIdx && !needsBase) continue
            if (layer.type == LayerType.GROUP) continue
            val visible = LayerCompositor.isEffectivelyVisible(layer, groupMap)
            if (!visible) continue
            val isActiveLayer = index == activeIdx
            val source = when {
                isActiveLayer -> work
                (layer.type == LayerType.RASTER || layer.type == LayerType.REFERENCE) && layer.rasterBitmap != null ->
                    layer.rasterBitmap
                layer.type == LayerType.VECTOR && vectorCache != null -> vectorCache.get(widthPx, heightPx, layer)
                else -> LayerCompositor.renderLayerToBitmap(widthPx, heightPx, layer)
            } ?: continue
            val entry = Entry(
                source = source,
                mask = if (layer.props.hasLayerMask) layer.maskBitmap else null,
                clipping = layer.props.clippingMask,
                alpha = (LayerCompositor.effectiveOpacity(layer, groupMap) * 255f).roundToInt().coerceIn(0, 255),
                blend = LayerCompositor.toAndroidBlendMode(layer.props.blendMode),
            )
            if (index < activeIdx) {
                if (!entry.clipping || baseUnder == null) baseUnder = entry
            } else {
                list += entry
            }
        }
        // If the active layer is hidden the stroke is stamped but not shown, as after the commit.
        entries = list
        // A non-clipping first entry immediately becomes the new base. Avoid a redundant crop.
        if (list.firstOrNull()?.clipping != true) baseUnder = null

        Canvas(bitmap).drawBitmap(current, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) })
        isActive = true
        version++
        return true
    }

    /** Recomposites [rects] (document pixels) after stamps were added to [strokeTarget]. */
    fun update(rects: List<Rect>) {
        if (!isActive || rects.isEmpty()) return
        val underneath = below
        val canvas = Canvas(bitmap)
        val copyPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
        for (r0 in rects) {
            val r = Rect(r0)
            if (!r.intersect(0, 0, widthPx, heightPx)) continue
            val w = r.width()
            val h = r.height()
            val local = Rect(0, 0, w, h)

            if (underneath != null) canvas.drawBitmap(underneath, r, r, copyPaint)
            else tiles.draw(canvas, r, copyPaint)
            var base: Bitmap? = baseUnder?.let { masked(it, r, local, w, h) }
            for (e in entries) {
                val layerPx = masked(e, r, local, w, h)
                val shown = if (e.clipping && base != null) {
                    // Clip to the base's crop, which must stay unclipped for the layers after this one.
                    val clipped = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val c = Canvas(clipped)
                    c.drawBitmap(layerPx, 0f, 0f, null)
                    c.drawBitmap(base, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
                    clipped
                } else {
                    base = layerPx
                    layerPx
                }
                canvas.drawBitmap(
                    shown,
                    r.left.toFloat(),
                    r.top.toFloat(),
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        alpha = e.alpha
                        blendMode = e.blend
                    },
                )
            }
        }
        version++
    }

    /** The layer's pixels in [r], with its mask applied. */
    private fun masked(e: Entry, r: Rect, local: Rect, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(e.source, r, local, null)
        val mask = e.mask
        if (mask != null) {
            val sx = mask.width.toFloat() / widthPx
            val sy = mask.height.toFloat() / heightPx
            val src = Rect(
                (r.left * sx).toInt(),
                (r.top * sy).toInt(),
                (r.right * sx).roundToInt().coerceAtMost(mask.width),
                (r.bottom * sy).roundToInt().coerceAtMost(mask.height),
            )
            c.drawBitmap(mask, src, local, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        }
        return out
    }

    fun end() {
        if (!isActive) return
        isActive = false
        if (belowLayers == null) below = null
        entries = emptyList()
        tiles.clear()
        baseUnder = null
        version++
    }

    /** Forgets the cached picture of the layers under the active one (e.g. when the document changes size). */
    fun reset() {
        end()
        below = null
        layerWork = null
        belowLayers = null
        belowActiveId = null
    }
}
