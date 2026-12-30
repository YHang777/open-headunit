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
                for (rail in listOf(false, true)) {
                    val spot = p.spot(position, k, false, rail, true)!!
                    assertTrue(spot.edge in 1 until w / 2)
                    assertTrue(spot.centre >= spot.height * .6f)
                }
            }
        }
        assertEquals(2 * p.pxPerDp(800, 800, 160), p.pxPerDp(1600, 800, 160), 0.001f)
    }

    @Test fun `off and an unknown picture size draw nothing`() {
        assertNull(p.spot(p.OFF, 1f, false, true, true))
        assertNull(p.spot(p.AUTOMATIC, p.pxPerDp(0, 1280, 160), false, false, false))
    }

    @Test fun `beside a side bar it stands under the clock and covers no icon`() {
        assertTrue(p.hasRail(1280, 750, 160))
        assertFalse(p.hasRail(800, 480, 160))
        assertFalse(p.hasRail(0, 0, 160))
        // Every choice on the bar's side, as the clock ends at 120 dp and the apps start at 242 dp.
        for (position in listOf(p.AUTOMATIC, p.TOP_RIGHT, p.BOTTOM_RIGHT)) {
            val spot = p.spot(position, 1f, false, true, true)!!
            assertTrue(spot.right && !spot.bottom)
            assertTrue(spot.centre - spot.height / 2 > 120 && spot.centre + spot.height / 2 < 242)
            assertTrue(spot.edge + spot.width < 74)
        }
        assertFalse(p.spot(p.AUTOMATIC, 1f, false, true, false)!!.right)
        assertTrue(p.spot(p.TOP_LEFT, 1f, false, true, true)!!.let { !it.right && it.centre < 60 })
        assertTrue(p.spot(p.AUTOMATIC, 1f, false, false, true)!!.bottom)
    }

    @Test fun `mirrored heads-up display swaps the side`() {
        assertFalse(p.spot(p.AUTOMATIC, 1f, false, false, true)!!.right)
        assertTrue(p.spot(p.AUTOMATIC, 1f, true, false, true)!!.right)
        assertFalse(p.spot(p.TOP_RIGHT, 1f, true, false, true)!!.right)
    }

    @Test fun `impossible levels are not shown`() {
        PhoneBattery.report(200); assertNull(PhoneBattery.level.value)
        PhoneBattery.report(0); assertEquals(0, PhoneBattery.level.value)
        PhoneBattery.clear(); assertNull(PhoneBattery.level.value)
        assertEquals(p.DEFAULT, p.sanitize(9))
    }
}
