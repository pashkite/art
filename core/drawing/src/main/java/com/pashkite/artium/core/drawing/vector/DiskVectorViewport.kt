package com.pashkite.artium.core.drawing.vector

import android.graphics.Bitmap
import android.graphics.Matrix
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.StrokeRecord
import kotlin.math.max
import kotlin.math.ceil

/**
 * Deliberately narrow, private lineart store. Admission proves its centerlines
 * can be inflated by a fixed margin without excluding any rendered stamp.
 * Unsupported sampling brushes / custom tips / erasers remain normal Studio features.
 */
internal object VectorViewportAdmission {
    const val MARGIN = 384
    fun requireSupported(stroke: StrokeRecord): Int {
        val style=stroke.style
        require(stroke.isVector && !style.isEraser && style.tip==null &&
            style.brushType in setOf(BrushType.ROUND_BRUSH,BrushType.INK_PEN,BrushType.PENCIL,BrushType.MARKER)) {
            "This experimental vector viewport supports lineart brushes only"
        }
        require(style.brushVersion in 1..StrokeRasterizer.CURRENT_BRUSH_VERSION)
        require(style.sizePx in .5f..64f)
        require(stroke.renderedPoints.isNotEmpty() && StrokeBounds.of(stroke.renderedPoints)!=null)
        require(stroke.rawPoints.all { it.x.isFinite() && it.y.isFinite() && it.pressure in 0f..1f &&
            it.tilt.isFinite() && it.orientation.isFinite() })
        require(stroke.vectorWidths.all { it in .5f..64f })
        require(stroke.clipPolygon.all { it.x.isFinite() && it.y.isFinite() })
        val preset=DefaultBrushes.effectivePreset(style)
        require(preset.pressureSizeInfluence in 0f..1f && preset.pressureOpacityInfluence in 0f..1f &&
            preset.pressureGamma in .2f..4f && preset.tiltWidthInfluence in 0f..1f &&
            preset.tiltSizeScale in 0f..4f && preset.spacingRatio.isFinite())
        // Pressure is clamped [0,1]; interpolated widths never exceed maximum width.
        // Tilt major <= baseRadius * (1 + tiltSizeScale); minor <= baseRadius*1.5.
        // Rasterizer's stamp write envelope is 2*max(major,minor)+4.
        val width = max(style.sizePx,stroke.vectorWidths.maxOrNull() ?: 0f)
        val tilt = preset.tiltSupported && stroke.rawPoints.any { it.tiltSupported }
        val factor=if(tilt) max(1f+preset.tiltSizeScale,1.5f) else 1f
        val reach = max(1f,width)*factor+4f
        require(reach < MARGIN-2)
        return ceil(reach).toInt()+2
    }
}

/**
 * Experimental worker-thread viewport, one layer at a time. Render a fixed
 * document-aligned tile + full stamp apron, crop exact native premul pixels.
 * Canonical tile coordinates make overlapping pan requests pixel-identical.
 * This is a new render path, not a migration of old Studio vector raster pixels.
 */
internal class DiskVectorViewport(private val store: DiskVectorStrokeStore, private val cacheTiles: Int=32,
                                  private val decodeMemoBytes: Int=4*1024*1024, private val replayAppends:Boolean=true,
                                  private val reuseHistoryStates:Boolean=true,
                                  private val fastNativePixels:Boolean=true) {
    companion object { internal const val SIDE=256 }
    private data class Key(val layer:String,val col:Int,val row:Int,val docW:Int,val docH:Int)
    private data class Tile(val pixels:IntArray,val revision:Long,val state:Long)
    private data class StateKey(val key:Key,val state:Long)
    private val cache=LinkedHashMap<Key,Tile>(16,.75f,true)
    private val priorStates=LinkedHashMap<StateKey,Tile>(16,.75f,true)
    private val historyReuse get()=reuseHistoryStates && store.supportsHistoryState
    internal val retainedTileCount get()=cache.size+priorStates.size
    internal var lastHistoryTiles=0
        private set

    private fun publish(key:Key,tile:Tile,old:Tile?) {
        if(cacheTiles==0) return
        if(historyReuse && old!=null && old.state!=tile.state && old.pixels!==tile.pixels) {
            priorStates[StateKey(key,old.state)]=old
        }
        priorStates.remove(StateKey(key,tile.state))
        cache[key]=tile
        // Never increase the existing cache budget; prioritize recent current tiles.
        while(priorStates.size>cacheTiles/2 || cache.size+priorStates.size>cacheTiles && priorStates.isNotEmpty())
            priorStates.remove(priorStates.keys.first())
        while(cache.size>cacheTiles) cache.remove(cache.keys.first())
    }
    internal var lastReplayedTiles=0
        private set
    private var cacheRevision=-1L
    private var cacheState=-1L
    internal var lastRenderedTiles = 0
        private set
    internal var lastDecodedRecords=0
        private set
    internal var lastReusedRecords=0
        private set
    private val layerMargins=HashMap<String,Int>()
    init {
        require(store.lineartOnly) { "A general vector file has no proven brush footprint bound" }
        require(cacheTiles in 0..64 && decodeMemoBytes in 0..8*1024*1024)
    }

    /** One work surface and one native transfer buffer for the entire viewport, not one allocation per tile. */
    private class Scratch : java.io.Closeable {
        private var bitmap:Bitmap?=null
        private var bytes:ByteArray?=null
        fun acquire(width:Int,height:Int):Bitmap {
            val previous=bitmap
            if(previous!=null && previous.width==width && previous.height==height) {
                previous.eraseColor(0);return previous
            }
            previous?.recycle()
            bitmap=null
            return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also { bitmap=it }
        }
        fun transferBuffer(size:Int):ByteArray = bytes?.takeIf { it.size>=size } ?: ByteArray(size).also {bytes=it}
        override fun close() { bitmap?.recycle();bitmap=null;bytes=null }
    }

    private fun tile(key:Key,scratch:Scratch,memo:DiskVectorStrokeStore.DecodeMemo,isCurrent: () -> Boolean):IntArray {
        val old=cache[key]
        val revision=cacheRevision
        val state=cacheState
        if(historyReuse) {
            if(old?.state==state) {
                cache[key]=Tile(old.pixels,revision,state)
                if(old.revision!=revision) lastHistoryTiles++
                return old.pixels
            }
            val restored=priorStates[StateKey(key,state)]
            if(restored!=null) {
                ensureCurrent(isCurrent)
                publish(key,Tile(restored.pixels,revision,state),old)
                lastHistoryTiles++
                return restored.pixels
            }
        }
        val left=key.col*SIDE;val top=key.row*SIDE
        val w=minOf(SIDE,key.docW-left);val h=minOf(SIDE,key.docH-top)
        if(old!=null) {
            val changes=store.dirtySince(old.revision)
            if(changes!=null && changes.none { region ->
                region.layer==key.layer && (region.box?.let {
                    it.left<=left+w && it.right>=left && it.top<=top+h && it.bottom>=top
                } ?: true)
            }) {
                cache[key]=Tile(old.pixels,revision,state)
                return old.pixels
            }
        }
        lastRenderedTiles++
        // Keep rendering origin invariant across edits (a new wide stroke must not change
        // AA of old strokes elsewhere). Only the SQL query margin uses the layer bound.
        val apron=VectorViewportAdmission.MARGIN
        val queryMargin=layerMargins.getOrPut(key.layer) { store.lineartMargin(key.layer) }
        val x0=(left-apron).coerceAtLeast(0);val y0=(top-apron).coerceAtLeast(0)
        val x1=(left+w+apron).coerceAtMost(key.docW);val y1=(top+h+apron).coerceAtMost(key.docH)
        val candidates=DiskVectorStrokeStore.Box(left-queryMargin,top-queryMargin,left+w+queryMargin,top+h+queryMargin)
        var work:Bitmap?=null
        val cursor=if(replayAppends && old!=null) store.appendCursorSince(old.revision,key.layer,candidates) else null
        val seed=if(cursor!=null) checkNotNull(old).pixels else null
        if(seed!=null) lastReplayedTiles++
        val pixels=IntArray(SIDE*SIDE)
        run {
            val transform=Matrix().apply { setTranslate(-x0.toFloat(),-y0.toFloat()) }
            var token: DiskVectorStrokeStore.PageToken?=cursor
            do {
                ensureCurrent(isCurrent)
                val page=store.read(key.layer,candidates,token,memo)
                page.records.forEach { stroke ->
                    ensureCurrent(isCurrent)
                    val margin=VectorViewportAdmission.requireSupported(stroke)
                    require(margin<=queryMargin) { "Stored layer margin is inconsistent" }
                    val box=StrokeBounds.of(stroke.renderedPoints,margin.toFloat())
                    if(box==null || box.overlaps(StrokeBounds(left.toFloat(),top.toFloat(),(left+w).toFloat(),(top+h).toFloat()))) {
                        val target=work ?: scratch.acquire(x1-x0,y1-y0).also {
                            if(seed!=null) NativeRasterPixels.seedCrop(it,seed,SIDE,left-x0,top-y0,w,h,
                                scratch.transferBuffer(it.byteCount),fast=fastNativePixels)
                            work=it
                        }
                        // A canonical scratch still has its original origin/apron.
                        // Only the cropped tile is copied out; stamps fully outside of
                        // it have no effect for admitted modern non-sampling brushes.
                        val centers=if(stroke.style.brushVersion>=2) android.graphics.RectF(
                            (left-margin).toFloat(),(top-margin).toFloat(),
                            (left+w+margin).toFloat(),(top+h+margin).toFloat()) else null
                        StrokeRasterizer.renderStroke(target,stroke,transform=transform,stampCenterBounds=centers)
                    }
                }
                token=page.next
            } while(token!=null)
            work?.let { bitmap ->
                NativeRasterPixels.read(bitmap,pixels,SIDE,left-x0,top-y0,w,h,scratch.transferBuffer(bitmap.byteCount),fast=fastNativePixels)
            } ?: seed?.copyInto(pixels)
        }
        ensureCurrent(isCurrent)
        publish(key,Tile(pixels,revision,state),old)
        return pixels
    }

    private fun ensureCurrent(isCurrent: () -> Boolean) {
        if (!isCurrent()) throw java.util.concurrent.CancellationException("Superseded viewport")
    }

    fun render(layer: String, left: Int, top: Int, width: Int, height: Int,
               documentWidth: Int, documentHeight: Int, isCurrent: () -> Boolean = { true }): Bitmap = synchronized(store) {
        ensureCurrent(isCurrent)
        require(documentWidth in 1..65_536 && documentHeight in 1..65_536)
        require(width in 1..2048 && height in 1..2048 &&
            left in 0..documentWidth-width && top in 0..documentHeight-height)
        val revision=store.currentRevision()
        if(cacheRevision!=revision) {
            // Each bounded cache entry retains its actual revision until successfully
            // read or replayed. Do not advance dirty tiles after a cancelled render.
            // Bound increases can change the SQL query margin, but not the fixed raster origin.
            layerMargins.clear()
            cacheRevision=revision
            cacheState=store.currentRenderState()
        }
        lastRenderedTiles=0
        lastReplayedTiles=0
        lastHistoryTiles=0
        lastDecodedRecords=0; lastReusedRecords=0
        val memo=store.newDecodeMemo(decodeMemoBytes)
        val pixels=IntArray(width*height)
        Scratch().use { scratch ->
        for(row in top/SIDE..(top+height-1)/SIDE) for(col in left/SIDE..(left+width-1)/SIDE) {
            ensureCurrent(isCurrent)
            val src=tile(Key(layer,col,row,documentWidth,documentHeight),scratch,memo,isCurrent)
            val x0=maxOf(left,col*SIDE);val y0=maxOf(top,row*SIDE)
            val x1=minOf(left+width,(col+1)*SIDE);val y1=minOf(top+height,(row+1)*SIDE)
            for(y in y0 until y1) {
                val start=(y-row*SIDE)*SIDE+x0-col*SIDE
                src.copyInto(pixels,(y-top)*width+x0-left,start,start+x1-x0)
            }
        }
        }
        ensureCurrent(isCurrent)
        lastDecodedRecords=memo.decoded; lastReusedRecords=memo.reused
        val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try { NativeRasterPixels.write(out,pixels,fast=fastNativePixels) } catch(t:Throwable) { out.recycle();throw t }
        out
    }
}
