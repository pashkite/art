package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import com.pashkite.artium.core.model.Vec2
import kotlin.math.max
import kotlin.math.roundToInt

enum class CopyStudyDisplayMode(val labelKo: String) {
    SPLIT("좌우 분할 모작"),
    OVERLAY("오버레이 비교"),
    TRACING("트레이싱 연습 (별도 기록)"),
}

data class CopyStudyState(
    val displayMode: CopyStudyDisplayMode = CopyStudyDisplayMode.SPLIT,
    val overlayOpacity: Float = 0.45f,
    val showGrid: Boolean = true,
    val grayscaleReference: Boolean = false,
    val flipHorizontal: Boolean = false,
    val syncZoomPan: Boolean = true,
    val anchorPoints: List<Vec2> = emptyList(),
) {
    /**
     * Strictly distinguishes tracing sessions from independent copy study logs (PRODUCT_SPEC §67).
     */
    val isTracingSession: Boolean get() = displayMode == CopyStudyDisplayMode.TRACING
}

/**
 * Paper Sketch Capture & Perspective Correction Engine (BENCHMARK B03):
 * Applies 4-corner perspective homography (`Matrix.setPolyToPoly`), 90° rotation,
 * and optional contrast/grayscale cleanup for photographed sketchbook drawings.
 */
object PaperSketchCorrector {

    fun correctFourCornerPerspective(
        source: Bitmap,
        topLeft: Vec2,
        topRight: Vec2,
        bottomRight: Vec2,
        bottomLeft: Vec2,
        outputWidth: Int = 1024,
        outputHeight: Int = 1024,
        rotationDegrees: Int = 0,
        enhanceSketchContrast: Boolean = true,
    ): Bitmap {
        val w = max(32, outputWidth)
        val h = max(32, outputHeight)
        val srcPoly = floatArrayOf(
            topLeft.x, topLeft.y,
            topRight.x, topRight.y,
            bottomRight.x, bottomRight.y,
            bottomLeft.x, bottomLeft.y,
        )
        val dstPoly = floatArrayOf(
            0f, 0f,
            w.toFloat(), 0f,
            w.toFloat(), h.toFloat(),
            0f, h.toFloat(),
        )

        val matrix = Matrix()
        matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)

        val warped = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (enhanceSketchContrast) {
            val cm = ColorMatrix().apply {
                setSaturation(0.15f)
                val contrast = 1.25f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    ),
                )
            }
            paint.colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, matrix, paint)

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRot == 0) return warped
        val rotMatrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
        val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, rotMatrix, true)
        warped.recycle()
        return rotated
    }
}
