package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.MaskAction
import com.pashkite.artium.core.model.Vec2

/** Layer masks (ADR-0036): a picture whose opaque parts let the layer show and whose empty parts hide it. */
internal object LayerMasks {
    /** Always returns new bitmaps; the ones of [layer] are not drawn on. */
    fun change(layer: DrawingLayer, action: MaskAction, selection: List<Vec2>, w: Int, h: Int): DrawingLayer {
        fun with(mask: Bitmap) = layer.copy(maskBitmap = mask, props = layer.props.copy(hasLayerMask = true))
        fun blank() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return when (action) {
            MaskAction.REVEAL_ALL -> with(blank().apply { eraseColor(Color.BLACK) })
            MaskAction.HIDE_ALL -> with(blank())
            MaskAction.SHOW_SELECTION -> with(of(w, h, selection))
            MaskAction.HIDE_SELECTION -> with(inverse(of(w, h, selection)))
            MaskAction.INVERT -> layer.maskBitmap?.let { with(inverse(it)) } ?: layer
            MaskAction.REMOVE -> layer.copy(maskBitmap = null, props = layer.props.copy(hasLayerMask = false))
            MaskAction.APPLY -> {
                val mask = layer.maskBitmap ?: return layer
                // Only pixels can take it in; elsewhere the mask stays as it is.
                if (layer.type != LayerType.RASTER && layer.type != LayerType.REFERENCE) return layer
                layer.copy(
                    rasterBitmap = layer.rasterBitmap?.let { LayerCompositor.applyMask(it, mask) }, maskBitmap = null,
                    props = layer.props.copy(hasLayerMask = false),
                )
            }
        }
    }

    fun of(w: Int, h: Int, polygon: List<Vec2>): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (polygon.size < 3) return out
        val path = Path().apply {
            moveTo(polygon[0].x, polygon[0].y)
            for (k in 1 until polygon.size) lineTo(polygon[k].x, polygon[k].y)
            close()
        }
        Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        return out
    }

    private fun inverse(mask: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.BLACK)
        Canvas(out).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        return out
    }
}
