package com.pashkite.artium.feature.practice

import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Four paper corners in source-image pixels, clockwise from top-left. */
data class PaperQuad(val topLeft: Vec2, val topRight: Vec2, val bottomRight: Vec2, val bottomLeft: Vec2) {
    val points: List<Vec2> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun with(index: Int, p: Vec2): PaperQuad = when (index) {
        0 -> copy(topLeft = p)
        1 -> copy(topRight = p)
        2 -> copy(bottomRight = p)
        else -> copy(bottomLeft = p)
    }

    companion object {
        /** Whole image with a small inset, used when no paper edge is found. */
        fun inset(width: Int, height: Int, fraction: Float = 0.04f): PaperQuad {
            val dx = width * fraction
            val dy = height * fraction
            return PaperQuad(Vec2(dx, dy), Vec2(width - dx, dy), Vec2(width - dx, height - dy), Vec2(dx, height - dy))
        }
    }
}

/**
 * Finds a sheet of paper in a photo: the largest bright region (Otsu threshold on luminance) that is
 * separated from the darker table/background. Corners are the region's extreme points along the two
 * diagonals. Returns null when no clear sheet is visible; the user then places the corners by hand
 * (B03 "직접 모서리 선택" is always available).
 */
object PaperCornerDetector {
    private const val WORK = 200

    fun detect(argb: IntArray, width: Int, height: Int): PaperQuad? {
        if (width < 8 || height < 8) return null
        val scale = max(width, height).toFloat() / WORK
        val sw = max(4, (width / scale).roundToInt())
        val sh = max(4, (height / scale).roundToInt())
        val lum = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val c = argb[(y * height / sh) * width + (x * width / sw)]
            lum[y * sw + x] = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        val t = otsu(lum)
        // Needs a real contrast between paper and background.
        val bright = lum.count { it > t }
        if (bright < sw * sh * 0.12 || bright > sw * sh * 0.97) return null
        val meanBright = lum.filter { it > t }.average()
        val meanDark = lum.filter { it <= t }.average()
        if (meanBright - meanDark < 35) return null

        // Largest 4-connected bright component.
        val label = IntArray(sw * sh) { -1 }
        var best = -1
        var bestSize = 0
        var next = 0
        val stack = IntArray(sw * sh)
        for (start in lum.indices) {
            if (lum[start] <= t || label[start] != -1) continue
            var sp = 0
            stack[sp++] = start
            label[start] = next
            var size = 0
            while (sp > 0) {
                val i = stack[--sp]
                size++
                val x = i % sw
                val y = i / sw
                fun push(j: Int) { if (lum[j] > t && label[j] == -1) { label[j] = next; stack[sp++] = j } }
                if (x > 0) push(i - 1)
                if (x < sw - 1) push(i + 1)
                if (y > 0) push(i - sw)
                if (y < sh - 1) push(i + sw)
            }
            if (size > bestSize) { bestSize = size; best = next }
            next++
        }
        if (best < 0 || bestSize < sw * sh * 0.12) return null

        var tl = 0; var tr = 0; var br = 0; var bl = 0
        var minSum = Int.MAX_VALUE; var maxSum = Int.MIN_VALUE; var maxDiff = Int.MIN_VALUE; var minDiff = Int.MAX_VALUE
        for (i in label.indices) {
            if (label[i] != best) continue
            val x = i % sw
            val y = i / sw
            if (x + y < minSum) { minSum = x + y; tl = i }
            if (x + y > maxSum) { maxSum = x + y; br = i }
            if (x - y > maxDiff) { maxDiff = x - y; tr = i }
            if (x - y < minDiff) { minDiff = x - y; bl = i }
        }
        fun toSrc(i: Int) = Vec2(((i % sw) + 0.5f) * width / sw, ((i / sw) + 0.5f) * height / sh)
        return PaperQuad(toSrc(tl), toSrc(tr), toSrc(br), toSrc(bl))
    }

    private fun otsu(lum: IntArray): Int {
        val hist = IntArray(256)
        for (v in lum) hist[v]++
        val total = lum.size.toDouble()
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var bestVar = -1.0; var thr = 127
        for (i in 0..255) {
            wB += hist[i]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > bestVar) { bestVar = between; thr = i }
        }
        return thr
    }
}

/** Output size that keeps the sheet's proportions (mean of opposite edges), longest side capped. */
fun paperOutputSize(q: PaperQuad, maxSide: Int = 2048): Pair<Int, Int> {
    fun d(a: Vec2, b: Vec2) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())
    val w = (d(q.topLeft, q.topRight) + d(q.bottomLeft, q.bottomRight)) / 2
    val h = (d(q.topLeft, q.bottomLeft) + d(q.topRight, q.bottomRight)) / 2
    if (w < 1 || h < 1) return maxSide to maxSide
    val k = maxSide / max(w, h)
    return max(32, (w * k).roundToInt()) to max(32, (h * k).roundToInt())
}

/** Self-check items for a paper sketch (B03 자체 체크리스트). Ratings are the learner's own, never a computed score. */
enum class SketchCheckItem(val labelKo: String, val hintKo: String) {
    PROPORTION("비례", "전체 크기 관계와 길이 비율이 원본·의도와 맞는가"),
    LINE("선", "망설임 없이 한 번에 그은 선인가, 덧칠이 적은가"),
    FORM("형태·입체", "구조(상자·원기둥)와 방향이 읽히는가"),
    VALUE("명암", "빛 방향이 일관되고 명암 단계가 구분되는가"),
    COMPOSITION("구도", "화면 안 배치와 여백이 의도대로인가"),
}

@Serializable
data class PaperSketchRecord(
    val id: String,
    val createdAtMs: Long,
    val title: String,
    val referenceImageId: String? = null,
    /** SketchCheckItem.name -> 1..5; missing = not rated. */
    val selfCheck: Map<String, Int> = emptyMap(),
    val memo: String = "",
)

/** Stores corrected sketches as PNG + JSON pairs in app-private storage (nothing leaves the device). */
class PaperSketchStore(private val dir: File) {
    data class Entry(val record: PaperSketchRecord, val image: File)

    fun list(): List<Entry> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()).mapNotNull { f ->
            val rec = runCatching { ArtiumJson.decodeFromString<PaperSketchRecord>(f.readText()) }.getOrNull() ?: return@mapNotNull null
            val img = File(dir, rec.id + ".png")
            if (img.exists()) Entry(rec, img) else null
        }.sortedByDescending { it.record.createdAtMs }

    fun save(record: PaperSketchRecord, png: ByteArray): Entry {
        require(record.id.matches(Regex("[A-Za-z0-9_-]+"))) { "bad id" }
        dir.mkdirs()
        val img = File(dir, record.id + ".png")
        writeAtomically(img, png)
        writeAtomically(File(dir, record.id + ".json"), ArtiumJson.encodeToString(record).toByteArray())
        return Entry(record, img)
    }

    fun delete(entry: Entry): Boolean {
        val a = entry.image.delete()
        val b = File(dir, entry.record.id + ".json").delete()
        return a && b
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "파일을 저장하지 못했습니다" }
        }
    }
}
