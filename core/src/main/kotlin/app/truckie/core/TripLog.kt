package app.truckie.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

/**
 * 1.16: the end-of-day summary. Built only from GPS, never from the stop list, so deleting or
 * clearing stops can't lose it. The app keeps it in its own database (TripLogDb).
 */
data class DayLog(
    /** Local date, "2026-12-14". */
    val date: String,
    val metres: Double = 0.0,
    val drivingMs: Long = 0,
    /** Time stood still between the day's first and last drive (not before you set off or after you park up). */
    val stoppedMs: Long = 0,
    /** How many times the vehicle stood still for 2 minutes or more. */
    val stops: Int = 0,
    /** Wall-clock time of the first and last movement of the day. */
    val firstMoveAt: Long? = null,
    val lastMoveAt: Long? = null,
    val topSpeedMps: Float = 0f,
    /** Stops ticked off in Truckie that day: logged as they happen, so they survive deleting the stops. */
    val stopsDone: Int = 0,
) {
    val km: Double get() = metres / 1000.0

    /** Average speed while moving, km/h; null with too little driving to say. */
    val averageKmh: Double? get() = if (drivingMs < 60_000) null else km / (drivingMs / 3_600_000.0)

    operator fun plus(s: TripStep): DayLog = copy(
        metres = metres + s.metres,
        drivingMs = drivingMs + s.drivingMs,
        stoppedMs = stoppedMs + s.stoppedMs,
        stops = stops + s.stops,
        firstMoveAt = firstMoveAt ?: s.movedAt,
        lastMoveAt = s.movedAt ?: lastMoveAt,
        topSpeedMps = max(topSpeedMps, s.speedMps ?: 0f),
    )

    val isEmpty: Boolean get() = metres < 1 && drivingMs == 0L && stopsDone == 0

    companion object {
        fun sum(days: List<DayLog>, label: String): DayLog = days.fold(DayLog(label)) { a, d ->
            a.copy(
                metres = a.metres + d.metres, drivingMs = a.drivingMs + d.drivingMs, stoppedMs = a.stoppedMs + d.stoppedMs,
                stops = a.stops + d.stops, topSpeedMps = max(a.topSpeedMps, d.topSpeedMps), stopsDone = a.stopsDone + d.stopsDone,
            )
        }
    }
}

/** What one GPS reading adds to its day. [point] is set when the reading should be kept in the track. */
data class TripStep(
    val date: String,
    val metres: Double = 0.0,
    val drivingMs: Long = 0,
    val stoppedMs: Long = 0,
    val stops: Int = 0,
    val movedAt: Long? = null,
    val speedMps: Float? = null,
    val point: Fix? = null,
)

/**
 * Turns raw GPS readings into distance and time, ignoring GPS jitter:
 *  - readings less accurate than ±30 m are dropped;
 *  - distance only counts once you've moved 25 m (or the reading's own accuracy, if worse) from the
 *    last counted point, so a parked phone wandering a few metres adds nothing;
 *  - jumps faster than 250 km/h are dropped as glitches;
 *  - a gap of more than 3 minutes between readings (GPS lost, logging off) counts no time, only the
 *    distance if you clearly moved (a tunnel).
 * Fix.timeMillis must be wall-clock time (System.currentTimeMillis), so days split at local midnight.
 */
class TripTracker(private val zone: ZoneId = ZoneId.systemDefault()) {
    companion object {
        const val MAX_ACCURACY_M = 30f
        const val MIN_MOVE_M = 25.0
        /** 7 km/h, the same "moving" line as auto-complete on arrival. */
        const val MOVING_MPS = 2.0f
        const val MAX_GAP_MS = 3 * 60_000L
        const val MAX_SPEED_MPS = 70.0
        const val STOP_MIN_MS = 2 * 60_000L
    }

    private var day: String? = null
    private var anchor: Fix? = null
    private var last: Fix? = null
    private var movedToday = false
    private var stillMs = 0L

    fun dateOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()

    /** True while standing still (no movement for the last reading or more). */
    val isStill: Boolean get() = stillMs > 0

    /** Returns what [f] adds to the log, or null if it was ignored. */
    fun onFix(f: Fix): TripStep? {
        val acc = f.accuracyM ?: return null
        if (acc > MAX_ACCURACY_M) return null
        val date = dateOf(f.timeMillis)
        val a = anchor
        val l = last
        if (date != day || a == null || l == null) {
            if (date != day) { movedToday = false; stillMs = 0 }
            day = date; anchor = f; last = f
            return TripStep(date, point = f)
        }
        val dt = f.timeMillis - l.timeMillis
        if (dt <= 0) return null
        val d = Geo.haversineMeters(a.at, f.at)
        val sinceAnchor = (f.timeMillis - a.timeMillis).coerceAtLeast(1)
        if (d / (sinceAnchor / 1000.0) > MAX_SPEED_MPS) return null
        last = f
        val moved = d >= max(MIN_MOVE_M, acc.toDouble())

        if (dt > MAX_GAP_MS) {
            // No idea what happened in between: keep the distance only.
            stillMs = 0
            if (!moved) return TripStep(date)
            anchor = f
            movedToday = true
            return TripStep(date, metres = d, movedAt = f.timeMillis, point = f)
        }

        val speed = f.speedMps
        val moving = moved || (speed != null && speed >= MOVING_MPS)
        if (!moving) {
            stillMs += dt
            return TripStep(date)
        }
        // Setting off again: the stand-still before counts as time stopped (but not before the first drive).
        val stopped = if (movedToday) stillMs else 0L
        val stops = if (movedToday && stillMs >= STOP_MIN_MS) 1 else 0
        stillMs = 0
        movedToday = true
        if (moved) anchor = f
        return TripStep(
            date, metres = if (moved) d else 0.0, drivingMs = dt, stoppedMs = stopped, stops = stops,
            movedAt = f.timeMillis, speedMps = speed, point = if (moved) f else null,
        )
    }
}

/** Plain-English bits for the summary screen and the shared text. */
object TripText {
    fun km(m: Double): String = if (m < 1000) "${m.toInt()} m" else "%.1f km".format(java.util.Locale.US, m / 1000.0)

    fun duration(ms: Long): String {
        val min = (ms / 60_000).toInt()
        return if (min < 60) "$min min" else "${min / 60} h %02d min".format(min % 60)
    }

    fun summary(d: DayLog, title: String): String = buildString {
        appendLine(title)
        appendLine("Driven: ${km(d.metres)}")
        appendLine("Driving time: ${duration(d.drivingMs)}")
        appendLine("Time stopped: ${duration(d.stoppedMs)} (${d.stops} stops of 2 min+)")
        d.averageKmh?.let { appendLine("Average speed while driving: ${it.toInt()} km/h") }
        if (d.topSpeedMps > 0) appendLine("Top speed: ${(d.topSpeedMps * 3.6).toInt()} km/h")
        append("Stops ticked off in Truckie: ${d.stopsDone}")
    }
}
