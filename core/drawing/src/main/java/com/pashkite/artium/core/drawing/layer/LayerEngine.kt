package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.tools.FontBook
import com.pashkite.artium.core.drawing.tools.Lettering
import com.pashkite.artium.core.drawing.tools.Panels
import com.pashkite.artium.core.drawing.tools.PixelAdjust
import com.pashkite.artium.core.drawing.tools.Tones
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

@Serializable
data class TextLayerContent(
    val text: String = "",
    val position: Vec2 = Vec2(100f, 100f),
    val fontSizePx: Float = 42f,
    val colorArgb: Long = 0xFF1A1A1A,
    val bold: Boolean = false,
    val look: com.pashkite.artium.core.model.TextLook? = null,
)

/**
 * Tile-keyed dirty-region cache for large canvas raster backing (256x256 tiles).
 */
class TileGrid(
    val widthPx: Int,
    val heightPx: Int,
    val tileSizePx: Int = 256,
) {
    private val tiles = mutableMapOf<TileKey, Bitmap>()

    fun tileCount(): Int = tiles.size

    fun syncFromBitmap(source: Bitmap) {
        val cols = (widthPx + tileSizePx - 1) / tileSizePx
        val rows = (heightPx + tileSizePx - 1) / tileSizePx
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val left = c * tileSizePx
                val top = r * tileSizePx
                val w = minOf(tileSizePx, widthPx - left)
                val h = minOf(tileSizePx, heightPx - top)
                val tile = Bitmap.createBitmap(source, left, top, w, h)
                val hasNonTransparent = hasVisiblePixels(tile)
                val key = TileKey(c, r)
                if (hasNonTransparent) {
                    tiles[key]?.recycle()
                    tiles[key] = tile
                } else {
                    tile.recycle()
                    tiles.remove(key)?.recycle()
                }
            }
        }
    }

    fun renderToBitmap(target: Bitmap) {
        val canvas = Canvas(target)
        for ((key, tile) in tiles) {
            canvas.drawBitmap(tile, (key.col * tileSizePx).toFloat(), (key.row * tileSizePx).toFloat(), null)
        }
    }

    fun clear() {
        tiles.values.forEach { it.recycle() }
        tiles.clear()
    }

    private fun hasVisiblePixels(bmp: Bitmap): Boolean {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return pixels.any { (it ushr 24) != 0 }
    }
}

/**
 * In-memory representation of a typed document layer (RASTER, VECTOR, REFERENCE, TEXT, GROUP).
 */
data class DrawingLayer(
    val id: String,
    val type: LayerType,
    val props: LayerProps,
    val rasterBitmap: Bitmap? = null,
    val maskBitmap: Bitmap? = null,
    val vectorStrokes: List<StrokeRecord> = emptyList(),
    val textContent: TextLayerContent? = null,
    val isPrivate: Boolean = false,
) {
    fun isExcludedFromTimelapse(): Boolean =
        isPrivate || type == LayerType.REFERENCE || props.isReferenceLayer
}

/**
 * Deterministic compositor supporting every layer type and blend mode,
 * alpha lock, clipping mask, layer mask, group visibility inheritance,
 * and T03 privacy filtering (`excludePrivateAndRef`).
 */
object LayerCompositor {
    fun composite(
        widthPx: Int,
        heightPx: Int,
        layers: List<DrawingLayer>,
        backgroundColorArgb: Int = Color.WHITE,
        excludePrivateAndRef: Boolean = false,
        vectorCache: VectorLayerCache? = null,
        /** Only layers before this index are drawn (the canvas under a layer, for live strokes). */
        untilIndex: Int = layers.size,
        cacheBelowTop: Boolean = false,
    ): Bitmap {
        val cache = if (cacheBelowTop && untilIndex == layers.size && !excludePrivateAndRef &&
            backgroundColorArgb == Color.WHITE && canReuseBelowTop(layers)
        ) vectorCache else null
        val under = cache?.backdrop(widthPx, heightPx, layers)
        val out = if (under != null) checkNotNull(under.copy(Bitmap.Config.ARGB_8888, true))
            else Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        if (under == null && backgroundColorArgb != Color.TRANSPARENT) {
            out.eraseColor(backgroundColorArgb)
        }
        val canvas = Canvas(out)

        val groupMap = layers.filter { it.type == LayerType.GROUP }.associateBy { it.id }

        fun isEffectivelyVisible(layer: DrawingLayer): Boolean = LayerCompositor.isEffectivelyVisible(layer, groupMap, excludePrivateAndRef)

        fun effectiveOpacity(layer: DrawingLayer): Float = LayerCompositor.effectiveOpacity(layer, groupMap)

        // A clipped layer may need the preceding base image even if other layers are hidden.
        val needsBase = layers.any { it.props.clippingMask }
        var lastBaseBitmap: Bitmap? = null
        var unretained = 0

        for ((index, layer) in layers.withIndex()) {
            if (index >= untilIndex) break
            if (under != null && index < layers.lastIndex) continue
            if (index == layers.lastIndex && unretained >= 2) cache?.rememberBackdrop(layers, out)
            if (layer.type == LayerType.GROUP) continue
            if (!isEffectivelyVisible(layer)) continue

            if (layer.type == LayerType.ADJUSTMENT) {
                val adjustment = layer.props.adjustment ?: continue
                PixelAdjust(adjustment).paint(
                    out, Rect(0, 0, widthPx, heightPx), (effectiveOpacity(layer) * 255f).roundToInt().coerceIn(0, 255),
                    if (layer.props.hasLayerMask) layer.maskBitmap else null, if (layer.props.clippingMask) lastBaseBitmap else null,
                )
                continue
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (effectiveOpacity(layer) * 255f).roundToInt().coerceIn(0, 255)
                blendMode = toAndroidBlendMode(layer.props.blendMode)
            }
            if (!needsBase && layer.type == LayerType.VECTOR && !layer.props.hasLayerMask &&
                layer.props.blendMode == BlendModeType.NORMAL &&
                vectorCache?.drawCachedTiles(canvas, widthPx, heightPx, layer, paint) == true
            ) continue

            // Text, tones and panels are drawn once and kept until their settings change.
            val made = if (layer.type.isMade) vectorCache?.madeTiles(widthPx, heightPx, layer) else null
            if (made != null && !needsBase && !layer.props.hasLayerMask) {
                made.draw(canvas, paint)
                continue
            }

            // Read-only inputs: a raster layer's own bitmap is drawn directly (no per-frame copy) and a
            // vector layer is re-rasterized only when its stroke list changed (when a cache is given).
            val layerBmp = when {
                (layer.type == LayerType.RASTER || layer.type == LayerType.REFERENCE) && layer.rasterBitmap != null ->
                    layer.rasterBitmap
                layer.type == LayerType.VECTOR && vectorCache != null ->
                    vectorCache.get(widthPx, heightPx, layer)
                made != null -> Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { made.draw(Canvas(it), null) }
                else -> renderLayerToBitmap(widthPx, heightPx, layer)
            } ?: continue

            if (cache != null && layer.type == LayerType.VECTOR && !cache.containsLayer(layer.id)) unretained++

            // Apply layer mask if enabled
            val maskedBmp = if (layer.props.hasLayerMask && layer.maskBitmap != null) {
                applyMask(layerBmp, layer.maskBitmap)
            } else {
                layerBmp
            }

            // Apply clipping mask against previous non-clipping base layer
            val clippedBmp = if (layer.props.clippingMask && lastBaseBitmap != null) {
                applyClipping(maskedBmp, lastBaseBitmap)
            } else {
                lastBaseBitmap = maskedBmp
                maskedBmp
            }

            canvas.drawBitmap(clippedBmp, 0f, 0f, paint)
        }

        return out
    }

    /**
     * Redraws [keys] of [out], a picture of the canvas on white, exactly as [composite] draws them. False,
     * with [out] unchanged, if a layer needs more than its own pixels or would have to be replayed.
     */
    internal fun redrawTiles(out: Bitmap, keys: Set<TileKey>, layers: List<DrawingLayer>, vectorCache: VectorLayerCache): Boolean {
        val groupMap = layers.filter { it.type == LayerType.GROUP }.associateBy { it.id }
        val visible = layers.filter { it.type != LayerType.GROUP && isEffectivelyVisible(it, groupMap) }
        if (visible.any { it.props.clippingMask || it.props.hasLayerMask || it.type == LayerType.ADJUSTMENT }) {
            val pieces = visible.map { layer ->
                val source: Any? = when (layer.type) {
                    LayerType.RASTER, LayerType.REFERENCE -> layer.rasterBitmap
                    LayerType.VECTOR -> vectorCache.imageOf(out.width, out.height, layer)
                    LayerType.ADJUSTMENT -> Unit
                    else -> vectorCache.madeTiles(out.width, out.height, layer)
                }
                Piece.of(layer, source ?: return false, groupMap)
            }
            val canvas = Canvas(out)
            for (key in keys) {
                val r = Rect(key.col * SparseRaster.SIDE, key.row * SparseRaster.SIDE, (key.col + 1) * SparseRaster.SIDE, (key.row + 1) * SparseRaster.SIDE)
                if (!r.intersect(0, 0, out.width, out.height)) continue
                inTile(canvas, key) { canvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC) }
                drawPieces(out, canvas, r, pieces, null)
            }
            return true
        }
        val backdrop = if (canReuseBelowTop(layers)) vectorCache.backdrop(out.width, out.height, layers) else null
        val drawn = if (backdrop != null) visible.takeLast(1) else visible
        val images = drawn.map { layer ->
            when (layer.type) {
                LayerType.RASTER, LayerType.REFERENCE -> layer.rasterBitmap
                LayerType.VECTOR -> vectorCache.imageOf(out.width, out.height, layer)
                else -> vectorCache.madeTiles(out.width, out.height, layer)
            } ?: return false
        }
        val paints = drawn.map { layer ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (effectiveOpacity(layer, groupMap) * 255f).roundToInt().coerceIn(0, 255)
                blendMode = toAndroidBlendMode(layer.props.blendMode)
            }
        }
        val canvas = Canvas(out)
        val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
        for (key in keys) {
            inTile(canvas, key) {
                if (backdrop != null) canvas.drawBitmap(backdrop, 0f, 0f, copy)
                else canvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC)
                for ((i, image) in images.withIndex()) {
                    if (image is VectorTiles) {
                        val tile = image.at(key.col, key.row) ?: continue
                        val side = SparseRaster.SIDE
                        canvas.drawBitmap(tile, (key.col * side).toFloat(), (key.row * side).toFloat(), paints[i])
                    } else {
                        canvas.drawBitmap(image as Bitmap, 0f, 0f, paints[i])
                    }
                }
            }
        }
        return true
    }

    /** A layer ready to be drawn piece by piece: its picture, or for an adjustment layer what it does. */
    internal class Piece(
        /** A [Bitmap] or [VectorTiles] of the whole canvas; unused with [adjust]. */
        val source: Any,
        val mask: Bitmap?,
        val clipping: Boolean,
        val alpha: Int,
        val blend: BlendMode,
        val adjust: PixelAdjust?,
    ) {
        companion object {
            fun of(layer: DrawingLayer, source: Any, groups: Map<String, DrawingLayer>, mask: Bitmap? = layer.maskBitmap) = Piece(
                source = source,
                mask = if (layer.props.hasLayerMask) mask else null,
                clipping = layer.props.clippingMask,
                alpha = (effectiveOpacity(layer, groups) * 255f).roundToInt().coerceIn(0, 255),
                blend = toAndroidBlendMode(layer.props.blendMode),
                adjust = if (layer.type == LayerType.ADJUSTMENT) layer.props.adjustment?.let(::PixelAdjust) else null,
            )
        }
    }

    /** Draws [pieces] over what [out] shows in [r], exactly as [composite] does for the whole canvas. */
    internal fun drawPieces(out: Bitmap, canvas: Canvas, r: Rect, pieces: List<Piece>, baseUnder: Piece?) {
        var base: Bitmap? = baseUnder?.let { cropOf(it, r) }
        for (e in pieces) {
            if (e.adjust != null) {
                e.adjust.paint(out, r, e.alpha, e.mask, if (e.clipping) base else null)
                continue
            }
            if (e.source === Unit) continue
            val own = cropOf(e, r)
            val shown = if (e.clipping && base != null) {
                // Clip to the base's crop, which must stay unclipped for the layers after this one.
                applyClipping(own, base)
            } else {
                base = own
                own
            }
            canvas.drawBitmap(shown, r.left.toFloat(), r.top.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = e.alpha; blendMode = e.blend })
        }
    }

    /** The layer's pixels in [r], with its mask applied. */
    private fun cropOf(e: Piece, r: Rect): Bitmap {
        val w = r.width(); val h = r.height()
        val crop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(crop)
        when (val source = e.source) {
            is Bitmap -> c.drawBitmap(source, r, Rect(0, 0, w, h), null)
            is VectorTiles -> {
                val side = SparseRaster.SIDE
                for (row in r.top / side..(r.bottom - 1) / side) for (col in r.left / side..(r.right - 1) / side) {
                    source.at(col, row)?.let { c.drawBitmap(it, (col * side - r.left).toFloat(), (row * side - r.top).toFloat(), null) }
                }
            }
        }
        val mask = e.mask ?: return crop
        c.drawBitmap(mask, r, Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return crop
    }

    // The top entry must never need a clipping base or influence visibility below it.
    internal fun canReuseBelowTop(layers: List<DrawingLayer>): Boolean =
        layers.size >= 3 && layers.last().props.visible &&
            layers.all { (it.type == LayerType.RASTER || it.type == LayerType.VECTOR) &&
                !it.props.clippingMask && !it.props.hasLayerMask }

    internal fun isEffectivelyVisible(
        layer: DrawingLayer,
        groupMap: Map<String, DrawingLayer>,
        excludePrivateAndRef: Boolean = false,
    ): Boolean {
        if (!layer.props.visible) return false
        if (excludePrivateAndRef && layer.isExcludedFromTimelapse()) return false
        var parentId = layer.props.parentGroupId
        var remaining = groupMap.size
        while (parentId != null) {
            val parent = groupMap[parentId] ?: break
            if (remaining-- <= 0) return false
            if (!parent.props.visible) return false
            if (excludePrivateAndRef && parent.isExcludedFromTimelapse()) return false
            parentId = parent.props.parentGroupId
        }
        return true
    }

    internal fun effectiveOpacity(layer: DrawingLayer, groupMap: Map<String, DrawingLayer>): Float {
        var op = layer.props.opacity
        var parentId = layer.props.parentGroupId
        var remaining = groupMap.size
        while (parentId != null) {
            val parent = groupMap[parentId] ?: break
            if (remaining-- <= 0) return 0f
            op *= parent.props.opacity
            parentId = parent.props.parentGroupId
        }
        return op.coerceIn(0f, 1f)
    }

    fun renderLayerToBitmap(widthPx: Int, heightPx: Int, layer: DrawingLayer): Bitmap? {
        return when (layer.type) {
            LayerType.GROUP, LayerType.ADJUSTMENT -> null
            LayerType.RASTER, LayerType.REFERENCE -> {
                layer.rasterBitmap?.copy(Bitmap.Config.ARGB_8888, true)
                    ?: Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            }
            LayerType.VECTOR -> {
                val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                for (stroke in layer.vectorStrokes) {
                    StrokeRasterizer.renderStroke(target = bmp, stroke = stroke)
                }
                bmp
            }
            LayerType.TONE -> layer.props.tone?.let { Tones.render(widthPx, heightPx, it) }
            LayerType.PANELS -> Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { b -> layer.props.panels?.let { Panels.draw(Canvas(b), it) } }
            LayerType.TEXT -> {
                val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                layer.textContent?.let { Lettering.draw(Canvas(bmp), it) }
                bmp
            }
        }
    }

    internal fun applyMask(source: Bitmap, mask: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, null)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(mask, null, Rect(0, 0, source.width, source.height), maskPaint)
        return result
    }

    internal fun applyClipping(source: Bitmap, base: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, null)
        val clipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(base, 0f, 0f, clipPaint)
        return result
    }

    /** Exact pixel-addressed DST_IN; the entire source rectangle must lie within the base. */
    internal fun applyClippingRegion(source:Bitmap,base:Bitmap,offsetX:Int,offsetY:Int):Bitmap {
        require(offsetX>=0 && offsetY>=0 && offsetX<=base.width-source.width && offsetY<=base.height-source.height)
        if(offsetX==0 && offsetY==0 && source.width==base.width && source.height==base.height)
            return applyClipping(source,base)
        val result=Bitmap.createBitmap(source.width,source.height,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(result)
            canvas.drawBitmap(source,0f,0f,null)
            val clipPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            canvas.drawBitmap(base,-offsetX.toFloat(),-offsetY.toFloat(),clipPaint)
            return result
        } catch(t:Throwable) { result.recycle();throw t }
    }

    internal fun toAndroidBlendMode(mode: BlendModeType): BlendMode = when (mode) {
        BlendModeType.NORMAL -> BlendMode.SRC_OVER
        BlendModeType.MULTIPLY -> BlendMode.MULTIPLY
        BlendModeType.SCREEN -> BlendMode.SCREEN
        BlendModeType.OVERLAY -> BlendMode.OVERLAY
        BlendModeType.ADD -> BlendMode.PLUS
        BlendModeType.DARKEN -> BlendMode.DARKEN
        BlendModeType.COLOR_BURN -> BlendMode.COLOR_BURN
        BlendModeType.LIGHTEN -> BlendMode.LIGHTEN
        BlendModeType.COLOR_DODGE -> BlendMode.COLOR_DODGE
        BlendModeType.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
        BlendModeType.HARD_LIGHT -> BlendMode.HARD_LIGHT
        BlendModeType.DIFFERENCE -> BlendMode.DIFFERENCE
        BlendModeType.EXCLUSION -> BlendMode.EXCLUSION
        BlendModeType.HUE -> BlendMode.HUE
        BlendModeType.SATURATION -> BlendMode.SATURATION
        BlendModeType.COLOR -> BlendMode.COLOR
        BlendModeType.LUMINOSITY -> BlendMode.LUMINOSITY
    }
}

/**
 * Retains rasterized vector layers within a pixel allocation budget.
 *
 * Without it every canvas refresh redrew every vector stroke of every vector layer, so pen-up
 * latency grew with the number of strokes in the line art. Stroke lists are immutable and replaced
 * on every edit, so list identity tells whether a cached image is still current. Cached bitmaps are
 * only read after they are stored.
 */
class VectorLayerCache(
    private val maxBytes: Long = 64L * 1024 * 1024,
    /** For earlier versions of the layer being drawn on; its current image is kept in addition (ADR-0026). */
    private val maxActiveExtraBytes: Long = 16L * 1024 * 1024,
) {
    init {
        require(maxBytes >= 0)
    }

    @get:Synchronized
    internal val retainedBytes: Long
        get() = sharedBytes + (active?.bytes ?: 0)

    /** What [maxBytes] limits: images of the other layers and the picture below the pen. */
    private val sharedBytes: Long
        get() = entries.values.sumOf { it.bytes } + (below?.pixels?.allocationByteCount ?: 0)

    private var activeId: String? = null
    private var active: ActiveVectorLayer? = null

    /** Names the layer being drawn on. The previous one moves to the shared budget if it fits there. */
    @Synchronized
    internal fun setActiveLayer(id: String) {
        if (id == activeId) return
        val old = active
        val tiles = old?.tiles
        if (old != null && tiles != null && tiles.bytes <= maxBytes - sharedBytes) {
            entries[old.id] = Entry(checkNotNull(old.strokes), old.width, old.height, null, tiles)
        }
        active = null
        activeId = id
    }

    /** Tiles of the active layer as in [layer], redrawing as little as possible; null for any other layer. */
    private fun activeTiles(width: Int, height: Int, layer: DrawingLayer): VectorTiles? {
        if (layer.id != activeId) return null
        val slot = active?.takeIf { it.width == width && it.height == height }
            ?: ActiveVectorLayer(layer.id, width, height, maxActiveExtraBytes).also { active = it }
        entries.remove(layer.id)?.takeIf { it.width == width && it.height == height && slot.tiles == null }?.let {
            slot.add(it.strokes, it.tiles ?: VectorTiles.all(it.bitmap!!))
        }
        slot.find(layer.vectorStrokes)?.let { return it }
        slot.append(layer.vectorStrokes)?.let {
            appendCount++
            return it
        }
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val damage = StrokeDamage(image, image)
        for (s in layer.vectorStrokes) StrokeRasterizer.renderStroke(target = image, stroke = s, damage = damage)
        renderCount++
        return VectorTiles.crop(image, damage, null).also { slot.add(layer.vectorStrokes, it) }
    }

    private class Made(val key: Any?, val font: Int, val width: Int, val height: Int, val tiles: VectorTiles)
    private val made = HashMap<String, Made>()

    /** A text, tone or panel layer as tiles, or null if it takes more memory than is set aside. */
    @Synchronized
    internal fun madeTiles(width: Int, height: Int, layer: DrawingLayer): VectorTiles? {
        if (!layer.type.isMade) return null
        val key: Any? = when (layer.type) { LayerType.TONE -> layer.props.tone; LayerType.PANELS -> layer.props.panels; else -> layer.textContent }
        val font = if (layer.type == LayerType.TEXT) FontBook.version else 0
        made[layer.id]?.takeIf { it.key == key && it.font == font && it.width == width && it.height == height }?.let { return it.tiles }
        made.remove(layer.id)
        // Drawn without checking first: it would have to be drawn anyway, and most of it is usually empty.
        val rendered = LayerCompositor.renderLayerToBitmap(width, height, layer) ?: return null
        // filled copies each non-empty tile into an independent bitmap, so the full temporary can go now.
        val tiles = try { VectorTiles.filled(rendered) } finally { rendered.recycle() }
        if (made.values.sumOf { it.tiles.bytes } + tiles.bytes <= MADE_BYTES) made[layer.id] = Made(key, font, width, height, tiles)
        return tiles
    }

    /** Current tiles of the layer being drawn on; null if [layer] is not that layer. */
    @Synchronized
    internal fun tilesOfActive(width: Int, height: Int, layer: DrawingLayer): VectorTiles? = activeTiles(width, height, layer)

    /**
     * The stored image of [layer], a [VectorTiles] or a [Bitmap], or null if strokes would have to be
     * replayed. It is immutable, so it stays right while an autosave uses this cache on another thread.
     */
    @Synchronized
    internal fun imageOf(width: Int, height: Int, layer: DrawingLayer): Any? {
        val slot = active
        if (slot != null && slot.id == layer.id) {
            return if (slot.width == width && slot.height == height) slot.find(layer.vectorStrokes) else null
        }
        val entry = entries[layer.id] ?: return null
        if (entry.width != width || entry.height != height || entry.strokes !== layer.vectorStrokes) return null
        return entry.tiles ?: entry.bitmap
    }

    // Layer snapshots are immutable after publication. Weak keys must not pin deleted artwork.
    private class Backdrop(layers: List<DrawingLayer>, val pixels: Bitmap) {
        private val keys = layers.dropLast(1).map { WeakReference(it) }
        private val generations = IntArray(keys.size) { layers[it].rasterBitmap?.generationId ?: 0 }

        fun matches(width: Int, height: Int, layers: List<DrawingLayer>): Boolean =
            pixels.width == width && pixels.height == height && keys.size == layers.lastIndex &&
                keys.indices.all { keys[it].get() === layers[it] &&
                    generations[it] == (layers[it].rasterBitmap?.generationId ?: 0) }
    }

    private var below: Backdrop? = null

    @Synchronized
    internal fun containsLayer(id: String) = id in entries

    @Synchronized
    internal fun backdrop(width: Int, height: Int, layers: List<DrawingLayer>): Bitmap? {
        val stored = below ?: return null
        if (stored.matches(width, height, layers)) return stored.pixels
        below = null
        return null
    }

    /** Only trade individual entries for a flattened base when multiple vector layers missed admission. */
    @Synchronized
    internal fun rememberBackdrop(layers: List<DrawingLayer>, output: Bitmap) {
        if (output.allocationByteCount > maxBytes) return
        val snapshot = output.copy(Bitmap.Config.ARGB_8888, false) ?: return
        if (snapshot.allocationByteCount > maxBytes) return
        entries.clear()
        below = Backdrop(layers, snapshot)
    }

    private class Entry(
        val strokes: List<StrokeRecord>, val width: Int, val height: Int,
        val bitmap: Bitmap?, val tiles: VectorTiles?,
    ) {
        val bytes = tiles?.bytes ?: bitmap!!.allocationByteCount.toLong()

        fun restore(): Bitmap = bitmap ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            tiles!!.draw(Canvas(it), null)
        }
    }

    @Synchronized
    internal fun drawCachedTiles(canvas: Canvas, width: Int, height: Int, layer: DrawingLayer, paint: Paint): Boolean {
        activeTiles(width, height, layer)?.let {
            it.draw(canvas, paint)
            return true
        }
        val entry = entries[layer.id] ?: return false
        if (entry.width != width || entry.height != height || entry.strokes !== layer.vectorStrokes) return false
        val tiles = entry.tiles ?: return false
        tiles.draw(canvas, paint)
        return true
    }

    private val entries = HashMap<String, Entry>()

    /** Number of times a vector layer was rasterized from scratch (for tests and diagnostics). */
    var renderCount: Int = 0
        private set

    /** Number of times only newly appended strokes were drawn onto a copy of the cached image. */
    var appendCount: Int = 0
        private set

    @Synchronized
    fun get(widthPx: Int, heightPx: Int, layer: DrawingLayer): Bitmap {
        activeTiles(widthPx, heightPx, layer)?.let { tiles ->
            return Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { tiles.draw(Canvas(it), null) }
        }
        val hit = entries[layer.id]
        if (hit != null && hit.strokes === layer.vectorStrokes && hit.width == widthPx && hit.height == heightPx) {
            return hit.restore()
        }
        val strokes = layer.vectorStrokes
        val appendOnly = hit != null && hit.width == widthPx && hit.height == heightPx &&
            hit.strokes.size < strokes.size &&
            ((strokes is VectorStrokeList && strokes.directlyExtends(hit.strokes)) ||
                hit.strokes.indices.all { hit.strokes[it] === strokes[it] })
        val previous = if (appendOnly) hit else null
        val bmp = when {
            previous == null -> Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            previous.bitmap != null -> checkNotNull(previous.bitmap.copy(Bitmap.Config.ARGB_8888, true))
            else -> previous.restore()
        }
        // A dense prefix cannot be reconstructed from the new stamps alone.
        val damage = if (previous?.bitmap == null && maxOf(widthPx, heightPx) > SparseRaster.SIDE) {
            StrokeDamage(bmp, bmp)
        } else null
        for (i in (previous?.strokes?.size ?: 0) until strokes.size) {
            StrokeRasterizer.renderStroke(target = bmp, stroke = strokes[i], damage = damage)
        }
        if (appendOnly) appendCount++ else renderCount++
        // A composite scans layers in order. Evicting on each miss would thrash every frame
        // when the stack exceeds the budget. Keep admitted layers until removed or resized.
        // Consumers may still be reading the old bitmap, so never recycle it here.
        entries.remove(layer.id)
        val budget = maxBytes - sharedBytes
        val tiles = damage?.let { VectorTiles.snapshot(bmp, it, previous?.tiles, budget) }
        if (tiles != null || bmp.allocationByteCount <= budget) {
            entries[layer.id] = Entry(strokes, widthPx, heightPx, if (tiles == null) bmp else null, tiles)
        }
        return bmp
    }

    @Synchronized
    internal fun dropBackdrop() {
        below = null
    }

    /** Drops images of layers that are no longer in the document. */
    @Synchronized
    fun retainOnly(layerIds: Set<String>) {
        entries.keys.retainAll(layerIds)
        made.keys.retainAll(layerIds)
        if (active != null && active?.id !in layerIds) active = null
    }

    @Synchronized
    fun clear() {
        below = null
        active = null
        activeId = null
        entries.clear()
        made.clear()
    }

    private companion object { const val MADE_BYTES = 96L * 1024 * 1024 }
}

/** Layers whose picture is worked out from settings. */
internal val LayerType.isMade: Boolean get() = this == LayerType.TEXT || this == LayerType.TONE || this == LayerType.PANELS
