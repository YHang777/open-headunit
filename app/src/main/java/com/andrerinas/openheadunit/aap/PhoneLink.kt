package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.lyrics.LyricsSearch
import com.andrerinas.openheadunit.lyrics.NowPlaying
import com.andrerinas.openheadunit.utils.AppLog
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Talks to the Headunit Link app on the phone, over the network Android Auto already uses. The phone
 * tells its battery level and finds lyrics with its own internet, so this unit needs none.
 * One JSON object per line. Without that app the port is closed and nothing else changes.
 */
object PhoneLink {
    const val PORT = 5291
    private const val CONNECT_MS = 4000
    // The phone repeats its battery level every minute, so longer silence is a dead link.
    private const val SILENCE_MS = 150_000
    private const val RETRY_MS = 20_000L
    private const val FIRST_RETRY_MS = 2000L
    private const val ANSWER_SECONDS = 25L
    private const val SEARCH_SECONDS = 60L

    data class Route(val phone: InetAddress, val local: InetAddress?)

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    @Volatile private var socket: Socket? = null
    private val ids = AtomicInteger()
    /** Sounds on the phone other than music: a spoken direction, a notification, a call. */
    @Volatile var otherSounds: List<String> = emptyList()
        private set
    private var saidAccess: Boolean? = null
    private val waiting = ConcurrentHashMap<Int, ArrayBlockingQueue<JSONObject>>()

    /** Keeps the link up until cancelled. */
    suspend fun run(route: () -> Route?) {
        var wait = FIRST_RETRY_MS
        while (true) {
            val route = route()
            // At first the phone may not know yet that it is in a car, so the early tries come quickly.
            if (route == null || session(route)) wait = FIRST_RETRY_MS
            delay(wait)
            if (route != null) wait = (wait * 3 / 2).coerceAtMost(RETRY_MS)
        }
    }

    /** True if the phone app answered. */
    private suspend fun session(route: Route): Boolean = coroutineScope {
        var answered = false
        val link = Socket()
        val clock = com.andrerinas.openheadunit.lyrics.PhoneClock()
        // Closing is what ends a blocked connect or read.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { try { link.close() } catch (_: IOException) { } }
        }
        withContext(Dispatchers.IO) {
            try {
                // The session's own address picks its interface when the unit has several.
                route.local?.takeUnless { it.isAnyLocalAddress }?.let {
                    try { link.bind(InetSocketAddress(it, 0)) } catch (_: IOException) { }
                }
                link.connect(InetSocketAddress(route.phone, PORT), CONNECT_MS)
                link.soTimeout = SILENCE_MS
                link.tcpNoDelay = true
                val lines = link.getInputStream().bufferedReader(Charsets.UTF_8)
                while (true) {
                    val line = lines.readLine() ?: break
                    ensureActive()
                    receive(JSONObject(line), link, clock)
                    answered = true
                }
            } catch (e: IOException) {
                AppLog.d("Phone link: ${e.message}")
            } catch (e: JSONException) {
                AppLog.w("Phone link: unexpected data")
            } finally {
                // Questions this link can no longer answer go another way at once.
                waiting.values.forEach { it.offer(JSONObject().put("error", "link lost")) }
                if (socket === link) {
                    AppLog.i("Phone link: closed")
                    socket = null
                    _connected.value = false
                    otherSounds = emptyList()
                    saidAccess = null
                    PhoneBattery.clear()
                }
            }
        }
        closer.cancel()
        answered
    }

    private fun receive(message: JSONObject, link: Socket, clock: com.andrerinas.openheadunit.lyrics.PhoneClock) {
        message.optJSONObject("music")?.let { music(it, clock) }
        if (message.has("battery")) {
            val level = message.getInt("battery")
            if (PhoneBattery.level.value != level) AppLog.i("Phone battery: $level%")
            PhoneBattery.report(level)
            if (socket !== link) {
                AppLog.i("Phone link: connected")
                socket = link
                _connected.value = true
            }
        }
        if (message.has("id")) waiting[message.getInt("id")]?.offer(message)
    }

    private fun music(music: JSONObject, clock: com.andrerinas.openheadunit.lyrics.PhoneClock) {
        val now = android.os.SystemClock.elapsedRealtime()
        music.optJSONArray("sounds")?.let { all ->
            val sounds = (0 until all.length()).map(all::optString)
            if (sounds != otherSounds) AppLog.i("Phone link: other sounds on the phone: ${sounds.ifEmpty { "none" }}")
            otherSounds = sounds
        }
        val access = music.optBoolean("access")
        if (access != saidAccess) AppLog.i("Phone link: exact song position: ${if (access) "yes" else "no, the phone app is not allowed to see it"}")
        saidAccess = access
        val at = clock.here(music.optLong("at"), now)
        if (!music.has("ms")) return
        NowPlaying.current.exact(music.optString("title"), music.optInt("seconds"), music.optLong("ms"), at, music.optBoolean("playing"), now,
            music.optLong("lag"), music.optLong("from"))
    }

    /** The phone app is from before 1.6 and cannot search. */
    class TooOld : IOException("the phone app is older than 1.6")

    /** Has the phone search for a song's words; null when there are none. [now] drops the search before it. Blocks. */
    fun search(track: NowPlaying.Track, now: Boolean): String? {
        val reply = ask(JSONObject().put("search", if (now) "now" else "later").put("title", track.title)
            .put("artist", track.artist).put("seconds", track.durationSeconds), SEARCH_SECONDS)
        if (reply.optBoolean("unsure")) throw LyricsSearch.Unsure(IOException("phone: ${reply.optString("error")}"))
        if (reply.has("error")) throw IOException("phone: ${reply.optString("error")}")
        if (!reply.has("found")) throw TooOld()
        return if (reply.getBoolean("found")) reply.getString("words") else null
    }

    /** A page of a lyrics site through the phone, or null if the site refuses it. Blocks; throws without an answer. */
    fun fetch(url: String): String? {
        val reply = ask(JSONObject().put("url", url), ANSWER_SECONDS)
        if (reply.has("error")) throw IOException("phone: ${reply.optString("error")}")
        if (!reply.has("status")) throw IOException("the phone app is older than 1.5")
        return if (reply.getInt("status") == 200) reply.optString("body") else null
    }

    private fun ask(request: JSONObject, seconds: Long): JSONObject {
        val link = socket ?: throw IOException("no phone link")
        val id = ids.incrementAndGet()
        val answer = ArrayBlockingQueue<JSONObject>(1)
        waiting[id] = answer
        try {
            if (socket !== link) throw IOException("phone link lost")
            synchronized(this) {
                link.getOutputStream().apply { write((request.put("id", id).toString() + "\n").toByteArray(Charsets.UTF_8)); flush() }
            }
            return answer.poll(seconds, TimeUnit.SECONDS) ?: throw IOException("the phone did not answer")
        } finally {
            waiting.remove(id)
        }
    }
}
