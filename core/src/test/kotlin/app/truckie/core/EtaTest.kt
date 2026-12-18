package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals

class EtaTest {
    @Test fun vanTakesFifteenPercentLonger() {
        assertEquals(69 * 60_000L, Eta.driveMs(3600.0)) // 1 h by OSRM = 69 min in the van
    }

    @Test fun offlineDrivesAtForty() {
        assertEquals(60 * 60_000L, Eta.offlineDriveMs(40_000.0))
    }

    @Test fun leftIsDrivePlusFifteenPerStop() {
        // 30 min road (34.5 min in the van) + 2 stops x 15 = 64.5 min
        assertEquals(64 * 60_000L + 30_000L, Eta.leftMs(Eta.driveMs(1800.0), 2))
        assertEquals(0L, Eta.leftMs(-5_000L, -1))
    }

    @Test fun driveCountsDownBetweenFetches() {
        val t0 = 1_000_000L
        assertEquals(20 * 60_000L, Eta.driveLeftMs(30 * 60_000L, t0, t0 + 10 * 60_000L))
        assertEquals(0L, Eta.driveLeftMs(30 * 60_000L, t0, t0 + 45 * 60_000L))
        assertEquals(30 * 60_000L, Eta.driveLeftMs(30 * 60_000L, t0, t0 - 5_000L)) // clock went back: no change
    }

    @Test fun textIsHoursAndMinutesLeftRoundedUp() {
        assertEquals("1:05 left", Eta.text(64 * 60_000L + 30_000L))
        assertEquals("0:15 left", Eta.text(15 * 60_000L))
        assertEquals("3:00 left", Eta.text(180 * 60_000L))
        assertEquals("0:00 left", Eta.text(-1L))
    }

    @Test fun readsRoadTime() {
        val json = """{"code":"Ok","routes":[{"distance":142345.6,"duration":9000,"legs":[]}],"waypoints":[]}"""
        assertEquals(DistanceToGo.RoadRoute(142345.6, 9000.0), DistanceToGo.parseRoute(json))
    }
}
