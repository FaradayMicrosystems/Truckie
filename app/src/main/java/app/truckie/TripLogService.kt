package app.truckie

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.truckie.core.Fix
import app.truckie.core.LatLng
import app.truckie.core.TripText
import app.truckie.core.TripTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * 1.16: logs the shift's driving from GPS in the background (km, driving time, time stopped) into
 * TripLogDb. Runs from Start/Continue until End shift, with a small notification showing today's km.
 * Closing Truckie (even swiping it away) doesn't end the shift: every reading is already saved, and
 * logging carries on until End shift. Safety net: after 3 hours parked it ends the shift by itself, so a forgotten End shift
 * doesn't run the battery flat overnight.
 */
class TripLogService : Service(), LocationListener {

    companion object {
        const val ACTION_END_SHIFT = "app.truckie.action.END_SHIFT"
        private const val CH = "trip_log"
        private const val NOTE = 51
        private const val INTERVAL_MS = 5_000L
        private const val IDLE_END_MS = 3 * 3_600_000L
        private const val NOTE_EVERY_MS = 30_000L

        /** True while the service is logging. */
        val running = MutableStateFlow(false)

        /** Starts (or keeps) the shift's log. Call while Truckie is on screen: Android blocks it from the background. */
        fun start(context: Context): Boolean {
            // Shift is on even before location is allowed: logging starts as soon as it is.
            Prefs(context).shiftOn = true
            if (!ArrivalService.hasLocationPermission(context)) return false
            val now = System.currentTimeMillis()
            val db = TripLogDb.get(context)
            Thread { db.startShift(now, TripTracker().dateOf(now)) }.start()
            val ok = runCatching { ContextCompat.startForegroundService(context, Intent(context, TripLogService::class.java)) }.isSuccess
            ArrivalService.startIfWanted(context)
            return ok
        }

        /** Restarts logging if a shift is on (e.g. Android Auto connected after the phone was restarted). */
        fun resumeIfOn(context: Context) {
            if (Prefs(context).shiftOn) start(context)
        }

        /** End shift: closes this shift's row (never deletes) and stops logging. */
        fun endShift(context: Context) {
            Prefs(context).shiftOn = false
            val db = TripLogDb.get(context)
            val now = System.currentTimeMillis()
            Thread { db.endShift(now) }.start()
            // End of the day: auto-complete's GPS watcher stops too, so Truckie uses no GPS until Start/Continue.
            ArrivalService.stop(context)
            context.stopService(Intent(context, TripLogService::class.java))
        }
    }

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tracker = TripTracker()
    private lateinit var db: TripLogDb
    private lateinit var lm: LocationManager
    private var lastMoveAt = System.currentTimeMillis()
    private var noteAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        db = TripLogDb.get(this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "Shift log", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shown while Truckie logs your driving for the day summary." }
        )
        io.launch { db.prune() }
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        if (runCatching { ServiceCompat.startForeground(this, NOTE, note("Starting GPS…"), type) }.isFailure ||
            !ArrivalService.hasLocationPermission(this) || !Prefs(this).shiftOn) {
            stopSelf()
            return START_NOT_STICKY
        }
        // The "tap to keep logging" pop-up after an update has done its job.
        NotificationManagerCompat.from(this).cancel(ShiftResumeReceiver.NOTE)
        if (!running.value) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, this, Looper.getMainLooper())
                running.value = true
            } catch (_: SecurityException) {
                stopSelf()
            } catch (_: IllegalArgumentException) {
                show("GPS is off. Turn on location to log your driving.")
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { lm.removeUpdates(this) }
        running.value = false
        io.cancel()
        super.onDestroy()
    }

    override fun onLocationChanged(location: Location) {
        val now = System.currentTimeMillis()
        Arrivals.lastFixAt.value = now // 1.20.2: the time left redraws on every fix
        val fix = Fix(
            at = LatLng(location.latitude, location.longitude),
            timeMillis = now,
            accuracyM = if (location.hasAccuracy()) location.accuracy else null,
            speedMps = if (location.hasSpeed()) location.speed else null,
        )
        val step = tracker.onFix(fix) ?: return
        if (step.movedAt != null) lastMoveAt = now
        io.launch {
            db.add(step)
            if (now - noteAt >= NOTE_EVERY_MS) {
                noteAt = now
                val d = db.day(step.date)
                show("Today: ${TripText.km(d.metres)} · driving ${TripText.duration(d.drivingMs)} · stopped ${TripText.duration(d.stoppedMs)}")
            }
        }
        if (now - lastMoveAt > IDLE_END_MS) endShift(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { show("GPS is off. Turn on location to log your driving.") }

    private fun note(text: String): Notification = NotificationCompat.Builder(this, CH)
        .setSmallIcon(R.drawable.ic_stat_truckie)
        .setContentTitle("Shift on: logging your driving")
        .setContentText(text)
        .setContentIntent(PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ))
        .addAction(0, "End shift", PendingIntent.getBroadcast(
            this, 11, Intent(this, EndShiftReceiver::class.java).setAction(ACTION_END_SHIFT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .build()

    @SuppressLint("MissingPermission")
    private fun show(text: String) {
        runCatching { NotificationManagerCompat.from(this).notify(NOTE, note(text)) }
    }
}

/** "End shift" on the shift notification. */
class EndShiftReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TripLogService.ACTION_END_SHIFT) TripLogService.endShift(context)
    }
}
