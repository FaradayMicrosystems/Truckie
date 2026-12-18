package app.truckie.core

/**
 * 1.17: the Work history tab. One row per shift (Start/Continue to End shift, or the 3 h auto-end),
 * with its date and GPS km, read from the shift log. Never from the stop list.
 *
 * Saved rows are never merged or rewritten: two shifts on one date stay two rows. The tab only
 * SHOWS one total per date; tap it to see that day's shifts.
 */
data class WorkShift(
    val id: Long,
    /** Local date the shift started, "2026-12-15". */
    val date: String,
    val start: Long,
    /** Null while the shift is still on. */
    val end: Long?,
    val metres: Double,
)

data class WorkDay(
    val date: String,
    /** Oldest first. */
    val shifts: List<WorkShift>,
    /** Stops ticked off that day. A removed stop was never ticked, so it never counts. */
    val stopsDone: Int,
    /**
     * 1.20: deliveries (drops) ticked off that day, pickups left out. Null for days before 1.20,
     * when only stops ticked off were counted.
     */
    val deliveries: Int? = null,
) {
    val metres: Double get() = shifts.sumOf { it.metres }
    val km: Double get() = metres / 1000.0

    /** Time on shift that day: each shift's start to end (a shift still on counts to [now]). */
    fun shiftMs(now: Long): Long = shifts.sumOf { ((it.end ?: now) - it.start).coerceAtLeast(0) }

    /** What Work history counts: deliveries from 1.20 on, stops ticked off (pickups included) before that. */
    val dropsShown: Int get() = deliveries ?: stopsDone

    /** [dropsShown] per hour on shift, or null under 6 minutes on shift. */
    fun perHour(now: Long): Double? {
        val ms = shiftMs(now)
        if (ms < 6 * 60_000L) return null
        return dropsShown / (ms / 3_600_000.0)
    }
}

object WorkHistory {
    /** Groups shift rows by date, newest date first. Days with ticked stops but no shift still show. */
    fun byDate(
        shifts: List<WorkShift>,
        doneByDate: Map<String, Int>,
        deliveriesByDate: Map<String, Int> = emptyMap(),
        /** First day of the drops table (1.20 install), "2026-12-18"; days from then on count 0, not unknown. */
        dropsSince: String? = null,
    ): List<WorkDay> {
        val grouped = shifts.groupBy { it.date }
        return (grouped.keys + doneByDate.filterValues { it > 0 }.keys)
            .distinct()
            .sortedDescending()
            .map { d ->
                val deliveries = deliveriesByDate[d] ?: if (dropsSince != null && d >= dropsSince) 0 else null
                WorkDay(d, grouped[d].orEmpty().sortedBy { it.start }, doneByDate[d] ?: 0, deliveries)
            }
    }

    /** All of it, for the line at the top. */
    fun totalKm(days: List<WorkDay>): Double = days.sumOf { it.km }
}
