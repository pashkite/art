package com.pashkite.artium.core.drawing
import com.pashkite.artium.core.drawing.layer.MixedOrdering as M
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class MixedOrderingTest {
    private fun receipt(n:Long)=M.Receipt(n,UUID.randomUUID())
    @Test fun independentOrderedReceiptsRecognizeLatestAndRejectDivergence() {
        var raster=M.Stamp(receipt(1),null)
        var vector=M.Stamp(receipt(0),null)
        assertEquals(0L,M.validatePair(raster,vector))
        repeat(2000) { i ->
            if(i%3==0) raster=M.Stamp(receipt(raster.local.sequence+1),M.next(M.Store.RASTER,raster,vector.local))
            else vector=M.Stamp(receipt(vector.local.sequence+1),M.next(M.Store.VECTOR,vector,raster.local))
            assertEquals(i+1L,M.validatePair(raster,vector))
        }
        val staleRaster=raster.copy(local=receipt(raster.local.sequence))
        assertTrue(runCatching { M.validatePair(staleRaster,vector) }.isFailure)
        val ahead=vector.copy(local=receipt(vector.local.sequence+1))
        assertTrue(runCatching { M.validatePair(raster,ahead) }.isFailure)
        val ra=M.Stamp(receipt(raster.local.sequence+1),M.next(M.Store.RASTER,raster,vector.local))
        val va=M.Stamp(receipt(vector.local.sequence+1),M.next(M.Store.VECTOR,vector,raster.local))
        assertTrue(runCatching { M.validatePair(ra,va) }.isFailure)
        assertTrue(runCatching { M.next(M.Store.RASTER,raster,receipt(0)) }.isFailure)
        assertTrue(runCatching { M.next(M.Store.VECTOR,vector,receipt(vector.link!!.other.sequence)) }.isFailure)
    }
}
