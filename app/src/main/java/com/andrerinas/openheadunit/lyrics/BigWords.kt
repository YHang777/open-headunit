package com.andrerinas.openheadunit.lyrics

import java.text.BreakIterator
import java.util.Locale

/** Picks the word of a line that is set huge, and what stands [before], [beside] and [after] it. */
class BigWords(val before: String, val key: String, val beside: List<String>, val after: String, val asian: Boolean) {
    companion object {
        private const val BESIDE = 20
        // Words that say little by themselves.
        private val SMALL = ("a an the and or but so of to in on at by for from with into as is am are was were be been it its i im i'm ive i've ill i'll id i'd you you're youre your we we're our us he she his her they them their " +
            "this that these those there then than when what who how if not no do don't dont does did can can't cant could will won't would just all my me mine have has had get got oh ooh yeah la na hey").split(' ').toSet()
        private const val SMALL_ASIAN = "的了着在是我你他她它们这那和与就都也不没有一个吗呢吧啊把被让会要到说很又再还"

        fun split(line: String): BigWords {
            val asian = line.count { it.code >= 0x2E80 } * 2 > line.count { !it.isWhitespace() }
            val parts = if (asian) asianWords(line) else line.trim().split(Regex("\\s+"))
            val lengths = parts.map { it.length + if (asian) 0 else 1 }
            val total = lengths.sum()
            fun worth(i: Int): Double {
                val word = parts[i]
                val letters = word.count(Char::isLetterOrDigit)
                var sum = if (asian) minOf(letters, 3) * 1.5 - word.count { it in SMALL_ASIAN } * 1.6 - (letters - 3).coerceAtLeast(0)
                    else minOf(letters, 7).toDouble() - (letters - 9).coerceAtLeast(0) - if (word.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() } in SMALL) 6 else 0
                // Best a little before the middle, so that there is something to set around it.
                val middle = (lengths.take(i).sum() + lengths[i] / 2.0) / total
                sum -= kotlin.math.abs(middle - 0.42) * if (asian) 2.5 else 5.0
                return sum
            }
            val at = parts.indices.maxByOrNull(::worth) ?: 0
            fun join(some: List<String>) = some.joinToString(if (asian) "" else " ").trim()
            val rest = parts.drop(at + 1)
            var count = 0
            var used = 0
            val room = if (asian) 6 else BESIDE
            while (count < rest.size && (count == 0 || used + rest[count].length <= room)) { used += rest[count].length + if (asian) 0 else 1; count++ }
            val side = rest.take(count)
            // Two rows as even as they can be.
            val cut = if (side.size < 2) side.size else (1 until side.size).minByOrNull { kotlin.math.abs(join(side.take(it)).length - join(side.drop(it)).length) } ?: 1
            val beside = listOf(join(side.take(cut)), join(side.drop(cut))).filter(String::isNotEmpty)
            fun loud(text: String) = if (asian) text else text.uppercase()
            return BigWords(join(parts.take(at)), loud(trimmed(parts.getOrElse(at) { line })), beside.mapIndexed { i, it -> if (i == beside.size - 1) loud(it) else it }, join(rest.drop(count)), asian)
        }

        /** Without a comma or the like at its end, but whole when it is nothing else. */
        private fun trimmed(word: String) = word.trimEnd(',', '.', ';', ':', '，', '。', '、').ifEmpty { word }

        /** [text] in as few rows as [room] allows, each about as long as the others, so that no word is left alone. */
        fun rows(text: String, room: Float, width: (String) -> Float): String {
            if (width(text) <= room) return text
            val asian = text.any { it.code >= 0x2E80 }
            val parts = if (asian) asianWords(text) else text.trim().split(' ').map { "$it " }
            fun set(within: Float): List<String> {
                val out = ArrayList<String>()
                for (part in parts) if (out.isNotEmpty() && width((out.last() + part).trim()) <= within) out[out.size - 1] = out.last() + part else out += part
                return out.map(String::trim)
            }
            var best = set(room)
            if (best.any { width(it) > room }) return text
            var low = 0f
            var high = room
            repeat(7) { val half = (low + high) / 2; val some = set(half); if (some.size == best.size && some.all { width(it) <= half }) { best = some; high = half } else low = half }
            return best.joinToString("\n")
        }

        private fun asianWords(line: String): List<String> {
            val words = ArrayList<String>()
            val breaks = BreakIterator.getWordInstance(Locale.CHINESE).apply { setText(line) }
            var from = breaks.first()
            var to = breaks.next()
            while (to != BreakIterator.DONE) { words += line.substring(from, to); from = to; to = breaks.next() }
            // Where the unit knows no Chinese words, two characters are the best guess. Marks and spaces stay with the word before.
            val out = ArrayList<String>()
            for (word in words.flatMap { if (it.length > 4 && it.all { c -> c.code >= 0x2E80 }) it.chunked(2) else listOf(it) })
                if (out.isNotEmpty() && word.none(Char::isLetterOrDigit)) out[out.size - 1] += word else out += word
            return out.ifEmpty { listOf(line) }
        }
    }
}
