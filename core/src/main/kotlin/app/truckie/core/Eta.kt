package app.truckie.core

/**
 * 1.19: estimated time to finish the run = driving time to go (OSRM, through every to-do stop in
 * order) + time spent at each stop still to do.
 *
 * 1.19.2 (Aurora): 10 min at every stop still to do until 3 stops are ticked off today, then today's
 * real average (stop time / stops done, kept between 2 and 30 min so one long lunch can't wreck it).
 * Aurora would rather it overestimate.
 * OSRM's free server has no traffic and assumes a car, so the drive part is stretched by 15% for a van.
 * Offline (no road route) the straight-line distance is driven at 40 km/h.
 */
object Eta {
    const val DEFAULT_STOP_MS = 10 * 60_000L
    const val AVERAGE_AFTER = 3
    const val MIN_STOP_MS = 2 * 60_000L
    const val MAX_STOP_MS = 30 * 60_000L

    /** Time allowed per stop: 10 min until 3 are done today, then today's average. */
    fun perStopMs(stoppedMs: Long, stopsDone: Int): Long =
        if (stopsDone < AVERAGE_AFTER) DEFAULT_STOP_MS
        else (stoppedMs / stopsDone).coerceIn(MIN_STOP_MS, MAX_STOP_MS)
    const val VAN_FACTOR = 1.15
    const val OFFLINE_KMH = 40.0

    /** Road seconds from OSRM, stretched for a van. */
    fun driveMs(roadSeconds: Double): Long = (roadSeconds * VAN_FACTOR * 1000).toLong()

    /** Driving time guess from a distance alone (offline). */
    fun offlineDriveMs(meters: Double): Long = (meters / (OFFLINE_KMH / 3.6) * 1000).toLong()

    /** Wall-clock time the run should be done. */
    fun finishAt(nowMs: Long, driveMs: Long, openStops: Int, perStopMs: Long): Long =
        nowMs + driveMs + openStops * perStopMs
}
