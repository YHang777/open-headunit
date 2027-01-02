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

    /** [text] holds what the arrows set for single songs, the last one at the end. */
    private fun read(text: String) = text.split(';').mapNotNull { one ->
        val (key, ms) = one.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
        key to (ms.toIntOrNull() ?: return@mapNotNull null)
    }

    private fun key(title: String, artist: String) = "%08x%08x".format(java.util.Locale.US, title.hashCode(), artist.hashCode())

    fun ofSong(text: String, title: String, artist: String): Int? = key(title, artist).let { key -> read(text).lastOrNull { it.first == key }?.second }

    fun withSong(text: String, title: String, artist: String, ms: Int): String = key(title, artist).let { key ->
        (read(text).filter { it.first != key } + (key to of(ms))).takeLast(MOST_SONGS).joinToString(";") { "${it.first}=${it.second}" }
    }

    /** For songs never set: the middle of the last three that were, so that one odd song does not shift all others. */
    fun usual(text: String): Int {
        val last = read(text).takeLast(3).map { it.second }.sorted()
        return of(when (last.size) { 0 -> 0; 2 -> (last[0] + last[1]) / 2; else -> last[last.size / 2] })
    }

    private const val MOST_SONGS = 300

    fun label(ms: Int): String = when {
        ms == 0 -> "Normal timing"
        else -> String.format(java.util.Locale.US, "%.2f s %s", kotlin.math.abs(ms) / 1000f, if (ms > 0) "earlier" else "later")
    }
}
