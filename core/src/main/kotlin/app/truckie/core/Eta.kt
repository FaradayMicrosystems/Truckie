package app.truckie.core

/**
 * 1.19: estimated time to finish the run = driving time to go (OSRM, through every to-do stop in
 * order) + time spent at each stop still to do.
 *
 * 1.19.2 (Aurora): a flat 10 min at every stop still to do (1.19 used today's average, 5 min to start).
 * OSRM's free server has no traffic and assumes a car, so the drive part is stretched by 15% for a van.
 * Offline (no road route) the straight-line distance is driven at 40 km/h.
 */
object Eta {
    const val STOP_MS = 10 * 60_000L
    const val VAN_FACTOR = 1.15
    const val OFFLINE_KMH = 40.0

    /** Road seconds from OSRM, stretched for a van. */
    fun driveMs(roadSeconds: Double): Long = (roadSeconds * VAN_FACTOR * 1000).toLong()

    /** Driving time guess from a distance alone (offline). */
    fun offlineDriveMs(meters: Double): Long = (meters / (OFFLINE_KMH / 3.6) * 1000).toLong()

    /** Wall-clock time the run should be done. */
    fun finishAt(nowMs: Long, driveMs: Long, openStops: Int): Long =
        nowMs + driveMs + openStops * STOP_MS
}
