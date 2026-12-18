package app.truckie

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.truckie.core.AddressMatch
import app.truckie.core.ArrivalRules
import app.truckie.core.ArrivalState
import app.truckie.core.CsvImport
import app.truckie.core.DistanceToGo
import app.truckie.core.Eta
import app.truckie.core.RunCsv
import app.truckie.core.LatLng
import app.truckie.core.Geo
import app.truckie.core.NavApp
import app.truckie.core.OptimizeBy
import app.truckie.core.OptimizeFrom
import app.truckie.core.Osrm
import app.truckie.core.Place
import app.truckie.core.RangePlan
import app.truckie.core.TripTracker
import app.truckie.core.Planner
import app.truckie.core.Release
import app.truckie.core.RouteOptimizer
import app.truckie.core.StopList
import app.truckie.core.SpokenStop
import app.truckie.core.StopType
import app.truckie.core.VoiceStops
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One stop from a voice list (v0.9.0), shown on the check list before it is added. */
/** 1.19.1: how long an address missing its suburb waits for the rest after a pause. */
private const val VOICE_HOLD_MS = 6_000L

data class VoiceItem(
    val id: Int,
    val heard: String,
    val type: StopType,
    /** Places found for [heard]; [pick] is the one that gets added. */
    val matches: List<Place> = emptyList(),
    val pick: Int = 0,
    val looking: Boolean = true,
    /** Set when the lookup itself failed (no signal), not when it found nothing. */
    val error: String? = null,
) {
    val place: Place? get() = matches.getOrNull(pick)
}

data class UiState(
    val stops: StopList = StopList(),
    val navApp: NavApp = NavApp.GOOGLE_MAPS,
    /** What Optimize compares: road distance or drive time (menu toggle, remembered). */
    val optimizeBy: OptimizeBy = OptimizeBy.ROAD_DISTANCE,
    /** 1.18.2: Optimize from GPS, or keep the top stop first ("from first in run"). */
    val optimizeFrom: OptimizeFrom = OptimizeFrom.GPS,
    /** Shown while something slow runs, e.g. "Finding address…". */
    val busy: String? = null,
    /** One-line note under the next stop, e.g. the last optimize result or an error. */
    val note: String? = null,
    /** Several matches for a typed address: the driver picks one. */
    val choices: List<Place> = emptyList(),
    val choiceType: StopType = StopType.DELIVERY,
    /** Voice list check list (v0.9.0); null when it isn't showing. */
    val voice: List<VoiceItem>? = null,
    /** v0.10.0: show the check list (⋮), or add each spoken stop straight away (default). */
    val voiceCheckList: Boolean = false,
    /** v0.12.0: the in-app mic is on (shows the listening card), and what it's hearing right now. */
    val voiceListening: Boolean = false,
    val voicePartial: String = "",
    /** True right after "Delivery completed?": shows "Navigate to next stop?" with the countdown. */
    val askNavigateNext: Boolean = false,
    val update: Release? = null,
    val updateBusy: Boolean = false,
    /** Auto-complete on arrival (⋮ menu, remembered). */
    val autoComplete: Boolean = true,
    val arrivalRadiusM: Int = ArrivalRules.DEFAULT_RADIUS_M,
    val arrivalDwellSeconds: Int = Prefs.DEFAULT_STOP_TIMER_SECONDS,
    /** What the arrival watcher sees right now, shown under the next stop. */
    val arrival: ArrivalState = ArrivalState.Idle,
    val arrivalRunning: Boolean = false,
    /** "Display over other apps" is on, so Truckie can open Maps to the next stop by itself. */
    val canOpenMaps: Boolean = false,
    /** "142 km" (or "~142 km" offline) shown as "142 km to do (12)"; null while there's nothing to show. */
    val distanceToGo: String? = null,
    /** 1.19: driving time left through every to-do stop (OSRM time stretched for a van, or a 40 km/h guess offline). */
    val driveMsToGo: Long? = null,
    /** 1.20.2: when [driveMsToGo] was worked out; the time since then is taken off it, so "left" counts down live. */
    val driveMeasuredAt: Long = 0,
    /** 1.20.2: the phone's clock, moved on every 15 s and when Truckie comes back on screen, so the countdown ticks. */
    val clockMs: Long = System.currentTimeMillis(),
    /** 1.15b: a CSV that was opened and is waiting for "Replace to-do list" / "Add to end". */
    val csvImport: CsvImport? = null,
    /** 1.16: the Start/Continue / End shift pop-up (on opening Truckie, after the last stop, after clearing). */
    val shiftPrompt: Boolean = false,
    /** 1.16: a shift is on, so the GPS driving log is running. */
    val shiftOn: Boolean = false,
    /** 1.16: the day summary screen is open. */
    val showSummary: Boolean = false,
    /** 1.21: road metres to reach each to-do stop from the one before (first from GPS, or 0); null until measured. */
    val legMeters: List<Double>? = null,
    /** 1.21: today's typed range in km (null if none typed today), the metres logged when typed, and logged now. */
    val rangeKm: Int? = null,
    val rangeMetresAtSet: Double = 0.0,
    val todayMetres: Double = 0.0,
) {
    /** 1.21: where the "Charge here" line goes in the to-do list, or null for no line. */
    val chargeLine: RangePlan.ChargeLine?
        get() {
            val range = rangeKm ?: return null
            val legs = legMeters?.takeIf { it.size == stops.open.size } ?: return null
            return RangePlan.chargeLine(range, RangePlan.kmLeftNow(range, rangeMetresAtSet, todayMetres), legs)
        }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = StopRepository.init(app)
    private val prefs = Prefs(app)
    private val places = Places(app)

    private val _state = MutableStateFlow(
        UiState(
            stops = repo.stops.value, navApp = prefs.navApp, optimizeBy = prefs.optimizeBy, optimizeFrom = prefs.optimizeFrom,
            autoComplete = prefs.autoComplete, arrivalRadiusM = prefs.arrivalRadiusM, arrivalDwellSeconds = prefs.arrivalDwellSeconds,
            canOpenMaps = ArrivalService.canOpenNavigationFromBackground(app),
            voiceCheckList = prefs.voiceCheckList, shiftOn = prefs.shiftOn,
        )
    )
    val state: StateFlow<UiState> = _state

    /** 1.20.2: read the phone's clock again now, so the time left ticks down. */
    fun tickClock() = _state.update { it.copy(clockMs = System.currentTimeMillis()) }

    init {
        // 1.20.2: the time left redraws on every GPS fix (about every 5 s on shift), and every 15 s regardless.
        viewModelScope.launch { while (true) { tickClock(); delay(15_000) } }
        viewModelScope.launch { Arrivals.lastFixAt.collect { if (it > 0) tickClock() } }
        // Changes made from the Android Auto screen show up here.
        viewModelScope.launch { repo.stops.collect { l -> _state.update { it.copy(stops = l) } } }
        // 1.16: last stop done, or the list cleared: ask Start/Continue or End shift.
        viewModelScope.launch {
            var hadNext = repo.stops.value.next != null
            repo.stops.collect { l ->
                val hasNext = l.next != null
                if (hadNext && !hasNext) _state.update { it.copy(shiftPrompt = true) }
                hadNext = hasNext
            }
        }
        viewModelScope.launch { TripLogService.running.collect { _state.update { it.copy(shiftOn = prefs.shiftOn) } } }
        // 1.21: km driven today (for the range left), re-read whenever the shift log writes.
        viewModelScope.launch { TripLogDb.changed.collect { refreshRange() } }
        viewModelScope.launch { Arrivals.status.collect { a -> _state.update { it.copy(arrival = a) } } }
        viewModelScope.launch { Arrivals.running.collect { r -> _state.update { it.copy(arrivalRunning = r) } } }
        // Auto-completed while the phone screen is up: same as the green button, so show the 5-second countdown here.
        viewModelScope.launch {
            Arrivals.completed.collect { id ->
                // In the car, the car screen shows the countdown instead (so navigation isn't opened twice).
                if (!Arrivals.phoneVisible || Arrivals.carConnected) return@collect
                val list = repo.stops.value
                val done = list.stops.firstOrNull { it.id == id } ?: return@collect
                val next = list.next
                _state.update {
                    it.copy(
                        askNavigateNext = next != null,
                        note = "Auto-completed ${done.address} (stopped there 2 min). Wrong? Tap Restore under Done." +
                            if (next == null) " All stops done. Good on ya!" else "",
                    )
                }
            }
        }
        viewModelScope.launch {
            // Distance to go: work it out again when the to-do stops or their order change (after a
            // short pause, so a drag doesn't fire a request per slot), and every 60 s while driving
            // (1.20.2: was 90 s; a new road time is only fetched after moving 300 m+).
            repo.stops.map { l -> l.open.map { it.location } }.distinctUntilChanged().collectLatest { points ->
                if (points.isEmpty()) { _state.update { it.copy(distanceToGo = null, driveMsToGo = null, legMeters = null) }; return@collectLatest }
                delay(1_500)
                while (true) {
                    refreshDistanceToGo(points)
                    delay(60_000)
                }
            }
        }
        viewModelScope.launch {
            // On launch, only speak up when there is something to install. Play copies update
            // through Google Play only (Play policy bans self-updating), so they skip GitHub.
            if (BuildConfig.PLAY_BUILD) return@launch
            val r = Updater.check()
            if (r is UpdateCheck.Newer) _state.update { it.copy(update = r.release) }
        }
    }

    // --- CSV export / import (1.15b) ---

    /** The to-do stops, in order, as CSV text for the share sheet. Null when there's nothing to do. */
    fun exportCsv(): String? = _state.value.stops.open.takeIf { it.isNotEmpty() }?.let(RunCsv::export)

    /** A CSV arrived (picked in ⋮, opened from another app, or shared to Truckie): ask what to do with it. */
    fun csvOpened(text: String) {
        val read = RunCsv.import(text)
        if (read.stops.isEmpty()) {
            _state.update { it.copy(note = "No stops in that file. " + read.skipped.take(3).joinToString(" ")) }
            return
        }
        _state.update { it.copy(csvImport = read) }
    }

    fun cancelCsvImport() = _state.update { it.copy(csvImport = null) }

    /**
     * Replace: the to-do list becomes the file (done stops stay under Done, restorable).
     * Otherwise the file's stops go on the end. Rows without lat/lng are looked up by address first.
     */
    fun importCsv(replace: Boolean) {
        val read = _state.value.csvImport ?: return
        _state.update { it.copy(csvImport = null) }
        viewModelScope.launch {
            val missing = read.stops.count { it.location == null }
            if (missing > 0) _state.update { it.copy(busy = "Finding $missing address${if (missing == 1) "" else "es"}…") }
            val here = places.here()
            val notFound = mutableListOf<String>()
            val ready = read.stops.mapNotNull { s ->
                val at = s.location ?: runCatching { places.search(s.address, here).firstOrNull()?.location }.getOrNull()
                if (at == null) notFound += s.address
                at?.let { Triple(s.address, it, s.type) }
            }
            change { l ->
                val base = if (replace) l.copy(stops = l.stops.filter { it.isDone }) else l
                ready.fold(base) { acc, (address, at, type) -> acc.add(address, at, type) }
            }
            val note = buildString {
                append(if (replace) "To-do list replaced with ${ready.size} stops from the file." else "Added ${ready.size} stops from the file.")
                if (notFound.isNotEmpty()) append(" Couldn't find: ${notFound.take(3).joinToString("; ")}${if (notFound.size > 3) " and ${notFound.size - 3} more" else ""}.")
                if (read.skipped.isNotEmpty()) append(" Skipped ${read.skipped.size} line${if (read.skipped.size == 1) "" else "s"} (${read.skipped.first()}).")
            }
            _state.update { it.copy(busy = null, note = note) }
        }
    }

    fun csvFailed(why: String) = _state.update { it.copy(note = why) }

    // --- Distance to go (1.15b) ---

    private var lastStops: List<LatLng>? = null
    private var lastHere: LatLng? = null

    /**
     * One OSRM route request from here through the to-do stops in order. Asked again only when a
     * stop changed, or you've moved 300 m+ with Truckie on screen, so the free server isn't
     * hammered. No signal: straight-line sum with a "~" (and another try in 90 s).
     */
    private suspend fun refreshDistanceToGo(stops: List<LatLng>) {
        val here = places.here()
        val shown = _state.value.distanceToGo != null
        val stopsChanged = stops != lastStops
        val movedFar = here != null && lastHere.let { it == null || Geo.haversineMeters(it, here) > 300 }
        if (shown && !stopsChanged && (!movedFar || !Arrivals.phoneVisible)) return
        val route = listOfNotNull(here) + stops
        if (route.size < 2) {
            // One stop and no GPS fix: nothing to measure yet.
            _state.update { it.copy(distanceToGo = null, driveMsToGo = null, legMeters = null) }
            return
        }
        // Instant estimate first, so the label never sits empty while OSRM thinks.
        val straight = DistanceToGo.straightLineMeters(route)
        if (_state.value.distanceToGo == null) {
            _state.update { it.copy(distanceToGo = DistanceToGo.label(DistanceToGo.withBuffer(straight), estimate = true), driveMsToGo = Eta.offlineDriveMs(straight), driveMeasuredAt = System.currentTimeMillis()) }
        }
        val road = try {
            DistanceToGo.parseRoute(Http.get(DistanceToGo.routeUrl(route)))
        } catch (e: CancellationException) {
            throw e // the stops changed mid-request: the newer run takes over
        } catch (_: Exception) {
            null
        }
        // 1.20.3: +10% on the km to do, for range planning.
        val text = if (road != null) DistanceToGo.label(DistanceToGo.withBuffer(road.meters), estimate = false)
        else DistanceToGo.label(DistanceToGo.withBuffer(straight), estimate = true)
        val drive = if (road != null) Eta.driveMs(road.seconds) else Eta.offlineDriveMs(straight)
        if (road != null) { lastStops = stops; lastHere = here }
        // 1.21: one leg per to-do stop for the charge line (no GPS: the first stop costs nothing to reach).
        val legs = (road?.legMeters?.takeIf { it.size == route.size - 1 } ?: DistanceToGo.straightLineLegs(route))
            .let { if (here == null) listOf(0.0) + it else it }
        _state.update { it.copy(distanceToGo = text, driveMsToGo = drive, driveMeasuredAt = System.currentTimeMillis(), legMeters = legs) }
    }

    private fun change(f: (StopList) -> StopList) {
        val next = repo.change(f)
        _state.update { it.copy(stops = next) }
    }

    // --- Adding stops (always appended to the end) ---

    fun addStop(text: String, type: StopType) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Finding address…", note = null) }
            val found = runCatching { places.search(text, places.here()) }
            _state.update { it.copy(busy = null) }
            found.onFailure { e -> _state.update { it.copy(note = "Couldn't look that up (${e.message}). Check signal, or paste lat,lng.") } }
            val list = found.getOrDefault(emptyList())
            when {
                found.isFailure -> Unit
                list.isEmpty() -> _state.update { it.copy(note = "No match for \"${text.trim()}\". Try adding the suburb.") }
                list.size == 1 -> addPlace(list[0], type)
                else -> _state.update { it.copy(choices = list, choiceType = type) }
            }
        }
    }

    fun addPlace(place: Place, type: StopType) {
        change { it.add(place.label, place.location, type) }
        _state.update { it.copy(choices = emptyList(), note = "Added to the end: ${place.label}") }
    }

    fun dismissChoices() = _state.update { it.copy(choices = emptyList()) }

    // --- Adding several stops by voice (v0.9.0) ---

    private var voiceIds = 0

    /**
     * What voice typing heard (v0.10.0). Returns true to open the mic again (keep listening),
     * false when the driver said "done" / "stop" or the check list is showing.
     *
     * Hands-free (default): each stop is looked up and added to the end straight away. Lookups run
     * one at a time behind [voiceQueue], so stops land in the order spoken even while the mic is open.
     * Check list (⋮ option): split into stops and shown for checking first, as in v0.9.0.
     */
    fun voiceHeard(transcript: String, allPickups: Boolean): Boolean {
        val heard = VoiceStops.hear(transcript)
        val spoken = heard.stops.map { if (allPickups) it.copy(type = StopType.PICKUP) else it }
        if (_state.value.voiceCheckList) {
            if (spoken.isEmpty()) {
                if (!heard.finished) _state.update { it.copy(note = "Didn't catch an address in \"${transcript.trim()}\". Say \"next\" between stops.") }
                return false
            }
            val items = spoken.map { VoiceItem(++voiceIds, it.text, it.type) }
            _state.update { it.copy(voice = it.voice.orEmpty() + items, note = null) }
            viewModelScope.launch { items.forEach { lookUp(it.id, it.heard) } }
            return false
        }
        // 1.19.1: the phone's speech service often hands over "258 Leitchs Road" and "Brendale" as two
        // turns when the driver pauses. An address still missing its suburb waits a moment for the rest.
        var stops = spoken
        val held = heldStop
        heldStop = null
        heldFlush?.cancel()
        if (held != null) {
            stops = if (stops.isNotEmpty() && VoiceStops.continues(held.text, transcript)) {
                listOf(held.copy(text = held.text + " " + stops.first().text)) + stops.drop(1)
            } else listOf(held) + stops
        }
        if (!heard.finished && stops.isNotEmpty() && VoiceStops.incomplete(stops.last().text)) {
            heldStop = stops.last()
            stops = stops.dropLast(1)
            holdForMore()
        }
        stops.forEach(::queueVoiceAdd)
        if (spoken.isEmpty() && held == null && !heard.finished) {
            _state.update { it.copy(note = "Didn't catch an address in \"${transcript.trim()}\". Say it again, or \"done\" / \"stop\" to finish.") }
        }
        if (heard.finished) voiceFinished()
        return !heard.finished
    }

    private var heldStop: SpokenStop? = null
    private var heldFlush: kotlinx.coroutines.Job? = null

    private fun queueVoiceAdd(stop: SpokenStop) {
        val session = voiceSession
        session.queued++
        viewModelScope.launch { voiceQueue.withLock { autoAdd(stop, session) } }
    }

    /** Adds the held address once the driver has stopped talking for [VOICE_HOLD_MS]. */
    private fun holdForMore() {
        heldFlush?.cancel()
        heldFlush = viewModelScope.launch {
            delay(VOICE_HOLD_MS)
            heldStop?.let { heldStop = null; queueVoiceAdd(it) }
        }
    }

    private fun flushHeldStop() {
        heldFlush?.cancel()
        heldStop?.let { heldStop = null; queueVoiceAdd(it) }
    }

    /** Hands-free voice: counts for the note when the driver finishes. */
    private class VoiceSession { var queued = 0; var added = 0; val missed = mutableListOf<String>() }
    private var voiceSession = VoiceSession()
    private val voiceQueue = Mutex()

    private suspend fun autoAdd(stop: SpokenStop, session: VoiceSession) {
        val found = runCatching { places.search(stop.text, places.here()) }.getOrDefault(emptyList())
        val place = found.firstOrNull()
        // 1.19.1: keep the spoken address when the lookup lost the house number, so Navigate sends
        // Google Maps / Waze the full address, not the middle of the street or suburb.
        val address = place?.let { AddressMatch.addressFor(stop.text, it) }
        if (place != null && address != null) {
            change { it.add(address, place.location, stop.type) }
            session.added++
        } else {
            session.missed += stop.text
        }
        val last = when {
            place == null -> " Couldn't find \"${stop.text}\"."
            AddressMatch.exact(stop.text, place) -> " Last: ${place.label}"
            else -> " Last: $address (map pin is near it; Navigate uses the full address)"
        }
        _state.update { it.copy(note = voiceNote(session, done = false) + last) }
    }

    private fun voiceNote(s: VoiceSession, done: Boolean): String = buildString {
        append(if (done) "Voice: added ${s.added} stop${if (s.added == 1) "" else "s"} in the order you said them." else "🎤 Added ${s.added}.")
        if (done && s.missed.isNotEmpty()) append(" Not found, type these in: ${s.missed.joinToString("; ")}.")
    }

    /** "done", or the mic was closed: say what got added once every lookup has finished. */
    fun voiceFinished() {
        flushHeldStop()
        val session = voiceSession
        voiceSession = VoiceSession()
        if (session.queued == 0) return
        viewModelScope.launch { voiceQueue.withLock { _state.update { it.copy(note = voiceNote(session, done = true)) } } }
    }

    fun setVoiceCheckList(on: Boolean) {
        prefs.voiceCheckList = on
        _state.update {
            it.copy(
                voiceCheckList = on,
                note = if (on) "Voice: Truckie shows a check list before adding." else "Voice: each stop you say is added straight away; say \"done\" or \"stop\" to finish.",
            )
        }
    }

    private suspend fun lookUp(id: Int, text: String) {
        val found = runCatching { places.search(text, places.here()) }
        updateVoice(id) {
            it.copy(
                heard = text, looking = false, pick = 0,
                matches = AddressMatch.rank(text, found.getOrDefault(emptyList())),
                error = found.exceptionOrNull()?.let { e -> "Couldn't look up (${e.message ?: "no signal"})" },
            )
        }
    }

    private fun updateVoice(id: Int, f: (VoiceItem) -> VoiceItem) =
        _state.update { s -> s.copy(voice = s.voice?.map { if (it.id == id) f(it) else it }) }

    /** Tap a row: use its next match. */
    fun voiceNextMatch(id: Int) = updateVoice(id) { if (it.matches.size > 1) it.copy(pick = (it.pick + 1) % it.matches.size) else it }
    fun voiceToggleType(id: Int) = updateVoice(id) { it.copy(type = if (it.type == StopType.PICKUP) StopType.DELIVERY else StopType.PICKUP) }
    fun voiceRemove(id: Int) = _state.update { s -> s.copy(voice = s.voice?.filterNot { it.id == id }) }

    /** Fix a misheard stop by typing, then look it up again. */
    fun voiceRetype(id: Int, text: String) {
        if (text.isBlank()) return
        updateVoice(id) { it.copy(heard = text.trim(), looking = true, error = null, matches = emptyList()) }
        viewModelScope.launch { lookUp(id, text.trim()) }
    }

    fun voiceCancel() = _state.update { it.copy(voice = null) }

    /** "Add all": every found stop goes on the end, in the order spoken. */
    fun voiceAddAll() {
        val items = _state.value.voice ?: return
        val ready = items.filter { it.place != null }
        change { l -> ready.fold(l) { acc, v -> acc.add(AddressMatch.addressFor(v.heard, v.place!!), v.place!!.location, v.type) } }
        val missed = items.filter { it.place == null }.map { it.heard }
        val note = buildString {
            append("Added ${ready.size} stop${if (ready.size == 1) "" else "s"} to the end, in the order you said them.")
            if (missed.isNotEmpty()) append(" Not found, so not added: ${missed.joinToString("; ")}.")
        }
        _state.update { it.copy(voice = null, note = note) }
    }

    fun voiceListening(on: Boolean) = _state.update { it.copy(voiceListening = on, voicePartial = "") }
    fun voicePartial(words: String) {
        // Still talking: keep holding an address that's waiting for its suburb.
        if (words.isNotBlank() && heldStop != null) holdForMore()
        _state.update { it.copy(voicePartial = words) }
    }

    /** Voice typing isn't on this phone, or it gave up. */
    fun voiceUnavailable(why: String) = _state.update { it.copy(note = why) }

    // --- The driving loop ---

    /** "Delivery completed?": strike the stop out, then ask "Navigate to next stop?". */
    fun completeNext() {
        val next = _state.value.stops.next ?: return
        change { it.complete(next.id, System.currentTimeMillis()) }
        _state.update { it.copy(askNavigateNext = it.stops.next != null, note = if (it.stops.next == null) "All stops done. Good on ya!" else null) }
    }

    // --- 1.16: shifts and the day summary ---

    fun showShiftPrompt() = _state.update { it.copy(shiftPrompt = true) }

    /** Start/Continue: starts (or keeps) logging and goes back to the stops. */
    fun startContinue() {
        val ok = TripLogService.start(getApplication<Application>())
        _state.update {
            it.copy(
                shiftPrompt = false, shiftOn = prefs.shiftOn,
                note = if (ok) it.note else "Truckie needs location to log your shift. Allow it for Truckie in Android settings, then tap Start/Continue in ⋮.",
            )
        }
    }

    /**
     * 1.21: the range typed after Start/Continue, in km. Null (Skip) keeps today's earlier one.
     * Remembers today's logged km at that moment, so km driven afterwards come off it.
     */
    fun setRange(km: Int?) {
        if (km == null) return
        viewModelScope.launch {
            val today = TripTracker().dateOf(System.currentTimeMillis())
            val metres = withContext(Dispatchers.IO) { TripLogDb.get(getApplication()).day(today).metres }
            prefs.rangeKm = km; prefs.rangeDate = today; prefs.rangeMetresAtSet = metres.toFloat()
            refreshRange()
        }
    }

    /** 1.21: today's range reference and logged km into the state (a range typed on another day doesn't count). */
    private suspend fun refreshRange() {
        val today = TripTracker().dateOf(System.currentTimeMillis())
        val metres = withContext(Dispatchers.IO) { runCatching { TripLogDb.get(getApplication()).day(today).metres }.getOrDefault(0.0) }
        val range = prefs.rangeKm.takeIf { it > 0 && prefs.rangeDate == today }
        _state.update { it.copy(rangeKm = range, rangeMetresAtSet = prefs.rangeMetresAtSet.toDouble(), todayMetres = metres) }
    }

    /** End shift: closes the shift's row (nothing is deleted), stops logging, shows the day summary. */
    fun endShift() {
        TripLogService.endShift(getApplication<Application>())
        _state.update { it.copy(shiftPrompt = false, shiftOn = false, showSummary = true) }
    }

    fun openSummary() = _state.update { it.copy(showSummary = true) }
    fun closeSummary() = _state.update { it.copy(showSummary = false) }

    fun dismissNavigateNext() = _state.update { it.copy(askNavigateNext = false) }

    fun restore(id: Long) = change { it.restore(id) }
    fun remove(id: Long) = change { it.remove(id) }
    fun makeNext(id: Long) { if (Features.MANUAL_REORDER) change { it.makeNext(id) } }
    fun move(id: Long, by: Int) { if (Features.MANUAL_REORDER) change { it.move(id, by) } }

    /** Drag and drop: [id] takes the place of [targetId]; stops in between shift by one. */
    fun dragTo(id: Long, targetId: Long) { if (Features.DRAG_REORDER) change { it.moveTo(id, targetId) } }
    fun setType(id: Long, type: StopType) = change { it.setType(id, type) }
    fun clearAll() = change { it.cleared() }

    /** "Undo optimize": back to the order the stops were added. */
    fun undoOptimize() {
        change { it.inAddedOrder() }
        _state.update { it.copy(note = "Stops are back in the order you added them.") }
    }

    fun setNavApp(app: NavApp) {
        prefs.navApp = app
        _state.update { it.copy(navApp = app) }
    }

    // --- Auto-complete on arrival (v0.5) ---

    fun setAutoComplete(on: Boolean) {
        val ctx = getApplication<Application>()
        prefs.autoComplete = on
        _state.update { it.copy(autoComplete = on) }
        if (!on) {
            ArrivalService.stop(ctx)
            _state.update { it.copy(note = "Auto-complete is off. Tap the green button at each stop.") }
            return
        }
        val started = ArrivalService.startIfWanted(ctx)
        val note = when {
            !ArrivalService.hasLocationPermission(ctx) -> "Auto-complete needs precise location. Allow it for Truckie in Android settings."
            !started && !prefs.shiftOn -> "Auto-complete is on. It starts watching when you tap Start/Continue."
            !started && _state.value.stops.next == null -> "Auto-complete is on. It starts watching when you have a stop to do."
            !started -> "Auto-complete is on, but couldn't start. Close and reopen Truckie."
            else -> "Auto-complete is on: stop within ${prefs.arrivalRadiusM} m of the next stop for ${ArrivalRules.mmss(prefs.arrivalDwellSeconds)} and it's ticked off."
        }
        _state.update { it.copy(note = note) }
    }

    /** Stop timer: 1:00 → 1:30 → 2:00 → 2:30 → 3:00 → 1:00. */
    fun cycleArrivalDwell() {
        val choices = ArrivalRules.DWELL_CHOICES_SECONDS
        val s = choices[(choices.indexOf(prefs.arrivalDwellSeconds) + 1) % choices.size]
        prefs.arrivalDwellSeconds = s
        _state.update { it.copy(arrivalDwellSeconds = s, note = "Stop timer is now ${ArrivalRules.mmss(s)}: stay stopped in the zone that long and the stop is ticked off.") }
    }

    /** Arrival zone: 100 → 150 → 250 → 100 m. */
    fun cycleArrivalRadius() {
        val choices = ArrivalRules.RADIUS_CHOICES
        val r = choices[(choices.indexOf(prefs.arrivalRadiusM) + 1) % choices.size]
        prefs.arrivalRadiusM = r
        _state.update { it.copy(arrivalRadiusM = r, note = "Arrival zone is now $r m around each stop.") }
    }

    /** Re-reads settings changed outside the app (e.g. "Display over other apps", or Turn off from the notification). */
    fun refreshArrivalSettings() {
        val ctx = getApplication<Application>()
        _state.update { it.copy(autoComplete = prefs.autoComplete, canOpenMaps = ArrivalService.canOpenNavigationFromBackground(ctx)) }
    }

    fun setOptimizeBy(by: OptimizeBy) {
        prefs.optimizeBy = by
        _state.update { it.copy(optimizeBy = by) }
    }

    fun setOptimizeFrom(from: OptimizeFrom) {
        prefs.optimizeFrom = from
        val note = when (from) {
            OptimizeFrom.GPS -> "Optimize now starts from where you are (GPS)."
            OptimizeFrom.FIRST_IN_RUN -> "Optimize now keeps the top stop first and orders the rest from it. Drag a stop to the top to start there."
        }
        _state.update { it.copy(optimizeFrom = from, note = note) }
    }

    // --- Optimize (only when the driver asks) ---

    fun optimize() {
        if (!Features.OPTIMIZE) return
        when {
            Features.ROUTE_SOLVER -> solveRoute()
            _state.value.optimizeFrom == OptimizeFrom.FIRST_IN_RUN -> chainFromFirstInRun()
            else -> chainNearestNext()
        }
    }

    /**
     * Optimize (v0.4.1): from where you are, go to the nearest stop by road, then from that stop
     * to the nearest one left, and so on. "Nearest" is road distance or drive time, per the menu.
     */
    private fun chainNearestNext() {
        val open = _state.value.stops.open
        if (open.size < 2) {
            _state.update { it.copy(note = "Add at least 2 stops to optimize.") }
            return
        }
        val here = places.here()
        if (here == null) {
            _state.update { it.copy(note = "Truckie doesn't know where you are yet. Turn on location (and allow it for Truckie), then tap Optimize again.") }
            return
        }
        val by = _state.value.optimizeBy
        viewModelScope.launch {
            _state.update { it.copy(busy = "Optimizing ${open.size} stops ${by.short}…", note = null) }
            val points = listOf(here) + open.map { it.location }
            // One OSRM call for the whole road grid; straight-line estimates if there's no signal.
            val road = runCatching { Osrm.parseGrid(Http.get(Osrm.gridUrl(points, by)), points, by) }.getOrNull()
            val grid = road ?: Geo.estimateGrid(points, by)
            val order = withContext(Dispatchers.Default) { Planner.nearestNextOrder(open, grid) }
            if (!applyOrder(order)) return@launch
            val basis = if (road != null) by.short else "by straight-line distance (no road data, check signal)"
            _state.update { it.copy(busy = null, note = "Optimized ${open.size} stops, nearest next $basis.") }
        }
    }

    /**
     * Optimize from first in run (1.18.2): the stop at the top of the list stays stop 1 (drag one
     * there first), then nearest next by road from it. No GPS needed.
     */
    private fun chainFromFirstInRun() {
        val open = _state.value.stops.open
        if (open.size < 3) {
            _state.update { it.copy(note = "Add at least 3 stops to optimize from the first in the run (the top one stays put).") }
            return
        }
        val by = _state.value.optimizeBy
        viewModelScope.launch {
            _state.update { it.copy(busy = "Optimizing ${open.size} stops from ${open[0].address}…", note = null) }
            val points = open.map { it.location }
            val road = runCatching { Osrm.parseGrid(Http.get(Osrm.gridUrl(points, by)), points, by) }.getOrNull()
            val grid = road ?: Geo.estimateGrid(points, by)
            val order = withContext(Dispatchers.Default) { Planner.fromFirstOrder(open, grid) }
            if (!applyOrder(order)) return@launch
            val basis = if (road != null) by.short else "by straight-line distance (no road data, check signal)"
            _state.update { it.copy(busy = null, note = "Optimized ${open.size} stops from the first in the run (kept on top), nearest next $basis.") }
        }
    }

    /** Kept for later (Features.ROUTE_SOLVER): the shortest drive through every stop. */
    private fun solveRoute() {
        val open = _state.value.stops.open
        if (open.size < 2) {
            _state.update { it.copy(note = "Add at least 2 stops to optimize.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = "Optimizing ${open.size} stops…", note = null) }
            val here = places.here()
            val points = Planner.gridPoints(open, here)
            // Road times from OSRM; straight-line estimates if there's no signal or it fails.
            val road = runCatching { Osrm.parseTable(Http.get(Osrm.tableUrl(points)), points) }.getOrNull()
            val matrix = road ?: Geo.estimateMatrix(points)
            val order = withContext(Dispatchers.Default) { Planner.optimizedOrder(open, here, matrix) }
            if (!applyOrder(order)) return@launch
            val idx = order.map { id -> open.indexOfFirst { it.id == id } + if (here != null) 1 else 0 }
            val path = (if (here != null) listOf(0) else emptyList()) + idx
            val minutes = (RouteOptimizer.cost(path, matrix) / 60).toInt()
            val from = if (here != null) "from your position" else "from the next stop"
            val basis = if (road != null) "road times" else "straight-line estimate, no road data"
            _state.update { it.copy(busy = null, note = "Optimized ${open.size} stops $from: about ${formatMinutes(minutes)} driving ($basis).") }
        }
    }

    /** Applies a new order unless the open stops changed while it was being worked out. */
    private fun applyOrder(order: List<Long>): Boolean {
        if (_state.value.stops.open.map { it.id }.toSet() != order.toSet()) {
            _state.update { it.copy(busy = null, note = "Stops changed while optimizing. Tap Optimize again.") }
            return false
        }
        change { it.withOpenOrder(order) }
        return true
    }

    // --- Updates ---

    fun dismissUpdate() = _state.update { it.copy(update = null) }

    fun downloadAndInstall() {
        val r = _state.value.update ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _state.update { it.copy(updateBusy = true) }
            val apk = runCatching { Updater.download(ctx, r) }
            _state.update { it.copy(updateBusy = false) }
            apk.onFailure { e -> _state.update { it.copy(update = null, note = "Update download failed (${e.message}). It'll ask again next launch.") } }
            apk.onSuccess { file ->
                val aaReady = Updater.androidAutoReady(ctx)
                when (Updater.install(ctx, file)) {
                    InstallRoute.INSTALL_WITH_OPTIONS -> _state.update {
                        it.copy(update = null, note = "Opened in Install with Options. Turn on its installer option, set it to ${Updater.PLAY_STORE}, then Install, so Android Auto keeps showing Truckie.")
                    }
                    InstallRoute.ANDROID_INSTALLER -> _state.update {
                        it.copy(update = null, note = if (aaReady) "Heads up: installing this way can hide Truckie in Android Auto again. Install with Options isn't on this phone, so redo the Play-installer install afterwards (⋮ > Android Auto)." else null)
                    }
                    InstallRoute.NEEDS_PERMISSION -> _state.update { it.copy(note = "Allow Truckie to install apps, then tap Update now again.") }
                }
            }
        }
    }

    /** ⋮ > Android Auto: says whether Android Auto will show Truckie, and how to fix it if not. */
    fun androidAutoStatus() {
        val ctx = getApplication<Application>()
        val by = Updater.installer(ctx)
        val note = if (by == Updater.PLAY_STORE) {
            "Android Auto: ready. Truckie is installed with Google Play as its installer, so Android Auto can list it. " +
                "If it still doesn't show: Android Auto settings > tap Version 10 times > ⋮ Developer settings > tick Unknown sources, then reconnect the car."
        } else {
            "Android Auto: hidden. Truckie was installed by ${by ?: "an unknown app"}, and Android Auto only lists apps installed by Google Play. " +
                "Fix: with Shizuku running, open the Truckie APK in Install with Options, set the installer to ${Updater.PLAY_STORE}, and install. " +
                "Or from a PC: adb install -r -i ${Updater.PLAY_STORE} truckie.apk"
        }
        _state.update { it.copy(note = note) }
    }

    fun checkForUpdates() {
        if (BuildConfig.PLAY_BUILD) {
            _state.update { it.copy(note = "This copy of Truckie ${BuildConfig.VERSION_NAME} comes from Google Play: updates arrive through the Play Store.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(note = "Checking GitHub for updates…") }
            when (val r = Updater.check()) {
                is UpdateCheck.Newer -> _state.update { it.copy(update = r.release, note = null) }
                is UpdateCheck.UpToDate -> _state.update {
                    it.copy(note = "You're up to date: Truckie ${BuildConfig.VERSION_NAME}" + (r.latestTag?.let { t -> " (latest release is $t)." } ?: "."))
                }
                is UpdateCheck.Failed -> _state.update { it.copy(note = "Update check failed. ${r.reason}") }
            }
        }
    }

    private fun formatMinutes(m: Int) = if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}
