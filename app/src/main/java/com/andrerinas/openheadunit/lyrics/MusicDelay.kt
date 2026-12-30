package com.andrerinas.openheadunit.lyrics

/**
 * How far the speakers are behind the phone. What waits to be played dips while the link is silent although the sound
 * goes on, so the most of the last seconds tells the delay. After a dropout it is more than the reserve that was set.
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
        return maxOf(reserveMs, slots.maxOrNull() ?: 0)
    }

    private companion object { const val SLOTS = 6; const val SLOT_MS = 1000L }
}
