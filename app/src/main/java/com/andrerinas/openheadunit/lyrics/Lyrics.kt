package com.andrerinas.openheadunit.lyrics

/** Time-stamped lyric lines, in order. */
class Lyrics(val lines: List<Line>) {
    data class Line(val atMs: Long, val text: String)

    /** The line being sung, or -1 before the first one. */
    fun indexAt(positionMs: Long): Int = lines.indexOfLast { it.atMs <= positionMs }

    companion object {
        private val STAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

        /** Two even rows for a line that needs two, so no lone word is left over. Other lines wrap by themselves. */
        fun balanced(line: String, room: Float, width: (String) -> Float): String {
            if (width(line) <= room) return line
            val halves = splitAtMiddleSpace(line)
            if ('\n' in halves && halves.split('\n').all { width(it) <= room }) return halves
            if (' ' in line || line.length < 4 || line.any { it.code < 0x2E80 }) return line
            val at = (line.length + 1) / 2
            return if (width(line.substring(0, at)) <= room) line.substring(0, at) + "\n" + line.substring(at) else line
        }

        // "作曲 : 林俊杰" and the like, which some entries time as if they were sung.
        private val CREDIT = Regex("(?i)^(作?[词詞曲]|[编編]曲|[制製]作|[监監][制製]|原唱|翻唱|演唱|歌手|和[声聲]|混音|[录錄]音|母[带帶]|吉他|[贝貝]斯|鼓|弦[乐樂]|出品|[发發]行|[统統][筹籌]|企[划劃]|OP|SP|Lyrics|Composed|Written|Produced|Arranged)" +
            "( by|人|[师師]|室|工程[师師])?(/[^:：]{1,10})?\\s*[:：]")

        /** Breaks a long line at the space nearest its middle, so no lone word wraps. */
        fun splitAtMiddleSpace(line: String): String {
            val at = line.indices.filter { line[it] == ' ' }.minByOrNull { kotlin.math.abs(it - line.length / 2) } ?: return line
            return line.substring(0, at) + "\n" + line.substring(at + 1)
        }

        // Before the first sung line any "role: name" is a credit; "男：" and the like say who sings.
        private val ROLE = Regex("^(?![男女合]\\s*[:：])[^:：]{1,20}[:：].+")

        /** Entries often open with "Song - Singer" or the song's name, then the credits. */
        private fun withoutHeader(lines: List<Line>): List<Line> {
            fun credit(line: Line) = CREDIT.containsMatchIn(line.text) || ROLE.containsMatchIn(line.text)
            val words = lines.filter { it.text.isNotEmpty() }
            val first = words.firstOrNull() ?: return lines
            var header = 0
            if (first.atMs < HEADER_MS && (" - " in first.text || words.size > 1 && !credit(first) && credit(words[1]))) header = 1
            // Credits follow each other closely. After a pause, a line with a colon is sung.
            while (header < words.size && credit(words[header]) &&
                (header == 0 || words[header].atMs - words[header - 1].atMs <= CREDIT_GAP_MS)) header++
            return if (header == 0 || header == words.size) lines else lines.subList(lines.indexOf(words[header]), lines.size)
        }

        private const val HEADER_MS = 10_000L
        private const val CREDIT_GAP_MS = 4_000L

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
            val sung = withoutHeader(lines.sortedBy { it.atMs }).filterNot { CREDIT.containsMatchIn(it.text) }
            return if (sung.none { it.text.isNotEmpty() }) null else Lyrics(sung)
        }
    }
}
