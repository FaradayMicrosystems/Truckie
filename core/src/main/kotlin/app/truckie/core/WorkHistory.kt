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
) {
    val metres: Double get() = shifts.sumOf { it.metres }
    val km: Double get() = metres / 1000.0
}

object WorkHistory {
    /** Groups shift rows by date, newest date first. Days with ticked stops but no shift still show. */
    fun byDate(shifts: List<WorkShift>, doneByDate: Map<String, Int>): List<WorkDay> {
        val grouped = shifts.groupBy { it.date }
        return (grouped.keys + doneByDate.filterValues { it > 0 }.keys)
            .distinct()
            .sortedDescending()
            .map { d -> WorkDay(d, grouped[d].orEmpty().sortedBy { it.start }, doneByDate[d] ?: 0) }
    }

    /** All of it, for the line at the top. */
    fun totalKm(days: List<WorkDay>): Double = days.sumOf { it.km }
}
