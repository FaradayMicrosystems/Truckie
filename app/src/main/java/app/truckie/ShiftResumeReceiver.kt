package app.truckie

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * 1.17.5: installing an update (or restarting the phone) kills the shift's GPS log. Android won't let
 * Truckie restart a location service by itself from the background, so if a shift was on, this pops up
 * "Tap to keep logging": one tap restarts it (a notification tap is allowed to), no need to open Truckie.
 */
class ShiftResumeReceiver : BroadcastReceiver() {
    companion object {
        private const val CH = "shift_resume"
        const val NOTE = 52
    }

    @SuppressLint("MissingPermission") // Without notification permission it just doesn't show.
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Prefs(context).shiftOn || TripLogService.running.value) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "Shift log paused", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "After an update or restart: tap to keep logging your shift." }
        )
        val resume = PendingIntent.getForegroundService(
            context, 20, Intent(context, TripLogService::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val why = if (intent.action == Intent.ACTION_BOOT_COMPLETED) "The phone restarted" else "Truckie updated"
        val note = NotificationCompat.Builder(context, CH)
            .setSmallIcon(R.drawable.ic_stat_truckie)
            .setContentTitle("Shift log paused: tap to keep logging")
            .setContentText("$why, so GPS logging stopped. Tap to carry on with your shift.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(resume)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTE, note) }
    }
}
