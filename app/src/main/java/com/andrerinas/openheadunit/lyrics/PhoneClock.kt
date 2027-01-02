package com.andrerinas.openheadunit.lyrics

/**
 * Turns the phone's clock into this unit's. A message can come late over a weak link but never early, so the quickest
 * of the last minutes tells how far apart the clocks are. It is forgotten in time, as no two clocks run quite alike.
 */
class PhoneClock {
    private var quickest = Long.MAX_VALUE
    private var before = Long.MAX_VALUE
    private var since = 0L

    /** What [phoneMs], sent in a message that came at [arrivedMs], is here. */
    fun here(phoneMs: Long, arrivedMs: Long): Long {
        if (quickest == Long.MAX_VALUE) since = arrivedMs
        else if (arrivedMs - since > SPAN_MS) { before = quickest; quickest = Long.MAX_VALUE; since = arrivedMs }
        quickest = minOf(quickest, arrivedMs - phoneMs)
        return phoneMs + minOf(quickest, before)
    }

    private companion object { const val SPAN_MS = 300_000L }
}
