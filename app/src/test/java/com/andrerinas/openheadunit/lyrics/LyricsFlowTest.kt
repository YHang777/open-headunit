package com.andrerinas.openheadunit.lyrics

import android.app.Activity
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.aap.PhoneLink
import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback.MediaPlaybackStatus.State
import com.andrerinas.openheadunit.utils.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Plays the phone's part: what the lyrics show as songs are paused, skipped, restarted and sought in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h750dp-land", application = android.app.Application::class)
class LyricsFlowTest {
    private val context = RuntimeEnvironment.getApplication()
    private val settings = Settings(context).apply { lyricsView = true; musicBufferMs = 0 }
    private val now = NowPlaying()
    private val view = LyricsView(context, settings)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var lookupMs = 100L

    @Before fun start() {
        // Frames take their time, as on a real screen, instead of running through at once.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(view)
        pass(10)
        // Each song has a line every four seconds: "A1" at 4 s, "A2" at 8 s. "none" has no lyrics.
        view.find = { track ->
            delay(if (track.title == "slow") 30_000 else lookupMs)
            if (track.title == "none") null else Lyrics((1..60).map { Lyrics.Line(it * 4000L, "${track.title}$it") })
        }
        scope.launch { view.run(now) }
        pass(10)
    }

    @After fun stop() { scope.cancel(); link(false) }

    @Suppress("UNCHECKED_CAST") private fun link(up: Boolean) {
        (PhoneLink::class.java.getDeclaredField("_connected").apply { isAccessible = true }.get(PhoneLink) as MutableStateFlow<Boolean>).value = up
    }

    private fun pass(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun song(title: String) = now.metadata(MediaPlayback.MediaMetaData.newBuilder().setSong(title).setArtist("x").setDurationSeconds(240).build(), SystemClock.elapsedRealtime())
    private fun report(state: State, seconds: Int) =
        now.playback(MediaPlayback.MediaPlaybackStatus.newBuilder().setState(state).setPlaybackSeconds(seconds).build(), SystemClock.elapsedRealtime())

    /** Lets the song run as the phone reports it, once a second. */
    private fun play(from: Int, to: Int) { for (second in from until to) { report(State.PLAYING, second); pass(1000) } }

    private fun visible(root: View = view): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { visible(root.getChildAt(it)) }
        else -> emptyList()
    }
    private fun scene() = all().filterIsInstance<SceneView>().single().takeIf { it.isShown }?.line
    private val messages = listOf(R.string.lyrics_none, R.string.lyrics_offline, R.string.lyrics_searching, R.string.lyrics_waiting).map(context::getString)
    private fun line() = scene()?.takeIf { it !in messages } ?: visible().filterIsInstance<KaraokeText>().singleOrNull()?.text?.toString()
    private fun fill() = visible().filterIsInstance<KaraokeText>().single().sung!!
    private fun says(text: Int) = scene() == context.getString(text) || visible().any { it.text.toString() == context.getString(text) }
    private fun all(root: View = view): List<View> = listOf(root) + if (root is ViewGroup) (0 until root.childCount).flatMap { all(root.getChildAt(it)) } else emptyList()
    private fun press(name: Int) { all().first { it.contentDescription == context.getString(name) }.performClick(); pass(10) }

    private fun onBoth(check: () -> Unit) { check(); press(R.string.lyrics_full); check() }

    @Test fun `lines follow the song`() = onBoth {
        song("A"); play(0, 5)
        assertEquals("A1", line())
        play(5, 9)
        assertEquals("A2", line())
        song("Z"); pass(700)
    }

    @Test fun `the arrows move the lines, and are clear of the music buttons`() {
        press(R.string.lyrics_full)
        song("A"); play(0, 6); report(State.PLAYING, 6); pass(500)
        assertEquals("A1", line())
        repeat(4) { press(R.string.lyrics_earlier) }
        pass(300)
        assertEquals(1000, settings.lyricsTimingMs)
        assertEquals("A2", line())
        repeat(4) { press(R.string.lyrics_later) }
        pass(300)
        assertEquals("A1", line())
        val names = listOf(R.string.lyrics_animation, R.string.lyrics_later, R.string.lyrics_earlier, R.string.lyrics_previous,
            R.string.lyrics_play_pause, R.string.lyrics_next, R.string.lyrics_full, R.string.lyrics_view).map(context::getString)
        val places = all().filter { it.contentDescription in names }.map { button ->
            android.graphics.Rect(0, 0, button.width, button.height).also { view.offsetDescendantRectToMyCoords(button, it) }
        }
        assertEquals(names.size, places.size)
        for (i in places.indices) for (j in 0 until i) assertFalse("${names[i]} ${places[i]} ${places[j]}", android.graphics.Rect.intersects(places[i], places[j]))
        press(R.string.lyrics_full)
        assertTrue(all().filter { it.contentDescription == context.getString(R.string.lyrics_later) }.none { it.visibility == View.VISIBLE })
    }

    @Test fun `a small correction does not take a line back`() {
        var waiting = 200L
        view.musicWaitingMs = { waiting }
        song("A"); play(0, 8); pass(500)
        assertEquals("A2", line())
        waiting = 700
        pass(100)
        assertEquals("A2", line())
    }

    @Test fun `a pause holds the line and its fill, and play goes on from there`() {
        settings.lyricsAnimation = LyricsAnimation.KARAOKE.ordinal
        view.find = { Lyrics((1..60).map { n -> Lyrics.Line(n * 4000L, "我们的爱过了就不再回来$n") }) }
        press(R.string.lyrics_full)
        song("A"); play(0, 6)
        report(State.PAUSED, 6); pass(300)
        val held = fill()
        assertTrue("$held", held > 0.2f && held < 0.9f)
        pass(60_000)
        assertEquals("我们的爱过了就不再回来1", line())
        assertEquals(held, fill(), 0.02f)
        play(6, 7)
        assertTrue(fill() > held + 0.1f)
        play(7, 9)
        assertEquals("我们的爱过了就不再回来2", line())
    }

    @Test fun `the fill starts where the song is`() {
        settings.lyricsAnimation = LyricsAnimation.KARAOKE.ordinal
        view.find = { Lyrics(listOf(Lyrics.Line(0, "我们的爱过了就不再回来我们的爱过了就不再回来"), Lyrics.Line(10_000, "end"))) }
        song("A"); play(0, 6)
        val card = fill()
        press(R.string.lyrics_full)
        assertEquals(card, fill(), 0.05f)
        play(1, 2) // Sought back within the line.
        assertTrue("${fill()}", fill() < 0.35f)
    }

    @Test fun `a skip drops the old words at once and starts the new song from its beginning`() = onBoth {
        song("A"); play(0, 21)
        assertEquals("A5", line())
        song("B"); pass(20)
        assertFalse(line().orEmpty().startsWith("A"))
        report(State.PLAYING, 21); pass(900) // The phone's last word about the song before.
        assertEquals("\u266A", line())
        play(1, 6)
        assertEquals("B1", line())
    }

    @Test fun `previous restarts the same song or returns to the one before`() = onBoth {
        song("A"); play(0, 21)
        play(0, 1)
        assertEquals("\u266A", line())
        play(1, 5)
        assertEquals("A1", line())
        song("B"); play(0, 9)
        assertEquals("B2", line())
        song("A"); play(0, 5)
        assertEquals("A1", line())
        song("Z"); pass(700)
    }

    @Test fun `quick skips end at the last song, whatever the lookups before it do`() = onBoth {
        song("A"); play(0, 5)
        song("slow"); pass(600)
        song("C"); pass(100)
        song("D"); play(0, 9)
        assertEquals("D2", line())
        pass(40_000)
        assertTrue(line()!!.startsWith("D"))
    }

    @Test fun `a song without words says so and the next one shows again`() = onBoth {
        song("A"); play(0, 5)
        song("none"); play(0, 2)
        assertNull(line())
        assertTrue(says(R.string.lyrics_none))
        song("B"); play(0, 5)
        assertEquals("B1", line())
        assertFalse(says(R.string.lyrics_none))
    }

    @Test fun `skipping while paused waits at the start of the new song`() = onBoth {
        song("A"); play(0, 21)
        report(State.PAUSED, 21)
        song("B"); report(State.PAUSED, 0); pass(20_000)
        assertEquals("\u266A", line())
        play(0, 5)
        assertEquals("B1", line())
    }

    @Test fun `a seek goes to the line there`() = onBoth {
        song("A"); play(0, 5)
        play(100, 101)
        assertEquals("A25", line())
        play(8, 9)
        assertEquals("A2", line())
        song("Z"); pass(700)
    }

    @Test fun `without internet it says so, and the words come in at the right line once it is back`() = onBoth {
        var online = false
        val find = view.find
        view.find = { if (online) find(it) else throw IOException("offline") }
        song("A"); play(0, 5)
        assertTrue(says(R.string.lyrics_offline))
        online = true
        play(5, 25)
        assertEquals("A6", line())
        view.find = find
        song("Z"); pass(700)
    }

    @Test fun `internet lost while a song plays leaves its words running`() = onBoth {
        val find = view.find
        song("A"); play(0, 5)
        view.find = { throw IOException("offline") }
        link(true); link(false)
        play(5, 41)
        assertEquals("A10", line())
        view.find = find
        song("Z"); pass(700)
    }

    @Test fun `the phone link coming back retries at once`() {
        var online = false
        val find = view.find
        view.find = { if (online) find(it) else throw IOException("link lost") }
        link(true)
        song("A"); play(0, 2)
        link(false); pass(200)
        online = true
        link(true); play(2, 5)
        assertEquals("A1", line())
    }

    @Test fun `a site that fails is asked again, and not for ever`() {
        var asked = 0
        val find = view.find
        view.find = { if (++asked < 2) throw LyricsSearch.Unsure(IOException("429")) else find(it) }
        song("A"); play(0, 25)
        assertEquals("A6", line())
        asked = 0
        view.find = { asked++; throw LyricsSearch.Unsure(IOException("429")) }
        song("B"); play(0, 200)
        assertEquals(3, asked)
        assertNull(line())
    }

    @Test fun `android auto dropping out and coming back goes on at the right line`() = onBoth {
        song("A"); play(0, 21)
        now.clear(); pass(8000)
        assertNull(line())
        report(State.PLAYING, 29); song("A"); pass(700) // The position can come before the name.
        assertEquals("A7", line())
        play(30, 33)
        assertEquals("A8", line())
        song("Z"); pass(700)
    }

    @Test fun `details told late or again do not disturb the words`() {
        fun told(artist: String, seconds: Int) = now.metadata(MediaPlayback.MediaMetaData.newBuilder().setSong("A").setArtist(artist).setDurationSeconds(seconds).build(), SystemClock.elapsedRealtime())
        told("x", 0); play(0, 9)
        assertEquals("A2", line())
        for ((artist, seconds) in listOf("x" to 240, "x" to 0, "" to 0, "x" to 241)) {
            told(artist, seconds); pass(10)
            assertEquals("A2", line())
        }
        view.find = { throw IOException("offline") }
        told("x", 260); pass(1500) // Another length needs another look, which fails here.
        assertTrue(line()!!.startsWith("A"))
    }

    @Test fun `leaving the screen and coming back picks the song up again`() {
        song("A"); play(0, 5)
        val again = CoroutineScope(Dispatchers.Main + SupervisorJob())
        scope.cancel(); play(5, 20)
        again.launch { view.run(now) }
        play(20, 22)
        assertEquals("A5", line())
        again.cancel()
    }

    @Test fun `an hour of random use always ends on the right line`() = onBoth {
        val random = java.util.Random(7)
        var title = "A"; var second = 0
        song(title)
        repeat(150) { step ->
            when (random.nextInt(6)) {
                0 -> { title = "S$step"; second = 0; song(title) }
                1 -> second = 0 // Previous: from the start.
                2 -> second = random.nextInt(200)
                3 -> { report(State.PAUSED, second); pass(random.nextInt(20_000).toLong()) }
                4 -> { now.clear(); pass(3000); song(title) }
                else -> {}
            }
            val end = second + 3 + random.nextInt(20)
            play(second, end); second = end
            // Half a second either way, as the phone tells whole seconds only.
            val right = listOf(second * 1000L - 700, second * 1000L + 700).map { (it / 4000).toInt() }.map { if (it == 0) "\u266A" else "$title${minOf(it, 60)}" }
            assertTrue("step $step: ${line()} is not $right", line() in right)
        }
        song("Z"); pass(700)
    }

    @Test fun `the scenes keep to the song on the whole screen and are a slide on the card`() {
        for (style in LyricsAnimation.values().filter { it.staged }) {
            settings.lyricsAnimation = style.ordinal
            song("A"); play(0, 5)
            assertEquals("A1", line())
            press(R.string.lyrics_full)
            val words = all().filterIsInstance<ScrollText>().single()
            assertEquals(!style.scene, words.isShown)
            assertEquals(style.scene, all().filterIsInstance<SceneView>().single().isShown)
            fun sung() = ScrollText::class.java.run { (getDeclaredField("lines").apply { isAccessible = true }.get(words) as List<*>)[getDeclaredField("at").apply { isAccessible = true }.getInt(words)] }
            assertEquals("A1", sung())
            if (style.scene) assertEquals("A1", scene())
            play(5, 9); assertEquals("A2", sung())
            song("B"); pass(20); assertFalse(sung().toString().startsWith("A"))
            play(0, 13); assertEquals("B3", sung())
            if (style.scene) assertEquals("B3", scene())
            song("none"); play(0, 2); assertEquals(context.getString(R.string.lyrics_none), sung())
            press(R.string.lyrics_full)
        }
        settings.lyricsAnimation = LyricsAnimation.OFF.ordinal
        press(R.string.lyrics_animation) // The card passes the scenes over.
        assertEquals(LyricsAnimation.POSTER.ordinal, settings.lyricsAnimation)
    }

    private fun soon(what: () -> Boolean): Boolean {
        repeat(200) { if (what()) return true; Thread.sleep(20); pass(20) }
        return false
    }

    @Test fun `a scene gets its background again after another style, and moves again after the whole screen was closed`() {
        fun choose(how: LyricsAnimation) { settings.lyricsAnimation = (how.ordinal + LyricsAnimation.values().size - 1) % LyricsAnimation.values().size; press(R.string.lyrics_animation); assertEquals(how.ordinal, settings.lyricsAnimation) }
        val scene = all().filterIsInstance<SceneView>().single()
        song("A"); play(0, 5)
        press(R.string.lyrics_full)
        for (how in listOf(LyricsAnimation.POSTER, LyricsAnimation.CRAWL, LyricsAnimation.POSTER, LyricsAnimation.OFF, LyricsAnimation.POSTER, LyricsAnimation.RAIN)) {
            choose(how)
            if (how.scene) assertTrue("$how", soon { scene.isShown && scene.ready })
        }
        press(R.string.lyrics_full); pass(3000)
        val stopped = scene.moves
        press(R.string.lyrics_full); pass(3000)
        assertTrue(scene.moves > stopped)
        song("none"); play(0, 3)
        choose(LyricsAnimation.GLASS)
        assertTrue("without words", soon { scene.ready })
        assertEquals(context.getString(R.string.lyrics_none), scene())
    }

    @Test fun `a scene opened before the screen has its size is put right`() {
        settings.lyricsAnimation = LyricsAnimation.RAIN.ordinal
        val late = LyricsView(context, settings)
        val within = android.widget.FrameLayout(context).apply { addView(late) }
        fun all(v: View): List<View> = listOf(v) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
        late.layoutParts()
        all(late).first { it.contentDescription == context.getString(R.string.lyrics_full) }.performClick()
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(within)
        pass(500)
        repeat(20) { pass(50) }
        val star = all(late).first { it.contentDescription == context.getString(R.string.lyrics_animation) }
        assertTrue("${late.height} ${star.top} lp=${(star.layoutParams as android.view.ViewGroup.MarginLayoutParams).topMargin} asked=${star.isLayoutRequested} ${late.isLayoutRequested} ${within.isLayoutRequested} ${within.rootView.isLayoutRequested}", late.height > 0 && star.top > late.height / 2 && star.bottom <= late.height)
    }

    @Test fun `the whole screen has its background ready before it is opened, and does not make it again`() {
        settings.lyricsAnimation = LyricsAnimation.POSTER.ordinal
        song("A")
        play(0, 9)
        val scene = all().filterIsInstance<SceneView>().single()
        assertTrue(soon { scene.ready })
        repeat(30) { Thread.sleep(50); pass(50) } // The one without a name, from before the song, comes first.
        assertTrue("made while only the card shows", scene.ready)
        val picture = ((scene.getChildAt(0) as android.widget.ImageView).drawable as android.graphics.drawable.BitmapDrawable).bitmap
        press(R.string.lyrics_full)
        assertTrue(scene.isShown && scene.ready)
        assertEquals("A2", line())
        pass(4_000)
        assertTrue(picture === ((scene.getChildAt(0) as android.widget.ImageView).drawable as android.graphics.drawable.BitmapDrawable).bitmap)
    }

    @Test fun `of several entries the one that agrees with the others is taken`() {
        fun entry(shift: Int, seconds: Int) = org.json.JSONObject().put("duration", seconds)
            .put("syncedLyrics", (1..8).joinToString("\n") { "[00:%02d.00]line number $it".format(it * 5 + shift) })
        val page = org.json.JSONArray(listOf(entry(-3, 200), entry(0, 201), entry(0, 200), entry(0, 199), entry(9, 207))).toString()
        assertTrue(LyricsSearch.closest(page, 200, 2.0)!!.startsWith("[00:05.00]"))
        assertNull(LyricsSearch.closest(page, 215, 2.0))
    }

    @Test fun `this very recording goes before a longer one of another site`() {
        val lines = (1..5).joinToString("\n") { "[00:0$it.00]word $it" }
        val search = LyricsSearch({ it }, { it.toByteArray() }) { url ->
            when {
                "lrclib" in url -> org.json.JSONArray(listOf(org.json.JSONObject().put("duration", 206).put("syncedLyrics", "$lines\n[00:09.00]longer"))).toString()
                "search/get" in url -> """{"result":{"songs":[{"id":1,"name":"Song","duration":${if ("none" in url) 150_000 else 200_000},"artists":[{"name":"Singer"}]}]}}"""
                "song/lyric" in url -> org.json.JSONObject().put("lrc", org.json.JSONObject().put("lyric", "$lines\n[00:09.00]exact")).toString()
                else -> "{}"
            }
        }
        assertTrue(search.find(NowPlaying.Track("Song", "Singer", 200))!!.endsWith("exact"))
        assertTrue("still better than nothing", search.find(NowPlaying.Track("Song none", "Singer", 200))!!.endsWith("longer"))
    }

    @Test fun `the map counts as hidden only while the lyrics are over all of it`() {
        settings.lyricsAnimation = LyricsAnimation.OFF.ordinal
        val told = mutableListOf<Boolean>()
        view.onCovering = { told += it }
        song("A"); play(0, 5)
        press(R.string.lyrics_full)
        assertFalse("still fading in", true in told)
        pass(1000); assertTrue(told.last())
        view.setHiddenByHost(true); assertFalse(told.last())
        view.setHiddenByHost(false); pass(1000); assertTrue(told.last())
        press(R.string.lyrics_full); assertFalse(told.last())
        pass(1000); assertFalse(told.last())
    }

    @Test fun `the music buffer holds the words back only while this unit plays the sound`() {
        settings.musicBufferMs = 2000
        settings.enableAudioSink = true; song("A"); play(0, 9)
        assertEquals("A1", line())
        settings.enableAudioSink = false; song("B"); play(0, 9)
        assertEquals("B2", line())
    }

    @Test fun `a song's picture comes with it and goes with it`() {
        fun told(title: String, art: String) = now.metadata(MediaPlayback.MediaMetaData.newBuilder().setSong(title).setArtist("x")
            .setAlbumArt(com.google.protobuf.ByteString.copyFromUtf8(art)).build(), SystemClock.elapsedRealtime())
        told("A", ""); assertNull(now.art.value)
        told("A", "a"); assertEquals("a", now.art.value!!.toStringUtf8())
        told("A", ""); assertEquals("a", now.art.value!!.toStringUtf8())
        told("B", ""); assertNull(now.art.value)
        told("C", "c"); now.clear(); assertNull(now.art.value)
    }
}
