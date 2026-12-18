package app.truckie

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.truckie.core.Eta
import app.truckie.core.RangePlan
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.truckie.core.TripText
import app.truckie.core.TripTracker
import app.truckie.core.WorkDay
import app.truckie.core.WorkHistory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EndRed = Color(0xFFC62828)

/**
 * 1.16: the shift pop-up. Shows when Truckie opens, after the last stop and after clearing the stops,
 * so logging the shift is hard to forget. Two big buttons, nothing else to decide.
 * 1.21: Start/Continue then asks for the range on the dash ([onRange]: km, or null for Skip).
 */
@Composable
fun ShiftPrompt(
    shiftOn: Boolean, onStartContinue: () -> Unit, onEndShift: () -> Unit, onSummary: () -> Unit,
    /** Back button: carries on like Start/Continue, but doesn't open the mic. */
    onDismiss: () -> Unit = onStartContinue,
    onRange: (Int?) -> Unit = {},
) {
    var askRange by remember { mutableStateOf(false) }
    if (askRange) {
        RangePrompt(onDone = { km -> onRange(km); onStartContinue() }, onBack = { onRange(null); onDismiss() })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (shiftOn) "Shift on" else "Ready to roll?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (shiftOn) "Truckie is logging your driving. Keep going, or end the shift to save it."
                    else "Start/Continue logs your km and time from GPS until you end the shift.",
                )
                Button(
                    onClick = { askRange = true },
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

/** 1.21: the light blue of the "Charge here" line. */
val ChargeBlue = Color(0xFF4FC3F7)

/**
 * 1.21: "What's your estimated range?" after Start/Continue. Number pad up straight away; Skip keeps
 * today's earlier range (or none). The typed km is the reference for the "Charge here" line.
 */
@Composable
private fun RangePrompt(onDone: (Int) -> Unit, onBack: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val km = RangePlan.parseKm(text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onBack,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("What's your estimated range?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The km left on your dash. Truckie puts a blue \"Charge here\" line in your stops where you'd get down to 30%.")
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                    singleLine = true,
                    suffix = { Text("km") },
                    textStyle = MaterialTheme.typography.headlineMedium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { km?.let(onDone) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Button(
                    onClick = { km?.let(onDone) },
                    enabled = km != null,
                    colors = ButtonDefaults.buttonColors(containerColor = DoneGreen),
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                ) { Text("Let's ride!", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Skip") }
            }
        },
        confirmButton = {},
    )
}

/**
 * 1.21: the thick light-blue dotted "Charge here" line in the to-do list. [afterIndex] -1 means it sits
 * above the next stop: already under 30%, charge now.
 */
@Composable
fun ChargeHereLine(kmLeft: Double, now: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        DottedLine()
        Text(
            (if (now) "⚡ Charge now · " else "⚡ Charge here · ") + RangePlan.kmText(kmLeft),
            color = Color(0xFF0277BD), fontWeight = FontWeight.Bold, fontSize = 16.sp,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        DottedLine()
    }
}

@Composable
private fun DottedLine() = Canvas(Modifier.fillMaxWidth().height(6.dp)) {
    drawLine(
        ChargeBlue, Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
        strokeWidth = size.height, cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, size.height * 2.2f)),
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

/**
 * 1.17: the Work history tab. One total per date (km from GPS, and stops ticked off), newest first;
 * tap a date for its shift rows. Every shift saved stays its own row: nothing here merges or rewrites them.
 */
@Composable
fun WorkHistoryTab() {
    val context = LocalContext.current
    val db = remember { TripLogDb.get(context) }
    val today = remember { TripTracker().dateOf(System.currentTimeMillis()) }
    var days by remember { mutableStateOf<List<WorkDay>?>(null) }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    val changed by TripLogDb.changed.collectAsState()
    LaunchedEffect(changed) {
        days = withContext(Dispatchers.IO) { WorkHistory.byDate(db.allShifts(), db.doneByDate(), db.deliveriesByDate(), db.dropsSince()) }
    }
    val list = days
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "head") {
            Column(Modifier.padding(16.dp, 12.dp)) {
                Text("Work history", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        list == null -> "Loading…"
                        list.isEmpty() -> "Nothing yet. Each time a shift ends (End shift, or by itself after 3 h parked) it's added here."
                        else -> "${list.size} day${if (list.size == 1) "" else "s"} · ${TripText.km(list.sumOf { it.metres })} in all. Tap a day for its shifts."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = Color.Gray,
                )
            }
            HorizontalDivider()
        }
        list?.forEach { d ->
            val expanded = open[d.date] == true
            item(key = d.date) {
                Row(
                    Modifier.fillMaxWidth().clickable { open[d.date] = !expanded }.padding(16.dp, 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text((if (expanded) "▾ " else "▸ ") + title(d.date, today), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(
                            "${d.shifts.size} shift${if (d.shifts.size == 1) "" else "s"} · ${d.stopsDone} stop${if (d.stopsDone == 1) "" else "s"} done",
                            style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                        )
                    }
                    Text(TripText.km(d.metres), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Navy)
                }
            }
            if (expanded) d.shifts.forEach { s ->
                item(key = "shift-${s.id}") {
                    Row(Modifier.fillMaxWidth().padding(start = 40.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)) {
                        Text("${clock(s.start)} to ${s.end?.let { clock(it) } ?: "now (on)"}", Modifier.weight(1f))
                        Text(TripText.km(s.metres), fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (expanded) item(key = "drops-${d.date}") {
                val now = System.currentTimeMillis()
                // 1.20: deliveries counted from the drops table. Days before 1.20 only have stops ticked
                // off (pickups included), so those show that count instead, labelled as such.
                val label = if (d.deliveries != null) "Deliveries" else "Stops done (before 1.20)"
                val shiftMs = d.shiftMs(now)
                val perHour = d.perHour(now)
                Column(Modifier.fillMaxWidth().padding(start = 40.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)) {
                    if (shiftMs > 0) Line("Time on shift", hm(shiftMs))
                    Line(label, d.dropsShown.toString())
                    Line("Per hour", perHour?.let { "%.1f".format(it) } ?: "–")
                }
            }
            item(key = "line-${d.date}") { HorizontalDivider() }
        }
    }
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

/** Today's shift log, kept fresh as the GPS logger writes to it. */
@Composable
private fun rememberTodayLog(): DayLog? {
    val context = LocalContext.current
    val db = remember { TripLogDb.get(context) }
    val changed by TripLogDb.changed.collectAsState()
    var day by remember { mutableStateOf<DayLog?>(null) }
    LaunchedEffect(changed) {
        day = withContext(Dispatchers.IO) { db.day(TripTracker().dateOf(System.currentTimeMillis())) }
    }
    return day
}

/**
 * 1.20.2: "1:06 left" = driving time to go + 15 min per stop still to do. No clock time (Aurora saw
 * 1.19-1.20.1's "Done ~2:15 pm" wrong three times). It counts down live: the time since the road
 * time was fetched is taken off the drive part (the route is fetched again every minute once you've
 * moved 300 m). Null with nothing to do or nothing measured yet.
 */
private fun timeLeftText(openStops: Int, driveMsToGo: Long?, measuredAt: Long, clockMs: Long): String? {
    if (openStops <= 0 || driveMsToGo == null) return null
    val now = maxOf(clockMs, System.currentTimeMillis())
    return Eta.text(Eta.leftMs(Eta.driveLeftMs(driveMsToGo, measuredAt, now), openStops))
}

/** 1.18: small lower-left readout while a shift is on: today's km, drive time and stop time; 1.19 adds the finish time (1.20.2: time left). */
@Composable
fun ShiftStatsBadge(openStops: Int, driveMsToGo: Long?, measuredAt: Long, clockMs: Long, modifier: Modifier = Modifier) {
    val d = rememberTodayLog()
    val finish = timeLeftText(openStops, driveMsToGo, measuredAt, clockMs)
    if (d == null) return
    Column(
        modifier.background(Color(0xCC1B1B1B), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        StatLine(TripText.km(d.metres))
        StatLine("Drive ${hm(d.drivingMs)}")
        StatLine("Stop ${hm(d.stoppedMs)}")
        finish?.let { StatLine(it) }
    }
}

/** 1.19: the same readout, smaller and right-aligned, for the upper right of the map's navy bar. */
@Composable
fun ShiftStatsCompact(openStops: Int, driveMsToGo: Long?, measuredAt: Long, clockMs: Long, modifier: Modifier = Modifier) {
    val d = rememberTodayLog()
    val finish = timeLeftText(openStops, driveMsToGo, measuredAt, clockMs)
    if (d == null) return
    Column(modifier, horizontalAlignment = Alignment.End) {
        SmallStat(TripText.km(d.metres))
        SmallStat("Drive ${hm(d.drivingMs)} · Stop ${hm(d.stoppedMs)}")
        finish?.let { SmallStat(it) }
    }
}

@Composable
private fun SmallStat(text: String) =
    Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp, maxLines = 1)

@Composable
private fun StatLine(text: String) = Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp)

/** "3:12" (hours:minutes). */
private fun hm(ms: Long): String { val m = ms / 60_000; return "%d:%02d".format(m / 60, m % 60) }
