package com.andrerinas.openheadunit.lyrics

/**
 * How far the speakers are behind the phone. What waits to be played dips while the link is silent although the sound
 * goes on, so the most of the last seconds tells the delay. It can be more than the reserve that was
 * set, after a dropout, or less, so the reserve only stands in until there is a reading.
 */
internal class MusicDelay {
    private val slots = LongArray(SLOTS)
    private var slot = -1L

    fun update(reserveMs: Long, waitingMs: Long, nowMs: Long): Long {
        val now = nowMs / SLOT_MS
        if (slot < 0 || now - slot >= SLOTS) slots.fill(0) else for (passed in slot + 1..now) slots[(passed % SLOTS).toInt()] = 0
        slot = now
        val at = (now % SLOTS).toInt()
        slots[at] = maxOf(slots[at], waitingMs)
        return (slots.maxOrNull() ?: 0).takeIf { it > 0 } ?: reserveMs
    }

    private companion object { const val SLOTS = 6; const val SLOT_MS = 1000L }
}
