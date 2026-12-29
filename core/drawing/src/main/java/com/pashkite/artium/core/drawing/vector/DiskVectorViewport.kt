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
                                  private val prefetchColdTiles:Boolean=true,
                                  private val compactCache:Boolean=false,
                                  private val cropNativeTransfer:Boolean=true, private val tightColdTransfer:Boolean=true, private val partialScratchClear:Boolean=true,private val reuseOutputBuffers:Boolean=true,private val skipUnusedStampRng:Boolean=true) {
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
    private class TilePixels(input:IntArray,knownEmpty:Boolean,compact:Boolean,borrowed:Boolean=false,
                             sample:PixelRect=PixelRect(0,0,SIDE,SIDE)) {
        init { require(compact || sample==PixelRect(0,0,SIDE,SIDE)) }
        // Exact nonzero packed extent. Even an anomalous alpha-zero RGB byte
        // is kept; fully transparent ink detection is a separate property.
        private data class PackedExtent(val rect:PixelRect?,val inkIsSame:Boolean)
        private val packed=if(compact) {
            if(knownEmpty) PackedExtent(null,true) else packedExtent(input,sample)
        } else null
        private val extent:PixelRect? = if(compact) checkNotNull(packed).rect else PixelRect(0,0,SIDE,SIDE)
        private val storage:IntArray=if(extent==null) IntArray(0) else if(extent.width==SIDE && extent.height==SIDE) if(borrowed) input.copyOf() else input
            else IntArray(extent.width*extent.height).also { dest ->
                for(y in extent.top until extent.bottom) input.copyInto(dest,(y-extent.top)*extent.width,
                    (y-sample.top)*SIDE+extent.left-sample.left,(y-sample.top)*SIDE+extent.right-sample.left)
            }
        val byteCount get()=storage.size.toLong()*4
        // Alpha bounds are immutable and shared with exact history aliases.
        val ink:PixelRect? by lazy(LazyThreadSafetyMode.NONE) {
            if(knownEmpty) null else if(packed?.inkIsSame==true) extent
                else extent?.let { bounds(storage,it.left,it.top,it.width,it.height,true) }
        }
        fun fullPixels():IntArray {
            val e=extent ?: return IntArray(SIDE*SIDE)
            if(e.width==SIDE && e.height==SIDE) return storage
            return IntArray(SIDE*SIDE).also { dest ->
                copyTo(0,0,dest,PixelRect(0,0,SIDE,SIDE))
            }
        }
        fun copyTo(x:Int,y:Int,dest:IntArray,rect:PixelRect) {
            val e=extent ?: return
            val area=rect.intersection(PixelRect(x+e.left,y+e.top,x+e.right,y+e.bottom)) ?: return
            for(row in area.top until area.bottom) {
                val from=(row-y-e.top)*e.width+area.left-x-e.left
                storage.copyInto(dest,(row-rect.top)*rect.width+area.left-rect.left,from,from+area.width)
            }
        }
        companion object {
            private fun packedExtent(values:IntArray,sample:PixelRect):PackedExtent {
                var l=sample.width;var t=sample.height;var r=0;var b=0;var inkSame=true
                for(row in 0 until sample.height) for(col in 0 until sample.width) {
                    val pixel=values[row*SIDE+col]
                    if(pixel==0) continue
                    if(pixel ushr 24==0) inkSame=false
                    l=minOf(l,col);t=minOf(t,row);r=maxOf(r,col+1);b=maxOf(b,row+1)
                }
                return PackedExtent(if(l<r && t<b) PixelRect(l+sample.left,t+sample.top,r+sample.left,b+sample.top) else null,inkSame)
            }
            private fun bounds(values:IntArray,x:Int,y:Int,w:Int,h:Int,alpha:Boolean):PixelRect? {
                var l=w;var t=h;var r=0;var b=0
                for(row in 0 until h) for(col in 0 until w) {
                    val pixel=values[row*w+col]
                    if(if(alpha) pixel ushr 24==0 else pixel==0) continue
                    l=minOf(l,col);t=minOf(t,row);r=maxOf(r,col+1);b=maxOf(b,row+1)
                }
                return if(l<r && t<b) PixelRect(x+l,y+t,x+r,y+b) else null
            }
        }
    }
    private data class Tile(val content:TilePixels,val revision:Long,val state:Long)
    data class TightBitmap(val bitmap:Bitmap,val left:Int,val top:Int)
    private data class StateKey(val key:Key,val state:Long)
    private val cache=LinkedHashMap<Key,Tile>(16,.75f,true)
    private val priorStates=LinkedHashMap<StateKey,Tile>(16,.75f,true)
    private val historyReuse get()=reuseHistoryStates && store.supportsHistoryState
    internal val retainedTileCount get()=cache.size+priorStates.size
    private var cacheWeight=0L
    private var historyWeight=0L
    internal val retainedTileWeight get()=cacheWeight+historyWeight
    private val weightBudget=cacheTiles.toLong()*SIDE*SIDE*4
    private val entryLimit=if(compactCache) minOf(4096,cacheTiles*128) else cacheTiles
    // Count aliases separately and reserve conservative per-entry metadata,
    // including UTF-16 layer key storage. Not measured process RSS.
    private fun weight(key:Key,tile:Tile)=tile.content.byteCount+512L+key.layer.length*2L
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
        if(historyReuse && old!=null && old.state!=tile.state && old.content!==tile.content) {
            val sk=StateKey(key,old.state)
            priorStates.put(sk,old)?.let { historyWeight-=weight(key,it) }
            historyWeight+=weight(key,old)
        }
        priorStates.remove(StateKey(key,tile.state))?.let { historyWeight-=weight(key,it) }
        cache.put(key,tile)?.let { cacheWeight-=weight(key,it) }
        cacheWeight+=weight(key,tile)
        while(priorStates.isNotEmpty() && (priorStates.size>entryLimit/2 ||
                retainedTileCount>entryLimit || (compactCache && (historyWeight>weightBudget/2 || retainedTileWeight>weightBudget)))) {
            val sk=priorStates.keys.first()
            historyWeight-=weight(sk.key,checkNotNull(priorStates.remove(sk)))
        }
        while(cache.isNotEmpty() && (retainedTileCount>entryLimit || (compactCache && retainedTileWeight>weightBudget))) {
            val victim=cache.keys.first()
            cacheWeight-=weight(victim,checkNotNull(cache.remove(victim)))
        }
    }
    internal var lastReplayedTiles=0
        private set
    private var cacheRevision=-1L
    private var cacheState=-1L
    internal var lastScratchClearPixels=0L
        private set
    internal var lastNativeReadBytes=0L
        private set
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
        private var clearCanvas:android.graphics.Canvas?=null
        private var written:android.graphics.Rect?=null
        var clearedPixels=0L
            private set
        /** Conservative rectangle of potentially nonzero work pixels;
         * record before mutation, including failure/cancellation paths. */
        fun markWrite(left:Int,top:Int,right:Int,bottom:Int) {
            val work=checkNotNull(bitmap)
            val l=left.coerceIn(0,work.width);val t=top.coerceIn(0,work.height)
            val r=right.coerceIn(0,work.width);val b=bottom.coerceIn(0,work.height)
            if(l>=r || t>=b) return
            val old=written
            if(old==null) written=android.graphics.Rect(l,t,r,b) else old.union(l,t,r,b)
        }
        fun markAll() { val b=checkNotNull(bitmap);markWrite(0,0,b.width,b.height) }
        private var bytes:ByteArray?=null
        private var cropPixels:IntArray?=null
        private var cropBitmap:Bitmap?=null
        private var cropCanvas:android.graphics.Canvas?=null
        private data class CropBucket(val bitmap:Bitmap,val canvas:android.graphics.Canvas)
        private val cropBuckets=HashMap<Int,CropBucket>()
        private fun bucket(n:Int):Int {
            require(n in 1..SIDE)
            var b=16;while(b<n) b*=2
            return b
        }
        private val cropSrc=android.graphics.Rect()
        private val cropDst=android.graphics.Rect()
        private val cropPaint=android.graphics.Paint().apply {
            isFilterBitmap=false;isDither=false;blendMode=android.graphics.BlendMode.SRC
        }
        /** Integer SRC copy into an isolated ARGB_8888 crop, then transfer only
         * the canonical tile bytes rather than the whole apron. No filtering,
         * scaling, or unpremultiply/re-premultiply conversion. */
        fun readCrop(source:Bitmap,pixels:IntArray,left:Int,top:Int,width:Int,height:Int,fast:Boolean,bucketed:Boolean=false):Long {
            check(!closed)
            val target:Bitmap
            val canvas:android.graphics.Canvas
            if(bucketed) {
                // At most 25 size buckets, <1 MiB pixel capacity total.
                // Bytes outside the current requested rectangle are not read
                // into the tile data and may contain previous brush pixels.
                val bw=bucket(width);val bh=bucket(height)
                val entry=cropBuckets.getOrPut(bw*1024+bh) {
                    val b=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
                    CropBucket(b,android.graphics.Canvas(b))
                }
                target=entry.bitmap;canvas=entry.canvas
            } else {
                val old=cropBitmap
                target=if(old!=null && old.width==width && old.height==height) old else {
                    old?.recycle()
                    cropBitmap=null;cropCanvas=null
                    Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also { cropBitmap=it;cropCanvas=android.graphics.Canvas(it) }
                }
                canvas=checkNotNull(cropCanvas)
            }
            cropSrc.set(left,top,left+width,top+height)
            cropDst.set(0,0,width,height)
            canvas.drawBitmap(source,cropSrc,cropDst,cropPaint)
            NativeRasterPixels.read(target,pixels,SIDE,0,0,width,height,transferBuffer(target.byteCount),fast=fast)
            return target.byteCount.toLong()
        }

        fun cropBuffer(clear:Boolean):IntArray {
            check(!closed)
            val pixels=cropPixels ?: IntArray(SIDE*SIDE).also { cropPixels=it }
            if(clear) pixels.fill(0)
            return pixels
        }
        fun acquire(width:Int,height:Int,partial:Boolean=false,willSeed:Boolean=false):Bitmap {
            check(!closed)
            val previous=bitmap
            if(previous!=null && previous.width==width && previous.height==height) {
                if(!partial) {
                    previous.eraseColor(0);clearedPixels+=width.toLong()*height
                } else if(!willSeed) {
                    written?.let { rect ->
                        val canvas=clearCanvas ?: android.graphics.Canvas(previous).also { clearCanvas=it }
                        canvas.save()
                        try {
                            canvas.clipRect(rect)
                            canvas.drawColor(0,android.graphics.PorterDuff.Mode.CLEAR)
                        } finally { canvas.restore() }
                        clearedPixels+=rect.width().toLong()*rect.height()
                    }
                }
                // If the next step will seed the entire surface, it must mark
                // the complete bitmap before any write can fail.
                written=null
                return previous
            }
            previous?.recycle()
            bitmap=null;clearCanvas=null;written=null
            return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also { bitmap=it;allocations++ }
        }
        fun transferBuffer(size:Int):ByteArray {
            check(!closed)
            return bytes?.takeIf { it.size>=size } ?: ByteArray(size).also {bytes=it}
        }
        override fun close() { closed=true;bitmap?.recycle();bitmap=null;clearCanvas=null;written=null;cropBitmap?.recycle();cropBitmap=null;cropCanvas=null;cropBuckets.values.forEach { it.bitmap.recycle() };cropBuckets.clear();bytes=null;cropPixels=null }
    }

    private data class Candidate(val record:StrokeRecord,val reach:Int,val bounds:StrokeBounds?)
    private data class MixedBatch(val revision:Long,val box:DiskVectorStrokeStore.Box,
                                  val layers:Map<String,Pair<Int,List<Candidate>>>)
    private var mixedBatch:MixedBatch?=null

    /** Mixed compositor owns this scope under the store monitor. Never retain
     * decoded payloads after the outer render (including cancellation). */
    internal fun beginMixedColdBatch(ids:Set<String>,box:DiskVectorStrokeStore.Box,isCurrent:()->Boolean):Int {
        check(mixedBatch==null)
        if(decodeMemoBytes==0 || ids.size<256) return 0
        val cached=cache.keys.mapTo(HashSet()) { it.layer }
        val cold=ids.filterTo(HashSet()) { it !in cached }
        if(cold.size<256) return 0
        val result=store.readMixedColdUnion(cold,box,decodeMemoBytes,isCurrent) ?: return 0
        val prepared=result.mapValues { (_,layer)->
            layer.margin to layer.records.map {
                ensureCurrent(isCurrent)
                val reach=VectorViewportAdmission.requireSupported(it)
                require(reach<=layer.margin)
                Candidate(it,reach,StrokeBounds.of(it.renderedPoints,reach.toFloat()))
            }
        }
        mixedBatch=MixedBatch(store.currentRevision(),box,prepared)
        return prepared.values.sumOf { it.second.size }
    }

    internal fun endMixedColdBatch() { mixedBatch=null }

    private fun batched(layer:String,left:Int,top:Int,width:Int,height:Int,docW:Int,docH:Int):List<Candidate>? {
        val batch=mixedBatch ?: return null
        if(batch.revision!=cacheRevision) return null
        val entry=batch.layers[layer] ?: return null
        val margin=entry.first
        if(left/SIDE*SIDE-margin<batch.box.left || top/SIDE*SIDE-margin<batch.box.top ||
            minOf(docW,((left+width-1)/SIDE+1)*SIDE)+margin>batch.box.right ||
            minOf(docH,((top+height-1)/SIDE+1)*SIDE)+margin>batch.box.bottom) return null
        layerMargins[layer]=margin
        return entry.second
    }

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
        val seed=if(cursor!=null) checkNotNull(old).content.fullPixels() else null
        if(seed!=null) lastReplayedTiles++
        val pixels=if(compactCache) scratch.cropBuffer(w<SIDE || h<SIDE) else IntArray(SIDE*SIDE)
        val fullSample=PixelRect(0,0,SIDE,SIDE)
        var sample=fullSample
        var proof=compactCache && cropNativeTransfer && tightColdTransfer && seed==null
        var painted:PixelRect?=null
        run {
            val transform=Matrix().apply { setTranslate(-x0.toFloat(),-y0.toFloat()) }
            val crop=StrokeBounds(left.toFloat(),top.toFloat(),(left+w).toFloat(),(top+h).toFloat())
            fun paint(stroke:StrokeRecord,margin:Int,box:StrokeBounds?) {
                ensureCurrent(isCurrent)
                require(margin<=queryMargin) { "Stored layer margin is inconsistent" }
                if(box==null || box.overlaps(crop)) {
                    if(proof) {
                        // Same proved brush reach as the canonical tile query,
                        // plus two extra pixels for integer rounding/AA.
                        if(box==null) proof=false else {
                            val l=(kotlin.math.floor(box.left.toDouble()-2).toInt()-left).coerceIn(0,w)
                            val t=(kotlin.math.floor(box.top.toDouble()-2).toInt()-top).coerceIn(0,h)
                            val r=(kotlin.math.ceil(box.right.toDouble()+2).toInt()-left).coerceIn(0,w)
                            val b=(kotlin.math.ceil(box.bottom.toDouble()+2).toInt()-top).coerceIn(0,h)
                            if(l>=r || t>=b) proof=false else {
                                val rect=PixelRect(l,t,r,b)
                                painted=painted?.union(rect) ?: rect
                            }
                        }
                    }
                    val target=work ?: scratch.acquire(x1-x0,y1-y0,partialScratchClear,seed!=null).also {
                        if(seed!=null) {
                            // Mark full before seed (which overwrites all bytes),
                            // then use safe full clear on the next reuse.
                            scratch.markAll()
                            NativeRasterPixels.seedCrop(it,seed,SIDE,left-x0,top-y0,w,h,
                                scratch.transferBuffer(it.byteCount),fast=fastNativePixels)
                        }
                        work=it
                    }
                    if(box==null) scratch.markAll()
                    else scratch.markWrite(kotlin.math.floor(box.left.toDouble()-2).toInt()-x0,
                        kotlin.math.floor(box.top.toDouble()-2).toInt()-y0,
                        kotlin.math.ceil(box.right.toDouble()+2).toInt()-x0,
                        kotlin.math.ceil(box.bottom.toDouble()+2).toInt()-y0)
                    val centers=if(stroke.style.brushVersion>=2) android.graphics.RectF(
                        (left-margin).toFloat(),(top-margin).toFloat(),
                        (left+w+margin).toFloat(),(top+h+margin).toFloat()) else null
                    StrokeRasterizer.renderStroke(target,stroke,transform=transform,stampCenterBounds=centers,skipUnusedStampRng=skipUnusedStampRng)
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
                val narrow=painted?.takeIf { proof && it.width.toLong()*it.height*2L<=w.toLong()*h }
                lastNativeReadBytes+=if(narrow!=null) {
                    sample=narrow
                    scratch.readCrop(bitmap,pixels,left-x0+narrow.left,top-y0+narrow.top,narrow.width,narrow.height,fastNativePixels,bucketed=true)
                } else if(cropNativeTransfer) scratch.readCrop(bitmap,pixels,left-x0,top-y0,w,h,fastNativePixels)
                    else {
                        NativeRasterPixels.read(bitmap,pixels,SIDE,left-x0,top-y0,w,h,scratch.transferBuffer(bitmap.byteCount),fast=fastNativePixels)
                        bitmap.byteCount.toLong()
                    }
            }
        }
        ensureCurrent(isCurrent)
        val content=if(work==null && seed!=null) checkNotNull(old).content else TilePixels(pixels,work==null,compactCache,borrowed=compactCache,sample=sample)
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
        lastRenderedTiles=0;lastReplayedTiles=0;lastHistoryTiles=0;lastNativeReadBytes=0;lastScratchClearPixels=0
        lastPrefetchedRecords=0;lastPrefetchFallback=false
        lastDecodedRecords=0;lastReusedRecords=0
        val memo=store.newDecodeMemo(decodeMemoBytes)
        val prefetched=batched(layer,left,top,width,height,documentWidth,documentHeight)
            ?: prefetch(layer,left,top,width,height,documentWidth,documentHeight,isCurrent)
        val view=PixelRect(left,top,left+width,top+height)
        val fullPixels=if(tight) null else IntArray(width*height)
        data class Piece(val col:Int,val row:Int,val tile:Tile)
        val pieces=ArrayList<Piece>()
        var union:PixelRect?=null
        fun copyTile(tile:Tile,col:Int,row:Int,dest:IntArray,rect:PixelRect) {
            tile.content.copyTo(col*SIDE,row*SIDE,dest,rect)
        }
        val scratch=shared ?: Scratch()
        val allocationsBefore=scratch.allocations
        val clearsBefore=scratch.clearedPixels
        try {
            for(row in top/SIDE..(top+height-1)/SIDE) for(col in left/SIDE..(left+width-1)/SIDE) {
                ensureCurrent(isCurrent)
                val tile=tile(Key(layer,col,row,documentWidth,documentHeight),scratch,memo,isCurrent,prefetched)
                if(fullPixels!=null) copyTile(tile,col,row,fullPixels,view)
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
            lastScratchClearPixels=scratch.clearedPixels-clearsBefore
            if(shared==null) scratch.close()
        }
        ensureCurrent(isCurrent)
        lastDecodedRecords=memo.decoded+(prefetched?.size ?: 0); lastReusedRecords=memo.reused
        val rect=if(tight) union ?: return@synchronized null else view
        val pixels=fullPixels ?: IntArray(rect.width*rect.height).also { dest ->
            pieces.forEach { ensureCurrent(isCurrent);copyTile(it.tile,it.col,it.row,dest,rect) }
        }
        ensureCurrent(isCurrent)
        val out=Bitmap.createBitmap(rect.width,rect.height,Bitmap.Config.ARGB_8888)
        try {
            val reusable=if(reuseOutputBuffers && shared!=null && rect.width.toLong()*rect.height<=1024*1024)
                shared.transferBuffer(out.byteCount) else null
            NativeRasterPixels.write(out,pixels,fast=fastNativePixels,scratchBytes=reusable)
        } catch(t:Throwable) { out.recycle();throw t }
        TightBitmap(out,rect.left,rect.top)
    }
}
