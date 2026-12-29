package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.LatestViewportWorker
import java.io.Closeable
import java.util.concurrent.TimeUnit

/**
 * Experimental latest-only mixed document worker. Submission/poll never take
 * either store lock; the worker owns its CachedMixedViewport and locks raster
 * then vector. Copy caller metadata before entering the bounded request slot.
 * Owner must call invalidateBeforeEdit before scheduling any store/layout edit
 * off the UI thread, then submit the new view once committed. Direct external
 * mutations without invalidation can make a previously completed frame stale.
 * Close is nonblocking; await termination on a background owner before closing
 * either store. Taking Success transfers Bitmap ownership to the caller.
 */
internal class AsyncMixedViewport(
    raster:SparseTileJournal,
    vector:DiskVectorStrokeStore,
):Closeable {
    data class Query(
        val layers:List<MixedLargeViewport.Layer>,
        val left:Int,val top:Int,val width:Int,val height:Int,val background:Int=0,
    )
    private val documentWidth=raster.width
    private val documentHeight=raster.height
    private val renderer=CachedMixedViewport(raster,vector)
    private val worker=LatestViewportWorker<Query,Bitmap>(
        render={ q,current ->
            renderer.render(q.layers,q.left,q.top,q.width,q.height,q.background,current)
        },
        dispose={ it.recycle() },
    )
    fun submit(query:Query):Long {
        require(query.layers.size<=4096 && query.width in 1..2048 && query.height in 1..2048 &&
            query.width.toLong()*query.height<=1024L*1024)
        require(query.left in 0..documentWidth-query.width && query.top in 0..documentHeight-query.height)
        return worker.submit(query.copy(layers=query.layers.toList()))
    }
    fun submit(layout:MixedLayerLayout,left:Int,top:Int,width:Int,height:Int,background:Int=0):Long {
        val detached=layout.detached()
        require(detached.width==documentWidth && detached.height==documentHeight)
        return submit(Query(detached.forViewport(),left,top,width,height,background))
    }
    fun poll(id:Long):LatestViewportWorker.Outcome<Bitmap>?=worker.poll(id)
    fun hasResult(id:Long):Boolean=worker.hasResult(id)
    fun invalidateBeforeEdit()=worker.cancel()
    override fun close()=worker.close()
    fun awaitTermination(timeout:Long,unit:TimeUnit):Boolean=worker.awaitTermination(timeout,unit)
}
