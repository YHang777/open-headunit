package com.andrerinas.openheadunit.lyrics

import android.content.Context
import com.andrerinas.openheadunit.aap.PhoneLink
import com.andrerinas.openheadunit.ssl.ConscryptInitializer
import com.andrerinas.openheadunit.utils.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Looks songs up on LRCLIB, NetEase and Kugou; see [LyricsSearch]. They are sent the title and artist and nothing about the user. */
object LyricsRepository {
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
            val job = coroutineContext[Job]
            lookUp(context, track, simplified) { job?.ensureActive() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // Skipped: nothing is known about it.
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
                // A source that is down for good must not hold up the other songs: one more try is enough.
                keep(context, track, try { lookUp(context, track, simplified) } catch (_: LyricsSearch.Unsure) { null })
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

    private fun lookUp(context: Context, track: NowPlaying.Track, simplified: SimplifiedChinese, stillWanted: () -> Unit = {}): String? =
        LyricsSearch(simplified::convert, { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }) { url -> stillWanted(); page(context, url) }.find(track)

    /** Through the phone's internet when it is linked, else through this unit's own. */
    private fun page(context: Context, url: String): String? {
        if (PhoneLink.connected.value) try {
            return PhoneLink.fetch(url)
        } catch (e: java.io.IOException) {
            AppLog.d("Lyrics: through the phone: ${e.message}")
        }
        return get(context, url)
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
