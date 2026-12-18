package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals

class EtaTest {
    @Test fun tenMinutesUntilThreeDoneThenAverage() {
        assertEquals(10 * 60_000L, Eta.perStopMs(30 * 60_000L, 2))
        assertEquals(7 * 60_000L, Eta.perStopMs(21 * 60_000L, 3))
    }

    @Test fun averageIsClamped() {
        assertEquals(Eta.MIN_STOP_MS, Eta.perStopMs(60_000L, 10))
        assertEquals(Eta.MAX_STOP_MS, Eta.perStopMs(300 * 60_000L, 3))
    }

    @Test fun finishAddsDriveAndStops() {
        val drive = Eta.driveMs(3600.0) // 1 h by OSRM = 69 min in the van
        assertEquals(69 * 60_000L, drive)
        assertEquals(1_000L + drive + 4 * 10 * 60_000L, Eta.finishAt(1_000L, drive, 4, Eta.DEFAULT_STOP_MS))
    }

    @Test fun offlineDrivesAtForty() {
        assertEquals(60 * 60_000L, Eta.offlineDriveMs(40_000.0))
    }

    @Test fun readsRoadTime() {
        val json = """{"code":"Ok","routes":[{"distance":142345.6,"duration":9000,"legs":[]}],"waypoints":[]}"""
        assertEquals(DistanceToGo.RoadRoute(142345.6, 9000.0), DistanceToGo.parseRoute(json))
    }
}
