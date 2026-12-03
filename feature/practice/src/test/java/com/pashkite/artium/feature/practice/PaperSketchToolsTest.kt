package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.hypot

/** B03: automatic sheet detection, output proportions and the local sketch store. */
class PaperSketchToolsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Dark table with a tilted light sheet drawn as the quad [q]; a few pencil strokes on the paper. */
    private fun photo(w: Int, h: Int, q: List<Vec2>): IntArray {
        fun inside(x: Float, y: Float): Boolean {
            var c = false
            var j = q.size - 1
            for (i in q.indices) {
                val a = q[i]; val b = q[j]
                if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) c = !c
                j = i
            }
            return c
        }
        return IntArray(w * h) { i ->
            val x = (i % w) + 0.5f
            val y = (i / w) + 0.5f
            val v = when {
                !inside(x, y) -> 70 + ((x.toInt() * 7 + y.toInt() * 3) % 15) // wood-ish noise
                (x.toInt() % 37 == 0 && y > h * 0.3f && y < h * 0.6f) -> 90 // pencil line
                else -> 232
            }
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    private fun near(a: Vec2, b: Vec2, tol: Float) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) < tol

    @Test
    fun detectsATiltedSheet_onADarkTable() {
        val corners = listOf(Vec2(90f, 60f), Vec2(520f, 95f), Vec2(470f, 420f), Vec2(60f, 380f))
        val found = PaperCornerDetector.detect(photo(600, 480, corners), 600, 480)
        assertThat(found).isNotNull()
        found!!.points.zip(corners).forEach { (got, want) -> assertThat(near(got, want, 12f)).isTrue() }
    }

    @Test
    fun returnsNull_whenNoSheetStandsOut() {
        val flat = IntArray(300 * 200) { 0xFF808080.toInt() }
        assertThat(PaperCornerDetector.detect(flat, 300, 200)).isNull()
        // A photo that is all paper (no background) has no edges to find either.
        val allPaper = IntArray(300 * 200) { 0xFFEEEEEE.toInt() }
        assertThat(PaperCornerDetector.detect(allPaper, 300, 200)).isNull()
    }

    @Test
    fun outputSize_keepsTheSheetProportions() {
        // An A4-like sheet (1 : 1.414) photographed at an angle.
        val q = PaperQuad(Vec2(100f, 100f), Vec2(800f, 120f), Vec2(820f, 1110f), Vec2(80f, 1090f))
        val (w, h) = paperOutputSize(q, 2048)
        assertThat(h).isEqualTo(2048)
        assertThat(h.toDouble() / w).isWithin(0.05).of(1.36)
    }

    @Test
    fun store_savesListsAndDeletesSketchesWithSelfCheck() {
        val store = PaperSketchStore(tmp.newFolder("sketches"))
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val rec = PaperSketchRecord(
            id = "sketch_1", createdAtMs = 1L, title = "첫 스케치", referenceImageId = "EXT-001",
            selfCheck = mapOf(SketchCheckItem.PROPORTION.name to 3, SketchCheckItem.LINE.name to 4), memo = "팔 길이",
        )
        store.save(rec, png)
        store.save(rec.copy(id = "sketch_2", createdAtMs = 2L, title = "두 번째"), png)
        val list = store.list()
        assertThat(list.map { it.record.id }).containsExactly("sketch_2", "sketch_1").inOrder()
        assertThat(list.last().record.selfCheck[SketchCheckItem.LINE.name]).isEqualTo(4)
        assertThat(list.last().image.readBytes()).isEqualTo(png)

        assertThat(store.delete(list.first())).isTrue()
        assertThat(store.list().map { it.record.id }).containsExactly("sketch_1")
    }

    @Test
    fun quadWith_movesOnlyTheChosenCorner() {
        val q = PaperQuad.inset(100, 200, 0f)
        val moved = q.with(2, Vec2(50f, 60f))
        assertThat(moved.bottomRight).isEqualTo(Vec2(50f, 60f))
        assertThat(moved.topLeft).isEqualTo(q.topLeft)
    }
}
