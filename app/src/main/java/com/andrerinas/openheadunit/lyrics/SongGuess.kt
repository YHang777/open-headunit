package com.andrerinas.openheadunit.lyrics

/**
 * What to ask for when a song plays from an upload: its "artist" is the channel, and the real names sit
 * in the title, as in "歌名 - 歌手（歌词版）", "歌手《歌名》" or "Artist - Song (Official Video)".
 */
object SongGuess {
    /** Null [artist] asks by title alone, where only a near-exact length is good enough. */
    data class Query(val title: String, val artist: String?)

    private const val MOST = 12
    private const val CUT = "\u0001"
    private val PAIRS = listOf("()", "[]", "（）", "【】", "「」", "『』", "《》", "«»", "〈〉")
    private val NOTES = PAIRS.map { Regex("\\s*" + Regex.escape(it.take(1)) + "[^" + Regex.escape(it) + "]*" + Regex.escape(it.drop(1)) + "\\s*") }
    private val QUOTED = Regex("[《【「『〈«]([^《》【】「」『』〈〉«»]+)[》】」』〉»]")
    private val TAIL = Regex("\\s*[|｜♪].*")
    private val DASH = Regex("\\s+[-–—]\\s+|\\s*[–—]\\s*|(?<=[\\u4e00-\\u9fff])\\s*-\\s*(?=[\\u4e00-\\u9fff])")
    private val NOISE = Regex("(?i)动态歌词|動態歌詞|歌词版?|歌詞版?|完整版|高音质|高音質|高清|官方|无损音乐|無損音樂|\\b(official|music video|lyrics?( video)?|audio|mv|hd|4k|flac)\\b")
    private val HAN = Regex("[\\u4e00-\\u9fff]+")
    private val LATIN = Regex("[A-Za-z]")
    private val KANA_OR_HANGUL = Regex("[\\u3040-\\u30ff\\uac00-\\ud7af]")
    private val SEVERAL = Regex("(?i)\\s*[,，、&/;]\\s*|\\s+(feat|ft)\\.?\\s+")

    /** The title without notes such as "(Official MV)", unless nothing else is left. */
    fun plainTitle(title: String): String = withoutNotes(title, " ").trim().ifEmpty { title }

    private fun withoutNotes(title: String, instead: String): String {
        var text = title
        while (true) {
            val next = NOTES.fold(text) { left, note -> left.replace(note, instead) }
            if (next == text) return text
            text = next
        }
    }

    /** In the order to try them. [simplify] turns Traditional Chinese into Simplified, as most entries use it. */
    fun queries(title: String, artist: String, simplify: (String) -> String): List<Query> {
        val asked = LinkedHashSet<Query>()
        asked += Query(title, artist)
        val texts = listOf(simplify(title) to simplify(artist), title to artist).distinct()
        for ((t, a) in texts) {
            asked += Query(plainTitle(t), a)
            asked += Query(plainTitle(t), plainTitle(a).split(SEVERAL).first())
        }
        asked += Query(plainTitle(texts[0].first), null)
        for ((t, _) in texts) {
            val (first, second) = names(t) ?: continue
            asked += Query(first, second)
            asked += Query(second, first)
            asked += Query(first, null)
        }
        return asked.filter { it.title.isNotBlank() }.take(MOST)
    }

    /** What the song and singer may be, the likelier first, without notes. For titles already in Simplified. */
    fun pairs(title: String, artist: String): List<Query> {
        val asked = LinkedHashSet<Query>()
        names(title)?.let { (first, second) -> asked += Query(first, second); asked += Query(second, first) }
        val own = Query(plainTitle(title), plainTitle(artist).split(SEVERAL).first())
        // A plain title is most likely right as it is; one with parts is an upload, whose artist is the channel.
        return (if (asked.isEmpty()) listOf(own) else asked.toList() + own).filter { it.title.isNotBlank() }
    }

    /** All the words of a title without its marks and remarks, to search for as they are. */
    fun cleaned(text: String): String = text.replace(NOISE, " ").replace(Regex("[^\\p{L}\\p{N}'’.]+"), " ").trim()

    /** A name in each script it is written in: "G.E.M.邓紫棋" is also just "邓紫棋". */
    fun scripts(name: String): List<String> {
        val han = HAN.findAll(name).joinToString("") { it.value }
        if (han.isEmpty() || isJapaneseOrKorean(name) || !LATIN.containsMatchIn(name)) return listOf(name)
        return listOf(han, name.replace(HAN, " ").replace(Regex("[()（）]"), " ").trim())
    }

    fun isJapaneseOrKorean(text: String) = KANA_OR_HANGUL.containsMatchIn(text)

    /** The two names in an upload's title, the likelier song name first. */
    private fun names(title: String): Pair<String, String>? {
        val text = title.replace(TAIL, "")
        val plain = plainTitle(text)
        // What follows a note is a remark too: "歌手（歌词版）电影主题曲".
        val parts = withoutNotes(text, " $CUT ").split(DASH)
            .map { part -> part.split(CUT).map(::core).firstOrNull { it.isNotEmpty() }.orEmpty() }.filter { it.isNotEmpty() }
        if (parts.size >= 2) return parts[0] to parts[1]
        for (quote in QUOTED.findAll(text)) {
            val before = core(plainTitle(text.substring(0, quote.range.first)).takeIf { quote.range.first > 0 } ?: continue)
            val song = core(quote.groupValues[1])
            if (before.isNotEmpty() && song.isNotEmpty() && !QUOTED.containsMatchIn(before)) return song to before
        }
        val words = plain.replace(NOISE, " ").trim().split(Regex("\\s+"))
        if (words.size >= 2 && words.take(2).all { HAN.matches(it) }) return words[0] to words[1]
        // "歌名 | 歌手". Last, as a bar more often starts a remark.
        val bars = title.split('|', '｜').map { core(plainTitle(it)) }.filter { it.isNotEmpty() }
        return if (bars.size >= 2) bars[0] to bars[1] else null
    }

    /** One name, without its translation: "单依纯 YiChun Shan" is asked for as "单依纯". */
    private fun core(name: String): String {
        val text = name.replace(NOISE, " ").trim(' ', '-', '–', '—').replace(Regex("\\s+"), " ")
        val han = HAN.findAll(text).joinToString(" ") { it.value }
        return if (han.isNotEmpty() && LATIN.containsMatchIn(text) && !KANA_OR_HANGUL.containsMatchIn(text)) han else text
    }
}
