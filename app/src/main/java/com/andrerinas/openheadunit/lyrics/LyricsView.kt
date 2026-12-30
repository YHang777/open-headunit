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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Timed lyrics written straight onto the album picture of Android Auto's song card, over a shade that
 * fades out downwards, so there is no box. Sized in Android Auto's own dp to line up with the card.
 * Touches pass through to Android Auto; only the small button takes them, to show or hide the words, or held to change their size.
 */
@SuppressLint("ViewConstructor")
class LyricsView(context: Context, private val settings: Settings) : FrameLayout(context) {
    private val strip = LinearLayout(context)
    private val shade = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0xB3000000.toInt(), 0xCC000000.toInt(), 0x99000000.toInt(), 0x00000000))
    private val round = GradientDrawable().apply { setColor(0x99000000.toInt()) }
    private val current = label(Color.WHITE).apply { maxLines = 2; typeface = Typeface.DEFAULT_BOLD }
    private val next = label(0xB3FFFFFF.toInt())
    private val later = label(0x66FFFFFF)
    private val button = label(Color.WHITE)
    private var open = true
    private var hiddenByHost = false
    private var rise = 0f
    private var shown = Triple("", "", "")

    init {
        strip.orientation = LinearLayout.VERTICAL
        @Suppress("DEPRECATION") strip.setBackgroundDrawable(shade)
        listOf(current, next, later).forEach { strip.addView(it, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) }
        button.text = NOTE
        button.contentDescription = context.getString(R.string.lyrics_view)
        button.gravity = Gravity.CENTER
        @Suppress("DEPRECATION") button.setBackgroundDrawable(round)
        button.setOnClickListener { open = !open; layoutParts() }
        button.setOnLongClickListener {
            settings.lyricsSize = (settings.lyricsSize + 1) % LyricsSize.entries.size
            open = true
            layoutParts()
            show(shown.first, shown.second, shown.third)
            true
        }
        addView(strip)
        addView(button)
        visibility = View.GONE
    }

    fun setHiddenByHost(hidden: Boolean) { hiddenByHost = hidden; layoutParts() }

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
        round.cornerRadius = px(BUTTON / 2).toFloat()
        rise = px(8).toFloat()
        val at = LyricsLayout.of(LyricsSize.of(settings.lyricsSize), width / scale, height / scale)
        current.maxLines = at.lines
        current.setTextSize(TypedValue.COMPLEX_UNIT_PX, at.current * scale)
        next.setTextSize(TypedValue.COMPLEX_UNIT_PX, at.next * scale)
        later.setTextSize(TypedValue.COMPLEX_UNIT_PX, at.next * scale)
        later.visibility = if (at.showLater) View.VISIBLE else View.GONE
        button.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * scale)
        next.setPadding(0, px(8), 0, 0)
        later.setPadding(0, px(6), 0, 0)
        strip.setPadding(px(17), (at.top * scale).toInt(), px(17), 0)
        val cardWidth = (at.cardWidth * scale).toInt()
        // A fixed height, so the shade does not jump with the length of each line.
        strip.layoutParams = LayoutParams(cardWidth, (at.height * scale).toInt(), Gravity.LEFT or Gravity.TOP)
            .apply { setMargins(px(CARD_EDGE), px(CARD_EDGE), 0, 0) }
        button.layoutParams = LayoutParams(px(BUTTON), px(BUTTON), Gravity.LEFT or Gravity.TOP)
            .apply { setMargins(px(CARD_EDGE) + cardWidth - px(BUTTON) - px(10), (at.height * scale).toInt(), 0, 0) }
        strip.visibility = if (open) View.VISIBLE else View.GONE
        button.alpha = if (open) 0.6f else 1f
    }

    /** Runs while the screen is visible; looks nothing up while the setting is off. */
    suspend fun run(nowPlaying: NowPlaying) = coroutineScope {
        layoutParts()
        if (!settings.lyricsView) return@coroutineScope
        // Every few minutes, as internet may come and go during a drive.
        launch { while (true) { LyricsRepository.fillMissed(context, FILL_SONGS); delay(FILL_MS) } }
        launch { PhoneLink.connected.collect { if (it) LyricsRepository.fillMissed(context, FILL_SONGS) } }
        nowPlaying.track.collectLatest { track ->
            if (track == null) { message(R.string.lyrics_waiting); return@collectLatest }
            message(R.string.lyrics_searching, track.title)
            delay(SETTLE_MS) // The artist and length can arrive just after the title.
            var lyrics: Lyrics? = null
            while (true) {
                val linked = PhoneLink.connected.value
                try {
                    lyrics = LyricsRepository.find(context, track)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w("Lyrics: lookup failed: ${e.javaClass.simpleName}: ${e.message}")
                    message(R.string.lyrics_offline)
                    // Sooner when the phone link comes up, as it can look the song up.
                    if (linked) delay(RETRY_MS)
                    else withTimeoutOrNull(RETRY_MS) { PhoneLink.connected.first { it } }
                }
            }
            val found = lyrics
            if (found == null) { message(R.string.lyrics_none); return@collectLatest }
            var shown = Int.MIN_VALUE
            while (true) {
                // The phone's position runs ahead of the speakers by what the music buffer holds.
                val index = found.indexAt(nowPlaying.positionMs(SystemClock.elapsedRealtime()) - settings.musicBufferMs)
                if (index != shown) {
                    shown = index
                    val line = found.lines.getOrNull(index)?.text.orEmpty()
                    val ahead = found.lines.drop(index + 1).filter { it.text.isNotEmpty() }
                    // Before the first line and in instrumental parts, a note stands in for the words.
                    show(line.ifEmpty { NOTE }, ahead.getOrNull(0)?.text.orEmpty(), ahead.getOrNull(1)?.text.orEmpty())
                    AppLog.d("Lyrics: line $index at ${found.lines.getOrNull(index)?.atMs ?: 0}ms")
                }
                delay(TICK_MS)
            }
        }
    }

    private fun message(text: Int, detail: String = "") = show(context.getString(text), detail)

    /** The lines move up as the song does. */
    private fun show(line: String, following: String, after: String = "") {
        shown = Triple(line, following, after)
        val room = strip.layoutParams.width - strip.paddingLeft - strip.paddingRight
        val halves = Lyrics.splitAtMiddleSpace(line)
        // Halves that would wrap again read worse than the line wrapping by itself.
        current.text = if (current.paint.measureText(line) > room && halves.split('\n').all { current.paint.measureText(it) <= room }) halves else line
        next.text = following
        later.text = after
        listOf(current, next, later).forEach {
            it.animate().cancel()
            it.translationY = rise
            it.animate().translationY(0f).setDuration(MOVE_MS).start()
        }
    }

    private fun label(color: Int) = TextView(context).apply {
        setTextColor(color)
        includeFontPadding = false
        setShadowLayer(6f, 0f, 1f, 0x99000000.toInt())
        ellipsize = TextUtils.TruncateAt.END
        maxLines = 1
    }

    private companion object {
        const val NOTE = "\u266A"
        // Android Auto's song card, in its dp; the rest is in LyricsLayout.
        const val CARD_EDGE = 10
        const val CARD_RADIUS = 24
        const val BUTTON = 36
        const val MOVE_MS = 260L
        const val SETTLE_MS = 400L
        const val TICK_MS = 150L
        const val RETRY_MS = 15_000L
        const val FILL_MS = 180_000L
        const val FILL_SONGS = 20 // A few at a time: it can be the phone's mobile data.
    }
}
