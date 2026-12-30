package com.andrerinas.openheadunit.lyrics

/**
 * How much earlier than worked out the lyrics come, in ms; below 0 is later. The phone tells its position in whole
 * seconds and nothing about the car's amplifier, so the last bit is for the ear to set.
 */
object LyricsTiming {
    const val STEP_MS = 250
    private const val MOST_MS = 3000
    /** A line takes a moment to fade in, and is read before it is sung. */
    const val LEAD_MS = 250
    const val HOLD_MS = 900L
    val CHOICES = (-MOST_MS..MOST_MS step STEP_MS).toList()

    fun of(ms: Int): Int = ms.coerceIn(-MOST_MS, MOST_MS) / STEP_MS * STEP_MS

    fun label(ms: Int): String = when {
        ms == 0 -> "Normal timing"
        else -> String.format(java.util.Locale.US, "%.2f s %s", kotlin.math.abs(ms) / 1000f, if (ms > 0) "earlier" else "later")
    }
}
