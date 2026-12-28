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
                                  private val fastNativePixels:Boolean=true,
                                  private val prefetchColdTiles:Boolean=true) {
    companion object { internal const val SIDE=256 }
    private data class Key(val layer:String,val col:Int,val row:Int,val docW:Int,val docH:Int)
    private data class PixelRect(val left:Int,val top:Int,val right:Int,val bottom:Int) {
        val width get()=right-left
        val height get()=bottom-top
        fun intersection(other:PixelRect):PixelRect? {
            val l=maxOf(left,other.left);val t=maxOf(top,other.top)
            val r=minOf(right,other.right);val b=minOf(bottom,other.bottom)
            return if(l<r && t<b) PixelRect(l,t,r,b) else null
        }
        fun union(other:PixelRect)=PixelRect(minOf(left,other.left),minOf(top,other.top),
            maxOf(right,other.right),maxOf(bottom,other.bottom))
    }
    private class TilePixels(val pixels:IntArray,knownEmpty:Boolean) {
        // Only tight rendering needs bounds; scan once per immutable tile
        // and reuse through history/revision aliases. Alpha-zero is transparent.
        val ink:PixelRect? by lazy(LazyThreadSafetyMode.NONE) {
            if(knownEmpty) null else {
                var l=SIDE;var t=SIDE;var r=0;var b=0
                for(y in 0 until SIDE) for(x in 0 until SIDE) {
                    if(pixels[y*SIDE+x] ushr 24==0) continue
                    l=minOf(l,x);t=minOf(t,y);r=maxOf(r,x+1);b=maxOf(b,y+1)
                }
                if(l<r && t<b) PixelRect(l,t,r,b) else null
            }
        }
    }
    private data class Tile(val content:TilePixels,val revision:Long,val state:Long) {
        val pixels get()=content.pixels
    }
    data class TightBitmap(val bitmap:Bitmap,val left:Int,val top:Int)
    private data class StateKey(val key:Key,val state:Long)
    private val cache=LinkedHashMap<Key,Tile>(16,.75f,true)
    private val priorStates=LinkedHashMap<StateKey,Tile>(16,.75f,true)
    private val historyReuse get()=reuseHistoryStates && store.supportsHistoryState
    internal val retainedTileCount get()=cache.size+priorStates.size
    internal var lastScratchAllocations=0
        private set
    internal var lastPrefetchedRecords=0
        private set
    internal var lastPrefetchFallback=false
        private set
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
    internal class Scratch : java.io.Closeable {
        var allocations=0
            private set
        private var closed=false
        private var bitmap:Bitmap?=null
        private var bytes:ByteArray?=null
        fun acquire(width:Int,height:Int):Bitmap {
            check(!closed)
            val previous=bitmap
            if(previous!=null && previous.width==width && previous.height==height) {
                previous.eraseColor(0);return previous
            }
            previous?.recycle()
            bitmap=null
            return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also { bitmap=it;allocations++ }
        }
        fun transferBuffer(size:Int):ByteArray {
            check(!closed)
            return bytes?.takeIf { it.size>=size } ?: ByteArray(size).also {bytes=it}
        }
        override fun close() { closed=true;bitmap?.recycle();bitmap=null;bytes=null }
    }

    private data class Candidate(val record:StrokeRecord,val reach:Int,val bounds:StrokeBounds?)
    /** Only completely cold contiguous groups of 2–4 tiles. Use the existing
     * decode memo raw budget (default 4MiB), and a stricter 256-entry admission. Overflow uses
     * ordinary page queries. No stroke payload is retained across renders.
     */
    private fun prefetch(layer:String,left:Int,top:Int,width:Int,height:Int,docW:Int,docH:Int,
                         isCurrent:()->Boolean):List<Candidate>? {
        if(!prefetchColdTiles || decodeMemoBytes==0) return null
        val firstCol=left/SIDE;val lastCol=(left+width-1)/SIDE
        val firstRow=top/SIDE;val lastRow=(top+height-1)/SIDE
        val count=(lastCol-firstCol+1)*(lastRow-firstRow+1)
        if(count !in 2..4) return null
        for(row in firstRow..lastRow) for(col in firstCol..lastCol)
            if(cache.containsKey(Key(layer,col,row,docW,docH))) return null
        // The union of canonical crop regions inflated by the exact layer query margin.
        val margin=layerMargins.getOrPut(layer) { store.lineartMargin(layer) }
        val box=DiskVectorStrokeStore.Box(firstCol*SIDE-margin,firstRow*SIDE-margin,
            minOf(docW,(lastCol+1)*SIDE)+margin,minOf(docH,(lastRow+1)*SIDE)+margin)
        val result=store.readColdUnion(layer,box,decodeMemoBytes,isCurrent)
            ?: run { lastPrefetchFallback=true;return null }
        return result.map {
            ensureCurrent(isCurrent)
            val reach=VectorViewportAdmission.requireSupported(it)
            require(reach<=margin)
            Candidate(it,reach,StrokeBounds.of(it.renderedPoints,reach.toFloat()))
        }.also { lastPrefetchedRecords=it.size }
    }

    private fun tile(key:Key,scratch:Scratch,memo:DiskVectorStrokeStore.DecodeMemo,isCurrent: () -> Boolean,
                     prefetched:List<Candidate>?):Tile {
        val old=cache[key]
        val revision=cacheRevision
        val state=cacheState
        if(historyReuse) {
            if(old?.state==state) {
                val updated=old.copy(revision=revision,state=state)
                cache[key]=updated
                if(old.revision!=revision) lastHistoryTiles++
                return updated
            }
            val restored=priorStates[StateKey(key,state)]
            if(restored!=null) {
                ensureCurrent(isCurrent)
                val updated=restored.copy(revision=revision,state=state)
                publish(key,updated,old)
                lastHistoryTiles++
                return updated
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
                val updated=old.copy(revision=revision,state=state)
                cache[key]=updated
                return updated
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
            val crop=StrokeBounds(left.toFloat(),top.toFloat(),(left+w).toFloat(),(top+h).toFloat())
            fun paint(stroke:StrokeRecord,margin:Int,box:StrokeBounds?) {
                ensureCurrent(isCurrent)
                require(margin<=queryMargin) { "Stored layer margin is inconsistent" }
                if(box==null || box.overlaps(crop)) {
                    val target=work ?: scratch.acquire(x1-x0,y1-y0).also {
                        if(seed!=null) NativeRasterPixels.seedCrop(it,seed,SIDE,left-x0,top-y0,w,h,
                            scratch.transferBuffer(it.byteCount),fast=fastNativePixels)
                        work=it
                    }
                    val centers=if(stroke.style.brushVersion>=2) android.graphics.RectF(
                        (left-margin).toFloat(),(top-margin).toFloat(),
                        (left+w+margin).toFloat(),(top+h+margin).toFloat()) else null
                    StrokeRasterizer.renderStroke(target,stroke,transform=transform,stampCenterBounds=centers)
                }
            }
            if(prefetched!=null && seed==null) {
                prefetched.forEach { paint(it.record,it.reach,it.bounds) }
            } else {
                var token: DiskVectorStrokeStore.PageToken?=cursor
                do {
                    ensureCurrent(isCurrent)
                    val page=store.read(key.layer,candidates,token,memo)
                    page.records.forEach { stroke ->
                        ensureCurrent(isCurrent)
                        val margin=VectorViewportAdmission.requireSupported(stroke)
                        paint(stroke,margin,StrokeBounds.of(stroke.renderedPoints,margin.toFloat()))
                    }
                    token=page.next
                } while(token!=null)
            }
            work?.let { bitmap ->
                NativeRasterPixels.read(bitmap,pixels,SIDE,left-x0,top-y0,w,h,scratch.transferBuffer(bitmap.byteCount),fast=fastNativePixels)
            } ?: seed?.copyInto(pixels)
        }
        ensureCurrent(isCurrent)
        val content=if(work==null && seed!=null) checkNotNull(old).content else TilePixels(pixels,work==null)
        return Tile(content,revision,state).also { publish(key,it,old) }
    }

    private fun ensureCurrent(isCurrent: () -> Boolean) {
        if (!isCurrent()) throw java.util.concurrent.CancellationException("Superseded viewport")
    }

    fun render(layer:String,left:Int,top:Int,width:Int,height:Int,documentWidth:Int,documentHeight:Int,
               isCurrent:()->Boolean={true}):Bitmap =
        checkNotNull(renderRegion(layer,left,top,width,height,documentWidth,documentHeight,false,null,isCurrent)).bitmap

    /** Source-over layers without masks/clipping can composite the smallest
     * actual alpha extent. Exact canonical tiles are unchanged. Null is empty.
     * Limit the extra retained tile references to the bounded mixed viewport.
     */
    fun renderTight(layer:String,left:Int,top:Int,width:Int,height:Int,documentWidth:Int,documentHeight:Int,
                    isCurrent:()->Boolean={true}):TightBitmap? {
        require(width.toLong()*height<=1024L*1024)
        return renderRegion(layer,left,top,width,height,documentWidth,documentHeight,true,null,isCurrent)
    }

    /** Shared scratch may be used only by one owning mixed render at a time. */
    internal fun renderWithScratch(layer:String,left:Int,top:Int,width:Int,height:Int,documentWidth:Int,documentHeight:Int,
                                   scratch:Scratch,isCurrent:()->Boolean):Bitmap =
        checkNotNull(renderRegion(layer,left,top,width,height,documentWidth,documentHeight,false,scratch,isCurrent)).bitmap

    internal fun renderTightWithScratch(layer:String,left:Int,top:Int,width:Int,height:Int,documentWidth:Int,documentHeight:Int,
                                       scratch:Scratch,isCurrent:()->Boolean):TightBitmap? {
        require(width.toLong()*height<=1024L*1024)
        return renderRegion(layer,left,top,width,height,documentWidth,documentHeight,true,scratch,isCurrent)
    }

    private fun renderRegion(layer:String,left:Int,top:Int,width:Int,height:Int,documentWidth:Int,documentHeight:Int,
                             tight:Boolean,shared:Scratch?,isCurrent:()->Boolean):TightBitmap?=synchronized(store) {
        ensureCurrent(isCurrent)
        require(documentWidth in 1..65_536 && documentHeight in 1..65_536)
        require(width in 1..2048 && height in 1..2048 &&
            left in 0..documentWidth-width && top in 0..documentHeight-height)
        val revision=store.currentRevision()
        if(cacheRevision!=revision) {
            layerMargins.clear()
            cacheRevision=revision
            cacheState=store.currentRenderState()
        }
        lastRenderedTiles=0;lastReplayedTiles=0;lastHistoryTiles=0
        lastPrefetchedRecords=0;lastPrefetchFallback=false
        lastDecodedRecords=0;lastReusedRecords=0
        val memo=store.newDecodeMemo(decodeMemoBytes)
        val prefetched=prefetch(layer,left,top,width,height,documentWidth,documentHeight,isCurrent)
        val view=PixelRect(left,top,left+width,top+height)
        val fullPixels=if(tight) null else IntArray(width*height)
        data class Piece(val col:Int,val row:Int,val tile:Tile)
        val pieces=ArrayList<Piece>()
        var union:PixelRect?=null
        fun copyTile(src:IntArray,col:Int,row:Int,dest:IntArray,rect:PixelRect) {
            val area=rect.intersection(PixelRect(col*SIDE,row*SIDE,(col+1)*SIDE,(row+1)*SIDE)) ?: return
            for(y in area.top until area.bottom) {
                val start=(y-row*SIDE)*SIDE+area.left-col*SIDE
                src.copyInto(dest,(y-rect.top)*rect.width+area.left-rect.left,start,start+area.width)
            }
        }
        val scratch=shared ?: Scratch()
        val allocationsBefore=scratch.allocations
        try {
            for(row in top/SIDE..(top+height-1)/SIDE) for(col in left/SIDE..(left+width-1)/SIDE) {
                ensureCurrent(isCurrent)
                val tile=tile(Key(layer,col,row,documentWidth,documentHeight),scratch,memo,isCurrent,prefetched)
                if(fullPixels!=null) copyTile(tile.pixels,col,row,fullPixels,view)
                else tile.content.ink?.let { ink ->
                    val doc=PixelRect(col*SIDE+ink.left,row*SIDE+ink.top,col*SIDE+ink.right,row*SIDE+ink.bottom)
                    doc.intersection(view)?.let { region ->
                        union=union?.union(region) ?: region
                        pieces+=Piece(col,row,tile)
                    }
                }
            }
        } finally {
            lastScratchAllocations=scratch.allocations-allocationsBefore
            if(shared==null) scratch.close()
        }
        ensureCurrent(isCurrent)
        lastDecodedRecords=memo.decoded+(prefetched?.size ?: 0); lastReusedRecords=memo.reused
        val rect=if(tight) union ?: return@synchronized null else view
        val pixels=fullPixels ?: IntArray(rect.width*rect.height).also { dest ->
            pieces.forEach { ensureCurrent(isCurrent);copyTile(it.tile.pixels,it.col,it.row,dest,rect) }
        }
        ensureCurrent(isCurrent)
        val out=Bitmap.createBitmap(rect.width,rect.height,Bitmap.Config.ARGB_8888)
        try { NativeRasterPixels.write(out,pixels,fast=fastNativePixels) } catch(t:Throwable) { out.recycle();throw t }
        TightBitmap(out,rect.left,rect.top)
    }
}
