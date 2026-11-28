package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class TextLayerContent(
    val text: String = "",
    val position: Vec2 = Vec2(100f, 100f),
    val fontSizePx: Float = 42f,
    val colorArgb: Long = 0xFF1A1A1A,
    val bold: Boolean = false,
)

/**
 * Tile-keyed dirty-region cache for large canvas raster backing (256x256 tiles).
 */
data class TileKey(val col: Int, val row: Int)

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
 * Deterministic compositor supporting all 5 layer types, 5 blend modes,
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
    ): Bitmap {
        val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (backgroundColorArgb != Color.TRANSPARENT) {
            canvas.drawColor(backgroundColorArgb)
        }

        val groupMap = layers.filter { it.type == LayerType.GROUP }.associateBy { it.id }

        fun isEffectivelyVisible(layer: DrawingLayer): Boolean {
            if (!layer.props.visible) return false
            if (excludePrivateAndRef && layer.isExcludedFromTimelapse()) return false
            var parentId = layer.props.parentGroupId
            while (parentId != null) {
                val parent = groupMap[parentId] ?: break
                if (!parent.props.visible) return false
                if (excludePrivateAndRef && parent.isExcludedFromTimelapse()) return false
                parentId = parent.props.parentGroupId
            }
            return true
        }

        fun effectiveOpacity(layer: DrawingLayer): Float {
            var op = layer.props.opacity
            var parentId = layer.props.parentGroupId
            while (parentId != null) {
                val parent = groupMap[parentId] ?: break
                op *= parent.props.opacity
                parentId = parent.props.parentGroupId
            }
            return op.coerceIn(0f, 1f)
        }

        var lastBaseBitmap: Bitmap? = null

        for (layer in layers) {
            if (layer.type == LayerType.GROUP) continue
            if (!isEffectivelyVisible(layer)) continue

            val layerBmp = renderLayerToBitmap(widthPx, heightPx, layer) ?: continue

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

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (effectiveOpacity(layer) * 255f).roundToInt().coerceIn(0, 255)
                blendMode = toAndroidBlendMode(layer.props.blendMode)
            }
            canvas.drawBitmap(clippedBmp, 0f, 0f, paint)
        }

        return out
    }

    fun renderLayerToBitmap(widthPx: Int, heightPx: Int, layer: DrawingLayer): Bitmap? {
        return when (layer.type) {
            LayerType.GROUP -> null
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
            LayerType.TEXT -> {
                val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                val content = layer.textContent ?: return bmp
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = content.colorArgb.toInt()
                    textSize = content.fontSizePx
                    isFakeBoldText = content.bold
                }
                val lines = content.text.split("\n")
                var y = content.position.y
                for (line in lines) {
                    canvas.drawText(line, content.position.x, y, paint)
                    y += content.fontSizePx * 1.3f
                }
                bmp
            }
        }
    }

    private fun applyMask(source: Bitmap, mask: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, null)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(mask, null, Rect(0, 0, source.width, source.height), maskPaint)
        return result
    }

    private fun applyClipping(source: Bitmap, base: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, null)
        val clipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(base, 0f, 0f, clipPaint)
        return result
    }

    private fun toAndroidBlendMode(mode: BlendModeType): BlendMode = when (mode) {
        BlendModeType.NORMAL -> BlendMode.SRC_OVER
        BlendModeType.MULTIPLY -> BlendMode.MULTIPLY
        BlendModeType.SCREEN -> BlendMode.SCREEN
        BlendModeType.OVERLAY -> BlendMode.OVERLAY
        BlendModeType.ADD -> BlendMode.PLUS
    }
}
