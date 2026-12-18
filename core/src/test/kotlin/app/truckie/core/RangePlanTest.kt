package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RangePlanTest {
    @Test fun readsTypedRange() {
        assertEquals(330, RangePlan.parseKm(" 330 "))
        assertEquals(330, RangePlan.parseKm("330 km"))
        assertNull(RangePlan.parseKm(""))
        assertNull(RangePlan.parseKm("5"))
        assertNull(RangePlan.parseKm("99999"))
    }

    @Test fun takesOffKmDrivenSinceTyped() {
        assertEquals(280.0, RangePlan.kmLeftNow(330, metresAtSet = 20_000.0, metresNow = 70_000.0), 0.001)
        assertEquals(330.0, RangePlan.kmLeftNow(330, metresAtSet = 20_000.0, metresNow = 10_000.0), 0.001)
        assertEquals(0.0, RangePlan.kmLeftNow(30, 0.0, 90_000.0), 0.001)
    }

    @Test fun lineAfterLastStopAbove30Percent() {
        // 300 km typed: line where it would drop under 90 km. Legs of 100 km count as 110 with the buffer.
        // 300 -> 190 (stop 0) -> 80 (stop 1, under 90): line under stop 0 with 190 left.
        val line = RangePlan.chargeLine(300, 300.0, listOf(100_000.0, 100_000.0, 10_000.0))
        assertEquals(RangePlan.ChargeLine(0, 190.0), line!!.copy(kmLeft = Math.round(line.kmLeft).toDouble()))
    }

    @Test fun noLineWhenEveryStopFits() {
        assertNull(RangePlan.chargeLine(330, 330.0, listOf(10_000.0, 20_000.0, 5_000.0)))
    }

    @Test fun chargeNowWhenAlreadyUnder30Percent() {
        assertEquals(-1, RangePlan.chargeLine(300, 80.0, listOf(1_000.0))!!.afterIndex)
        // Above 30% now, but the next stop takes it under: line above the next stop too.
        assertEquals(-1, RangePlan.chargeLine(300, 100.0, listOf(20_000.0))!!.afterIndex)
    }

    @Test fun kmText() = assertEquals("~98 km left", RangePlan.kmText(97.6))

    @Test fun readsLegDistances() {
        val json = """{"code":"Ok","routes":[{"distance":3000,"duration":300,"legs":[{"distance":1000,"duration":100},{"distance":2000,"duration":200}]}]}"""
        assertEquals(listOf(1000.0, 2000.0), DistanceToGo.parseRoute(json).legMeters)
    }
}
