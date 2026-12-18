package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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

    // 1.20.1: pin the formatted finish time against a fixed Brisbane clock (UTC+10, no daylight saving).
    private val brisbane = java.time.ZoneId.of("Australia/Brisbane")
    private val au = java.util.Locale("en", "AU")
    private fun at(h: Int, m: Int) = java.time.ZonedDateTime.of(2026, 12, 18, h, m, 0, 0, brisbane).toInstant().toEpochMilli()

    @Test fun textIsInTheZoneGivenAndAfterNow() {
        val now = at(13, 9)
        // 30 min road time (34.5 with the van factor) + 3 stops x 10 min = 64.5 min -> 2:13:30 pm
        val finish = Eta.finishAt(now, Eta.driveMs(1800.0), 3, Eta.DEFAULT_STOP_MS)
        val text = Eta.text(finish, now, brisbane, au)
        assertTrue(text.startsWith("Done ~2:13"), text)
        assertTrue(text.endsWith(" · 1:05 left"), text)
        assertTrue(finish > now)
    }

    @Test fun textNeverShowsAPastTime() {
        val now = at(13, 9)
        val text = Eta.text(at(12, 4), now, brisbane, au)
        assertTrue(text.startsWith("Done ~1:09"), text)
        assertTrue(text.endsWith("0:00 left"), text)
    }

    @Test fun finishIgnoresNegativeParts() {
        assertEquals(5_000L, Eta.finishAt(5_000L, -60_000L, -2, -1L))
    }

    @Test fun offlineDrivesAtForty() {
        assertEquals(60 * 60_000L, Eta.offlineDriveMs(40_000.0))
    }

    @Test fun readsRoadTime() {
        val json = """{"code":"Ok","routes":[{"distance":142345.6,"duration":9000,"legs":[]}],"waypoints":[]}"""
        assertEquals(DistanceToGo.RoadRoute(142345.6, 9000.0), DistanceToGo.parseRoute(json))
    }
}
