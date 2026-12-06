package com.pashkite.artium.core.drawing.timelapse

import java.io.File

/**
 * Remembers which document commands were made while timelapse recording was paused or off (T01, G09),
 * so a paused stretch stays out of the video after the project is closed and reopened.
 *
 * Stored next to the `.artium` file as `<name>.timelapse-gaps.txt`: one inclusive range `start-end`
 * of command sequence ids per line. A missing file means "nothing known to be unrecorded" (projects
 * saved before this file existed). Writing it never blocks saving the artwork (T03).
 */
object TimelapseGapLog {
    private const val HEADER = "# artium timelapse gaps v1"

    fun fileFor(artiumFile: File): File = File(artiumFile.parentFile, artiumFile.nameWithoutExtension + ".timelapse-gaps.txt")

    fun encode(unrecorded: Collection<Long>): String {
        val sb = StringBuilder(HEADER).append('\n')
        val sorted = unrecorded.toSortedSet()
        var start: Long? = null
        var prev = 0L
        for (id in sorted) {
            if (start == null) { start = id; prev = id; continue }
            if (id == prev + 1) { prev = id; continue }
            sb.append(start).append('-').append(prev).append('\n')
            start = id; prev = id
        }
        if (start != null) sb.append(start).append('-').append(prev).append('\n')
        return sb.toString()
    }

    /** Lines that are not valid ranges (e.g. a cut-off last line after a crash) are skipped. */
    fun decode(text: String): Set<Long> {
        val out = HashSet<Long>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split('-')
            if (parts.size != 2) continue
            val a = parts[0].toLongOrNull() ?: continue
            val b = parts[1].toLongOrNull() ?: continue
            if (b < a || b - a > 5_000_000) continue
            for (id in a..b) out += id
        }
        return out
    }

    fun read(artiumFile: File): Set<Long> {
        val f = fileFor(artiumFile)
        return if (f.exists()) runCatching { decode(f.readText()) }.getOrDefault(emptySet()) else emptySet()
    }

    fun write(artiumFile: File, unrecorded: Collection<Long>): Boolean = runCatching {
        val f = fileFor(artiumFile)
        if (unrecorded.isEmpty()) {
            f.delete()
            return@runCatching
        }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(encode(unrecorded))
        if (!tmp.renameTo(f)) { f.delete(); check(tmp.renameTo(f)) }
    }.isSuccess
}
