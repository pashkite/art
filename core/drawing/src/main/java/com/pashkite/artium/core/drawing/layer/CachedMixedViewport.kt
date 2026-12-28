package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import java.util.concurrent.CancellationException
import java.nio.ByteBuffer

/**
 * One private premultiplied viewport retained for same-state repeats and small
 * integer-pixel pans. No retained full-layer/document bitmap. The underlying
 * mixed compositor is pixel-local; all vector source pixels remain canonical.
 * Geometry, source/mask order, background, raster append length and vector
 * revision are compared under the two store locks. There is no cross-edit
 * reuse or cross-file transaction. The caller still owns the returned Bitmap.
 */
internal class CachedMixedViewport(
    private val raster:SparseTileJournal,
    private val vector:DiskVectorStrokeStore,
    private val reuseOverlap:Boolean=true,
) {
    private val renderer=MixedLargeViewport(raster,vector,cacheVectorAdmission=reuseOverlap)
    private data class Region(val x:Int,val y:Int,val w:Int,val h:Int) {
        val right get()=x+w
        val bottom get()=y+h
        fun intersect(other:Region):Region? {
            val l=maxOf(x,other.x);val t=maxOf(y,other.y)
            val r=minOf(right,other.right);val b=minOf(bottom,other.bottom)
            return if(r>l && b>t) Region(l,t,r-l,b-t) else null
        }
    }
    private data class State(val rasterLength:Long,val vectorRevision:Long,
                             val layers:List<MixedLargeViewport.Layer>,val background:Int)
    // Native ARGB_8888 bytes in tightly packed rows: never persisted or exchanged
    // with another device. Avoid swizzling every pixel for a same-format copy.
    private data class Frame(val region:Region,val state:State,val pixels:ByteArray)
    private var previous:Frame?=null
    internal var lastReusedPixels=0
        private set
    internal var lastRenderedPixels=0
        private set

    private fun readPacked(b:Bitmap):ByteArray {
        require(b.config==Bitmap.Config.ARGB_8888 && b.isPremultiplied)
        val stride=b.width*4
        val raw=ByteArray(b.byteCount)
        b.copyPixelsToBuffer(ByteBuffer.wrap(raw))
        if(b.rowBytes==stride && raw.size==stride*b.height) return raw
        return ByteArray(stride*b.height).also { bytes ->
            for(y in 0 until b.height) raw.copyInto(bytes,y*stride,y*b.rowBytes,y*b.rowBytes+stride)
        }
    }

    private fun writePacked(b:Bitmap,bytes:ByteArray) {
        require(b.config==Bitmap.Config.ARGB_8888 && b.isPremultiplied && bytes.size==b.width*b.height*4)
        val stride=b.width*4
        val native=if(b.rowBytes==stride && b.byteCount==bytes.size) bytes else ByteArray(b.byteCount).also { raw ->
            for(y in 0 until b.height) bytes.copyInto(raw,y*b.rowBytes,y*stride,(y+1)*stride)
        }
        b.copyPixelsFromBuffer(ByteBuffer.wrap(native))
    }

    fun render(layers:List<MixedLargeViewport.Layer>,left:Int,top:Int,width:Int,height:Int,
               background:Int=0,isCurrent:()->Boolean={true}):Bitmap=synchronized(raster) {
        synchronized(vector) {
            require(width in 1..2048 && height in 1..2048 && width.toLong()*height<=1024L*1024)
            require(left in 0..raster.width-width && top in 0..raster.height-height && layers.size<=4096)
            val ordered=layers.toList()
            // Validate IDs even if the next result would reuse every pixel.
            ordered.forEach { layer->
                val source=layer.source
                if(source is MixedLargeViewport.Source.Raster) require(raster.hasLayer(source.layerId))
                layer.maskRasterId?.let { require(raster.hasLayer(it)) }
            }
            fun checkCurrent() {
                if(!isCurrent()) throw CancellationException("Superseded mixed viewport")
            }
            checkCurrent()
            val region=Region(left,top,width,height)
            // Journal appends only, including metadata and Undo/Redo markers.
            // Failed/rolled back commits restore the prior length and state;
            // compaction writes a separate file, never truncates this open store.
            val state=State(raster.bytesOnDisk,vector.currentRevision(),ordered,background)
            val old=previous?.takeIf { reuseOverlap && it.state==state }
            val intersection=old?.region?.intersect(region)
                ?.takeIf { it.w.toLong()*it.h*4>=width.toLong()*height*3 } // at least 75% overlap
            lastReusedPixels=0;lastRenderedPixels=0
            if(old!=null && intersection==region && old.region==region) {
                lastReusedPixels=width*height
                val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                try { writePacked(out,old.pixels);checkCurrent();out }
                catch(t:Throwable) { out.recycle();throw t }
            } else if(intersection==null) {
                val full=renderer.render(ordered,left,top,width,height,background,isCurrent)
                try {
                    lastRenderedPixels=width*height
                    if(reuseOverlap) {
                        val pixels=readPacked(full)
                        checkCurrent()
                        previous=Frame(region,state,pixels)
                    }
                    full
                } catch(t:Throwable) { full.recycle();throw t }
            } else {
                // Batch the complete new canonical union once; narrow strip renders
                // can safely reuse this conservative superset instead of repeating SQL.
                renderer.prepareVectorAdmission(ordered,left,top,width,height,isCurrent)
                val pixels=ByteArray(width*height*4)
                for(y in intersection.y until intersection.bottom) {
                    val source=((y-old.region.y)*old.region.w+(intersection.x-old.region.x))*4
                    val dest=((y-top)*width+(intersection.x-left))*4
                    old.pixels.copyInto(pixels,dest,source,source+intersection.w*4)
                }
                lastReusedPixels=intersection.w*intersection.h
                fun strip(x:Int,y:Int,w:Int,h:Int) {
                    if(w<=0 || h<=0) return
                    checkCurrent()
                    val b=renderer.render(ordered,x,y,w,h,background,isCurrent)
                    try {
                        val src=readPacked(b)
                        for(row in 0 until h) src.copyInto(pixels,((y-top+row)*width+x-left)*4,row*w*4,(row+1)*w*4)
                    } finally { b.recycle() }
                    lastRenderedPixels+=w*h
                }
                // Four disjoint exposed rectangles around the retained intersection.
                strip(left,top,width,intersection.y-top)
                strip(left,intersection.bottom,width,region.bottom-intersection.bottom)
                strip(left,intersection.y,intersection.x-left,intersection.h)
                strip(intersection.right,intersection.y,region.right-intersection.right,intersection.h)
                check(lastReusedPixels+lastRenderedPixels==width*height)
                checkCurrent()
                val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                try {
                    writePacked(out,pixels)
                    checkCurrent()
                    previous=Frame(region,state,pixels)
                    out
                } catch(t:Throwable) { out.recycle();throw t }
            }
        }
    }
}
