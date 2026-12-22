package com.pashkite.artium.core.drawing.layer

import java.io.File
import java.lang.management.ManagementFactory

/** Run each side in a separate desktop JVM. See ADR-0019 for the command and metric definitions. */
fun main(args: Array<String>) {
    val side = args.single().toInt()
    val heap = ManagementFactory.getMemoryMXBean()
    val budget = 10L * SparseRaster.TILE_BYTES
    val window = IntArray(32 * 32)
    val file = File.createTempFile("raster-probe-", ".atr1")
    val layer = SparseRaster(side, side, budget)
    fun sample(stage: String, other: SparseRaster? = null) {
        val used = heap.heapMemoryUsage.used
        println("stage=$stage heapBytes=$used retained=${layer.retainedTiles} peak=${layer.peakTiles} " +
            "reopened=${other?.retainedTiles ?: 0} fileBytes=${file.length()}")
    }
    try {
        val dab = RasterDab(512, 512, 6, -1)
        sample("blank")
        check(layer.stroke(RasterDab(0, 0, 2, -2), dab, RasterDab(side - 1, side - 1, 2, -3)) ==
            SparseRaster.Result.APPLIED)
        layer.readRegion(496, 496, 32, 32, window)
        check(window[16 * 32 + 16] == -1)
        sample("ink")
        check(layer.stroke(dab.copy(argb = 0)) == SparseRaster.Result.APPLIED)
        sample("erase")
        check(layer.undo())
        layer.checkpoint(file)
        sample("save")
        val reopened = SparseRaster.reopen(file, budget)
        reopened.readRegion(496, 496, 32, 32, window)
        check(window[16 * 32 + 16] == -1 && reopened[side - 1, side - 1] == -3)
        sample("reopen", reopened)
        check(layer.redo())
        layer.readRegion(496, 496, 32, 32, window)
        check(window.all { it == 0 })
        sample("redo", reopened)
    } finally {
        file.delete()
    }
}
