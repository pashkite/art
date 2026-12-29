package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.model.StrokeRecord
import java.io.Closeable
import java.io.File
import java.nio.file.Files

/** Debug-only, fixed private document. Worker-owned, detached viewport output.
 * No paired undo, migration, reset, or normal Studio entry point. */
class MixedLabSession private constructor(private val document:BoundMixedDocument):Closeable {
    enum class Mode { RASTER, VECTOR }
    companion object {
        const val DOCUMENT_SIDE=40_000
        const val VIEW_SIDE=512
        fun open(directory:File,optimized:Boolean=false):MixedLabSession {
            require(!Files.isSymbolicLink(directory.toPath()))
            val doc=if(directory.exists()) BoundMixedDocument.open(directory,parallelVectorColdTiles=optimized,
                    persistVectorTiles=optimized,expectedCompactMode=optimized)
                else BoundMixedDocument.create(directory,DOCUMENT_SIDE,DOCUMENT_SIDE,ordered=optimized,
                    parallelVectorColdTiles=optimized,persistVectorTiles=optimized,compactVectorPayload=optimized)
            try {
                val layout=doc.snapshot()
                require(layout.width==DOCUMENT_SIDE && layout.height==DOCUMENT_SIDE)
                require(layout.entries.size==2 && layout.entries.first().rasterId!=null &&
                    layout.entries.last().vectorId!=null && layout.entries.all { it.visible && it.opacity==1f &&
                    it.blend==com.pashkite.artium.core.model.BlendModeType.NORMAL && it.maskRasterId==null && !it.clipping })
                return MixedLabSession(doc)
            } catch(t:Throwable) { doc.close();throw t }
        }
    }

    fun append(mode:Mode,record:StrokeRecord) {
        require(record.rawPoints.size in 1..8192 && record.renderedPoints.size in 1..8192)
        require(record.rawPoints.all { it.x>=0f && it.x<DOCUMENT_SIDE && it.y>=0f && it.y<DOCUMENT_SIDE })
        require(record.renderedPoints.all { it.x>=0f && it.x<DOCUMENT_SIDE && it.y>=0f && it.y<DOCUMENT_SIDE })
        val layers=document.snapshot().entries
        when(mode) {
            Mode.RASTER -> document.paintRaster(checkNotNull(layers.first().rasterId),record.copy(isVector=false))
            Mode.VECTOR -> document.appendVector(listOf(record.copy(layerId=checkNotNull(layers.last().vectorId),isVector=true)))
        }
    }

    fun render(x:Int,y:Int,isCurrent:()->Boolean={true}):Bitmap=document.render(x,y,VIEW_SIDE,VIEW_SIDE,isCurrent=isCurrent)
    fun restoredVectorTiles():Int=document.restoredVectorTiles()
    override fun close()=document.close()
}
