package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.drawing.vector.VectorViewportAdmission
import com.pashkite.artium.core.model.BlendModeType
import java.util.concurrent.CancellationException
import kotlin.math.roundToInt

/**
 * Private experimental mixed viewport (not a document format or normal Studio).
 * Caller owns the two stores, an immutable bottom-to-top layer list and a
 * single background worker. Raster masks are independent raster layer IDs;
 * metadata is supplied by the caller, not committed across the two files.
 * Read locks are always raster then vector; the two experimental stores
 * must not be edited by another owner. Never take these locks on the UI.
 */
internal class MixedLargeViewport(
    private val raster: SparseTileJournal,
    private val vector: DiskVectorStrokeStore,
    private val skipEmptySources:Boolean=true,
    private val spatialVectorAdmission:Boolean=true,
    private val cacheVectorAdmission:Boolean=false,
    replayVectorAppends:Boolean=true,
    private val viewportFirstAdmission:Boolean=true,
    private val tightVectorSources:Boolean=true,
    private val coverageVectorSources:Boolean=true,
    private val shareVectorScratch:Boolean=true,
    private val tightMaskedSources:Boolean=true,
    private val tightClippingSources:Boolean=true,
    compactVectorCache:Boolean=true,
    verifiedStoreIds:Pair<java.util.UUID,java.util.UUID>?=null,
    private val mixedColdBatch:Boolean=true,
    cropNativeTransfer:Boolean=true,
    tightColdTransfer:Boolean=true,
    partialScratchClear:Boolean=true,
    reuseVectorOutputBuffers:Boolean=true,
    parallelVectorColdTiles:Boolean=false,
    vectorSnapshotFile:java.io.File?=null,
) {
    sealed interface Source {
        data class Raster(val layerId: Long): Source
        data class Vector(val layerId: String): Source
    }
    data class Layer(
        val source: Source,
        val opacity: Float=1f,
        val visible: Boolean=true,
        val blend: BlendModeType=BlendModeType.NORMAL,
        val maskRasterId: Long?=null,
        val clipping: Boolean=false,
    ) {
        init {
            require(opacity in 0f..1f)
            require(maskRasterId==null || maskRasterId>=0)
            require(when(source) {
                is Source.Raster -> source.layerId>=0
                is Source.Vector -> source.layerId.isNotBlank()
            })
        }
    }

    // This is a small, bounded live-work surface, not a whole-document render.
    // 1M pixels * 4 bytes; temporary native outputs are released layer by layer.
    companion object {
        private const val MAX_PIXELS=1024L*1024
        private const val MAX_LAYERS=4096
    }
    private val viewport=DiskVectorViewport(vector,replayAppends=replayVectorAppends,compactCache=compactVectorCache,cropNativeTransfer=cropNativeTransfer,tightColdTransfer=tightColdTransfer,partialScratchClear=partialScratchClear,reuseOutputBuffers=reuseVectorOutputBuffers,parallelColdTiles=parallelVectorColdTiles,snapshotFile=vectorSnapshotFile)
    internal val retainedVectorTileCount get()=viewport.retainedTileCount
    internal val retainedVectorTileWeight get()=viewport.retainedTileWeight
    internal var lastSourcesRendered=0
        private set
    internal var lastSourcesSkipped=0
        private set
    internal var lastVectorSourcePixels=0L
        private set
    internal var lastVectorSourceViewPixels=0L
        private set
    internal var lastVectorScratchClearPixels=0L
        private set
    internal var lastVectorNativeReadBytes=0L
        private set
    internal var lastVectorTilesRendered=0
        private set
    internal var lastMaskReadPixels=0L
        private set
    internal var lastMixedPrefetchedRecords=0
        private set
    internal var lastVectorScratchAllocations=0
        private set
    init {
        require(raster.premultiplied && raster.isManaged && vector.lineartOnly)
        require(if(verifiedStoreIds==null) raster.boundIdentity==null && vector.boundIdentity==null
            else raster.boundIdentity==verifiedStoreIds.first && vector.boundIdentity==verifiedStoreIds.second) {
            "Bound mixed stores require verified pair ownership"
        }
    }

    private data class Admission(
        val revision:Long,val ids:Set<String>,val box:DiskVectorStrokeStore.Box,
        val withBounds:Boolean,val result:DiskVectorStrokeStore.LayerAdmission?,
    )
    private var lastAdmission:Admission?=null

    private fun admissionBox(left:Int,top:Int,width:Int,height:Int):DiskVectorStrokeStore.Box {
        val side=DiskVectorViewport.SIDE
        val margin=VectorViewportAdmission.MARGIN
        return DiskVectorStrokeStore.Box(left/side*side-margin,top/side*side-margin,
            minOf(raster.width,((left+width-1)/side+1)*side)+margin,
            minOf(raster.height,((top+height-1)/side+1)*side)+margin)
    }

    private fun admittedLayers(ordered:List<Layer>,box:DiskVectorStrokeStore.Box,isCurrent:()->Boolean):DiskVectorStrokeStore.LayerAdmission? {
        if(!skipEmptySources || !spatialVectorAdmission) return null
        if(!isCurrent()) throw CancellationException("Superseded mixed viewport")
        val ids=ordered.asSequence().filter { it.visible }
            .mapNotNull { (it.source as? Source.Vector)?.layerId }.toSet()
        val revision=vector.currentRevision()
        val withBounds=coverageVectorSources && tightVectorSources && (tightClippingSources || ordered.none { it.visible && it.clipping })
        val previous=lastAdmission?.takeIf {
            cacheVectorAdmission && it.ids==ids && it.withBounds==withBounds &&
                (it.box==box || (it.result!=null && it.box.left<=box.left && it.box.top<=box.top &&
                    it.box.right>=box.right && it.box.bottom>=box.bottom))
        }
        if(previous!=null) {
            if(previous.revision==revision) return previous.result
            // The store's bounded journal identifies every changed source layer.
            // Re-evaluate only those layers against the original conservative
            // union; an expired journal or unproven query falls back to all IDs.
            val prior=previous.result
            val edits=vector.dirtySince(previous.revision)
            if(prior!=null && edits!=null) {
                val touched=edits.asSequence().map { it.layer }.filter { it in ids }.toSet()
                val refreshed=vector.layerAdmission(touched,previous.box,useViewportIndex=viewportFirstAdmission,withBounds=withBounds,isCurrent=isCurrent)
                if(refreshed!=null) {
                    val result=DiskVectorStrokeStore.LayerAdmission((prior.candidates-touched)+refreshed.candidates,
                        (prior.paintedBounds-touched)+refreshed.paintedBounds)
                    lastAdmission=Admission(revision,ids,previous.box,withBounds,result)
                    return result
                }
            }
        }
        val result=vector.layerAdmission(ids,box,useViewportIndex=viewportFirstAdmission,withBounds=withBounds,isCurrent=isCurrent)
        if(cacheVectorAdmission) lastAdmission=Admission(revision,ids,box,withBounds,result)
        return result
    }

    /** Precompute a conservative union for later subrectangles on the same revision. */
    internal fun prepareVectorAdmission(layers:List<Layer>,left:Int,top:Int,width:Int,height:Int,isCurrent:()->Boolean) {
        if(!cacheVectorAdmission) return
        require(layers.size<=MAX_LAYERS && width in 1..2048 && height in 1..2048 && width.toLong()*height<=MAX_PIXELS)
        require(left in 0..raster.width-width && top in 0..raster.height-height)
        synchronized(vector) { admittedLayers(layers,admissionBox(left,top,width,height),isCurrent) }
    }

    /** The caller binds the intended stores; only layout dimensions and referenced raster IDs are known here. */
    internal fun persistVectorTiles()=viewport.persistCurrentTiles()
    internal fun restoredVectorTiles()=viewport.lastRestoredSnapshotTiles

    fun render(layout:MixedLayerLayout,left:Int,top:Int,width:Int,height:Int,
               background:Int=0,isCurrent:()->Boolean={true}):Bitmap {
        val frozen=layout.detached()
        require(frozen.width==raster.width && frozen.height==raster.height) { "Mixed layout dimensions differ" }
        return render(frozen.forViewport(),left,top,width,height,background,isCurrent)
    }

    fun render(layers: List<Layer>, left:Int, top:Int, width:Int, height:Int,
               background:Int=0, isCurrent:()->Boolean={true}):Bitmap = synchronized(raster) {
        synchronized(vector) {
            require(width in 1..2048 && height in 1..2048 && width.toLong()*height<=MAX_PIXELS)
            require(left in 0..raster.width-width && top in 0..raster.height-height)
            require(layers.size<=MAX_LAYERS)
            val ordered=layers.toList()
            ordered.forEach { layer ->
                val source=layer.source
                if(source is Source.Raster) require(raster.hasLayer(source.layerId)) { "Missing raster layer" }
                layer.maskRasterId?.let { require(raster.hasLayer(it)) { "Missing layer mask" } }
            }
            fun checkCurrent() {
                if(!isCurrent()) throw CancellationException("Superseded mixed viewport")
            }
            checkCurrent()
            lastSourcesRendered=0; lastSourcesSkipped=0;lastVectorSourcePixels=0
            lastVectorSourceViewPixels=0;lastVectorTilesRendered=0;lastVectorNativeReadBytes=0;lastVectorScratchClearPixels=0;lastVectorScratchAllocations=0;lastMaskReadPixels=0;lastMixedPrefetchedRecords=0
            val occupied=if(skipEmptySources) {
                val relevant=HashSet<Long>()
                ordered.forEach { layer ->
                    (layer.source as? Source.Raster)?.let { relevant.add(it.layerId) }
                    layer.maskRasterId?.let(relevant::add)
                }
                raster.occupiedLayersInRegion(left,top,width,height,relevant)
            } else emptySet()
            // Include the entire canonical union and admitted maximum brush reach,
            // optionally reusing one conservative superset only on the same revision.
            val admission=admittedLayers(ordered,admissionBox(left,top,width,height),isCurrent)
            val vectorCandidates=admission?.candidates
            val nonemptyVector=HashMap<String,Boolean>()
            fun emptySource(source:Source):Boolean=skipEmptySources && when(source) {
                is Source.Raster -> source.layerId !in occupied
                is Source.Vector -> if(vectorCandidates!=null) source.layerId !in vectorCandidates
                    else !nonemptyVector.getOrPut(source.layerId) { vector.hasAnyStroke(source.layerId) }
            }
            var rasterPixels:IntArray?=null
            fun rasterBitmap(id:Long,x:Int=left,y:Int=top,w:Int=width,h:Int=height):Bitmap {
                val pixels=if(w==width && h==height) {
                    rasterPixels ?: IntArray(w*h).also { rasterPixels=it }
                } else IntArray(w*h)
                raster.readRegion(id,x,y,w,h,pixels)
                val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                try { NativeRasterPixels.write(b,pixels); return b }
                catch(t:Throwable) { b.recycle(); throw t }
            }
            fun picture(source:Source,scratch:DiskVectorViewport.Scratch?):Bitmap=when(source) {
                is Source.Raster -> rasterBitmap(source.layerId)
                is Source.Vector -> if(scratch==null) viewport.render(source.layerId,left,top,width,height,
                    raster.width,raster.height,isCurrent) else viewport.renderWithScratch(source.layerId,left,top,width,height,
                    raster.width,raster.height,scratch,isCurrent)
            }
            val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            val sharedScratch=if(shareVectorScratch) DiskVectorViewport.Scratch() else null
            var base:Bitmap?=null
            var baseX=left;var baseY=top
            // A real, fully transparent base is NOT the same as no clipping base.
            var emptyBase=false
            var succeeded=false
            try {
                if(mixedColdBatch && vectorCandidates!=null) lastMixedPrefetchedRecords=viewport.beginMixedColdBatch(
                    vectorCandidates,admissionBox(left,top,width,height),isCurrent)
                out.eraseColor(background)
                val canvas=Canvas(out)
                val needsBase=ordered.any { it.visible && it.clipping }
                val paint=Paint(Paint.ANTI_ALIAS_FLAG)
                for(layer in ordered) {
                    checkCurrent()
                    if(!layer.visible) continue
                    val hasBase=base!=null || emptyBase
                    val clippedHere=layer.clipping && hasBase
                    val transparent=if(skipEmptySources) (clippedHere && emptyBase) ||
                        (layer.maskRasterId!=null && layer.maskRasterId !in occupied) ||
                        emptySource(layer.source) else false
                    if(transparent || (skipEmptySources && layer.opacity==0f && !needsBase)) {
                        lastSourcesSkipped++
                        // Transparent source-over has no effect in every supported blend;
                        // still update the clipping base if this layer would create one.
                        if(needsBase && !clippedHere) {
                            base?.recycle(); base=null; emptyBase=true
                        }
                        continue
                    }
                    lastSourcesRendered++
                    // Tight vector crops are only valid when no clipping base
                    // is needed anywhere in the stack. DST_IN cannot create
                    // pixels beyond the actual source alpha extent, so a mask
                    // can be read and applied to the identical integer crop.
                    // Keep the full-source path for clipping and A/B checks.
                    val vectorSource=layer.source as? Source.Vector
                    if(needsBase && tightClippingSources) {
                        // Restrict clipped sources to their base's actual bitmap rectangle.
                        // No source alpha outside that rectangle can survive DST_IN.
                        val clip=if(clippedHere) base else null
                        val proof=if(vectorSource!=null && tightVectorSources)
                            admission?.paintedBounds?.get(vectorSource.layerId) else null
                        val x0=maxOf(left,clip?.let { baseX } ?: left,proof?.left ?: left)
                        val y0=maxOf(top,clip?.let { baseY } ?: top,proof?.top ?: top)
                        val x1=minOf((left+width).toLong(),clip?.let { (baseX+it.width).toLong() } ?: (left+width).toLong(),
                            proof?.let { it.right.toLong()+1 } ?: (left+width).toLong()).toInt()
                        val y1=minOf((top+height).toLong(),clip?.let { (baseY+it.height).toLong() } ?: (top+height).toLong(),
                            proof?.let { it.bottom.toLong()+1 } ?: (top+height).toLong()).toInt()
                        fun becomeEmptyIfBase() {
                            if(!clippedHere) { base?.recycle();base=null;emptyBase=true }
                        }
                        if(x1<=x0 || y1<=y0 || (clippedHere && emptyBase)) {
                            becomeEmptyIfBase()
                            continue
                        }
                        val regionW=x1-x0;val regionH=y1-y0
                        var own:Bitmap?=null
                        var ownX=x0;var ownY=y0
                        try {
                            if(vectorSource!=null) {
                                lastVectorSourceViewPixels+=regionW.toLong()*regionH
                                if(tightVectorSources) {
                                    val tight=if(sharedScratch==null) viewport.renderTight(vectorSource.layerId,x0,y0,regionW,regionH,
                                        raster.width,raster.height,isCurrent) else viewport.renderTightWithScratch(vectorSource.layerId,x0,y0,regionW,regionH,
                                        raster.width,raster.height,sharedScratch,isCurrent)
                                    lastVectorTilesRendered+=viewport.lastRenderedTiles;lastVectorNativeReadBytes+=viewport.lastNativeReadBytes;lastVectorScratchClearPixels+=viewport.lastScratchClearPixels
                                    lastVectorScratchAllocations+=viewport.lastScratchAllocations
                                    if(tight==null) { becomeEmptyIfBase();continue }
                                    own=tight.bitmap;ownX=tight.left;ownY=tight.top
                                } else {
                                    own=if(sharedScratch==null) viewport.render(vectorSource.layerId,x0,y0,regionW,regionH,raster.width,raster.height,isCurrent)
                                        else viewport.renderWithScratch(vectorSource.layerId,x0,y0,regionW,regionH,raster.width,raster.height,sharedScratch,isCurrent)
                                    lastVectorTilesRendered+=viewport.lastRenderedTiles;lastVectorNativeReadBytes+=viewport.lastNativeReadBytes;lastVectorScratchClearPixels+=viewport.lastScratchClearPixels
                                    lastVectorScratchAllocations+=viewport.lastScratchAllocations
                                }
                                lastVectorSourcePixels+=checkNotNull(own).width.toLong()*checkNotNull(own).height
                            } else {
                                own=rasterBitmap((layer.source as Source.Raster).layerId,x0,y0,regionW,regionH)
                            }
                            checkCurrent()
                            layer.maskRasterId?.let { maskId ->
                                val src=checkNotNull(own)
                                val mask=rasterBitmap(maskId,ownX,ownY,src.width,src.height)
                                lastMaskReadPixels+=mask.width.toLong()*mask.height
                                try {
                                    val masked=LayerCompositor.applyMask(src,mask)
                                    src.recycle();own=masked
                                } finally { mask.recycle() }
                            }
                            checkCurrent()
                            paint.alpha=(layer.opacity*255f).roundToInt().coerceIn(0,255)
                            paint.blendMode=LayerCompositor.toAndroidBlendMode(layer.blend)
                            if(clip!=null) {
                                val src=checkNotNull(own)
                                val clipped=LayerCompositor.applyClippingRegion(src,clip,ownX-baseX,ownY-baseY)
                                try { canvas.drawBitmap(clipped,(ownX-left).toFloat(),(ownY-top).toFloat(),paint) }
                                finally { clipped.recycle() }
                            } else {
                                canvas.drawBitmap(checkNotNull(own),(ownX-left).toFloat(),(ownY-top).toFloat(),paint)
                                // Draw opacity never changes the raw masked clipping base.
                                base?.recycle();base=own;baseX=ownX;baseY=ownY;emptyBase=false;own=null
                            }
                        } finally { own?.recycle() }
                        continue
                    }
                    if(tightVectorSources && vectorSource!=null && !needsBase && (layer.maskRasterId==null || tightMaskedSources)) {
                        val proof=admission?.paintedBounds?.get(vectorSource.layerId)
                        val x0=if(proof==null) left else maxOf(left,proof.left)
                        val y0=if(proof==null) top else maxOf(top,proof.top)
                        val x1=if(proof==null) left+width else minOf((left+width).toLong(),proof.right.toLong()+1).toInt()
                        val y1=if(proof==null) top+height else minOf((top+height).toLong(),proof.bottom.toLong()+1).toInt()
                        if(x1<=x0 || y1<=y0) continue
                        lastVectorSourceViewPixels+=(x1-x0).toLong()*(y1-y0)
                        val tight=if(sharedScratch==null) viewport.renderTight(vectorSource.layerId,x0,y0,x1-x0,y1-y0,
                            raster.width,raster.height,isCurrent) else viewport.renderTightWithScratch(vectorSource.layerId,x0,y0,x1-x0,y1-y0,
                            raster.width,raster.height,sharedScratch,isCurrent)
                        lastVectorTilesRendered+=viewport.lastRenderedTiles;lastVectorNativeReadBytes+=viewport.lastNativeReadBytes;lastVectorScratchClearPixels+=viewport.lastScratchClearPixels
                        lastVectorScratchAllocations+=viewport.lastScratchAllocations
                        if(tight==null) continue
                        try {
                            checkCurrent()
                            lastVectorSourcePixels+=tight.bitmap.width.toLong()*tight.bitmap.height
                            paint.alpha=(layer.opacity*255f).roundToInt().coerceIn(0,255)
                            paint.blendMode=LayerCompositor.toAndroidBlendMode(layer.blend)
                            val maskId=layer.maskRasterId
                            if(maskId==null) {
                                canvas.drawBitmap(tight.bitmap,(tight.left-left).toFloat(),(tight.top-top).toFloat(),paint)
                            } else {
                                val mask=rasterBitmap(maskId,tight.left,tight.top,tight.bitmap.width,tight.bitmap.height)
                                lastMaskReadPixels+=mask.width.toLong()*mask.height
                                try {
                                    val masked=LayerCompositor.applyMask(tight.bitmap,mask)
                                    try {
                                        checkCurrent()
                                        canvas.drawBitmap(masked,(tight.left-left).toFloat(),(tight.top-top).toFloat(),paint)
                                    } finally { masked.recycle() }
                                } finally { mask.recycle() }
                            }
                        } finally { tight.bitmap.recycle() }
                        continue
                    }
                    var own:Bitmap?=picture(layer.source,sharedScratch)
                    if(vectorSource!=null) { lastVectorSourcePixels+=width.toLong()*height;lastVectorSourceViewPixels+=width.toLong()*height;lastVectorTilesRendered+=viewport.lastRenderedTiles;lastVectorNativeReadBytes+=viewport.lastNativeReadBytes;lastVectorScratchClearPixels+=viewport.lastScratchClearPixels;lastVectorScratchAllocations+=viewport.lastScratchAllocations }
                    try {
                        checkCurrent()
                        layer.maskRasterId?.let { maskId ->
                            val mask=rasterBitmap(maskId)
                            lastMaskReadPixels+=mask.width.toLong()*mask.height
                            try {
                                val masked=LayerCompositor.applyMask(checkNotNull(own),mask)
                                own?.recycle()
                                own=masked
                            } finally { mask.recycle() }
                        }
                        checkCurrent()
                        paint.alpha=(layer.opacity*255f).roundToInt().coerceIn(0,255)
                        paint.blendMode=LayerCompositor.toAndroidBlendMode(layer.blend)
                        val clippingBase=base
                        if(layer.clipping && clippingBase!=null) {
                            val clipped=LayerCompositor.applyClipping(checkNotNull(own),clippingBase)
                            try { canvas.drawBitmap(clipped,0f,0f,paint) } finally { clipped.recycle() }
                        } else {
                            canvas.drawBitmap(checkNotNull(own),0f,0f,paint)
                            // Same Studio rule: the last visible masked base ignores its draw
                            // opacity, and an orphan clipping layer becomes a base itself.
                            if(needsBase) {
                                base?.recycle()
                                base=own
                                emptyBase=false
                                own=null
                            }
                        }
                    } finally { own?.recycle() }
                }
                checkCurrent()
                succeeded=true
                out
            } finally {
                base?.recycle()
                viewport.endMixedColdBatch()
                sharedScratch?.close()
                if(!succeeded) out.recycle()
            }
        }
    }
}
