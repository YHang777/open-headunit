package com.andrerinas.openheadunit.lyrics

/** Time-stamped lyric lines, in order. */
class Lyrics(val lines: List<Line>) {
    data class Line(val atMs: Long, val text: String)

    /** The line being sung, or -1 before the first one. */
    fun indexAt(positionMs: Long): Int = lines.indexOfLast { it.atMs <= positionMs }

    companion object {
        private val STAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

        /** Breaks a long line at the space nearest its middle, so no lone word wraps. */
        fun splitAtMiddleSpace(line: String): String {
            val at = line.indices.filter { line[it] == ' ' }.minByOrNull { kotlin.math.abs(it - line.length / 2) } ?: return line
            return line.substring(0, at) + "\n" + line.substring(at + 1)
        }

        fun parse(lrc: String): Lyrics? {
            val lines = ArrayList<Line>()
            for (raw in lrc.lineSequence()) {
                val line = raw.trim()
                val stamps = ArrayList<Long>()
                var end = 0
                while (true) {
                    val match = STAMP.find(line, end)?.takeIf { it.range.first == end } ?: break
                    val (minutes, seconds, fraction) = match.destructured
                    stamps.add(minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong())
                    end = match.range.last + 1
                }
                val text = line.substring(end).trim()
                stamps.forEach { lines.add(Line(it, text)) }
            }
            return if (lines.none { it.text.isNotEmpty() }) null else Lyrics(lines.sortedBy { it.atMs })
        }
    }
}
