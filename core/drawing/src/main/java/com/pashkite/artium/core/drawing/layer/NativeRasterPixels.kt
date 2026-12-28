package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import java.nio.ByteBuffer

/**
 * Exact premultiplied ARGB channels without the lossy getPixels/setPixels conversion.
 * Detect native channel byte offsets once rather than depending on CPU byte order.
 */
internal object NativeRasterPixels {
    private val order: IntArray by lazy {
        val sample = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            sample.eraseColor(0xff123456.toInt())
            val bytes = ByteArray(sample.byteCount)
            sample.copyPixelsToBuffer(ByteBuffer.wrap(bytes))
            intArrayOf(0xff, 0x12, 0x34, 0x56).map { value ->
                (0..3).first { (bytes[it].toInt() and 255) == value }
            }.toIntArray().also { check(it.toSet().size == 4) }
        } finally { sample.recycle() }
    }

    fun write(bitmap: Bitmap, pixels: IntArray, stride: Int = bitmap.width, offset: Int = 0) {
        require(bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(offset >= 0 && stride >= bitmap.width &&
            offset.toLong() + (bitmap.height - 1L) * stride + bitmap.width <= pixels.size)
        val bytes = ByteArray(bitmap.byteCount)
        val indices = order
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val color = pixels[offset + y * stride + x]
            val at = y * bitmap.rowBytes + x * 4
            bytes[at + indices[0]] = (color ushr 24).toByte()
            bytes[at + indices[1]] = (color ushr 16).toByte()
            bytes[at + indices[2]] = (color ushr 8).toByte()
            bytes[at + indices[3]] = color.toByte()
        }
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
    }

    /** Seed a cropped premul tile inside a transparent canonical apron.
     * Use one transfer buffer; never unpremultiply or allocate a full IntArray.
     */
    fun seedCrop(bitmap:Bitmap,pixels:IntArray,stride:Int,left:Int,top:Int,width:Int,height:Int,bytes:ByteArray) {
        require(bitmap.config==Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(left in 0..bitmap.width-width && top in 0..bitmap.height-height &&
            width>0 && height>0 && stride>=width && (height-1L)*stride+width<=pixels.size &&
            bytes.size>=bitmap.byteCount)
        java.util.Arrays.fill(bytes,0,bitmap.byteCount,0.toByte())
        val indices=order
        for(y in 0 until height) for(x in 0 until width) {
            val color=pixels[y*stride+x]
            val at=(top+y)*bitmap.rowBytes+(left+x)*4
            bytes[at+indices[0]]=(color ushr 24).toByte()
            bytes[at+indices[1]]=(color ushr 16).toByte()
            bytes[at+indices[2]]=(color ushr 8).toByte()
            bytes[at+indices[3]]=color.toByte()
        }
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes,0,bitmap.byteCount))
    }

    fun read(bitmap: Bitmap, pixels: IntArray, stride: Int, left: Int = 0, top: Int = 0,
             width: Int = bitmap.width, height: Int = bitmap.height, scratchBytes: ByteArray? = null) {
        require(bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(width in 1..bitmap.width && height in 1..bitmap.height && left in 0..bitmap.width-width &&
            top in 0..bitmap.height-height && stride >= width && (height-1L)*stride+width <= pixels.size)
        val bytes = scratchBytes?.also { require(it.size >= bitmap.byteCount) } ?: ByteArray(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(ByteBuffer.wrap(bytes, 0, bitmap.byteCount))
        val indices = order
        for (y in 0 until height) for (x in 0 until width) {
            val at = (y + top) * bitmap.rowBytes + (x + left) * 4
            pixels[y * stride + x] =
                ((bytes[at + indices[0]].toInt() and 255) shl 24) or
                ((bytes[at + indices[1]].toInt() and 255) shl 16) or
                ((bytes[at + indices[2]].toInt() and 255) shl 8) or (bytes[at + indices[3]].toInt() and 255)
        }
    }
}
