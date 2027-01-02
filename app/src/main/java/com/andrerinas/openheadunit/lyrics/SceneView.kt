package com.andrerinas.openheadunit.lyrics

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import java.util.Random
import java.util.concurrent.Executors

/**
 * A scene around the lyrics on the whole screen: rain on the window, the evening sun on a wall and so on. [SceneArt] draws the
 * parts in the background; here they are only moved, and nothing moves while the music is paused.
 */
class SceneView(context: Context) : FrameLayout(context) {
    private val base = image()
    private val front = image()
    private val parts = List(DROPS) { image() }
    private val old = image()
    private val now = image()
    private val key = KeyWord(context)
    /** The words, which drift as one. */
    private val block = FrameLayout(context)
    private var lines = listOf<String>()
    private val main = Handler(Looper.getMainLooper())
    private var place: Place? = null
    private var art: SceneArt? = null
    private var shown = "" to ""
    private var later = ""
    /** The line changed while nobody could see it, and is drawn once it can be seen. */
    private var missed = false
    internal val line get() = shown.first
    /** The line after the one shown, drawn ahead so that it comes on time. */
    private var ahead: Pair<Any, SceneArt.Words>? = null
    @Volatile private var asked = 0
    // Not the size of this view, which it only has once it has been shown.
    private val wide get() = place?.w ?: 0
    private val high get() = place?.h ?: 0
    private var playing = false
    private var steppedAt = 0L
    private var writing: ValueAnimator? = null
    private var driftMs = 0L
    private val step = Runnable { step() }
    private val random = Random()
    private val rests = LongArray(DROPS)
    private val runs = FloatArray(DROPS)
    val ready get() = base.drawable != null

    private data class Place(val how: LyricsAnimation, val size: LyricsSize, val w: Int, val h: Int, val under: Int)

    init {
        clipChildren = false
        block.clipChildren = false
        (listOf(base) + parts + listOf(front, block)).forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        listOf(old, now, key).forEach { block.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
    }

    private fun image() = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }

    fun place(how: LyricsAnimation, size: LyricsSize, w: Int, h: Int, under: Int) {
        val next = Place(how, size, w, h, under)
        val was = place
        if (next == was) return
        place = next
        art = SceneArt(how, w, h, under)
        ahead = null
        stopWriting()
        // The words of another scene, or of another size, say nothing here.
        listOf(old, now).forEach { it.animate().cancel(); it.setImageDrawable(null) }
        key.set(null)
        if (was == null || was.copy(size = size) != next) setBack(null)
        draw(shown.first, shown.second, moved = false)
    }

    /** Frees the pictures while another style is on. */
    fun clear() {
        if (place == null) return
        place = null
        art = null
        ahead = null
        asked++
        removeCallbacks(step)
        stopWriting()
        listOf(old, now).forEach { it.animate().cancel(); it.setImageDrawable(null) }
        key.set(null)
        setBack(null)
    }

    /** All lines of the song: some of them float around the one that is sung. */
    fun setLines(all: List<String>) { if (lines != all) { lines = all; float() } }

    private fun float() {
        val how = place ?: return
        val with = art ?: return
        if (how.how != LyricsAnimation.FLOATING) return
        val some = lines.filter { it.length in 2..36 && it != SongStage.NOTE }.distinct()
        val told = lines
        parts.forEach { it.setImageDrawable(null) }
        if (some.size < 2) return
        worker.execute {
            val made = SceneArt.FAR.mapIndexed { i, spot -> try { with.far(some[if (some.size < SceneArt.FAR.size) i % some.size else (some.size - 1) * i / (SceneArt.FAR.size - 1)], spot) } catch (_: OutOfMemoryError) { null } }
            main.post {
                if (place != how || lines !== told) return@post
                made.forEachIndexed { i, picture ->
                    if (picture == null) return@forEachIndexed
                    val it = parts[i]
                    val spot = SceneArt.FAR[i]
                    it.setImageBitmap(picture)
                    it.visibility = View.VISIBLE
                    it.layoutParams = LayoutParams(picture.width * 2, picture.height * 2)
                    it.alpha = spot.alpha
                    it.rotation = spot.turn
                    it.translationY = (spot.y + with.down) * with.scale - picture.height
                }
                sway()
            }
        }
    }

    /** [made] for [how]; one that comes after the style has changed is left. */
    fun setBack(how: LyricsAnimation, made: SceneArt.Back) { if (how == place?.how) setBack(made) }

    private fun setBack(made: SceneArt.Back?) {
        base.setImageBitmap(made?.base)
        front.setImageBitmap(made?.front)
        val measure = art
        val how = place?.how
        parts.forEachIndexed { i, it ->
            val used = made?.part != null && measure != null && (how == LyricsAnimation.RAIN || how == LyricsAnimation.SUNLIGHT && i == 0)
            it.alpha = 1f
            it.rotation = 0f
            it.translationX = 0f
            it.translationY = 0f
            it.setImageBitmap(if (used) made?.part else null)
            it.visibility = if (used) View.VISIBLE else View.GONE
            if (!used || measure == null) return@forEachIndexed
            it.layoutParams = LayoutParams(made!!.part!!.width, made.part!!.height)
            if (how == LyricsAnimation.SUNLIGHT) {
                val (across, tall) = (SceneArt.LEAVES_WIDE * measure.scale).toInt() to (SceneArt.LEAVES_HIGH * measure.scale).toInt()
                it.layoutParams = LayoutParams(across, tall)
                it.translationX = wide - across + 60 * measure.scale
                it.translationY = (measure.down - 60) * measure.scale
                // They hang from beyond the corner.
                it.pivotX = across.toFloat()
                it.pivotY = 0f
            } else {
                it.translationX = wide * (i + 0.2f + random.nextFloat() * 0.6f) / DROPS
                it.translationY = random.nextFloat() * high * 0.7f
                rests[i] = 300L + random.nextInt(4_000)
                runs[i] = 0f
            }
        }
        driftMs = 0
        base.scaleX = 1f; base.scaleY = 1f; base.translationX = 0f; base.translationY = 0f
        block.translationX = 0f; block.translationY = 0f
        key.fill(made?.part.takeIf { how == LyricsAnimation.BIG_WORDS })
        if (made != null) { if (how == LyricsAnimation.FLOATING) float(); sway() }
        start()
    }

    fun setPlaying(on: Boolean) { playing = on; start() }

    fun show(line: String, after: String, later: String) {
        val next = line to after
        this.later = later
        if (!isShown) { if (next != shown) { shown = next; missed = true }; return }
        if (next != shown) { shown = next; draw(line, after, moved = true) }
        val how = place ?: return
        if (after.isEmpty()) return
        val key = Triple(how, after, later)
        val with = art ?: return
        if (ahead?.first != key) worker.execute { val made = make { with.words(after, later, how.size) } ?: return@execute; main.post { if (place == how) ahead = key to made } }
    }

    private fun draw(line: String, after: String, moved: Boolean) {
        val how = place ?: return
        val with = art ?: return
        if (!isShown) { missed = true; return }
        val ask = ++asked
        ahead?.takeIf { it.first == Triple(how, line, after) }?.let { return swap(it.second, moved) }
        worker.execute {
            if (ask != asked) return@execute
            val made = make { with.words(line, after, how.size) } ?: return@execute
            main.post { if (ask == asked && place == how) swap(made, moved) }
        }
    }

    private fun make(draw: () -> SceneArt.Words): SceneArt.Words? = try { draw() } catch (_: OutOfMemoryError) { null }

    /** The old words go and the new ones come, in a way that suits the scene. */
    private fun swap(words: SceneArt.Words, moved: Boolean) {
        val how = place?.how ?: return
        stopWriting()
        listOf(old, now).forEach { it.animate().cancel(); it.alpha = 1f; it.translationX = 0f; it.translationY = 0f; it.scaleX = 1f; it.scaleY = 1f }
        old.setImageDrawable(if (moved) now.drawable else null)
        now.setImageBitmap(words.picture)
        key.animate().cancel()
        key.alpha = 1f; key.scaleX = 1f; key.scaleY = 1f
        key.set(words)
        if (!moved || !isShown) { old.setImageDrawable(null); return }
        val far = high * 0.06f
        val leave = old.animate().alpha(0f).setStartDelay(0).setDuration(260).withEndAction { old.setImageDrawable(null) }
        when (how) {
            LyricsAnimation.POSTER -> { leave.translationX(-far); now.translationX = far * 1.5f }
            LyricsAnimation.AURORA, LyricsAnimation.GLASS -> { leave.translationY(-far); now.translationY = far }
            LyricsAnimation.FLOATING -> { leave.scaleX(1.12f).scaleY(1.12f); now.scaleX = 0.88f; now.scaleY = 0.88f }
            LyricsAnimation.BIG_WORDS -> {
                // First the word that counts, then those around it.
                key.pivotX = words.at.centerX(); key.pivotY = words.at.centerY()
                key.alpha = 0f; key.scaleX = 0.9f; key.scaleY = 0.9f
                key.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(DecelerateInterpolator(1.8f)).start()
                now.translationX = far * 0.6f
            }
            LyricsAnimation.RAIN -> { leave.start(); return write() }
            else -> Unit
        }
        leave.start()
        now.alpha = 0f
        now.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(if (how == LyricsAnimation.BIG_WORDS) 260 else 140)
            .setDuration(380).setInterpolator(DecelerateInterpolator(1.8f)).start()
    }

    /** Uncovers the words from left to right, as if written just now. */
    private fun write() {
        if (Build.VERSION.SDK_INT < 18) return
        val (w, h) = wide to high
        now.clipBounds = Rect(0, 0, 0, h)
        writing = ValueAnimator.ofInt(0, w).apply {
            startDelay = 120
            duration = 900
            addUpdateListener { now.clipBounds = Rect(0, 0, it.animatedValue as Int, h) }
            start()
        }
    }

    private fun stopWriting() { writing?.cancel(); writing = null; if (Build.VERSION.SDK_INT >= 18) now.clipBounds = null }

    private fun start() { steppedAt = 0L; removeCallbacks(step); step() }

    private fun step() {
        val how = place?.how ?: return
        if (!playing || !isShown || !ready) return
        val at = SystemClock.uptimeMillis()
        val passed = if (steppedAt == 0L) 0L else (at - steppedAt).coerceAtMost(300)
        steppedAt = at
        val wait = when (how) {
            LyricsAnimation.RAIN -> run(passed)
            LyricsAnimation.GLASS -> return
            else -> { driftMs += passed; sway(); DRIFT_STEP_MS }
        }
        postDelayed(step, wait)
    }

    /** Puts what drifts where it is by now: there and back again, slowest at the ends. */
    private fun sway() {
        fun wave(ms: Double, from: Double = 0.0) = kotlin.math.sin(driftMs * 2 * Math.PI / ms + from).toFloat()
        when (place?.how) {
            LyricsAnimation.POSTER, LyricsAnimation.CINEMA -> {
                val part = (1 - wave(DRIFT_MS * 2, Math.PI / 2)) / 2
                base.scaleX = 1.02f + 0.08f * part
                base.scaleY = base.scaleX
                base.translationX = wide * 0.008f * (1 - 2 * part)
            }
            LyricsAnimation.AURORA -> {
                base.scaleX = 1.5f
                base.scaleY = 1.5f
                base.translationX = wide * 0.2f * wave(34_000.0)
                base.translationY = high * 0.2f * wave(26_000.0, 1.0)
            }
            LyricsAnimation.SUNLIGHT -> parts[0].rotation = 1.5f * wave(7_000.0) + 0.7f * wave(4_300.0, 2.0)
            LyricsAnimation.FLOATING -> SceneArt.FAR.forEachIndexed { i, spot ->
                val it = parts[i]
                val scale = art?.scale ?: 1f
                it.translationX = spot.x / 1024 * wide + spot.speed * 34 * scale * wave(20_000.0, i * 1.3) - (it.drawable?.intrinsicWidth ?: 0)
            }
            LyricsAnimation.BIG_WORDS -> {
                block.translationX = wide * 0.012f * wave(11_000.0)
                block.translationY = high * 0.010f * wave(7_500.0, 1.0)
                key.slide(wave(16_000.0))
            }
            else -> Unit
        }
    }

    /** The drops that run down the glass: each hangs, runs a little and hangs again. Returns when to look again. */
    private fun run(passed: Long): Long {
        var rest = Long.MAX_VALUE
        parts.forEachIndexed { i, it ->
            if (rests[i] > 0) {
                rests[i] -= passed
                if (rests[i] <= 0) runs[i] = high * (0.12f + random.nextFloat() * 0.45f)
                rest = minOf(rest, rests[i].coerceAtLeast(RUN_MS))
                return@forEachIndexed
            }
            val far = minOf(runs[i], high * passed * 0.00022f * (0.7f + i % 3 * 0.3f))
            runs[i] -= far
            it.translationY += far
            if (runs[i] <= 0f) rests[i] = 900L + random.nextInt(5_000)
            if (it.translationY > high) {
                it.translationY = -it.layoutParams.height.toFloat()
                it.translationX = wide * (i + random.nextFloat()) / DROPS
            }
            rest = RUN_MS
        }
        return rest.coerceIn(RUN_MS, 250L)
    }

    /** Goes on where it stopped when the whole screen is opened again. */
    override fun onVisibilityChanged(changed: View, visibility: Int) { super.onVisibilityChanged(changed, visibility); if (visibility == VISIBLE) { catchUp(); start() } }

    private fun catchUp() {
        if (!missed || !isShown) return
        missed = false
        listOf(old, now).forEach { it.animate().cancel(); it.setImageDrawable(null) }
        key.set(null)
        draw(shown.first, shown.second, moved = false)
        show(shown.first, shown.second, later)
    }

    internal val moves get() = steppedAt

    override fun onDetachedFromWindow() { removeCallbacks(step); stopWriting(); super.onDetachedFromWindow() }

    private companion object {
        const val DROPS = 7
        const val DRIFT_MS = 24_000.0
        const val DRIFT_STEP_MS = 66L
        const val RUN_MS = 50L
        /** On its own: looking up lyrics can keep the other threads waiting. */
        val worker = Executors.newSingleThreadExecutor { work ->
            Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); work.run() }, "lyrics-scene").apply { isDaemon = true }
        }
    }
}
