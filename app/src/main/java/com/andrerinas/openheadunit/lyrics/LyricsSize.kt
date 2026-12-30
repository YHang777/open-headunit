package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.utils.DisplayLayoutPolicy

/** The text sizes to choose from. What they come to depends on the card; see [LyricsLayout]. */
enum class LyricsSize {
    NORMAL, LARGE, EXTRA_LARGE;

    companion object {
        val DEFAULT = LARGE.ordinal
        val LABELS = arrayOf("Normal", "Large", "Extra large")
        fun of(value: Int): LyricsSize = values().getOrElse(value) { LARGE }
    }
}

/**
 * Where the lyrics go on Android Auto's song card, in its dp. The shade is [cardWidth] by [height]; the
 * button sits in its lower corner, below the words. The song title starts after it.
 */
data class LyricsLayout(
    val cardWidth: Float, val top: Float, val height: Float, val current: Float, val next: Float, val lines: Int
) {
    companion object {
        const val BUTTON_ROOM = 50f
        private const val CARD_WIDTH = 304f
        private const val MAX_PART = 0.45f
        // Map and media side by side, as on a 6-8" tablet: measured on a real unit. The gap beside the card is
        // black, so reaching a little into it hides any rounding, where falling short would show.
        private const val WIDE_CARD_PART = 0.3035f
        private const val INTO_GAP = 2f
        private const val SMALLEST = 21f

        fun of(size: LyricsSize, screenWidth: Float, screenHeight: Float): LyricsLayout {
            val wide = screenWidth >= DisplayLayoutPolicy.Thresholds.DEFAULT.widescreenW && screenWidth > screenHeight
            // The wide card has its page dots in the top right corner, which the words stay under.
            val card = if (wide) screenWidth * WIDE_CARD_PART + INTO_GAP else minOf(CARD_WIDTH, screenWidth * MAX_PART)
            val top = if (wide) 50f else 16f
            val height = screenHeight * if (wide) 0.62f else 0.55f
            val (current, next, lines) = when (size) {
                LyricsSize.NORMAL -> if (wide) Triple(30f, 23f, 3) else Triple(21f, 15f, 2)
                LyricsSize.LARGE -> if (wide) Triple(40f, 29f, 3) else Triple(30f, 21f, 3)
                LyricsSize.EXTRA_LARGE -> if (wide) Triple(50f, 35f, 4) else Triple(38f, 26f, 3)
            }
            // On a low screen the words shrink, until two rows and the line after them have room.
            val needed = current * 3f + next * 1.5f
            val fit = ((height - top - BUTTON_ROOM) / needed).coerceIn(minOf(1f, SMALLEST / current), 1f)
            return LyricsLayout(card, top, height, current * fit, next * fit, lines)
        }
    }
}
