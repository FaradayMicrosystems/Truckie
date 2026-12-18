package app.truckie.core

/**
 * Time left on the run, shown as "1:06 left" in the shift readout (main screen and map bar).
 *
 * 1.20.2 (Aurora): no clock time any more, only time left = driving time to go (OSRM, through every
 * to-do stop in order) + a flat 15 min per stop still to do. (1.19-1.20.1 showed "Done ~2:15 pm",
 * which Aurora saw wrong three times; 1.19.2's today's-average per stop is gone too.)
 * OSRM's free server has no traffic and assumes a car, so the drive part is stretched by 15% for a van.
 * Offline (no road route) the straight-line distance is driven at 40 km/h.
 */
object Eta {
    const val STOP_MS = 15 * 60_000L
    const val VAN_FACTOR = 1.15
    const val OFFLINE_KMH = 40.0

    /** Road seconds from OSRM, stretched for a van. */
    fun driveMs(roadSeconds: Double): Long = (roadSeconds * VAN_FACTOR * 1000).toLong()

    /** Driving time guess from a distance alone (offline). */
    fun offlineDriveMs(meters: Double): Long = (meters / (OFFLINE_KMH / 3.6) * 1000).toLong()

    /** 1.20.2: drive time measured at [measuredAt], less the time driven since, down to 0 (until the next fetch). */
    fun driveLeftMs(driveMs: Long, measuredAt: Long, nowMs: Long): Long =
        (driveMs - (nowMs - measuredAt).coerceAtLeast(0)).coerceAtLeast(0)

    /** Drive time to go plus 15 min for each open stop. Never negative. */
    fun leftMs(driveMs: Long, openStops: Int): Long =
        driveMs.coerceAtLeast(0) + openStops.coerceAtLeast(0) * STOP_MS

    /** "1:06 left" (hours:minutes, rounded up so it never under-promises). */
    fun text(leftMs: Long): String {
        val min = (leftMs.coerceAtLeast(0) + 59_999) / 60_000
        return "%d:%02d left".format(min / 60, min % 60)
    }
}
