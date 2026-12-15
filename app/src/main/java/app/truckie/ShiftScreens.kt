package app.truckie

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import app.truckie.core.DayLog
import app.truckie.core.TripText
import app.truckie.core.TripTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EndRed = Color(0xFFC62828)

/**
 * 1.16: the shift pop-up. Shows when Truckie opens, after the last stop and after clearing the stops,
 * so logging the shift is hard to forget. Two big buttons, nothing else to decide.
 */
@Composable
fun ShiftPrompt(shiftOn: Boolean, onStartContinue: () -> Unit, onEndShift: () -> Unit, onSummary: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStartContinue,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (shiftOn) "Shift on" else "Ready to roll?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (shiftOn) "Truckie is logging your driving. Keep going, or end the shift to save it."
                    else "Start/Continue logs your km and time from GPS until you end the shift.",
                )
                Button(
                    onClick = onStartContinue,
                    colors = ButtonDefaults.buttonColors(containerColor = DoneGreen),
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                ) { Text("Start/Continue", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = onEndShift,
                    colors = ButtonDefaults.buttonColors(containerColor = EndRed),
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                ) { Text("End shift", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                Text(
                    "Remember to do your logbook before and after your shift.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onSummary, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Day summary") }
            }
        },
        confirmButton = {},
    )
}

/** 1.16: one day's summary, from the GPS log. ◀ ▶ step through the days that have something logged. */
@Composable
fun DaySummaryDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val db = remember { TripLogDb.get(context) }
    val today = remember { TripTracker().dateOf(System.currentTimeMillis()) }
    var date by remember { mutableStateOf(today) }
    var dates by remember { mutableStateOf(emptyList<String>()) }
    var day by remember { mutableStateOf<DayLog?>(null) }
    var shifts by remember { mutableStateOf(emptyList<ShiftLog>()) }
    var week by remember { mutableStateOf<DayLog?>(null) }
    val changed by TripLogDb.changed.collectAsState()

    LaunchedEffect(date, changed) {
        withContext(Dispatchers.IO) {
            dates = db.dates()
            day = db.day(date)
            shifts = db.shifts(date)
            val d = LocalDate.parse(date)
            week = DayLog.sum((0L..6L).map { db.day(d.minusDays(it).toString()) }, "week")
        }
    }
    // Days with a log, plus today, newest first.
    val all = (dates + today).distinct().sortedDescending()
    val i = all.indexOf(date)
    val older = all.getOrNull(i + 1)
    val newer = if (i > 0) all[i - 1] else null

    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { older?.let { date = it } }, enabled = older != null) { Text("◀", fontSize = 20.sp) }
                Text(title(date, today), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                TextButton(onClick = { newer?.let { date = it } }, enabled = newer != null) { Text("▶", fontSize = 20.sp) }
            }
        },
        text = {
            val d = day
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (d == null) {
                    Text("Loading…")
                } else {
                    Big(TripText.km(d.metres), "driven")
                    Spacer(Modifier.height(8.dp))
                    Line("Driving time", TripText.duration(d.drivingMs))
                    Line("Time stopped", TripText.duration(d.stoppedMs))
                    Line("Stops of 2 min+", d.stops.toString())
                    Line("Stops ticked off", d.stopsDone.toString())
                    if (d.firstMoveAt != null && d.lastMoveAt != null) Line("On the road", "${clock(d.firstMoveAt!!)} to ${clock(d.lastMoveAt!!)}")
                    d.averageKmh?.let { Line("Average while driving", "${it.toInt()} km/h") }
                    if (d.topSpeedMps > 0) Line("Top speed", "${(d.topSpeedMps * 3.6).toInt()} km/h")
                    if (shifts.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("Shifts", fontWeight = FontWeight.Bold)
                        shifts.forEach { s ->
                            Line(
                                "${clock(s.start)} to ${s.end?.let { clock(it) } ?: "now"}",
                                "${TripText.km(s.metres)} · ${TripText.duration(s.drivingMs)}",
                            )
                        }
                    }
                    week?.let { w ->
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Line("7 days to here", "${TripText.km(w.metres)} · ${TripText.duration(w.drivingMs)}")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Logged from GPS while a shift is on, and kept apart from your stops: deleting or clearing stops never touches it.",
                        style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = {
                val d = day ?: return@TextButton
                val text = TripText.summary(d, "Truckie day summary, ${title(date, today)}")
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share day summary"))
            }) { Text("Share") }
        },
    )
}

@Composable
private fun Big(value: String, label: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("  $label", fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold)
    }
}

private fun title(date: String, today: String): String {
    val d = LocalDate.parse(date)
    val nice = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    return when (date) {
        today -> "Today, $nice"
        LocalDate.parse(today).minusDays(1).toString() -> "Yesterday, $nice"
        else -> nice
    }
}

private fun clock(millis: Long): String =
    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(millis))
