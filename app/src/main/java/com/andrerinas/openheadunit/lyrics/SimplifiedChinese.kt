package com.andrerinas.openheadunit.lyrics

import android.content.Context

/** Turns Traditional Chinese lyrics into Simplified, one character at a time. */
class SimplifiedChinese(table: String) {
    private val map = HashMap<Char, Char>()

    init {
        val pairs = table.lineSequence().filterNot { it.startsWith("#") }.joinToString("")
        for (i in 0 until pairs.length - 1 step 2) map[pairs[i]] = pairs[i + 1]
    }

    fun convert(lyrics: Lyrics): Lyrics {
        // Kana means Japanese, whose kanji must stay as written.
        if (lyrics.lines.any { line -> line.text.any { it in '\u3041'..'\u30FA' } }) return lyrics
        return Lyrics(lyrics.lines.map { it.copy(text = convert(it.text)) })
    }

    fun convert(text: String): String = String(CharArray(text.length) { i ->
        val c = text[i]
        if (c == '著' && !isAuthorship(text, i)) '着' else map[c] ?: c
    })

    /** 著 is the particle 着 in nearly every lyric, except in words such as 著名 and 顯著. */
    private fun isAuthorship(text: String, i: Int): Boolean =
        text.getOrNull(i + 1).let { it == '名' || it == '作' } || text.getOrNull(i - 1).let { it == '顯' || it == '显' || it == '名' }

    companion object {
        @Volatile private var loaded: SimplifiedChinese? = null

        fun get(context: Context): SimplifiedChinese = loaded ?: SimplifiedChinese(
            context.assets.open("lyrics/simplified.txt").use { it.reader(Charsets.UTF_8).readText() }
        ).also { loaded = it }
    }
}
