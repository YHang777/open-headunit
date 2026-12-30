package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.utils.DisplayLayoutPolicy

/** The text sizes to choose from. What they come to depends on the card; see [LyricsLayout]. */
enum class LyricsSize {
    NORMAL, LARGE, EXTRA_LARGE;

    companion object {
        val DEFAULT = LARGE.ordinal
        fun of(value: Int): LyricsSize = values().getOrElse(value) { LARGE }
    }
}

/**
 * Where the lyrics go on Android Auto's song card, in its dp. [height] is the shaded part of the picture;
 * the button sits at its end. The song title starts below that.
 */
data class LyricsLayout(
    val cardWidth: Float, val top: Float, val current: Float, val next: Float,
    val lines: Int, val showLater: Boolean, val height: Float
) {
    companion object {
        private const val CARD_WIDTH = 304f
        private const val MAX_PART = 0.45f
        // Map and media side by side, as on a 6-8" tablet: measured on a 1360 x 795 dp unit.
        private const val WIDE_CARD_PART = 0.28f
        private const val PICTURE = 0.55f

        fun of(size: LyricsSize, screenWidth: Float, screenHeight: Float): LyricsLayout {
            val wide = screenWidth >= DisplayLayoutPolicy.Thresholds.DEFAULT.widescreenW && screenWidth > screenHeight
            // The wide card has its page dots in the top right corner, which the words stay under.
            val full = if (wide) {
                val card = screenWidth * WIDE_CARD_PART
                when (size) {
                    LyricsSize.NORMAL -> LyricsLayout(card, 46f, 30f, 22f, 2, true, 220f)
                    LyricsSize.LARGE -> LyricsLayout(card, 46f, 42f, 28f, 3, true, 320f)
                    LyricsSize.EXTRA_LARGE -> LyricsLayout(card, 46f, 54f, 34f, 4, true, 435f)
                }
            } else {
                val card = minOf(CARD_WIDTH, screenWidth * MAX_PART)
                when (size) {
                    LyricsSize.NORMAL -> LyricsLayout(card, 16f, 21f, 15f, 2, true, 150f)
                    LyricsSize.LARGE -> LyricsLayout(card, 16f, 30f, 21f, 3, true, 225f)
                    LyricsSize.EXTRA_LARGE -> LyricsLayout(card, 16f, 38f, 26f, 4, false, 275f)
                }
            }
            // On a low screen the words shrink, to stay off the song title.
            val fit = if (screenHeight <= 0) 1f else (screenHeight * PICTURE / full.height).coerceIn(SMALLEST / full.current, 1f)
            return full.copy(current = full.current * fit, next = full.next * fit, height = full.height * fit)
        }

        private const val SMALLEST = 21f
    }
}
