package app.truckie

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.truckie.core.DayLog
import app.truckie.core.Stop
import app.truckie.core.StopType
import app.truckie.core.TripStep
import app.truckie.core.WorkShift
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 1.16: the GPS driving log, in its own database (triplog.db), apart from the stops file (stops.json).
 * Nothing that deletes, clears or imports stops ever touches it.
 *  - days:  one row per day with the totals (kept for good);
 *  - track: the points driven (kept 90 days, for a map later);
 *  - done:  each stop ticked off, logged as it happens (address copied in), so deleting the stop keeps it;
 *  - shifts: one row per shift, from Start/Continue to End shift. End shift only closes the open row,
 *    it never overwrites or deletes: an accidental End shift just means two rows that add up.
 *  - drops (1.20): each stop ticked off with its type (delivery or pickup), so Work history can count
 *    deliveries per day. Added by the v1 -> v2 upgrade with CREATE TABLE IF NOT EXISTS only: the upgrade
 *    never drops, changes or rewrites the tables above, so every day already logged stays as it was.
 * Every reading is written straight away: there is nothing to "save" and nothing lost if Truckie is killed.
 */
class TripLogDb private constructor(context: Context) : SQLiteOpenHelper(context, "triplog.db", null, 2) {

    companion object {
        private const val KEEP_TRACK_DAYS = 90L
        @Volatile private var instance: TripLogDb? = null
        fun get(context: Context): TripLogDb =
            instance ?: synchronized(this) { instance ?: TripLogDb(context.applicationContext).also { instance = it } }

        /** Bumped on every write, so an open summary screen refreshes. */
        val changed = MutableStateFlow(0L)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE days (date TEXT PRIMARY KEY, metres REAL NOT NULL DEFAULT 0, driving_ms INTEGER NOT NULL DEFAULT 0, " +
                "stopped_ms INTEGER NOT NULL DEFAULT 0, stops INTEGER NOT NULL DEFAULT 0, first_move INTEGER, last_move INTEGER, " +
                "top_speed REAL NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE TABLE track (id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER NOT NULL, lat REAL NOT NULL, lng REAL NOT NULL, acc REAL, speed REAL)")
        db.execSQL("CREATE INDEX track_time ON track(time)")
        db.execSQL("CREATE TABLE done (id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER NOT NULL, date TEXT NOT NULL, stop_id INTEGER NOT NULL, address TEXT)")
        db.execSQL("CREATE INDEX done_date ON done(date)")
        db.execSQL(
            "CREATE TABLE shifts (id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT NOT NULL, start INTEGER NOT NULL, end INTEGER, " +
                "metres REAL NOT NULL DEFAULT 0, driving_ms INTEGER NOT NULL DEFAULT 0, stopped_ms INTEGER NOT NULL DEFAULT 0, stops INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX shifts_date ON shifts(date)")
        createDrops(db)
    }

    /** Only ever ADDS tables. Nothing here may drop, alter or delete what an older version saved. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createDrops(db)
    }

    private fun createDrops(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS drops (id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER NOT NULL, date TEXT NOT NULL, " +
                "stop_id INTEGER NOT NULL, type TEXT NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS drops_date ON drops(date)")
    }

    /** Adds one tracker step to its day (and the point to the track). */
    @Synchronized
    fun add(step: TripStep) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO days(date) VALUES (?)", arrayOf(step.date))
            if (step.metres > 0 || step.drivingMs > 0 || step.stoppedMs > 0 || step.movedAt != null) {
                db.execSQL(
                    "UPDATE days SET metres = metres + ?, driving_ms = driving_ms + ?, stopped_ms = stopped_ms + ?, stops = stops + ?, " +
                        "first_move = COALESCE(first_move, ?), last_move = COALESCE(?, last_move), top_speed = MAX(top_speed, ?) WHERE date = ?",
                    arrayOf<Any?>(step.metres, step.drivingMs, step.stoppedMs, step.stops, step.movedAt, step.movedAt, (step.speedMps ?: 0f).toDouble(), step.date)
                )
                db.execSQL(
                    "UPDATE shifts SET metres = metres + ?, driving_ms = driving_ms + ?, stopped_ms = stopped_ms + ?, stops = stops + ? WHERE end IS NULL",
                    arrayOf<Any?>(step.metres, step.drivingMs, step.stoppedMs, step.stops)
                )
            }
            step.point?.let { p ->
                db.insert("track", null, ContentValues().apply {
                    put("time", p.timeMillis); put("lat", p.at.lat); put("lng", p.at.lng)
                    put("acc", p.accuracyM?.toDouble()); put("speed", p.speedMps?.toDouble())
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed.value = System.currentTimeMillis()
    }

    /** Start/Continue: opens a shift row unless one is open already. */
    @Synchronized
    fun startShift(now: Long, date: String) {
        val open = readableDatabase.rawQuery("SELECT COUNT(*) FROM shifts WHERE end IS NULL", null).use { c -> c.moveToFirst() && c.getInt(0) > 0 }
        if (!open) writableDatabase.insert("shifts", null, ContentValues().apply { put("date", date); put("start", now) })
        changed.value = System.currentTimeMillis()
    }

    /** End shift: closes the open row (the numbers are already in it). Never deletes anything. */
    @Synchronized
    fun endShift(now: Long) {
        writableDatabase.execSQL("UPDATE shifts SET end = ? WHERE end IS NULL", arrayOf<Any>(now))
        changed.value = System.currentTimeMillis()
    }

    /** The shifts started on [date], oldest first. stopsDone counts ticks between start and end. */
    fun shifts(date: String): List<ShiftLog> = readableDatabase.rawQuery(
        "SELECT s.id, s.start, s.end, s.metres, s.driving_ms, s.stopped_ms, s.stops, " +
            "(SELECT COUNT(*) FROM done d WHERE d.time >= s.start AND (s.end IS NULL OR d.time <= s.end)) " +
            "FROM shifts s WHERE s.date = ? ORDER BY s.start", arrayOf(date)
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(ShiftLog(
                id = c.getLong(0), start = c.getLong(1), end = if (c.isNull(2)) null else c.getLong(2), metres = c.getDouble(3),
                drivingMs = c.getLong(4), stoppedMs = c.getLong(5), stops = c.getInt(6), stopsDone = c.getInt(7),
            ))
        }
    }

    /** 1.17: every shift row ever logged, for the Work history tab. Read-only. */
    fun allShifts(): List<WorkShift> = readableDatabase.rawQuery(
        "SELECT id, date, start, end, metres FROM shifts ORDER BY start", null
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(WorkShift(
                id = c.getLong(0), date = c.getString(1), start = c.getLong(2),
                end = if (c.isNull(3)) null else c.getLong(3), metres = c.getDouble(4),
            ))
        }
    }

    /** 1.17: stops ticked off per date (an Undo or put-back takes its tick away again). */
    fun doneByDate(): Map<String, Int> = readableDatabase.rawQuery(
        "SELECT date, COUNT(*) FROM done GROUP BY date", null
    ).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) } }

    /** 1.20: deliveries ticked off per date, from the drops table (pickups not counted). Read-only. */
    fun deliveriesByDate(): Map<String, Int> = readableDatabase.rawQuery(
        "SELECT date, COUNT(*) FROM drops WHERE type = ? GROUP BY date", arrayOf(StopType.DELIVERY.name)
    ).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) } }

    /** 1.20: the date of the first tick in the drops table, or null if none yet. */
    fun dropsSince(): String? = readableDatabase.rawQuery("SELECT date FROM drops ORDER BY id LIMIT 1", null)
        .use { c -> if (c.moveToFirst()) c.getString(0) else null }

    @Synchronized
    fun stopDone(stop: Stop, at: Long, date: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insert("done", null, ContentValues().apply {
                put("time", at); put("date", date); put("stop_id", stop.id); put("address", stop.address)
            })
            db.insert("drops", null, ContentValues().apply {
                put("time", at); put("date", date); put("stop_id", stop.id); put("type", stop.type.name)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed.value = System.currentTimeMillis()
    }

    /** Undo / put back: forgets the latest tick for that stop (in done, and in drops if it was logged there). */
    @Synchronized
    fun stopUndone(stopId: Long) {
        writableDatabase.execSQL("DELETE FROM done WHERE id = (SELECT MAX(id) FROM done WHERE stop_id = ?)", arrayOf<Any>(stopId))
        writableDatabase.execSQL("DELETE FROM drops WHERE id = (SELECT MAX(id) FROM drops WHERE stop_id = ?)", arrayOf<Any>(stopId))
        changed.value = System.currentTimeMillis()
    }

    fun day(date: String): DayLog {
        val doneCount = readableDatabase.rawQuery("SELECT COUNT(*) FROM done WHERE date = ?", arrayOf(date)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val d = readableDatabase.rawQuery(
            "SELECT metres, driving_ms, stopped_ms, stops, first_move, last_move, top_speed FROM days WHERE date = ?", arrayOf(date)
        ).use { c ->
            if (!c.moveToFirst()) DayLog(date) else DayLog(
                date = date, metres = c.getDouble(0), drivingMs = c.getLong(1), stoppedMs = c.getLong(2), stops = c.getInt(3),
                firstMoveAt = if (c.isNull(4)) null else c.getLong(4), lastMoveAt = if (c.isNull(5)) null else c.getLong(5),
                topSpeedMps = c.getFloat(6),
            )
        }
        return d.copy(stopsDone = doneCount)
    }

    /** Every day with something logged, newest first. */
    fun dates(): List<String> = readableDatabase.rawQuery(
        "SELECT date FROM days WHERE metres > 0 OR driving_ms > 0 UNION SELECT date FROM done UNION SELECT date FROM shifts ORDER BY date DESC", null
    ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** Drops track points older than 90 days. The day totals stay for good. */
    fun prune(now: Long = System.currentTimeMillis()) {
        runCatching { writableDatabase.delete("track", "time < ?", arrayOf((now - KEEP_TRACK_DAYS * 86_400_000L).toString())) }
    }
}

/** One row of the shift log: Start/Continue to End shift ([end] null while it's still on). */
data class ShiftLog(
    val id: Long, val start: Long, val end: Long?, val metres: Double,
    val drivingMs: Long, val stoppedMs: Long, val stops: Int, val stopsDone: Int,
)
