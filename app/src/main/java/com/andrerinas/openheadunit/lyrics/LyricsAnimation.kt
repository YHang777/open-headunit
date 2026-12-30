package com.andrerinas.openheadunit.lyrics

import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator

/** How the lyrics look and move. The order is what is stored. */
enum class LyricsAnimation(val label: String) {
    POSTER("Poster"), GLASS("Glass"), AURORA("Aurora"), CINEMA("Cinema"), SUNLIGHT("Sunlight"), FLOATING("Floating"),
    KARAOKE("Karaoke"), KARAOKE_ZOOM("Karaoke zoom"), OFF("Off"),
    ALBUM("3D album"), RECORD("Record"), CRAWL("3D crawl"), RAIN("Rain"), BIG_WORDS("Big words");

    /** A whole scene, which only the whole screen has room for; see [SongStage]. On the song card it is a slide. */
    val staged get() = scene || this == ALBUM || this == RECORD || this == CRAWL
    /** One of those drawn by [SceneArt]. */
    val scene get() = ordinal <= FLOATING.ordinal || this == RAIN || this == BIG_WORDS
    val cover get() = this == ALBUM || this == RECORD

    /** Runs for as long as the line is sung, rather than only as it comes in. */
    val lasting get() = this == KARAOKE || this == KARAOKE_ZOOM
    /** What it is called on the song card, where the scenes have no room; null if the star passes it over there. */
    val onCard get() = if (this == POSTER) "Slide" else label.takeIf { !staged }

    companion object {
        val LABELS: Array<String> get() = values().map { if (it.staged) "${it.label} (full screen)" else it.label }.toTypedArray()
        fun of(value: Int): LyricsAnimation = values().getOrElse(value) { POSTER }

        /** How long a line takes to sing: until the next one, but not on through an instrumental part. */
        fun singMs(line: String, untilNextMs: Long): Long {
            val longest = line.sumOf { (if (it.code >= 0x2E80) 550 else 130).toInt() }.toLong()
            return minOf((untilNextMs * 0.92).toLong(), longest).coerceAtLeast(400L)
        }
    }
}

/** Moves one set of lines. On the whole screen ([large]) there is room to zoom further, and from the middle. */
class LineMotion(private val current: KaraokeText, private val coming: List<View>, private val large: Boolean) {
    /** Draws how far the line is, from 0 to 1; null while no line moves for as long as it is sung. */
    private var draw: ((Float) -> Unit)? = null
    private var lengthMs = 1L
    private var baseMs = 0L
    private var baseAt = 0L
    private var paused = false
    private val frame = Runnable { step() }

    fun stop() {
        draw = null
        current.removeCallbacks(frame)
        current.sung = null
        current.setLayerType(View.LAYER_TYPE_NONE, null)
        (coming + current).forEach {
            it.animate().cancel()
            it.translationY = 0f
            it.alpha = 1f
            it.scaleX = 1f
            it.scaleY = 1f
        }
    }

    private fun sungMs() = (baseMs + if (paused) 0 else SystemClock.uptimeMillis() - baseAt).coerceIn(0, lengthMs)

    private fun step() {
        current.removeCallbacks(frame)
        val at = sungMs()
        draw?.invoke(at.toFloat() / lengthMs) ?: return
        if (!paused && at < lengthMs) current.postOnAnimationDelayed(frame, FRAME_MS)
    }

    private fun moveTo(sungMs: Long) {
        baseMs = sungMs
        baseAt = SystemClock.uptimeMillis()
    }

    /** Keeps a line that moves for as long as it is sung with the music: still in a pause, along in a seek. */
    fun follow(sungMs: Long, paused: Boolean) {
        if (draw == null) return
        val now = sungMs()
        // Small differences are left, as putting them right would only make it stutter.
        val sought = kotlin.math.abs(now - sungMs.coerceIn(0, lengthMs)) > SEEK_MS
        if (!sought && this.paused == paused) return
        moveTo(if (sought) sungMs else now)
        this.paused = paused
        step()
    }

    /** [sungMs] is how far into the line the song already is. [fill] is false where a note stands in for the words. */
    fun enter(how: LyricsAnimation, rise: Float, singMs: Long, sungMs: Long, fill: Boolean) {
        stop()
        if (how == LyricsAnimation.OFF) return
        current.pivotX = if (large) current.measuredWidth / 2f else 0f
        current.pivotY = current.measuredHeight / 2f
        if (how.lasting) {
            val from = if (how == LyricsAnimation.KARAOKE) 1f else if (large) 0.9f else 0.97f
            val to = if (how == LyricsAnimation.KARAOKE) 1f else if (large) 1.1f else 1.04f
            // Scaled as a picture: letters drawn anew in every size are the dearest thing on a slow unit.
            if (from != to) current.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            draw = { part ->
                current.scaleX = from + (to - from) * part
                current.scaleY = current.scaleX
                if (fill) current.sung = part else current.alpha = (0.3f + part * singMs / IN_MS).coerceAtMost(1f)
            }
            lengthMs = singMs.coerceAtLeast(1)
            moveTo(sungMs)
            step()
            return
        }
        for (it in coming + current) {
            it.translationY = rise
            it.alpha = 0.4f
            it.animate().withLayer().translationY(0f).alpha(1f).setDuration(IN_MS).setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
    }

    private companion object { const val IN_MS = 350L; const val SEEK_MS = 700L; const val FRAME_MS = 50L }
}
