package com.andrerinas.openheadunit.lyrics

import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

/**
 * NetEase Cloud Music, asked when LRCLIB has nothing: it knows far more Chinese songs. Its search also
 * returns other songs by the same singer and covers, so title, singer and length are all checked here.
 */
object NetEase {
    class Song(val id: Long, val durationSeconds: Double)

    const val MOST_SONGS = 3
    private const val SINGER_SECONDS = 8.0
    private const val OTHER_SINGER_SECONDS = 2.0
    private val NOTES = Regex("[(\\[（【《「『].*?[)\\]）】》」』]")
    private val STAMPED = Regex("\\[\\d{1,3}:\\d{1,2}[^]]*]\\s*\\S")

    fun searchUrl(title: String, artist: String) = "https://music.163.com/api/search/get?type=1&limit=20&s=" +
        URLEncoder.encode("$title $artist".trim(), "UTF-8")

    fun lyricsUrl(song: Song) = "https://music.163.com/api/song/lyric?lv=1&id=${song.id}"

    /** The recordings that are this song, best first. */
    fun matches(answer: JSONObject, title: String, artist: String, seconds: Int): List<Song> {
        val songs = answer.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val wanted = plain(title)
        val found = ArrayList<Triple<Song, Boolean, Double>>()
        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            if (wanted.isEmpty() || plain(item.optString("name")) != wanted) continue
            val singers = item.optJSONArray("artists")
            val same = singers != null && (0 until singers.length()).any { sameName(singers.optJSONObject(it)?.optString("name").orEmpty(), artist) }
            val length = item.optLong("duration") / 1000.0
            val off = if (seconds > 0) abs(length - seconds) else 0.0
            // A cover has its own line times, unless it is exactly as long.
            if (if (same) off > SINGER_SECONDS else seconds <= 0 || off > OTHER_SINGER_SECONDS) continue
            found.add(Triple(Song(item.optLong("id"), length), same, off))
        }
        return found.sortedWith(compareBy({ it.third > OTHER_SINGER_SECONDS }, { !it.second }, { it.third })).map { it.first }
    }

    /** Null when the song has no timed words. */
    fun words(answer: JSONObject): String? =
        answer.optJSONObject("lrc")?.optString("lyric")?.takeIf { STAMPED.containsMatchIn(it) && "纯音乐，请欣赏" !in it }

    private fun sameName(one: String, other: String): Boolean {
        val a = letters(one)
        val b = letters(other)
        return a == b && a.isNotEmpty() || minOf(a.length, b.length) >= 2 && (a in b || b in a)
    }

    private fun plain(title: String) = letters(title.replace(NOTES, "")).ifEmpty { letters(title) }
    private fun letters(text: String) = text.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }
}
