package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.StrokeBounds
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.drawing.vector.VectorLineartEngine
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test

class VectorTreeTest {
    private val style = StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0xff123456, sizePx = 3f)
    private fun stroke(i: Int, x: Float = i.toFloat()) =
        StrokeRecord("s$i", "v", emptyList(), listOf(Vec2(x, 1f)), style, isVector = true, createdAtMs = 1L)

    @Test fun branchedAppendMatchesRegularListAtEveryTreeBoundary() {
        val records = List(140_001) { stroke(it, (it % 40_000).toFloat()) }
        for (n in listOf(0, 127, 128, 129, 4095, 4096, 4097, 131071, 131072, 131073)) {
            val before = VectorStrokeList.from(records.subList(0, n))
            val a = VectorStrokeList.append(before, records.subList(n, n + 13))
            val b = VectorStrokeList.append(before, listOf(stroke(-1)))
            assertEquals(records.subList(0, n + 13), a)
            assertEquals(n, before.size)
            assertSame(records[n + 12], a.last())
            assertEquals("s-1", b.last().strokeId)
            assertTrue(a.directlyExtends(before))
            assertFalse(a.directlyExtends(b))
        }
    }

    @Test fun conservativeTraversalMatchesLinearScanInBothOrdersAfterBranching() {
        val records = List(20_001) { stroke(it, (it % 5000).toFloat()) }.toMutableList()
        records[0] = records[0].copy(renderedPoints = emptyList())
        records[4096] = records[4096].copy(renderedPoints = listOf(Vec2(Float.NaN, 1f)))
        val base = VectorStrokeList.from(records)
        val grown = VectorStrokeList.append(base, (20_001..25_000).map { stroke(it, it.toFloat()) })
        for (list in listOf(base, grown)) {
            for (box in listOf(StrokeBounds(50f, 0f, 70f, 2f), StrokeBounds(23_000f, 0f, 23_010f, 2f),
                StrokeBounds(-100f, -100f, -50f, -50f))) {
                val expected = list.indices.filter { list.mayOverlap(it, box) }
                assertEquals(expected, list.candidates(box).toList())
                assertEquals(expected.reversed(), list.candidates(box, reverse = true).toList())
            }
        }
    }

    @Test fun millionEntrySnapshotSupportsAppendWithoutChangingOlderVersion() {
        val s = stroke(1)
        val base = VectorStrokeList.from(List(1_000_000) { s })
        var next = base
        repeat(3000) { i -> next = VectorStrokeList.append(next, listOf(stroke(i + 2))) }
        assertEquals(1_000_000, base.size)
        assertEquals(1_003_000, next.size)
        assertSame(s, base.last())
        assertSame(s, next[999_999])
        assertEquals("s3001", next.last().strokeId)
        assertEquals(listOf(1_002_999), next.candidates(StrokeBounds(3001f, 0f, 3001f, 2f)).toList())
    }
    @Test fun erasingOutsideIndexedGeometryDoesNotCopyTheVectorLayer() {
        val record = stroke(1)
        val base = VectorStrokeList.from(List(100_000) { record })
        for (mode in EraseMode.entries) {
            assertTrue("no-op should retain original list", base === VectorLineartEngine.eraseVectorStrokes(base, listOf(Vec2(3000f, 3000f)), 1f, mode))
        }
    }
}
