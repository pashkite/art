package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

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

    // Derive the packed layout from the observed native byte offsets; only
    // use bulk int transfers on the two layouts proven by the sample. Other
    // layouts retain the general byte-wise implementation.
    private enum class Packed { ARGB, ABGR, Other }
    private val packed:Packed by lazy {
        val shifts=order.map { if(ByteOrder.nativeOrder()==ByteOrder.LITTLE_ENDIAN) it*8 else (3-it)*8 }
        when(shifts) {
            listOf(24,16,8,0) -> Packed.ARGB
            listOf(24,0,8,16) -> Packed.ABGR
            else -> Packed.Other
        }
    }
    private fun swapRedBlue(value:Int):Int =
        (value and 0xff00ff00.toInt()) or ((value and 0x00ff0000) ushr 16) or ((value and 255) shl 16)

    private fun packedWrite(bitmap:Bitmap,pixels:IntArray,stride:Int,offset:Int,
                            bytes:ByteArray,left:Int,top:Int,width:Int,height:Int):Boolean {
        val layout=packed
        if(layout==Packed.Other || bitmap.rowBytes%4!=0) return false
        val ints=ByteBuffer.wrap(bytes,0,bitmap.byteCount).order(ByteOrder.nativeOrder()).asIntBuffer()
        val row=bitmap.rowBytes/4
        for(y in 0 until height) {
            ints.position((top+y)*row+left)
            val start=offset+y*stride
            if(layout==Packed.ARGB) ints.put(pixels,start,width)
            else for(x in 0 until width) ints.put(swapRedBlue(pixels[start+x]))
        }
        return true
    }

    fun write(bitmap: Bitmap, pixels: IntArray, stride: Int = bitmap.width, offset: Int = 0, fast:Boolean=true,scratchBytes:ByteArray?=null) {
        require(bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(offset >= 0 && stride >= bitmap.width &&
            offset.toLong() + (bitmap.height - 1L) * stride + bitmap.width <= pixels.size)
        val bytes=scratchBytes?.also { require(it.size>=bitmap.byteCount) } ?: ByteArray(bitmap.byteCount)
        // Every pixel byte is replaced, but uncommon padded rows must not
        // inherit stale bytes from a previous bitmap.
        if(scratchBytes!=null && bitmap.rowBytes!=bitmap.width*4) java.util.Arrays.fill(bytes,0,bitmap.byteCount,0.toByte())
        if(fast && packedWrite(bitmap,pixels,stride,offset,bytes,0,0,bitmap.width,bitmap.height)) {
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes,0,bitmap.byteCount));return
        }
        val indices = order
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val color = pixels[offset + y * stride + x]
            val at = y * bitmap.rowBytes + x * 4
            bytes[at + indices[0]] = (color ushr 24).toByte()
            bytes[at + indices[1]] = (color ushr 16).toByte()
            bytes[at + indices[2]] = (color ushr 8).toByte()
            bytes[at + indices[3]] = color.toByte()
        }
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes,0,bitmap.byteCount))
    }

    /** Seed a cropped premul tile inside a transparent canonical apron.
     * Use one transfer buffer; never unpremultiply or allocate a full IntArray.
     */
    fun seedCrop(bitmap:Bitmap,pixels:IntArray,stride:Int,left:Int,top:Int,width:Int,height:Int,bytes:ByteArray,fast:Boolean=true) {
        require(bitmap.config==Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(left in 0..bitmap.width-width && top in 0..bitmap.height-height &&
            width>0 && height>0 && stride>=width && (height-1L)*stride+width<=pixels.size &&
            bytes.size>=bitmap.byteCount)
        java.util.Arrays.fill(bytes,0,bitmap.byteCount,0.toByte())
        if(fast && packedWrite(bitmap,pixels,stride,0,bytes,left,top,width,height)) {
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes,0,bitmap.byteCount));return
        }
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
             width: Int = bitmap.width, height: Int = bitmap.height, scratchBytes: ByteArray? = null, fast:Boolean=true) {
        require(bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.isPremultiplied)
        require(width in 1..bitmap.width && height in 1..bitmap.height && left in 0..bitmap.width-width &&
            top in 0..bitmap.height-height && stride >= width && (height-1L)*stride+width <= pixels.size)
        val bytes = scratchBytes?.also { require(it.size >= bitmap.byteCount) } ?: ByteArray(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(ByteBuffer.wrap(bytes, 0, bitmap.byteCount))
        if(fast && packed!=Packed.Other && bitmap.rowBytes%4==0) {
            val ints=ByteBuffer.wrap(bytes,0,bitmap.byteCount).order(ByteOrder.nativeOrder()).asIntBuffer()
            val row=bitmap.rowBytes/4
            for(y in 0 until height) {
                ints.position((top+y)*row+left)
                ints.get(pixels,y*stride,width)
                if(packed==Packed.ABGR) for(x in 0 until width) {
                    val at=y*stride+x
                    pixels[at]=swapRedBlue(pixels[at])
                }
            }
            return
        }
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
