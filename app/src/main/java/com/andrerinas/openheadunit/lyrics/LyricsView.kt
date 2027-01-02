package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.aap.PhoneLink
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import com.andrerinas.openheadunit.utils.Settings
import com.andrerinas.openheadunit.view.PhoneBatteryPlacement
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs
import com.google.protobuf.ByteString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Timed lyrics over the album picture of Android Auto's song card, on a shade that covers the picture and
 * fades out behind the song title. Anything else to say is a small label, so the picture stays free. Sized in
 * Android Auto's own dp to line up with the card. Touches pass through to Android Auto, except on the small
 * buttons: the note hides the words or, held, changes their size, the star changes how they move, and the
 * corners put them over the whole screen; see [FullLyrics].
 */
@SuppressLint("ViewConstructor")
class LyricsView(context: Context, private val settings: Settings) : FrameLayout(context) {
    private val strip = LinearLayout(context)
    private val shade = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0x99000000.toInt(), 0xB3000000.toInt(), 0xB3000000.toInt(), 0xA6000000.toInt(), 0x80000000.toInt(), 0x00000000))
    private val current = KaraokeText(context, Color.WHITE, 0x80FFFFFF.toInt()).apply { style(); typeface = Typeface.DEFAULT_BOLD }
    private val next = label(0x99FFFFFF.toInt()).apply { maxLines = 2; typeface = MEDIUM }
    private val later = label(0x59FFFFFF).apply { maxLines = 2; typeface = MEDIUM }
    private val status = label(0xD9FFFFFF.toInt())
    private val statusShape = GradientDrawable().apply { setColor(0x99000000.toInt()) }
    private val button = IconButton(context, IconButton.Icon.NOTE)
    private val motion = IconButton(context, IconButton.Icon.STAR)
    private val expand = IconButton(context, IconButton.Icon.EXPAND)
    private val laterButton = IconButton(context, IconButton.Icon.LATER)
    private val earlierButton = IconButton(context, IconButton.Icon.EARLIER)
    private val full = FullLyrics(context)
    private val moving = LineMotion(current, listOf(next, later), large = false)
    private var fullScreen = false
    var onFullScreen: (Boolean) -> Unit = {}
    /** Told true once the lyrics hide all of Android Auto, and false before they no longer do. */
    var onCovering: (Boolean) -> Unit = {}
    private val covering = Runnable { onCovering(fullScreen && visibility == View.VISIBLE) }
    private var scope: CoroutineScope? = null
    private var art: ByteString? = null
    private var coverMade: Any? = null
    private var song = "" to ""
    private var coverJob: Job? = null
    /** True while the background of the whole screen only waits for a quiet moment to be made. */
    private var coverWaits = false
    private var timingMs = settings.lyricsTimingMs
    /** Android Auto's picture, for the blur behind the lyrics on the whole screen. */
    var picture: () -> View? = { null }
    /** Sends a music key to the phone. */
    var onKey: (Int) -> Unit
        get() = full.onKey
        set(value) { full.onKey = value }
    private val hint = label(0xD9FFFFFF.toInt())
    private val hintShape = GradientDrawable().apply { setColor(0x99000000.toInt()) }
    private val hideHint = Runnable { hint.visibility = View.GONE }
    private var singMs = 0L
    private var sungMs = 0L
    /** How much music has arrived but not been played. */
    var musicWaitingMs: () -> Long = { 0L }
    private val musicDelay = MusicDelay()
    /** Looks a song up; only tests ask anything else. */
    internal var find: suspend (NowPlaying.Track) -> Lyrics? = { LyricsRepository.find(context, it) }
    private var open = true
    private var hiddenByHost = false
    private var rise = 0f
    private var shown: Triple<String, String, String>? = null
    private var bottom = 0

    init {
        strip.orientation = LinearLayout.VERTICAL
        strip.clipToPadding = false
        @Suppress("DEPRECATION") strip.setBackgroundDrawable(shade)
        listOf(current, next, later).forEach { strip.addView(it, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) }
        button.contentDescription = context.getString(R.string.lyrics_view)
        motion.contentDescription = context.getString(R.string.lyrics_animation)
        expand.contentDescription = context.getString(R.string.lyrics_full)
        laterButton.contentDescription = context.getString(R.string.lyrics_later)
        earlierButton.contentDescription = context.getString(R.string.lyrics_earlier)
        laterButton.setOnClickListener { shiftTiming(-LyricsTiming.STEP_MS) }
        earlierButton.setOnClickListener { shiftTiming(LyricsTiming.STEP_MS) }
        expand.setOnClickListener { setFullScreen(!fullScreen) }
        full.setOnClickListener { setFullScreen(false) }
        full.visibility = View.GONE
        @Suppress("DEPRECATION") hint.setBackgroundDrawable(hintShape)
        hint.visibility = View.GONE
        motion.setOnClickListener {
            val all = LyricsAnimation.values()
            // On the song card there is no room for the scenes.
            settings.lyricsAnimation = (1..all.size).map { (settings.lyricsAnimation + it) % all.size }.first { fullScreen || all[it].onCard != null }
            hint(all[settings.lyricsAnimation].run { if (fullScreen) label else onCard ?: label })
            moving.stop()
            full.motion.stop()
            layoutParts()
            if (fullScreen && !pictured()) takePicture()
            prepareCover()
            animateIn()
        }
        button.setOnClickListener { if (fullScreen) nextSize() else { open = !open; layoutParts() } }
        button.setOnLongClickListener { nextSize(); true }
        addView(strip)
        addView(full, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        @Suppress("DEPRECATION") status.setBackgroundDrawable(statusShape)
        addView(status)
        addView(button)
        addView(motion)
        addView(expand)
        addView(laterButton)
        addView(earlierButton)
        addView(hint)
        visibility = View.GONE
    }

    private fun nextSize() {
        settings.lyricsSize = (settings.lyricsSize + 1) % LyricsSize.values().size
        hint(LyricsSize.LABELS[settings.lyricsSize])
        open = true
        layoutParts()
    }

    /** With the sound left to the phone, nothing is held back here. */
    private fun reserveMs() = if (settings.enableAudioSink) settings.musicBufferMs.toLong() else 0L

    private fun shiftTiming(byMs: Int) {
        timingMs = LyricsTiming.of(timingMs + byMs)
        settings.lyricsSongTimings = LyricsTiming.withSong(settings.lyricsSongTimings, song.first, song.second, timingMs)
        settings.lyricsTimingMs = LyricsTiming.usual(settings.lyricsSongTimings)
        hint(LyricsTiming.label(timingMs))
    }

    /** Whether the song's own picture is behind the lyrics on the whole screen, and not Android Auto's. */
    private fun pictured() = LyricsAnimation.of(settings.lyricsAnimation).let { it.cover || it.scene }

    /** True if the lyrics were over the whole screen. */
    fun closeFullScreen(): Boolean = fullScreen.also { if (it) setFullScreen(false) }

    private fun setFullScreen(on: Boolean) {
        if (fullScreen == on) return
        fullScreen = on
        onFullScreen(on)
        coverSoon()
        expand.icon = if (on) IconButton.Icon.SHRINK else IconButton.Icon.EXPAND
        listOf(button, motion, expand, laterButton, earlierButton).forEach { it.plain = on }
        full.motion.stop()
        moving.stop()
        if (on) {
            if (!pictured()) { full.setPicture(null); takePicture() }
            full.alpha = 0f
            full.animate().alpha(1f).setDuration(OPEN_MS).start()
        }
        layoutParts()
        prepareCover()
        animateIn()
    }

    /**
     * Makes the background of the whole screen out of the song's picture. Before it is opened too, so that it is there at
     * once: making it takes a slow unit seconds. Then it waits until a skip, with its own work, is over.
     */
    private fun prepareCover() {
        val how = LyricsAnimation.of(settings.lyricsAnimation)
        val size = SongStage.coverSize(width, height)
        if (!how.cover && !how.scene) coverMade = null
        val wanted = listOf(art, how, size, width, height, full.under, if (how.scene) song else null)
        if (!(how.cover || how.scene) || width == 0 || visibility != View.VISIBLE || wanted == coverMade && !(fullScreen && coverWaits)) return
        coverMade = wanted
        coverJob?.cancel()
        coverWaits = !fullScreen
        coverJob = scope?.launch {
            if (coverWaits) { delay(QUIET_MS); coverWaits = false }
            // The picture often follows the song's name; an empty cover in between would only flicker.
            val bytes = art
            if (bytes == null) delay(NO_ART_MS)
            if (how.scene) {
                val (w, h) = width to height
                val under = full.under
                val picture = withContext(LyricsRepository.background) {
                    try { bytes?.let { SongPicture.decode(it.toByteArray(), h) } } catch (_: OutOfMemoryError) { null }
                }
                // A soft copy is there in a moment and stands in until the scene is done.
                full.setBlur(picture?.let { withContext(LyricsRepository.background) { BlurredPicture.of(it) } })
                val back = withContext(LyricsRepository.background) {
                    try {
                        SceneArt(how, w, h, under).back(picture, song.first, song.second)
                    } catch (_: OutOfMemoryError) { null }
                }
                back?.let { full.setBack(how, it) }
                return@launch
            }
            val (cover, blur) = withContext(LyricsRepository.background) {
                val picture = bytes?.let { SongPicture.decode(it.toByteArray(), size) }
                (if (how == LyricsAnimation.RECORD) SongPicture.record(picture, size) else SongPicture.card(picture, size)) to picture?.let(BlurredPicture::of)
            }
            full.setCover(cover, blur)
        }
    }

    private fun takePicture() = BlurredPicture.take(picture()) { if (fullScreen) full.setPicture(it) }

    fun setHiddenByHost(hidden: Boolean) { hiddenByHost = hidden; layoutParts(); coverSoon() }

    /** Only after the lyrics have faded in: until then Android Auto shows through. */
    private fun coverSoon() {
        removeCallbacks(covering)
        if (fullScreen && visibility == View.VISIBLE) postDelayed(covering, OPEN_MS + 200) else onCovering(false)
    }

    /** Places the lyrics for the current size and settings. */
    fun layoutParts() {
        visibility = if (settings.lyricsView && !hiddenByHost) View.VISIBLE else View.GONE
        if (visibility != View.VISIBLE) return
        scaleX = if (settings.hudMirroring) -1f else 1f
        val scale = PhoneBatteryPlacement.pxPerDp(width,
            HeadUnitScreenConfig.getNegotiatedWidth() - HeadUnitScreenConfig.getWidthMargin(),
            HeadUnitScreenConfig.densityDecision().announced).takeIf { it > 0f } ?: resources.displayMetrics.density
        fun px(dp: Int) = (dp * scale).toInt()
        val radius = px(CARD_RADIUS).toFloat()
        shade.cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        rise = px(8).toFloat()
        val at = LyricsLayout.of(LyricsSize.of(settings.lyricsSize), width / scale, height / scale)
        current.maxLines = at.lines
        current.setTextSize(TypedValue.COMPLEX_UNIT_PX, at.current * scale)
        listOf(next, later).forEach { it.setTextSize(TypedValue.COMPLEX_UNIT_PX, at.next * scale) }
        next.setPadding(0, px(14), 0, 0)
        later.setPadding(0, px(10), 0, 0)
        strip.setPadding(px(SIDE), (at.top * scale).toInt(), px(SIDE), 0)
        val cardWidth = (at.cardWidth * scale).toInt()
        val shadeHeight = (at.height * scale).toInt()
        bottom = shadeHeight - (LyricsLayout.BUTTON_ROOM * scale).toInt()
        strip.layoutParams = LayoutParams(cardWidth, (shadeHeight * FADE).toInt(), Gravity.LEFT or Gravity.TOP)
            .apply { setMargins(px(CARD_EDGE), px(CARD_EDGE), 0, 0) }
        // In the lower corners of the picture, or of the screen, where they are larger too.
        val size = px(if (fullScreen) FULL_BUTTON else BUTTON)
        val left = px(if (fullScreen) FULL_EDGE else CARD_EDGE + 12)
        val right = if (fullScreen) width - px(FULL_EDGE) else px(CARD_EDGE) + cardWidth - px(12)
        val y = if (fullScreen) height - px(FULL_EDGE) - size else px(CARD_EDGE) + shadeHeight - size
        fun put(it: View, x: Int) { it.layoutParams = LayoutParams(size, size, Gravity.LEFT or Gravity.TOP).apply { setMargins(x, y, 0, 0) } }
        full.setStyle(LyricsAnimation.of(settings.lyricsAnimation))
        full.placeControls(px(FULL_BUTTON), px(FULL_EDGE))
        if (!fullScreen && pictured()) full.fit(LyricsSize.of(settings.lyricsSize), width, height)
        put(motion, left)
        put(button, right - size)
        put(expand, right - 2 * size - px(10))
        // Beside the star where the music buttons leave room, or else above it.
        val beside = width / 2 - left - 3 * size - px(20) > px(FULL_BUTTON) * 5 / 2
        listOf(laterButton, earlierButton).forEachIndexed { i, it ->
            val on = (i + 1) * (size + px(10))
            it.layoutParams = LayoutParams(size, size, Gravity.LEFT or Gravity.TOP)
                .apply { if (beside) setMargins(left + on, y, 0, 0) else setMargins(left, y - on, 0, 0) }
        }
        listOf(status, hint).forEach {
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * scale)
            it.setPadding(px(14), px(8), px(14), px(8))
        }
        hintShape.cornerRadius = px(18).toFloat()
        hint.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT or Gravity.TOP)
            .apply { if (fullScreen && beside) setMargins(left, y - px(46), 0, 0) else setMargins(left + size + px(8), y + size / 2 - px(18), 0, 0) }
        status.maxWidth = cardWidth - 2 * px(SIDE)
        statusShape.cornerRadius = px(18).toFloat()
        status.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT or Gravity.TOP)
            .apply { setMargins(px(CARD_EDGE + SIDE), px(CARD_EDGE) + (at.top * scale).toInt(), 0, 0) }
        fill()
        showParts()
    }

    /** The words and their shade, or else the label. The button is only there while there are words to hide. */
    private fun showParts() {
        val words = shown != null
        full.visibility = if (fullScreen) View.VISIBLE else View.GONE
        strip.visibility = if (open && words && !fullScreen) View.VISIBLE else View.GONE
        status.visibility = if (!words && !fullScreen && status.text.isNotEmpty()) View.VISIBLE else View.GONE
        button.visibility = if (words || fullScreen) View.VISIBLE else View.GONE
        button.alpha = if (open) 0.7f else 1f
        showTiming()
        listOf(motion, expand).forEach {
            it.visibility = if (fullScreen || open && words) View.VISIBLE else View.GONE
            it.alpha = 0.7f
        }
    }

    private fun showTiming() = listOf(laterButton, earlierButton).forEach { it.visibility = if (fullScreen) View.VISIBLE else View.GONE; it.alpha = 0.7f }

    /** Names what a button just chose, for a moment. */
    private fun hint(text: String) {
        hint.text = text
        hint.visibility = View.VISIBLE
        removeCallbacks(hideHint)
        postDelayed(hideHint, HINT_MS)
    }

    /** Runs while the screen is visible; looks nothing up while the setting is off. */
    suspend fun run(nowPlaying: NowPlaying) = coroutineScope {
        layoutParts()
        if (!settings.lyricsView) return@coroutineScope
        // Every few minutes, as internet may come and go during a drive.
        val lookups = this
        scope = this
        nowPlaying.soundHere = settings.enableAudioSink
        coverMade = null
        launch { while (true) { LyricsRepository.fillMissed(context, FILL_SONGS); delay(FILL_MS) } }
        launch { PhoneLink.connected.collect { if (it) LyricsRepository.fillMissed(context, FILL_SONGS) } }
        launch { nowPlaying.isPlaying.collect(full::setPlaying) }
        launch { nowPlaying.art.collect { art = it; prepareCover() } }
        // The blur follows the map now and then only: reading the screen back is slow on some units.
        launch { while (true) { delay(PICTURE_MS); if (fullScreen && !pictured()) takePicture() } }
        var kept: Pair<NowPlaying.Track, Lyrics>? = null
        nowPlaying.track.collectLatest { track ->
            full.setSong(track?.title.orEmpty(), track?.artist.orEmpty())
            song = track?.title.orEmpty() to track?.artist.orEmpty()
            timingMs = LyricsTiming.ofSong(settings.lyricsSongTimings, song.first, song.second) ?: settings.lyricsTimingMs
            prepareCover()
            if (track == null) { message(R.string.lyrics_waiting); return@collectLatest }
            // The length can come late, or change by a little: words already showing then stay.
            val old = kept?.takeIf { (was, _) -> was.title == track.title && was.artist == track.artist }
            var lyrics: Lyrics? = old?.second?.takeIf { abs(old.first.durationSeconds - track.durationSeconds) <= LyricsSearch.MATCH_SECONDS }
            if (lyrics == null) {
                if (old == null) message(R.string.lyrics_searching)
                delay(SETTLE_MS) // The artist and length can arrive just after the title.
                lyrics = lookUp(lookups, track, keep = old?.second)
            }
            val found = lyrics
            if (found == null) {
                kept = null
                none()
                return@collectLatest
            }
            kept = track to found
            full.stage.setLines(listOf(NOTE) + found.lines.map { it.text.ifEmpty { NOTE } })
            var last = Int.MIN_VALUE
            var shift = timingMs
            while (true) {
                // The phone's position runs ahead of the speakers by what waits to be played.
                val nowMs = SystemClock.elapsedRealtime()
                val position = nowPlaying.positionMs(nowMs) - musicDelay.update(reserveMs(), musicWaitingMs(), nowMs) +
                    LyricsTiming.LEAD_MS + timingMs
                var index = found.indexAt(position)
                // A small correction must not take back a line that has just come, unless a button asked for it.
                if (index == last - 1 && shift == timingMs && nowPlaying.isPlaying.value &&
                    found.lines[last].atMs - position < LyricsTiming.HOLD_MS) index = last
                shift = timingMs
                val from = found.lines.getOrNull(index)?.atMs ?: 0L
                sungMs = (position - from).coerceAtLeast(0)
                if (index != last) {
                    last = index
                    full.stage.go(index + 1)
                    val line = found.lines.getOrNull(index)?.text.orEmpty()
                    val ahead = found.lines.drop(index + 1).filter { it.text.isNotEmpty() }
                    // Before the first line and in instrumental parts, a note stands in for the words.
                    singMs = LyricsAnimation.singMs(line, (found.lines.getOrNull(index + 1)?.atMs ?: Long.MAX_VALUE / 2) - from)
                    show(line.ifEmpty { NOTE }, ahead.getOrNull(0)?.text.orEmpty(), ahead.getOrNull(1)?.text.orEmpty())
                    AppLog.d("Lyrics: line $index at ${found.lines.getOrNull(index)?.atMs ?: 0}ms${if (nowPlaying.isExact) ", exact" else ""}")
                }
                (if (fullScreen) full.motion else moving).follow(sungMs, !nowPlaying.isPlaying.value)
                // Until the next line, but not for so long that a seek or a pause would show late.
                val longest = if (LyricsAnimation.of(settings.lyricsAnimation).lasting) TICK_LASTING_MS else TICK_MS
                val ahead = found.lines.getOrNull(index + 1)?.atMs?.minus(position) ?: longest
                delay(if (nowPlaying.isPlaying.value) ahead.coerceIn(TICK_MIN_MS, longest) else longest)
            }
        }
    }

    /** Tries until it is known whether [track] has lyrics; [keep] stands in when that fails. */
    private suspend fun lookUp(lookups: CoroutineScope, track: NowPlaying.Track, keep: Lyrics?): Lyrics? {
        var unsure = 0
        while (true) {
            // On its own, so that a skipped song's slow answer does not hold up the next song.
            val lookup = lookups.async { try { Result.success(find(track)) } catch (e: Exception) { Result.failure(e) } }
            try {
                return lookup.await().getOrThrow() ?: keep
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("Lyrics: lookup failed: ${e.javaClass.simpleName}: ${e.message}")
                if (keep != null) return keep
                if (e is LyricsSearch.Unsure) {
                    if (++unsure >= UNSURE_TRIES) return null
                    none()
                } else message(R.string.lyrics_offline)
                // Sooner when the phone link comes up again, as it can look the song up.
                withTimeoutOrNull(RETRY_MS) {
                    PhoneLink.connected.first { !it }
                    PhoneLink.connected.first { it }
                }
            } finally {
                lookup.cancel()
            }
        }
    }

    private suspend fun none() {
        message(R.string.lyrics_none)
        delay(NONE_MS)
        status.text = ""
        showParts()
    }

    private fun message(text: Int) {
        shown = null
        status.text = context.getString(text)
        // The whole screen stays, also without words, so that songs can be skipped through on it.
        full.motion.stop()
        full.show("", status.text.toString(), "")
        full.stage.setLines(listOf(status.text.toString()))
        full.stage.go(0)
        full.fit(LyricsSize.of(settings.lyricsSize), width, height)
        showParts()
    }

    private fun show(line: String, following: String, after: String = "") {
        shown = Triple(line, following, after)
        fill()
        showParts()
        animateIn()
    }

    private fun animateIn() {
        val line = shown?.first ?: return
        val how = LyricsAnimation.of(settings.lyricsAnimation)
        if (fullScreen && how.staged) return // It scrolls by itself.
        (if (fullScreen) full.motion else moving).enter(how, rise * if (fullScreen) 8 else 3, singMs, sungMs, line != NOTE)
    }

    /** After the layout that is going on, which would miss what is asked for within it. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) post { layoutParts(); prepareCover() }
    }

    override fun onDetachedFromWindow() {
        moving.stop()
        full.motion.stop()
        removeCallbacks(hideHint)
        removeCallbacks(covering)
        onCovering(false)
        super.onDetachedFromWindow()
    }

    /** Puts the words in, and leaves out a coming line that would be cut off at the bottom. */
    private fun fill() {
        if (shown == null && fullScreen) full.fit(LyricsSize.of(settings.lyricsSize), width, height)
        val (line, following, after) = shown ?: return
        if (fullScreen) {
            full.show(line, following, after)
            full.fit(LyricsSize.of(settings.lyricsSize), width, height)
        }
        val room = strip.layoutParams.width - strip.paddingLeft - strip.paddingRight
        current.text = Lyrics.balanced(line, room.toFloat(), current.paint::measureText)
        next.text = following
        later.text = after
        var used = strip.paddingTop
        listOf(current, next, later).forEach {
            it.measure(MeasureSpec.makeMeasureSpec(room.coerceAtLeast(0), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            used += it.measuredHeight
            it.visibility = if (it === current || used <= bottom) View.VISIBLE else View.GONE
        }
    }

    private fun label(color: Int) = TextView(context).apply { setTextColor(color); style() }

    private fun TextView.style() {
        includeFontPadding = false
        ellipsize = TextUtils.TruncateAt.END
        maxLines = 1
    }

    private companion object {
        const val NOTE = SongStage.NOTE
        const val FULL_BUTTON = 60
        const val FULL_EDGE = 24
        const val OPEN_MS = 280L
        const val PICTURE_MS = 20_000L
        const val NO_ART_MS = 1_200L
        const val QUIET_MS = 2_500L
        const val HINT_MS = 1_800L
        // Android Auto's song card, in its dp; the rest is in LyricsLayout.
        const val CARD_EDGE = 10
        const val CARD_RADIUS = 24
        const val SIDE = 18
        const val FADE = 1.18f // The shade runs out behind the song title, where Android Auto has its own.
        const val BUTTON = 44
        const val NONE_MS = 5_000L
        val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        const val SETTLE_MS = 400L
        const val TICK_MS = 400L
        const val TICK_LASTING_MS = 150L
        const val TICK_MIN_MS = 40L
        const val RETRY_MS = 15_000L
        const val UNSURE_TRIES = 3
        const val FILL_MS = 180_000L
        const val FILL_SONGS = 5 // A few at a time: it can be the phone's mobile data.
    }
}
