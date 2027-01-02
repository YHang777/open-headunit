package com.andrerinas.openheadunit.lyrics

import android.content.Context
import android.os.Process
import com.andrerinas.openheadunit.aap.PhoneLink
import com.andrerinas.openheadunit.ssl.ConscryptInitializer
import com.andrerinas.openheadunit.utils.AppLog
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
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

    /** Behind everything else: Android Auto's picture and sound come first on a slow unit. */
    val background: ExecutorCoroutineDispatcher = Executors.newFixedThreadPool(2) { work ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); work.run() }, "lyrics").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val filling = java.util.concurrent.atomic.AtomicBoolean()

    /**
     * Null when there are none. Throws when the lookup itself failed, usually for lack of internet;
     * the song is then kept for [fillMissed].
     */
    suspend fun find(context: Context, track: NowPlaying.Track): Lyrics? = runInterruptible(background) {
        synchronized(cache) { if (cache.containsKey(track)) return@runInterruptible cache[track] }
        val simplified = SimplifiedChinese.get(context)
        val saved = store(context).load(track)
        val words = saved ?: try {
            lookUp(context, track, simplified, now = true)
        } catch (e: InterruptedException) {
            throw e // Skipped: nothing is known about it.
        } catch (e: Exception) {
            store(context).miss(track)
            // Not kept as found, so that it is asked for again.
            store(context).old(track)?.let { Lyrics.parse(it) }?.let { return@runInterruptible simplified.convert(it) }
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
    suspend fun fillMissed(context: Context, most: Int = Int.MAX_VALUE) = withContext(background) {
        if (!filling.compareAndSet(false, true)) return@withContext
        var done = 0
        try {
            val simplified = SimplifiedChinese.get(context)
            for (track in store(context).missed().take(most)) {
                // A source that is down for good must not hold up the other songs: one more try is enough.
                keep(context, track, try { runInterruptible { lookUp(context, track, simplified, now = false) } } catch (_: LyricsSearch.Unsure) { null })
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

    private const val FILL_GAP_MS = 20_000L

    /** By the phone when it is linked: the pages searched are a hundred times the words. Else by this unit itself. */
    private fun lookUp(context: Context, track: NowPlaying.Track, simplified: SimplifiedChinese, now: Boolean): String? {
        var page: (String) -> String? = { get(context, it) }
        if (PhoneLink.connected.value) try {
            return PhoneLink.search(track, now)
        } catch (e: PhoneLink.TooOld) {
            page = { url -> try { PhoneLink.fetch(url) } catch (_: java.io.IOException) { get(context, url) } }
        } catch (e: LyricsSearch.Unsure) {
            throw e
        } catch (e: java.io.IOException) {
            AppLog.d("Lyrics: through the phone: ${e.message}")
        }
        return LyricsSearch(simplified::convert, { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }) { url ->
            if (Thread.interrupted()) throw InterruptedException()
            page(url)
        }.find(track)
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
