package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.andrerinas.openheadunit.R

/** Lyrics over the whole screen, on a blur of Android Auto, with the music buttons. A tap anywhere else goes back. */
@SuppressLint("ViewConstructor")
class FullLyrics(context: Context) : FrameLayout(context) {
    private val backdrop = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }
    private val lines = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
    private val song = line(0x99FFFFFF.toInt(), false)
    private val current = KaraokeText(context, Color.WHITE, 0x73FFFFFF).apply { style(true) }
    private val next = line(0x99FFFFFF.toInt(), false)
    private val later = line(0x59FFFFFF, false)
    val stage = SongStage(context)
    private var style = LyricsAnimation.POSTER
    private var screenBlur: Bitmap? = null
    private var coverBlur: Bitmap? = null
    val motion = LineMotion(current, listOf(next, later), large = true)
    private var words = Triple("", "", "")
    private var controlsHeight = 0
    /** The room the music buttons take at the bottom. */
    val under get() = controlsHeight
    private var stagePlaced: List<Any>? = null
    /** Is given the key code of the music button pressed. */
    var onKey: (Int) -> Unit = {}
    private val previous = control(IconButton.Icon.PREVIOUS, R.string.lyrics_previous, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    private val play = control(IconButton.Icon.PLAY, R.string.lyrics_play_pause, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    private val skip = control(IconButton.Icon.NEXT, R.string.lyrics_next, KeyEvent.KEYCODE_MEDIA_NEXT)
    private val controls = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    init {
        setBackgroundColor(DARK)
        clipChildren = false
        lines.clipChildren = false
        lines.clipToPadding = false
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        listOf(current, next, later).forEach { lines.addView(it, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) }
        addView(lines, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(stage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(song, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))
        listOf(previous, play, skip).forEach(controls::addView)
        addView(controls)
        isClickable = true
    }

    /** Android Auto's picture, blurred and darkened. */
    fun setPicture(picture: Bitmap?) { screenBlur = picture; showBackdrop() }

    fun setCover(cover: Bitmap, blur: Bitmap?) { stage.setCover(cover); coverBlur = blur; showBackdrop() }

    fun setBlur(blur: Bitmap?) { coverBlur = blur; showBackdrop() }

    fun setBack(how: LyricsAnimation, back: SceneArt.Back) { stage.setBack(how, back); showBackdrop() }

    private fun showBackdrop() {
        if (style.scene && stage.solid) {
            backdrop.setImageDrawable(null)
            @Suppress("DEPRECATION") setBackgroundDrawable(null)
            return
        }
        val picture = if (style.scene) coverBlur else (if (style.cover) coverBlur else null) ?: screenBlur
        backdrop.setImageDrawable(picture?.let { BitmapDrawable(resources, it).apply { isFilterBitmap = true } })
        // One layer over the screen is enough, as each is drawn again with every frame of the map.
        if (picture == null) setBackgroundColor(DARK) else @Suppress("DEPRECATION") setBackgroundDrawable(null)
    }

    fun setStyle(how: LyricsAnimation) {
        style = how
        stage.visibility = if (how.staged) VISIBLE else GONE
        lines.visibility = if (how.staged) GONE else VISIBLE
        song.visibility = if (how.cover || how.scene) GONE else VISIBLE
        showBackdrop()
    }

    fun setPlaying(playing: Boolean) { play.icon = if (playing) IconButton.Icon.PAUSE else IconButton.Icon.PLAY; stage.setPlaying(playing) }

    /** Lines the music buttons up with the corner buttons, which are [size] px and [edge] px from the bottom. */
    fun placeControls(size: Int, edge: Int) {
        val middle = size * 5 / 4
        listOf(previous, play, skip).forEach {
            val across = if (it === play) middle else size
            it.layoutParams = LinearLayout.LayoutParams(across, across).apply { setMargins(size / 5, 0, size / 5, 0) }
        }
        controls.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = (edge - (middle - size) / 2).coerceAtLeast(0) }
        controlsHeight = edge + middle
    }

    private fun control(icon: IconButton.Icon, name: Int, key: Int) = IconButton(context, icon).apply {
        contentDescription = context.getString(name)
        plain = true
        setOnClickListener { onKey(key) }
    }

    fun setSong(name: String, singer: String) {
        song.text = listOf(name, singer).filter(String::isNotEmpty).joinToString("  ·  ")
        stage.setSong(name, singer)
    }

    fun show(line: String, following: String, after: String) { words = Triple(line, following, after) }

    /** Sizes the words for a screen of [w] by [h] px: as large as the line allows, around the size chosen. */
    fun fit(size: LyricsSize, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        song.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * 0.036f)
        song.setPadding((w * SIDE).toInt(), (h * 0.05f).toInt(), (w * SIDE).toInt(), 0)
        if (style.staged) {
            val placed = listOf(style, size, w, h, controlsHeight)
            if (placed != stagePlaced) { stagePlaced = placed; stage.place(style, size, w, h, controlsHeight); showBackdrop() }
            return
        }
        val side = (w * SIDE).toInt()
        val room = w - 2 * side
        val base = minOf(h * when (size) { LyricsSize.NORMAL -> 0.095f; LyricsSize.LARGE -> 0.13f; LyricsSize.EXTRA_LARGE -> 0.17f }, w * 0.16f)
        val (line, following, after) = words
        val text = current.paint
        fun widthAt(px: Float): Float { text.textSize = px; return text.measureText(line) }
        // A short line grows until it fills its row; a long one takes two or three rows, smaller if it must.
        val whole = room / widthAt(100f).coerceAtLeast(1f) * 100f
        val px = if (whole >= base) minOf(whole, base * GROW)
            else generateSequence(base) { it * 0.94f }.first { it <= h * 0.05f || widthAt(it) <= room * 2.6f && rows(widthAt(it), room) * it * 1.3f <= h * 0.5f }
        current.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        current.text = Lyrics.balanced(line, room.toFloat(), current.paint::measureText)
        next.text = following
        later.text = after
        listOf(next, later).forEach { it.setTextSize(TypedValue.COMPLEX_UNIT_PX, base * 0.5f) }
        next.setPadding(0, (h * 0.05f).toInt(), 0, 0)
        later.setPadding(0, (h * 0.02f).toInt(), 0, 0)
        val edge = (h * 0.13f).toInt()
        val under = maxOf(edge, controlsHeight + (h * 0.02f).toInt())
        lines.setPadding(side, edge, side, under)
        var used = edge + under
        listOf(current, next, later).forEach {
            it.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            used += it.measuredHeight
            it.visibility = if (it.text.isNotEmpty() && (it === current || used <= h)) VISIBLE else GONE
        }
    }

    private fun rows(width: Float, room: Int) = kotlin.math.ceil(width / room).toInt().coerceAtLeast(1)

    private fun line(color: Int, bold: Boolean) = TextView(context).apply { setTextColor(color); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; style(bold) }

    private fun TextView.style(bold: Boolean) {
        gravity = Gravity.CENTER_HORIZONTAL
        includeFontPadding = false
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private companion object {
        const val SIDE = 0.07f
        const val GROW = 1.35f
        const val DARK = 0xFF101216.toInt() // Until there is a picture, or where it cannot be read.
    }
}
