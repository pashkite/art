package com.pashkite.artium.core.drawing.layer

import java.nio.file.Files

/**
 * Disk/viewport stress only: 10,000 different tile addresses on 100 layers of a 40K canvas.
 * A repeated synthetic pixel pattern is used; neither drawing latency nor photographic
 * compression ratios can be inferred. Run with -Xmx128m to demonstrate bounded pixel cache.
 */
fun main() {
    val dir = Files.createTempDirectory("artium-tile-probe").toFile()
    val path = dir.resolve("test.atj")
    val pixels = IntArray(SparseTileJournal.PIXELS) { i ->
        if (i % 256 in 4..16 || i / 256 in 60..72) 0xff114477.toInt() else 0
    }
    try {
        val start = System.nanoTime()
        SparseTileJournal.open(path, 40_000, 40_000, cacheBytes = 4L * SparseTileJournal.BYTES).use { store ->
            var i = 0
            while (i < 10_000) {
                val edits = (i until minOf(i + 128, 10_000)).map { j ->
                    SparseTileJournal.Edit(SparseTileJournal.Key(j / 100L, j % 100, j % 157), pixels)
                }
                store.commit(edits)
                i += edits.size
            }
            check(store.tileCount == 10_000)
            println("writeMs=" + (System.nanoTime() - start) / 1e6 + " fileBytes=" + store.bytesOnDisk + " tiles=" + store.tileCount)
        }
        val reopen = System.nanoTime()
        SparseTileJournal.open(path, 40_000, 40_000, cacheBytes = 4L * SparseTileJournal.BYTES).use { store ->
            println("reopenMs=" + (System.nanoTime() - reopen) / 1e6)
            val region = IntArray(32 * 32)
            val startRead = System.nanoTime()
            for (j in 0 until 10_000 step 7) {
                store.readRegion(j / 100L, (j % 100) * 256, (j % 157) * 256, 32, 32, region)
                check(region[5] == 0xff114477.toInt())
                check(store.cachedPixelBytes <= 4L * SparseTileJournal.BYTES)
            }
            println("viewportReadMs=" + (System.nanoTime() - startRead) / 1e6 + " cachedBytes=" + store.cachedPixelBytes)
        }
    } finally { dir.deleteRecursively() }
}
