package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals

class WorkHistoryTest {
    private fun shift(id: Long, date: String, start: Long, metres: Double, end: Long? = start + 1) = WorkShift(id, date, start, end, metres)

    @Test fun sameDateShowsOneTotalButKeepsEveryRow() {
        val rows = listOf(
            shift(1, "2026-12-14", 100, 50_000.0),
            shift(2, "2026-12-15", 300, 20_000.0),
            shift(3, "2026-12-15", 200, 12_500.0),
        )
        val days = WorkHistory.byDate(rows, mapOf("2026-12-15" to 9, "2026-12-14" to 4))
        assertEquals(listOf("2026-12-15", "2026-12-14"), days.map { it.date })
        assertEquals(32.5, days[0].km, 1e-9)
        assertEquals(listOf(3L, 2L), days[0].shifts.map { it.id }) // oldest first, both kept
        assertEquals(9, days[0].stopsDone)
        assertEquals(82.5, WorkHistory.totalKm(days), 1e-9)
    }

    @Test fun dayWithTicksButNoShiftStillShows() {
        val days = WorkHistory.byDate(emptyList(), mapOf("2026-12-13" to 3, "2026-12-12" to 0))
        assertEquals(listOf("2026-12-13"), days.map { it.date })
        assertEquals(0.0, days[0].km)
    }

    @Test fun deliveriesFromDropsTableAndPerHour() {
        val h = 3_600_000L
        val rows = listOf(
            shift(1, "2026-12-18", 0, 10_000.0, end = 2 * h),
            shift(2, "2026-12-18", 3 * h, 10_000.0, end = null), // still on
            shift(3, "2026-12-10", 0, 5_000.0, end = 4 * h),
        )
        val days = WorkHistory.byDate(
            rows,
            doneByDate = mapOf("2026-12-18" to 22, "2026-12-10" to 12),
            deliveriesByDate = mapOf("2026-12-18" to 20),
            dropsSince = "2026-12-17",
        )
        val today = days.first { it.date == "2026-12-18" }
        assertEquals(20, today.deliveries)
        assertEquals(20, today.dropsShown)
        assertEquals(4 * h, today.shiftMs(now = 5 * h)) // 2 h + 2 h of the open shift
        assertEquals(5.0, today.perHour(now = 5 * h)!!, 1e-9)

        val old = days.first { it.date == "2026-12-10" }
        assertEquals(null, old.deliveries) // before the drops table: unknown, not 0
        assertEquals(12, old.dropsShown) // falls back to stops ticked off
        assertEquals(3.0, old.perHour(now = 5 * h)!!, 1e-9)
    }

    @Test fun dayAfterDropsStartWithNoDeliveriesIsZero() {
        val days = WorkHistory.byDate(listOf(shift(1, "2026-12-19", 0, 1.0, end = 60_000)), emptyMap(), emptyMap(), "2026-12-18")
        assertEquals(0, days[0].deliveries)
        assertEquals(null, days[0].perHour(now = 0)) // 1 minute on shift: too short to say
    }
}
