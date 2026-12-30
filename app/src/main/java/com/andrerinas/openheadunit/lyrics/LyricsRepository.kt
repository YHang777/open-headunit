package com.andrerinas.openheadunit.lyrics

import android.content.Context
import com.andrerinas.openheadunit.aap.PhoneLink
import com.andrerinas.openheadunit.ssl.ConscryptInitializer
import com.andrerinas.openheadunit.utils.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs

/** Looks songs up on LRCLIB, then NetEase. They are sent the title and artist and nothing about the user. */
object LyricsRepository {
    data class Candidate(val durationSeconds: Double, val synced: String)

    private const val SEARCH = "https://lrclib.net/api/search?"
    private const val CACHE_SIZE = 30
    private val cache = object : LinkedHashMap<NowPlaying.Track, Lyrics?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<NowPlaying.Track, Lyrics?>) = size > CACHE_SIZE
    }

    @Volatile private var store: LyricsStore? = null
    private fun store(context: Context): LyricsStore = store
        ?: LyricsStore(java.io.File(context.applicationContext.filesDir, "lyrics")).also { store = it }

    private val filling = java.util.concurrent.atomic.AtomicBoolean()

    /**
     * Null when there are none. Throws when the lookup itself failed, usually for lack of internet;
     * the song is then kept for [fillMissed].
     */
    suspend fun find(context: Context, track: NowPlaying.Track): Lyrics? = withContext(Dispatchers.IO) {
        synchronized(cache) { if (cache.containsKey(track)) return@withContext cache[track] }
        val simplified = SimplifiedChinese.get(context)
        val saved = store(context).load(track)
        val words = saved ?: try {
            lookUp(context, track, simplified)
        } catch (e: Exception) {
            store(context).miss(track)
            throw e
        }
        if (saved == null) keep(context, track, words)
        val lyrics = words?.let { Lyrics.parse(it) }?.let(simplified::convert)
        synchronized(cache) { cache[track] = lyrics }
        AppLog.i("Lyrics: ${if (lyrics == null) "none found" else "${lyrics.lines.size} lines"}${if (saved != null) " (saved)" else ""}")
        lyrics
    }

    private fun keep(context: Context, track: NowPlaying.Track, words: String?) {
        if (words != null) store(context).save(track, words) else store(context).forgetMissed(track)
    }

    /** Looks up the songs that played without internet, slowly, and stops at the first failure. */
    suspend fun fillMissed(context: Context, most: Int = Int.MAX_VALUE) = withContext(Dispatchers.IO) {
        if (!filling.compareAndSet(false, true)) return@withContext
        var done = 0
        try {
            val simplified = SimplifiedChinese.get(context)
            for (track in store(context).missed().take(most)) {
                keep(context, track, lookUp(context, track, simplified))
                done++
                kotlinx.coroutines.delay(FILL_GAP_MS)
            }
        } catch (e: java.io.IOException) {
            AppLog.d("Lyrics: still no internet for the missed songs")
        } catch (e: org.json.JSONException) {
            AppLog.w("Lyrics: unexpected answer: ${e.message}")
        } finally {
            if (done > 0) AppLog.i("Lyrics: looked up $done missed songs")
            filling.set(false)
        }
    }

    private const val FILL_GAP_MS = 1000L

    private fun lookUp(context: Context, track: NowPlaying.Track, simplified: SimplifiedChinese): String? = eitherSource(
        { firstMatch(track, simplified::convert) { title, artist ->
            search(context, track.durationSeconds, "track_name" to title, "artist_name" to artist)
        } },
        { SongGuess.netEaseQueries(track.title, track.artist, simplified::convert).firstNotNullOfOrNull { (title, artist) ->
            searchNetEase(context, title, artist.orEmpty(), track.durationSeconds)
        } }
    )

    /** The second source also stands in for a first one that fails, such as LRCLIB when asked too often. */
    fun eitherSource(first: () -> String?, second: () -> String?): String? {
        var failure: Exception? = null
        try {
            first()?.let { return it }
        } catch (e: Exception) {
            failure = e
        }
        try {
            second()?.let { return it }
        } catch (e: Exception) {
            AppLog.w("Lyrics: second source: ${e.javaClass.simpleName}: ${e.message}")
        }
        failure?.let { throw it }
        return null
    }

    fun firstMatch(track: NowPlaying.Track, simplify: (String) -> String, search: (String, String) -> List<Candidate>): String? {
        for (query in SongGuess.queries(track.title, track.artist, simplify)) {
            // Without the artist, only a near-exact length counts.
            if (query.artist == null && track.durationSeconds <= 0) continue
            val within = if (query.artist == null) STRICT_SECONDS else MATCH_SECONDS
            pick(search(query.title, query.artist.orEmpty()), track.durationSeconds, within)?.let { return it.synced }
        }
        return null
    }

    const val MATCH_SECONDS = 8.0
    const val STRICT_SECONDS = 2.0

    /** A different length is a different recording, whose line times would be wrong. */
    fun pick(candidates: List<Candidate>, durationSeconds: Int, within: Double): Candidate? {
        if (durationSeconds <= 0) return candidates.firstOrNull()
        return candidates.minByOrNull { abs(it.durationSeconds - durationSeconds) }
            ?.takeIf { abs(it.durationSeconds - durationSeconds) <= within }
    }

    private fun search(context: Context, durationSeconds: Int, vararg query: Pair<String, String>): List<Candidate> {
        if (PhoneLink.connected.value) try {
            val asked = query.toMap()
            return listOfNotNull(PhoneLink.findLyrics(asked["track_name"].orEmpty(), asked["artist_name"].orEmpty(), durationSeconds)
                ?.let { Candidate(it.durationSeconds, it.synced) })
        } catch (e: java.io.IOException) {
            AppLog.d("Lyrics: through the phone: ${e.message}")
        }
        val url = SEARCH + query.filter { it.second.isNotEmpty() }
            .joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
        val found = JSONArray(get(context, url) ?: return emptyList())
        return (0 until found.length()).mapNotNull { i ->
            val item = found.getJSONObject(i)
            if (item.isNull("syncedLyrics")) null
            else Candidate(item.optDouble("duration", 0.0), item.getString("syncedLyrics"))
        }.filter { it.synced.isNotBlank() }
    }

    private fun searchNetEase(context: Context, title: String, artist: String, durationSeconds: Int): String? {
        if (PhoneLink.connected.value) try {
            // An older phone app answers from LRCLIB, so the length is checked here too.
            return PhoneLink.findLyrics(title, artist, durationSeconds, "netease")
                ?.takeIf { durationSeconds <= 0 || abs(it.durationSeconds - durationSeconds) <= MATCH_SECONDS }?.synced
        } catch (e: java.io.IOException) {
            AppLog.d("Lyrics: through the phone: ${e.message}")
        }
        val answer = JSONObject(get(context, NetEase.searchUrl(title, artist)) ?: return null)
        return NetEase.matches(answer, title, artist, durationSeconds).take(NetEase.MOST_SONGS)
            .firstNotNullOfOrNull { song -> get(context, NetEase.lyricsUrl(song))?.let { NetEase.words(JSONObject(it)) } }
    }

    /** Null when the site refuses this one question: no lyrics, and no reason to hold up other songs. */
    private fun get(context: Context, url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            // Set so the platform default, which names the device model, is not sent.
            setRequestProperty("User-Agent", "Android")
        }
        try {
            if (conn is HttpsURLConnection) {
                ConscryptInitializer.httpsSocketFactory(context)?.let { conn.sslSocketFactory = it }
            }
            if (conn.responseCode in 400..499 && conn.responseCode != 408 && conn.responseCode != 429) return null
            if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.use { it.reader(Charsets.UTF_8).readText() }
        } finally {
            conn.disconnect()
        }
    }
}
