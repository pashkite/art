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
 * revision are compared under the two store locks. A same-view tile/vector change can reuse pixels outside the
 * committed dirty union; metadata or unproven revisions invalidate completely. No cross-file transaction. The caller still owns the returned Bitmap.
 */
internal class CachedMixedViewport(
    private val raster:SparseTileJournal,
    private val vector:DiskVectorStrokeStore,
    private val reuseOverlap:Boolean=true,
    private val reuseVectorEdits:Boolean=true,
    replayVectorAppends:Boolean=true,
    private val reuseRasterEdits:Boolean=true,
    private val preciseRasterDamage:Boolean=true,
    private val rememberDisjointFrames:Boolean=true,
    private val reuseUnaffectedFrames:Boolean=true,
    private val retainProvableDirtyFrames:Boolean=true,
    private val memoizeDirtyProof:Boolean=true,
    verifiedStoreIds:Pair<java.util.UUID,java.util.UUID>?=null,
    parallelVectorColdTiles:Boolean=false,
    vectorSnapshotFile:java.io.File?=null,
) {
    private val renderer=MixedLargeViewport(raster,vector,cacheVectorAdmission=reuseOverlap,replayVectorAppends=replayVectorAppends,verifiedStoreIds=verifiedStoreIds,parallelVectorColdTiles=parallelVectorColdTiles,vectorSnapshotFile=vectorSnapshotFile)
    internal fun persistVectorTiles()=renderer.persistVectorTiles()
    internal fun restoredVectorTiles()=renderer.restoredVectorTiles()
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
    private sealed interface DirtyPatch {
        data object Full:DirtyPatch
        data object None:DirtyPatch
        data class Rect(val region:Region):DirtyPatch
    }

    private data class RevisionPair(val rasterLength:Long,val vectorRevision:Long)
    private data class DamageBox(val left:Long,val top:Long,val right:Long,val bottom:Long)
    private sealed interface DamageProof {
        data object Unknown:DamageProof
        data class Known(val boxes:List<DamageBox>):DamageProof
    }
    internal var lastProofComputations=0
        private set

    /** Gather the bounded relevant dirty journal once per OLD revision pair.
     * Memo lifetime is one render under both store locks, never a persisted
     * proof. Layout/background equality is checked before any memo lookup. */
    private fun collectDamage(old:State,state:State):DamageProof {
        lastProofComputations++
        val vectorChanged=old.vectorRevision!=state.vectorRevision
        val rasterChanged=old.rasterLength!=state.rasterLength
        if(!vectorChanged && !rasterChanged) return DamageProof.Unknown
        if(vectorChanged && !reuseVectorEdits || rasterChanged && !reuseRasterEdits) return DamageProof.Unknown
        val visible=state.layers.filter { it.visible }
        val boxes=ArrayList<DamageBox>()
        if(vectorChanged) {
            val edits=vector.dirtySince(old.vectorRevision) ?: return DamageProof.Unknown
            val ids=visible.mapNotNull { (it.source as? MixedLargeViewport.Source.Vector)?.layerId }.toSet()
            for(edit in edits) {
                if(edit.layer !in ids) continue
                val b=edit.box ?: return DamageProof.Unknown
                boxes+=DamageBox(b.left.toLong(),b.top.toLong(),b.right.toLong()+1,b.bottom.toLong()+1)
            }
        }
        if(rasterChanged) {
            val keys=raster.dirtyTilesSince(old.rasterLength) ?: return DamageProof.Unknown
            val ids=HashSet<Long>()
            visible.forEach { layer ->
                (layer.source as? MixedLargeViewport.Source.Raster)?.let { ids+=it.layerId }
                layer.maskRasterId?.let { ids+=it }
            }
            val side=SparseTileJournal.SIDE.toLong()
            for(damage in keys) {
                val key=damage.key
                if(key.layer !in ids) continue
                val x=key.col*side;val y=key.row*side
                boxes+=if(preciseRasterDamage) DamageBox(x+damage.left,y+damage.top,x+damage.right,y+damage.bottom)
                    else DamageBox(x,y,x+side,y+side)
            }
        }
        return DamageProof.Known(boxes)
    }

    private fun dirtyPatch(old:Frame,state:State,region:Region,
                           memo:MutableMap<RevisionPair,DamageProof>?):DirtyPatch {
        if(old.region!=region || old.state.layers!=state.layers || old.state.background!=state.background)
            return DirtyPatch.Full
        val key=RevisionPair(old.state.rasterLength,old.state.vectorRevision)
        val proof=memo?.getOrPut(key) { collectDamage(old.state,state) } ?: collectDamage(old.state,state)
        if(proof !is DamageProof.Known) return DirtyPatch.Full
        var union:Region?=null
        for(box in proof.boxes) {
            val l=maxOf(region.x.toLong(),box.left).toInt()
            val t=maxOf(region.y.toLong(),box.top).toInt()
            val r=minOf(region.right.toLong(),box.right).toInt()
            val b=minOf(region.bottom.toLong(),box.bottom).toInt()
            if(r<=l || b<=t) continue
            val prev=union
            union=if(prev==null) Region(l,t,r-l,b-t) else {
                val x=minOf(prev.x,l);val y=minOf(prev.y,t)
                Region(x,y,maxOf(prev.right,r)-x,maxOf(prev.bottom,b)-y)
            }
        }
        val changed=union ?: return DirtyPatch.None
        return if(changed.w.toLong()*changed.h*4<=region.w.toLong()*region.h) DirtyPatch.Rect(changed)
            else DirtyPatch.Full
    }
    private var previous:Frame?=null
    // Current state tracks the most recent committed frame. Retained dirty
    // entries may have older store revisions; exact hits check their own state.
    // Retained bytes remain within the original 1M-pixel frame budget.
    private val frames=LinkedHashMap<Region,Frame>(8,.75f,true)
    private var frameState:State?=null
    internal var retainedFrameBytes=0L
        private set
    internal val retainedFrameCount get()=frames.size
    internal var lastExactFrameHit=false
        private set
    private fun remember(frame:Frame,memo:MutableMap<RevisionPair,DamageProof>?,checkCurrent:()->Unit) {
        if(!rememberDisjointFrames || !reuseOverlap) { previous=frame;return }
        if(frameState!=frame.state) {
            // Rebind only old frames whose complete damage proof is empty.
            // Build detached bookkeeping first so a superseded worker cannot
            // partially publish a new state. No pixel copies for unaffected frames.
            val safe=ArrayList<Frame>()
            if(reuseUnaffectedFrames) for(old in frames.values) {
                checkCurrent()
                if(old.region!=frame.region) when(dirtyPatch(old,frame.state,old.region,memo)) {
                    DirtyPatch.None -> safe+=old.copy(state=frame.state)
                    is DirtyPatch.Rect -> if(retainProvableDirtyFrames) {
                        // Keep the old revision, never label stale pixels current.
                        // A later visit must prove and redraw its accumulated patch.
                        safe+=old.copy(state=old.state.copy(layers=frame.state.layers))
                    }
                    DirtyPatch.Full -> Unit
                }
            }
            checkCurrent()
            frames.clear();retainedFrameBytes=0;frameState=frame.state
            for(old in safe) { frames[old.region]=old;retainedFrameBytes+=old.pixels.size }
        }
        val canonical=frame.copy(state=checkNotNull(frameState))
        previous=canonical
        frames.put(canonical.region,canonical)?.let { retainedFrameBytes-=it.pixels.size }
        retainedFrameBytes+=canonical.pixels.size
        while(frames.size>16 || retainedFrameBytes>4L*1024*1024) {
            val victim=frames.keys.first()
            retainedFrameBytes-=checkNotNull(frames.remove(victim)).pixels.size
        }
    }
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
        synchronized(vector) vectorLock@{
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
            lastExactFrameHit=false
            lastProofComputations=0
            val damageMemo=if(memoizeDirtyProof) HashMap<RevisionPair,DamageProof>() else null
            if(reuseOverlap && rememberDisjointFrames && frameState==state) {
                val hit=frames[region]?.takeIf { it.state==state }
                if(hit!=null) {
                    lastReusedPixels=width*height;lastRenderedPixels=0
                    val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                    try {
                        writePacked(out,hit.pixels);checkCurrent()
                        previous=hit;lastExactFrameHit=true
                        return@vectorLock out
                    } catch(t:Throwable) { out.recycle();throw t }
                }
            }
            // Prefer a stale exact viewport over the immediately preceding
            // disjoint one, but only the existing dirty proof may salvage it.
            val alternate=if(reuseOverlap && rememberDisjointFrames && reuseUnaffectedFrames) frames[region] else null
            val prior=alternate ?: previous?.takeIf { reuseOverlap }
            val old=prior?.takeIf { it.state==state }
            val editPatch=prior?.let { dirtyPatch(it,state,region,damageMemo) } ?: DirtyPatch.Full
            val intersection=old?.region?.intersect(region)
                ?.takeIf { it.w.toLong()*it.h*4>=width.toLong()*height*3 } // at least 75% overlap
            lastReusedPixels=0;lastRenderedPixels=0
            if(prior!=null && editPatch!=DirtyPatch.Full) {
                val bytes=if(editPatch==DirtyPatch.None) prior.pixels else prior.pixels.copyOf()
                if(editPatch is DirtyPatch.Rect) {
                    val p=editPatch.region
                    renderer.prepareVectorAdmission(ordered,left,top,width,height,isCurrent)
                    val b=renderer.render(ordered,p.x,p.y,p.w,p.h,background,isCurrent)
                    try {
                        val src=readPacked(b)
                        for(row in 0 until p.h) src.copyInto(bytes,((p.y-top+row)*width+p.x-left)*4,
                            row*p.w*4,(row+1)*p.w*4)
                    } finally { b.recycle() }
                    lastRenderedPixels=p.w*p.h
                }
                lastReusedPixels=width*height-lastRenderedPixels
                checkCurrent()
                val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                try {
                    writePacked(out,bytes)
                    checkCurrent()
                    remember(Frame(region,state,bytes),damageMemo,::checkCurrent)
                    out
                } catch(t:Throwable) { out.recycle();throw t }
            } else if(old!=null && intersection==region && old.region==region) {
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
                        remember(Frame(region,state,pixels),damageMemo,::checkCurrent)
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
                    remember(Frame(region,state,pixels),damageMemo,::checkCurrent)
                    out
                } catch(t:Throwable) { out.recycle();throw t }
            }
        }
    }
}
