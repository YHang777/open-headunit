package com.andrerinas.openheadunit.view

import com.andrerinas.openheadunit.aap.PhoneBattery
import org.junit.Assert.*
import org.junit.Test

class PhoneBatteryPlacementTest {
    private val p = PhoneBatteryPlacement

    @Test fun `spot scales with density and screen size and stays on screen`() {
        for ((w, picture, dpi) in listOf(Triple(1280, 1280, 160), Triple(1024, 1280, 160), Triple(1920, 1920, 240), Triple(800, 800, 140))) {
            val k = p.pxPerDp(w, picture, dpi)
            for (position in 1..4) {
                val spot = p.spot(position, k, false)!!
                assertTrue(spot.edge in 1 until w / 2)
                assertTrue(spot.centre >= spot.textPx * .75f)
            }
        }
        assertEquals(2 * p.pxPerDp(800, 800, 160), p.pxPerDp(1600, 800, 160), 0.001f)
    }

    @Test fun `off and an unknown picture size draw nothing`() {
        assertNull(p.spot(p.OFF, 1f, false))
        assertNull(p.spot(p.BESIDE_ICON, p.pxPerDp(0, 1280, 160), false))
    }

    @Test fun `mirrored heads-up display swaps the side`() {
        assertFalse(p.spot(p.BESIDE_ICON, 1f, false)!!.right)
        assertTrue(p.spot(p.BESIDE_ICON, 1f, true)!!.right)
        assertFalse(p.spot(p.TOP_RIGHT, 1f, true)!!.right)
    }

    @Test fun `impossible levels are not shown`() {
        PhoneBattery.report(200); assertNull(PhoneBattery.level.value)
        PhoneBattery.report(0); assertEquals(0, PhoneBattery.level.value)
        PhoneBattery.clear(); assertNull(PhoneBattery.level.value)
        assertEquals(p.DEFAULT, p.sanitize(9))
    }
}
