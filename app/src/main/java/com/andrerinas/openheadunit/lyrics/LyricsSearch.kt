package com.andrerinas.openheadunit.lyrics

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Finds the words of what is playing. LRCLIB comes first, then NetEase and Kugou, which know far more
 * Chinese songs. Those two are also searched with an upload's whole title; whatever they return only counts
 * if its song name and singer both stand in what is playing, so the title's style does not matter.
 *
 * [get] returns a page, or null when the site refuses that one question. [decode] reads Base64.
 */
class LyricsSearch(
    private val simplify: (String) -> String,
    private val decode: (String) -> ByteArray,
    private val get: (String) -> String?
) {
    private class Found(val rank: Int, val name: String, val singer: String, val off: Double, val words: () -> String?)
    private class Song(val name: String, val singers: List<String>, val seconds: Double, val words: () -> String?)

    /** Some sources had nothing and another could not be asked, so the song may well have lyrics. */
    class Unsure(cause: Exception) : IOException(cause.message, cause)

    /** Null when no source has it. Throws when none of them could be reached, and [Unsure] when only some could. */
    fun find(track: NowPlaying.Track): String? = Search(track).run()

    private inner class Search(private val track: NowPlaying.Track) {
        private val title = simple(track.title)
        private val artist = simple(track.artist)
        private val seconds = track.durationSeconds
        private val guesses = SongGuess.pairs(title, artist)
        private val exactNames = (guesses.map { it.title } + title).map(::plain).filter { it.isNotEmpty() }.toSet()
        private val spoken = "$title $artist"
        private val rough = ArrayList<Found>()
        /** Words of a recording some seconds longer or shorter, for when nobody has this very one. */
        private val near = ArrayList<String>()
        private var failure: Exception? = null
        private var answered = false

        fun run(): String? {
            lrclib()?.let { return it }
            val known = LinkedHashSet<SongGuess.Query>()
            netEase(known)?.let { return it }
            kugou(known)?.let { return it }
            near.firstOrNull()?.let { return it }
            // The right song and singer in another length, often a video with an intro: better than nothing.
            for (song in rough.sortedWith(compareBy({ -it.name.length }, { it.off })).take(MOST_WORDS)) {
                attempt { song.words() }?.let { return "[00:00.00]$UNSURE\n$it" }
            }
            failure?.let { throw if (answered) Unsure(it) else it }
            return null
        }

        private fun lrclib(): String? {
            var asked = 0
            for (query in SongGuess.queries(track.title, track.artist, simplify)) {
                // Without the artist, only a near-exact length counts.
                if (query.artist == null && seconds <= 0) continue
                if (asked++ >= MOST_LRCLIB) break
                val url = LRCLIB + "track_name=" + encode(query.title) + if (query.artist.isNullOrEmpty()) "" else "&artist_name=" + encode(query.artist)
                val page = attempt { get(url) ?: "[]" } ?: return null
                val words = attempt { closest(page, seconds, STRICT_SECONDS).orEmpty() } ?: return null
                if (words.isNotEmpty()) return words
                if (query.artist != null) closest(page, seconds, MATCH_SECONDS)?.let(near::add)
            }
            return null
        }

        private fun netEase(known: MutableSet<SongGuess.Query>): String? {
            val terms = (guesses.map { "${it.title} ${it.artist.orEmpty()}".trim() } + SongGuess.cleaned(spoken) + title).distinct().take(MOST_TERMS)
            for (term in terms) {
                val page = attempt { get(NETEASE + "search/get?type=1&limit=30&s=" + encode(term)) ?: "{}" } ?: return null
                val list = attempt { JSONObject(page).optJSONObject("result")?.optJSONArray("songs") ?: JSONArray() } ?: return null
                val songs = objects(list).map { item ->
                    Song(item.optString("name"), objects(item.optJSONArray("artists")).map { it.optString("name") }, item.optLong("duration") / 1000.0) {
                        get(NETEASE + "song/lyric?lv=1&id=" + item.optLong("id"))?.let { JSONObject(it).optJSONObject("lrc")?.optString("lyric") }
                    }
                }
                choose(songs, known)?.let { return it }
            }
            return null
        }

        private fun kugou(known: Set<SongGuess.Query>): String? {
            for (query in (known + guesses).distinct().take(MOST_TERMS)) {
                val term = if (query.artist.isNullOrEmpty()) query.title else "${query.artist} - ${query.title}"
                val page = attempt { get(KUGOU_SEARCH + "&duration=${seconds * 1000L}&keyword=" + encode(term)) ?: "{}" } ?: return null
                val list = attempt { JSONObject(page).optJSONArray("candidates") ?: JSONArray() } ?: return null
                val songs = objects(list).map { item ->
                    Song(item.optString("song"), item.optString("singer").split('、', ',', '&', '/'), item.optLong("duration") / 1000.0) {
                        get(KUGOU_WORDS + "&id=" + encode(item.optString("id")) + "&accesskey=" + encode(item.optString("accesskey")))
                            ?.let { String(decode(JSONObject(it).optString("content")), Charsets.UTF_8) }
                    }
                }
                choose(songs, null)?.let { return it }
            }
            return null
        }

        /** The words of the best song that is surely this one. Others by the same names are kept in [rough]. */
        private fun choose(songs: List<Song>, known: MutableSet<SongGuess.Query>?): String? {
            val found = songs.mapNotNull(::judge)
            // What one source recognises but has no words for is a sure name to ask the next one for.
            known?.addAll(found.filter { it.singer.isNotEmpty() }.sortedByDescending { it.name.length }
                .map { SongGuess.Query(it.name, it.singer) }.distinct().take(2))
            val (sure, others) = found.partition { it.rank == 0 || it.rank == 2 }
            val (close, unsure) = others.partition { it.rank < ROUGH }
            if (sure.isEmpty() && near.isEmpty()) close.minByOrNull { it.off }?.let { song -> attempt { song.words()?.takeIf(::isTimed).orEmpty() }?.ifEmpty { null }?.let(near::add) }
            rough += unsure.sortedBy { it.off }.take(MOST_WORDS).map { Found(it.rank, it.name, it.singer, it.off) { it.words()?.takeIf(::isTimed) } }
            for (song in sure.sortedWith(compareBy({ it.rank }, { -it.name.length }, { it.off })).take(MOST_WORDS)) {
                attempt { song.words()?.takeIf(::isTimed).orEmpty() }?.ifEmpty { null }?.let { return it }
            }
            return null
        }

        private fun judge(song: Song): Found? {
            val name = SongGuess.plainTitle(simple(song.name))
            val exact = plain(name) in exactNames
            if (!exact && !stands(name, title)) return null
            val singer = song.singers.map(::simple).firstOrNull { singer -> SongGuess.scripts(singer).any { stands(it, spoken) } }
            val off = if (seconds > 0 && song.seconds > 0) abs(song.seconds - seconds) else 0.0
            val rank = when {
                singer != null && off <= STRICT_SECONDS + 1 -> 0
                singer != null && off <= MATCH_SECONDS -> 1
                // Under another spelling, or a cover: its line times only fit when it is exactly as long.
                exact && singer == null && seconds > 0 && song.seconds > 0 && off <= STRICT_SECONDS -> 2
                singer != null && off <= ROUGH_SECONDS -> ROUGH
                else -> return null
            }
            return Found(rank, name, singer?.let { SongGuess.scripts(it).first() }.orEmpty(), off, song.words)
        }

        /** Null after a failure. The caller then leaves that source alone, as it would only cost more waiting. */
        private fun <T : Any> attempt(ask: () -> T?): T? = try {
            ask().also { answered = true }
        } catch (e: IOException) {
            failure = e; null
        } catch (e: JSONException) {
            failure = e; null
        } catch (e: IllegalArgumentException) {
            failure = e; null
        }
    }

    // Japanese keeps its own characters. One at a time, 座標 would become 座标, which is written 坐标.
    private fun simple(text: String) = if (SongGuess.isJapaneseOrKorean(text)) text else simplify(text).replace("座标", "坐标")

    companion object {
        const val MATCH_SECONDS = 8.0
        const val STRICT_SECONDS = 2.0
        const val UNSURE = "\u266A Timing may be off"
        private const val ROUGH_SECONDS = 30.0
        private const val ROUGH = 3
        private const val MOST_LRCLIB = 5
        private const val MOST_TERMS = 4
        private const val MOST_WORDS = 3
        private const val LRCLIB = "https://lrclib.net/api/search?"
        private const val NETEASE = "https://music.163.com/api/"
        private const val KUGOU_SEARCH = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&hash="
        private const val KUGOU_WORDS = "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8"
        private val TIMED = Regex("\\[\\d{1,3}:\\d{1,2}[^\\]]*\\]\\s*[^\\s\\[]")

        /** Timed words, and not the note that a piece has none. */
        fun isTimed(words: String) = TIMED.findAll(words).take(4).count() == 4 && "纯音乐，请欣赏" !in words && "没有填词的纯音乐" !in words

        /**
         * The recording closest in length: another length is another recording, with other line times. Of several as
         * close, the one whose times agree best with the others, as now and then one is seconds off.
         */
        fun closest(page: String, seconds: Int, within: Double): String? {
            val timed = objects(JSONArray(page)).filter { !it.isNull("syncedLyrics") && isTimed(it.getString("syncedLyrics")) }
            if (seconds <= 0) return timed.firstOrNull()?.getString("syncedLyrics")
            fun off(it: JSONObject) = abs(it.optDouble("duration", 0.0) - seconds)
            val fitting = timed.filter { off(it) <= within }.sortedBy(::off)
            val best = off(fitting.firstOrNull() ?: return null)
            return agreed(fitting.filter { off(it) <= best + SAME_SECONDS }.take(MOST_COMPARED).map { it.getString("syncedLyrics") })
        }

        private const val SAME_SECONDS = 1.5
        private const val MOST_COMPARED = 12
        /** Further apart than this is all the same: wrong. */
        private const val APART_MS = 3_000.0
        private val LINE = Regex("(?m)^\\s*\\[(\\d{1,3}):(\\d{1,2}(?:\\.\\d{1,3})?)]\\s*(\\S.*)$")

        private fun times(words: String) = HashMap<String, Double>().apply {
            for (line in LINE.findAll(words)) {
                val (minutes, seconds, text) = line.destructured
                val key = letters(text)
                if (key.isNotEmpty() && key !in this) put(key, minutes.toInt() * 60_000 + seconds.toDouble() * 1000)
            }
        }

        private fun agreed(all: List<String>): String {
            if (all.size < 3) return all.first()
            val times = all.map(::times)
            fun apart(a: Map<String, Double>, b: Map<String, Double>): Double {
                val off = a.mapNotNull { (line, at) -> b[line]?.let { abs(it - at) } }.sorted()
                return if (off.size < 4) APART_MS else off[off.size / 2].coerceAtMost(APART_MS)
            }
            return all[times.indices.minByOrNull { i -> times.sumOf { apart(times[i], it) } } ?: 0]
        }

        /** Whether [name] stands in [text]: Chinese anywhere, other scripts as whole words only. */
        fun stands(name: String, text: String): Boolean {
            val wanted = letters(name)
            if (wanted.length < 2) return false
            if (wanted.any { it.code >= 0x2E80 }) return wanted in letters(text)
            return " ${words(name)} " in " ${words(text)} "
        }

        private fun words(text: String) = text.lowercase(java.util.Locale.ROOT).replace("'", "").replace("’", "")
            .map { if (it.isLetterOrDigit() && it.code < 0x2E80) it else ' ' }.joinToString("").trim().replace(Regex("\\s+"), " ")
        private fun letters(text: String) = text.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }
        private fun plain(title: String) = letters(SongGuess.plainTitle(title))
        private fun objects(list: JSONArray?) = (0 until (list?.length() ?: 0)).mapNotNull { list!!.optJSONObject(it) }
        private fun encode(text: String) = URLEncoder.encode(text.take(200), "UTF-8")
    }
}
