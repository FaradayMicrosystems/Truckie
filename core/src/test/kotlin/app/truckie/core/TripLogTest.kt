package app.truckie.core

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TripLogTest {
    private val zone = ZoneId.of("Australia/Sydney")
    private val home = LatLng(-33.8688, 151.2093)
    /** 2026-12-14 08:00 in Sydney (UTC+11). */
    private val t0 = 1_797_195_600_000L

    private fun north(m: Double) = LatLng(home.lat + m / 111_195.0, home.lng)
    private fun fix(m: Double, sec: Long, kmh: Double? = null, acc: Float = 8f) =
        Fix(north(m), t0 + sec * 1000, acc, kmh?.let { (it / 3.6).toFloat() })

    private fun run(vararg fixes: Fix): DayLog {
        val t = TripTracker(zone)
        var day: DayLog? = null
        fixes.forEach { f -> t.onFix(f)?.let { s -> day = (day ?: DayLog(s.date)) + s } }
        return day!!
    }

    @Test fun countsDistanceAndDrivingTime() {
        // 1 km at 36 km/h, a reading every 10 s.
        val d = run(*Array(11) { fix(it * 100.0, it * 10L, 36.0) })
        assertEquals(1000.0, d.metres, 1.0)
        assertEquals(100_000, d.drivingMs)
        assertEquals("2026-12-14", d.date)
        assertEquals(36, d.averageKmh!!.toInt().let { if (it == 35) 36 else it })
    }

    @Test fun parkedJitterAddsNothing() {
        // Parked for 10 minutes, readings wobbling ±15 m.
        val d = run(*Array(60) { fix(if (it % 2 == 0) 0.0 else 15.0, it * 10L, 0.5) })
        assertEquals(0.0, d.metres)
        assertEquals(0, d.drivingMs)
        assertEquals(0, d.stoppedMs) // not counted before the first drive
    }

    @Test fun ignoresInaccurateReadings() {
        val d = run(fix(0.0, 0, 0.0), fix(500.0, 30, 60.0, acc = 50f), fix(0.0, 60, 0.0))
        assertEquals(0.0, d.metres)
    }

    @Test fun ignoresGlitchJumps() {
        // 5 km in 10 s is 1800 km/h: a glitch.
        val d = run(fix(0.0, 0, 30.0), fix(5000.0, 10, 30.0), fix(100.0, 20, 36.0))
        assertEquals(100.0, d.metres, 1.0)
    }

    @Test fun stopBetweenDrivesCountsAsTimeStopped() {
        val drive1 = Array(6) { fix(it * 100.0, it * 10L, 36.0) }          // 0..50 s, to 500 m
        val parked = Array(18) { fix(500.0 + (it % 3), 60L + it * 10, 0.0) } // 60..230 s
        val drive2 = Array(5) { fix(600.0 + it * 100, 240L + it * 10, 36.0) } // 240..280 s
        val d = run(*drive1, *parked, *drive2)
        assertEquals(1, d.stops)
        assertEquals(180_000, d.stoppedMs) // 50 s -> 230 s still; 230 -> 240 is driving off
        assertEquals(1000.0, d.metres, 1.0)
        assertEquals(t0 + 280_000, d.lastMoveAt)
        assertEquals(t0 + 10_000, d.firstMoveAt)
    }

    @Test fun shortHoldUpIsNotAStop() {
        val d = run(fix(0.0, 0, 36.0), fix(100.0, 10, 36.0), fix(100.0, 40, 0.0), fix(200.0, 50, 36.0))
        assertEquals(0, d.stops)
        assertEquals(30_000, d.stoppedMs)
    }

    @Test fun slowCrawlStillAddsUp() {
        // 5 km/h in traffic: 7 m per reading, counted once it passes 25 m.
        val d = run(*Array(41) { fix(it * 7.0, it * 5L, 5.0) })
        assertTrue(d.metres in 250.0..280.0, "metres ${d.metres}")
    }

    @Test fun longGapKeepsDistanceButNoTime() {
        val d = run(fix(0.0, 0, 50.0), fix(100.0, 10, 50.0), fix(3100.0, 310, 50.0))
        assertEquals(3100.0, d.metres, 2.0)
        assertEquals(10_000, d.drivingMs)
    }

    @Test fun newDayStartsFresh() {
        val t = TripTracker(zone)
        t.onFix(fix(0.0, 0, 36.0)); t.onFix(fix(100.0, 10, 36.0))
        val nextDay = t.onFix(fix(200.0, 24 * 3600L, 36.0))!!
        assertEquals("2026-12-15", nextDay.date)
        assertEquals(0.0, nextDay.metres)
    }

    @Test fun noAccuracyIsIgnored() {
        assertNull(TripTracker(zone).onFix(Fix(home, t0, null, 0f)))
    }

    @Test fun summaryText() {
        val d = DayLog("2026-12-14", metres = 84_200.0, drivingMs = 11_520_000, stoppedMs = 3_900_000, stops = 31, stopsDone = 28)
        val s = TripText.summary(d, "Sun 14 Dec")
        assertTrue("Driven: 84.2 km" in s)
        assertTrue("Driving time: 3 h 12 min" in s)
        assertTrue("Time stopped: 1 h 05 min (31 stops of 2 min+)" in s)
        assertTrue("Stops ticked off in Truckie: 28" in s)
    }
}
