package app.truckie

import android.content.Context
import app.truckie.core.StopList
import app.truckie.core.TripTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The one copy of the day's stops, shared by the phone screen and the Android Auto screen,
 * so a stop ticked off in the car is ticked off on the phone too (and the other way round).
 */
object StopRepository {
    private var store: Store? = null
    private var log: TripLogDb? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // One at a time, in order, so a tick and its Undo reach the day log in the right order.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val logIo = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val _stops = MutableStateFlow(StopList())
    val stops: StateFlow<StopList> = _stops

    @Synchronized
    fun init(context: Context): StopRepository {
        if (store == null) {
            val s = Store(context.applicationContext)
            store = s
            log = TripLogDb.get(context.applicationContext)
            _stops.value = s.load()
        }
        return this
    }

    /** Applies a change, then saves it in the background. Returns the new list. */
    @Synchronized
    fun change(f: (StopList) -> StopList): StopList {
        val before = _stops.value
        val next = f(before)
        _stops.value = next
        val s = store
        if (s != null) io.launch { s.save(next) }
        logTicks(before, next)
        return next
    }

    /**
     * 1.16: copies each stop ticked off (or put back) into the day log as it happens, so the
     * day summary's "stops ticked off" survives deleting or clearing stops. Removing stops logs nothing.
     */
    private fun logTicks(before: StopList, after: StopList) {
        val db = log ?: return
        val was = before.stops.associateBy { it.id }
        for (stop in after.stops) {
            val old = was[stop.id] ?: continue
            val at = stop.doneAt
            when {
                old.doneAt == null && at != null -> logIo.launch { db.stopDone(stop, at, TripTracker().dateOf(at)) }
                old.doneAt != null && at == null -> logIo.launch { db.stopUndone(stop.id) }
            }
        }
    }
}
