package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * The scenes for the whole screen: lyrics on the left with the song's picture on the right, both turned in 3D or the
 * picture as a turning record, or lyrics that run away into the distance. All of it is pictures the graphics
 * chip moves; the processor only works for a moment when a line changes. The scenes of [SceneView] are shown here too.
 */
@SuppressLint("ViewConstructor")
class SongStage(context: Context) : FrameLayout(context) {
    private val words = ScrollText(context)
    private val scene = SceneView(context)
    private var lines = listOf<String>()
    private var at = 0
    private val cover = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val title = text(0xF2FFFFFF.toInt(), Typeface.DEFAULT_BOLD)
    private val artist = text(0x99FFFFFF.toInt(), Typeface.DEFAULT)
    private var style = LyricsAnimation.ALBUM
    private var playing = false
    private var turnedAt = 0L
    private val turn = Runnable { turnRecord() }

    init {
        clipChildren = false
        listOf(words, cover, title, artist).forEach(::addView)
        addView(scene, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setSong(name: String, singer: String) { title.text = name; artist.text = singer }

    fun setCover(picture: Bitmap) = cover.setImageBitmap(picture)

    fun setBack(how: LyricsAnimation, back: SceneArt.Back) = scene.setBack(how, back)

    /** Whether a scene hides all that is behind. */
    val solid get() = style.scene && scene.ready

    fun setLines(all: List<String>) { lines = all; at = 0; words.setLines(all); scene.setLines(all) }

    fun go(index: Int) { at = index; words.go(index); if (style.scene) tellScene() }

    private fun tellScene() {
        val coming = lines.drop(at + 1).filter { it != NOTE }
        scene.show(lines.getOrElse(at) { "" }, coming.getOrElse(0) { "" }, coming.getOrElse(1) { "" })
    }

    fun setPlaying(on: Boolean) { playing = on; scene.setPlaying(on); startTurning() }

    fun place(style: LyricsAnimation, size: LyricsSize, w: Int, h: Int, under: Int) {
        this.style = style
        scene.visibility = if (style.scene) VISIBLE else GONE
        words.visibility = if (style.scene) GONE else VISIBLE
        if (style.scene) {
            listOf(cover, title, artist).forEach { it.visibility = GONE }
            startTurning()
            scene.place(style, size, w, h, under)
            tellScene()
            return
        }
        scene.clear()
        val room = h - under
        val px = h * when (size) { LyricsSize.NORMAL -> 0.062f; LyricsSize.LARGE -> 0.078f; LyricsSize.EXTRA_LARGE -> 0.098f }
        fun put(it: View, x: Float, y: Float, width: Float, height: Float) {
            it.layoutParams = LayoutParams(width.toInt(), height.toInt(), Gravity.LEFT or Gravity.TOP).apply { setMargins(x.toInt(), y.toInt(), 0, 0) }
        }
        words.setTextSize(if (style == LyricsAnimation.CRAWL) px * 1.3f else px)
        words.centered = style == LyricsAnimation.CRAWL
        words.cameraDistance = w * CAMERA
        cover.cameraDistance = w * CAMERA
        cover.rotation = 0f
        val pictured = style.cover
        listOf(cover, title, artist).forEach { it.visibility = if (pictured) VISIBLE else GONE }
        if (pictured) {
            val tilted = style == LyricsAnimation.ALBUM
            val side = coverSize(w, h).toFloat()
            val left = w * 0.945f - side
            put(words, w * 0.055f, h * 0.05f, left - w * 0.105f, room - h * 0.05f)
            words.anchor = 0.45f
            words.pivotX = 0f
            words.pivotY = (room - h * 0.05f) / 2f
            words.rotationX = 0f
            words.rotationY = if (tilted) TILT else 0f
            val top = (room - side - h * 0.14f) / 2f + h * 0.02f
            put(cover, left, top, side, side)
            cover.rotationY = if (tilted) -TILT else 0f
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * 0.04f)
            artist.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * 0.032f)
            put(title, left, top + side + h * 0.03f, side, h * 0.055f)
            put(artist, left, top + side + h * 0.088f, side, h * 0.05f)
        } else {
            put(words, w * 0.1f, -room * 0.12f, w * 0.8f, room * 1.12f)
            words.anchor = 0.7f
            words.pivotX = w * 0.4f
            words.pivotY = room * 1.12f
            words.rotationY = 0f
            words.rotationX = CRAWL
        }
        startTurning()
    }

    private fun startTurning() { turnedAt = 0L; removeCallbacks(turn); turnRecord() }

    private fun turnRecord() {
        if (!playing || style != LyricsAnimation.RECORD || !isShown) return
        val now = SystemClock.uptimeMillis()
        if (turnedAt > 0) cover.rotation = (cover.rotation + (now - turnedAt) * DEGREES_PER_MS) % 360f
        turnedAt = now
        postDelayed(turn, TURN_MS)
    }

    override fun onVisibilityChanged(changed: View, visibility: Int) { super.onVisibilityChanged(changed, visibility); if (visibility == VISIBLE) startTurning() }

    override fun onDetachedFromWindow() { removeCallbacks(turn); super.onDetachedFromWindow() }

    private fun text(color: Int, face: Typeface) = TextView(context).apply {
        setTextColor(color)
        typeface = face
        gravity = Gravity.CENTER_HORIZONTAL
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    companion object {
        /** Stands in for words where there are none. */
        const val NOTE = "\u266A"
        private const val TILT = 22f
        private const val CRAWL = 32f
        private const val CAMERA = 3.2f
        private const val TURN_MS = 60L
        private const val DEGREES_PER_MS = 0.02f

        fun coverSize(w: Int, h: Int) = minOf(h * 0.54f, w * 0.33f).toInt().coerceAtLeast(1)
    }
}
