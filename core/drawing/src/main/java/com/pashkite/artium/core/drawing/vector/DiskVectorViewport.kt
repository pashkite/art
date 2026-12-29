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
                                  private val cropNativeTransfer:Boolean=true, private val tightColdTransfer:Boolean=true, private val partialScratchClear:Boolean=true,private val reuseOutputBuffers:Boolean=true,private val skipUnusedStampRng:Boolean=true,private val parallelColdTiles:Boolean=false,private val snapshotFile:java.io.File?=null,private val plannedColdPages:Boolean=parallelColdTiles,private val sharedColdPairPages:Boolean=plannedColdPages,private val reuseCompactDecoder:Boolean=true,private val cacheCompactStyles:Boolean=true) {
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
    private var snapshotAttempted=false
    private var snapshotRevision=-1L
    private var snapshotIndex:VectorTileSnapshot.Index?=null
    private var snapshotDirty=false
    private val rejectedSnapshotKeys=HashSet<VectorTileSnapshot.Key>()
    internal var lastRestoredSnapshotTiles=0
        private set
    private fun snapshotStamp():VectorTileSnapshot.Stamp? {
        val id=store.boundIdentity ?: return null
        val receipt=store.commitReceipt() ?: return null
        val abi=java.security.MessageDigest.getInstance("SHA-256").digest(
            ("artium-canonical-tile-abi-1|"+StrokeRasterizer.CURRENT_BRUSH_VERSION+"|"+
                android.os.Build.VERSION.SDK_INT+"|"+android.os.Build.FINGERPRINT).toByteArray(Charsets.UTF_8))
        return VectorTileSnapshot.Stamp(id,receipt.sequence,receipt.nonce,abi)
    }

    // Same conservative document-space damage test as the existing warm
    // tile reuse. A null history is not proof, including expired history.
    private fun unaffected(key:Key,changes:List<DiskVectorStrokeStore.DirtyRegion>?):Boolean {
        val left=key.col*SIDE;val top=key.row*SIDE
        val w=minOf(SIDE,key.docW-left);val h=minOf(SIDE,key.docH-top)
        return changes!=null && changes.none { region ->
            region.layer==key.layer && (region.box?.let {
                it.left<=left+w && it.right>=left && it.top<=top+h && it.bottom>=top
            } ?: true)
        }
    }

    private fun restoreSnapshot(revision:Long,state:Long,layer:String,left:Int,top:Int,width:Int,height:Int,
                                docW:Int,docH:Int,isCurrent:()->Boolean) {
        val path=snapshotFile ?: return
        if(cacheTiles==0) return
        if(!snapshotAttempted) {
            val stamp=snapshotStamp() ?: return
            snapshotAttempted=true;snapshotRevision=revision
            snapshotIndex=try { VectorTileSnapshot.readIndex(path,stamp) } catch(_:Exception) { null }
        }
        val index=snapshotIndex ?: return
        // This index was verified against the exact receipt in this open
        // session. Subsequent edits can only retain independently proved
        // unaffected tiles. Across reopen a stale receipt still fails closed.
        val changes=store.dirtySince(snapshotRevision)
        if(changes==null) { snapshotIndex=null;rejectedSnapshotKeys.clear();return }
        for(row in top/SIDE..(top+height-1)/SIDE) for(col in left/SIDE..(left+width-1)/SIDE) {
            ensureCurrent(isCurrent)
            val key=Key(layer,col,row,docW,docH)
            if(cache.containsKey(key) || !unaffected(key,changes)) continue
            // Unknown layer IDs are not staged on disk; use normal rendering.
            val diskKey=try {VectorTileSnapshot.Key(layer,col,row,docW,docH)} catch(_:IllegalArgumentException){continue}
            if(!index.contains(diskKey) || diskKey in rejectedSnapshotKeys) continue
            val entry=try { index.read(diskKey,isCurrent) }
            catch(cancel:java.util.concurrent.CancellationException) { throw cancel }
            catch(_:Exception) { rejectedSnapshotKeys+=diskKey;continue }
            if(entry!=null) {
                val content=TilePixels(entry.pixels,entry.pixels.all { it==0 },compactCache)
                publish(key,Tile(content,revision,state),null)
                lastRestoredSnapshotTiles++
            }
        }
    }

    /** Worker-owned derived snapshot. If this session only read an existing
     * valid snapshot, preserve its unvisited tiles without rewriting it. */
    internal fun persistCurrentTiles():Boolean=synchronized(store) {
        val path=snapshotFile ?: return@synchronized false
        val stamp=snapshotStamp() ?: return@synchronized false
        val revision=store.currentRevision();val state=store.currentRenderState()
        if(!snapshotDirty && snapshotRevision==revision && snapshotIndex!=null) return@synchronized true
        // Closing is bounded too: inspect at most four disk-cache budgets
        // of MRU entries, keeping a small revision-proof memo.
        val damageByRevision=LinkedHashMap<Long,List<DiskVectorStrokeStore.DirtyRegion>?>(4,.75f,true)
        fun damage(from:Long):List<DiskVectorStrokeStore.DirtyRegion>? {
            if(!damageByRevision.containsKey(from)) {
                damageByRevision[from]=store.dirtySince(from)
                if(damageByRevision.size>4) damageByRevision.remove(damageByRevision.keys.first())
            }
            return damageByRevision[from]
        }
        val eligible=cache.entries.toList().asReversed().asSequence()
            .take(VectorTileSnapshot.MAX_TILES*4).filter { (key,tile)->
                (tile.revision==revision && tile.state==state) || unaffected(key,damage(tile.revision))
            }.take(minOf(cacheTiles,VectorTileSnapshot.MAX_TILES)).toList().asReversed()
        try {
            val newest=eligible.map { (key,tile)->
                VectorTileSnapshot.Entry(VectorTileSnapshot.Key(key.layer,key.col,key.row,key.docW,key.docH),tile.content.fullPixels())
            }
            // Retain valid unvisited snapshot tiles with same-session proof,
            // behind the current MRU tiles, within the same 32-tile disk cap.
            val prior=ArrayList<VectorTileSnapshot.Entry>()
            val index=snapshotIndex
            if(index!=null) {
                val changes=damage(snapshotRevision)
                val newestKeys=newest.mapTo(HashSet()) { it.key }
                val budget=minOf(cacheTiles,VectorTileSnapshot.MAX_TILES)-newest.size
                if(budget>0) for(key in index.keys.toList().asReversed()) {
                    if(key in newestKeys || key in rejectedSnapshotKeys ||
                        !unaffected(Key(key.layer,key.col,key.row,key.docW,key.docH),changes)) continue
                    val entry=try {index.read(key){true}} catch(_:Exception){null}
                    if(entry!=null) prior+=entry
                    if(prior.size>=budget) break
                }
            }
            if(prior.isEmpty() && newest.isEmpty()) return@synchronized false
            VectorTileSnapshot.save(path,stamp,prior.asReversed()+newest)
            // Publication replaces the file: discard offsets into the previous index.
            snapshotIndex=try {VectorTileSnapshot.readIndex(path,stamp)} catch(_:Exception){null}
            snapshotAttempted=true;snapshotRevision=revision;rejectedSnapshotKeys.clear()
            snapshotDirty=false
            true
        } catch(_:Exception) { false }
    }

    internal var lastReplayedTiles=0
        private set
    private var cacheRevision=-1L
    private var cacheState=-1L
    internal var lastScratchClearPixels=0L
        private set
    internal var lastNativeReadBytes=0L
        private set
    internal var lastSharedPlanTiles=0
        private set
    internal var lastPlannedTiles=0
        private set
    internal var lastParallelTiles=0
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
        val result=store.readMixedColdUnion(cold,box,decodeMemoBytes,reuseCompactDecoder,cacheCompactStyles,isCurrent) ?: return 0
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
        val result=store.readColdUnion(layer,box,decodeMemoBytes,reuseCompactDecoder,cacheCompactStyles,isCurrent)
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
            if(unaffected(key,changes)) {
                val updated=old.copy(revision=revision,state=state)
                cache[key]=updated
                return updated
            }
        }
        lastRenderedTiles++
        val queryMargin=layerMargins.getOrPut(key.layer) { store.lineartMargin(key.layer) }
        val candidates=DiskVectorStrokeStore.Box(left-queryMargin,top-queryMargin,left+w+queryMargin,top+h+queryMargin)
        val cursor=if(replayAppends && old!=null) store.appendCursorSince(old.revision,key.layer,candidates) else null
        val seed=if(cursor!=null) checkNotNull(old).content.fullPixels() else null
        if(seed!=null) lastReplayedTiles++
        val rendered=renderTileContent(key,scratch,queryMargin,seed,old?.content,isCurrent) { paint ->
            if(prefetched!=null && seed==null) {
                prefetched.forEach { paint(it.record,it.reach,it.bounds) }
            } else {
                val plan=if(plannedColdPages && old==null && cursor==null)
                    store.planColdPages(key.layer,candidates,isCurrent) else null
                if(plan!=null) lastPlannedTiles++
                var token: DiskVectorStrokeStore.PageToken?=cursor
                do {
                    ensureCurrent(isCurrent)
                    val page=if(plan!=null) store.readPlanned(plan,token,memo,reuseCompactDecoder=reuseCompactDecoder,cacheCompactStyles=cacheCompactStyles)
                    else store.read(key.layer,candidates,token,memo,reuseCompactDecoder=reuseCompactDecoder,cacheCompactStyles=cacheCompactStyles)
                    page.records.forEach { stroke ->
                        ensureCurrent(isCurrent)
                        val margin=VectorViewportAdmission.requireSupported(stroke)
                        paint(stroke,margin,StrokeBounds.of(stroke.renderedPoints,margin.toFloat()))
                    }
                    token=page.next
                } while(token!=null)
            }
        }
        lastNativeReadBytes+=rendered.readBytes
        return Tile(rendered.content,revision,state).also { publish(key,it,old);if(snapshotFile!=null) snapshotDirty=true }
    }

    private data class RenderedContent(val content:TilePixels,val readBytes:Long)

    /** Native render only: all database/cache work is owned by the calling worker.
     * The optional cold-pair workers use their own scratch and immutable records. */
    private fun renderTileContent(key:Key,scratch:Scratch,queryMargin:Int,seed:IntArray?,
                                  previous:TilePixels?,isCurrent:()->Boolean,
                                  feed:((StrokeRecord,Int,StrokeBounds?)->Unit)->Unit):RenderedContent {
        val left=key.col*SIDE;val top=key.row*SIDE
        val w=minOf(SIDE,key.docW-left);val h=minOf(SIDE,key.docH-top)
        // Canonical origin unchanged for sequential and parallel rendering.
        val apron=VectorViewportAdmission.MARGIN
        val x0=(left-apron).coerceAtLeast(0);val y0=(top-apron).coerceAtLeast(0)
        val x1=(left+w+apron).coerceAtMost(key.docW);val y1=(top+h+apron).coerceAtMost(key.docH)
        var work:Bitmap?=null
        var nativeReadBytes=0L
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
            feed(::paint)
            work?.let { bitmap ->
                val narrow=painted?.takeIf { proof && it.width.toLong()*it.height*2L<=w.toLong()*h }
                nativeReadBytes+=if(narrow!=null) {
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
        val content=if(work==null && seed!=null) checkNotNull(previous) else TilePixels(pixels,work==null,compactCache,borrowed=compactCache,sample=sample)
        return RenderedContent(content,nativeReadBytes)
    }

    private data class ColdResult(val content:RenderedContent,val allocations:Int,val cleared:Long)
    private data class ColdBatchPage(val records:List<Candidate>,val done:Boolean)
    private data class ColdPairResult(val tiles:List<ColdResult>)

    private fun completelyCold(key:Key):Boolean =
        !cache.containsKey(key) && (!historyReuse || !priorStates.containsKey(StateKey(key,cacheState)))

    /** Bounded two independent cold tiles. Store owner alone reads ordered pages;
     * each worker owns its native pixels; one queued page per tile. No writable DB
     * connection or cache is passed to workers, and pair publication stays ordered.
     * Caller cancellation is polled by the owner, never called on helper threads. */
    private fun coldPair(keys:List<Key>,memo:DiskVectorStrokeStore.DecodeMemo,isCurrent:()->Boolean,
                         prefetched:List<Candidate>?):ColdPairResult {
        require(keys.size==2 && keys.all(::completelyCold))
        val margins=keys.map { key->layerMargins.getOrPut(key.layer){store.lineartMargin(key.layer)} }
        val executor=java.util.concurrent.Executors.newFixedThreadPool(2)
        val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
        val queues=List(2) { java.util.concurrent.ArrayBlockingQueue<ColdBatchPage>(1) }
        val futures=ArrayList<java.util.concurrent.Future<ColdResult>>(2)
        fun workerCurrent()=!cancelled.get() && !Thread.currentThread().isInterrupted
        fun result(f:java.util.concurrent.Future<ColdResult>):ColdResult {
            while(true) {
                ensureCurrent(isCurrent)
                try { return f.get(10,java.util.concurrent.TimeUnit.MILLISECONDS) }
                catch(_:java.util.concurrent.TimeoutException) { }
                catch(e:java.util.concurrent.ExecutionException) { throw (e.cause ?: e) }
            }
        }
        try {
            for(i in keys.indices) futures+=executor.submit(java.util.concurrent.Callable {
                Scratch().use { scratch ->
                    val content=renderTileContent(keys[i],scratch,margins[i],null,null,::workerCurrent) { paint ->
                        if(prefetched!=null) prefetched.forEach { paint(it.record,it.reach,it.bounds) }
                        else {
                            while(true) {
                                ensureCurrent(::workerCurrent)
                                val page=queues[i].poll(10,java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                                page.records.forEach { paint(it.record,it.reach,it.bounds) }
                                if(page.done) break
                            }
                        }
                    }
                    ColdResult(content,scratch.allocations,scratch.clearedPixels)
                }
            })
            if(prefetched==null) {
                val boxes=keys.mapIndexed { i,key ->
                    val left=key.col*SIDE;val top=key.row*SIDE
                    val w=minOf(SIDE,key.docW-left);val h=minOf(SIDE,key.docH-top)
                    val m=margins[i]
                    DiskVectorStrokeStore.Box(left-m,top-m,left+w+m,top+h+m)
                }
                fun prepared(page:DiskVectorStrokeStore.Page)=page.records.map { stroke ->
                    ensureCurrent(isCurrent)
                    val reach=VectorViewportAdmission.requireSupported(stroke)
                    Candidate(stroke,reach,StrokeBounds.of(stroke.renderedPoints,reach.toFloat()))
                }
                fun send(i:Int,batch:ColdBatchPage) {
                    while(!queues[i].offer(batch,10,java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        ensureCurrent(isCurrent)
                        if(futures[i].isDone) { result(futures[i]);error("Cold tile worker ended early") }
                    }
                }
                // Only edge-adjacent canonical tiles in the same layer. A row-wrap
                // pair can span an unrelated area and must use individual plans.
                val adjacent=keys[0].layer==keys[1].layer && margins[0]==margins[1] &&
                    kotlin.math.abs(keys[0].col-keys[1].col)+kotlin.math.abs(keys[0].row-keys[1].row)==1
                val shared=if(sharedColdPairPages && plannedColdPages && adjacent) {
                    val a=boxes[0];val b=boxes[1]
                    store.planColdPages(keys[0].layer,DiskVectorStrokeStore.Box(
                        minOf(a.left,b.left),minOf(a.top,b.top),maxOf(a.right,b.right),maxOf(a.bottom,b.bottom)),isCurrent)
                } else null
                if(shared!=null) {
                    lastPlannedTiles+=2;lastSharedPlanTiles+=2
                    val crops=keys.map { key ->
                        val l=key.col*SIDE;val t=key.row*SIDE
                        StrokeBounds(l.toFloat(),t.toFloat(),minOf(key.docW,l+SIDE).toFloat(),minOf(key.docH,t+SIDE).toFloat())
                    }
                    var token:DiskVectorStrokeStore.PageToken?=null
                    do {
                        ensureCurrent(isCurrent)
                        val page=store.readPlanned(shared,token,memo,pageByteBudget=1024*1024,reuseCompactDecoder=reuseCompactDecoder,cacheCompactStyles=cacheCompactStyles)
                        val candidates=prepared(page)
                        // Same exact conservative painted-bound test as paint().
                        // Both workers see immutable references and document order;
                        // even an empty filtered page conveys completion.
                        for(i in keys.indices) send(i,ColdBatchPage(
                            candidates.filter { it.bounds==null || it.bounds.overlaps(crops[i]) },page.next==null))
                        token=page.next
                    } while(token!=null)
                } else {
                    val plans=if(plannedColdPages) keys.mapIndexed { i,key ->
                        store.planColdPages(key.layer,boxes[i],isCurrent)
                    } else listOf(null,null)
                    lastPlannedTiles+=plans.count { it!=null }
                    val tokens=arrayOfNulls<DiskVectorStrokeStore.PageToken>(2)
                    val done=BooleanArray(2)
                    while(done.any { !it }) {
                        for(i in keys.indices) if(!done[i]) {
                            ensureCurrent(isCurrent)
                            val plan=plans[i]
                            val page=if(plan!=null) store.readPlanned(plan,tokens[i],memo,pageByteBudget=1024*1024,reuseCompactDecoder=reuseCompactDecoder,cacheCompactStyles=cacheCompactStyles)
                            else store.read(keys[i].layer,boxes[i],tokens[i],memo,pageByteBudget=1024*1024,reuseCompactDecoder=reuseCompactDecoder,cacheCompactStyles=cacheCompactStyles)
                            val batch=ColdBatchPage(prepared(page),page.next==null)
                            send(i,batch)
                            tokens[i]=page.next;done[i]=batch.done
                        }
                    }
                }
            }
            val results=futures.map(::result)
            ensureCurrent(isCurrent)
            return ColdPairResult(results)
        } finally {
            cancelled.set(true)
            futures.forEach { if(!it.isDone) it.cancel(true) }
            executor.shutdownNow()
            // Join before releasing ownership. Workers only see immutable pages,
            // but their native scratch must always be released, including failures.
            var interrupted=false
            try {
                while(!executor.isTerminated) {
                    try { executor.awaitTermination(100,java.util.concurrent.TimeUnit.MILLISECONDS) }
                    catch(_:InterruptedException) { interrupted=true }
                }
            } finally { if(interrupted) Thread.currentThread().interrupt() }
        }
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
        restoreSnapshot(revision,cacheState,layer,left,top,width,height,documentWidth,documentHeight,isCurrent)
        lastRenderedTiles=0;lastParallelTiles=0;lastPlannedTiles=0;lastSharedPlanTiles=0;lastReplayedTiles=0;lastHistoryTiles=0;lastNativeReadBytes=0;lastScratchClearPixels=0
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
        var parallelAllocations=0
        var parallelClears=0L
        try {
            fun accept(key:Key,tile:Tile) {
                val col=key.col;val row=key.row
                if(fullPixels!=null) copyTile(tile,col,row,fullPixels,view)
                else tile.content.ink?.let { ink ->
                    val doc=PixelRect(col*SIDE+ink.left,row*SIDE+ink.top,col*SIDE+ink.right,row*SIDE+ink.bottom)
                    doc.intersection(view)?.let { region ->
                        union=union?.union(region) ?: region
                        pieces+=Piece(col,row,tile)
                    }
                }
            }
            val keys=ArrayList<Key>()
            for(row in top/SIDE..(top+height-1)/SIDE) for(col in left/SIDE..(left+width-1)/SIDE)
                keys+=Key(layer,col,row,documentWidth,documentHeight)
            var i=0
            while(i<keys.size) {
                ensureCurrent(isCurrent)
                val key=keys[i]
                if(parallelColdTiles && i+1<keys.size && completelyCold(key) && completelyCold(keys[i+1])
                    && (prefetched==null || prefetched.size>=128)) {
                    val pair=listOf(key,keys[i+1])
                    val rendered=coldPair(pair,memo,isCurrent,prefetched)
                    for(j in 0..1) {
                        val part=rendered.tiles[j]
                        val tile=Tile(part.content.content,cacheRevision,cacheState)
                        lastNativeReadBytes+=part.content.readBytes
                        parallelAllocations+=part.allocations
                        parallelClears+=part.cleared
                        publish(pair[j],tile,null)
                        if(snapshotFile!=null) snapshotDirty=true
                        accept(pair[j],tile)
                    }
                    lastRenderedTiles+=2;lastParallelTiles+=2;i+=2
                } else {
                    accept(key,tile(key,scratch,memo,isCurrent,prefetched));i++
                }
            }
        } finally {
            lastScratchAllocations=scratch.allocations-allocationsBefore+parallelAllocations
            lastScratchClearPixels=scratch.clearedPixels-clearsBefore+parallelClears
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
