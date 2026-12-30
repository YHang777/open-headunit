package com.andrerinas.openheadunit.lyrics

/** Time-stamped lyric lines, in order. */
class Lyrics(val lines: List<Line>) {
    data class Line(val atMs: Long, val text: String)

    /** The line being sung, or -1 before the first one. */
    fun indexAt(positionMs: Long): Int = lines.indexOfLast { it.atMs <= positionMs }

    companion object {
        private val STAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

        // "作曲 : 林俊杰" and the like, which some entries time as if they were sung.
        private val CREDIT = Regex("(?i)^(作?[词詞曲]|[编編]曲|[制製]作|[监監][制製]|原唱|翻唱|演唱|歌手|和[声聲]|混音|[录錄]音|母[带帶]|吉他|[贝貝]斯|鼓|弦[乐樂]|出品|[发發]行|[统統][筹籌]|企[划劃]|OP|SP|Lyrics|Composed|Written|Produced|Arranged)" +
            "( by|人|[师師]|室|工程[师師])?(/[^:：]{1,10})?\\s*[:：]")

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
                if (CREDIT.containsMatchIn(text)) continue
                stamps.forEach { lines.add(Line(it, text)) }
            }
            return if (lines.none { it.text.isNotEmpty() }) null else Lyrics(lines.sortedBy { it.atMs })
        }
    }
}
