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
}
