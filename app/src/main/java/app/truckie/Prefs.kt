package app.truckie

import android.content.Context
import app.truckie.core.ArrivalRules
import app.truckie.core.NavApp
import app.truckie.core.OptimizeBy
import app.truckie.core.OptimizeFrom

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("truckie", Context.MODE_PRIVATE)

    init {
        // v0.13.0: Aurora's new defaults (auto-complete on, 1:00 stop timer, 250 m zone), applied once
        // to phones that already have Truckie too. After that the driver's own changes stick.
        if (!sp.getBoolean("defaults0130", false)) {
            sp.edit()
                .putBoolean("autoComplete", true)
                .putInt("arrivalDwellSeconds", DEFAULT_STOP_TIMER_SECONDS)
                .putInt("arrivalRadiusM", ArrivalRules.DEFAULT_RADIUS_M)
                .putBoolean("defaults0130", true)
                .apply()
        }
    }

    var navApp: NavApp
        get() = runCatching { NavApp.valueOf(sp.getString("navApp", null)!!) }.getOrDefault(NavApp.GOOGLE_MAPS)
        set(v) = sp.edit().putString("navApp", v.name).apply()

    var optimizeBy: OptimizeBy
        get() = if (!Features.OPTIMIZE_BY_DRIVE_TIME) OptimizeBy.ROAD_DISTANCE
            else runCatching { OptimizeBy.valueOf(sp.getString("optimizeBy", null)!!) }.getOrDefault(OptimizeBy.DRIVE_TIME)
        set(v) = sp.edit().putString("optimizeBy", v.name).apply()

    /** 1.18.2: where Optimize starts, the phone's GPS (default) or the stop at the top of the list. */
    var optimizeFrom: OptimizeFrom
        get() = runCatching { OptimizeFrom.valueOf(sp.getString("optimizeFrom", null)!!) }.getOrDefault(OptimizeFrom.GPS)
        set(v) = sp.edit().putString("optimizeFrom", v.name).apply()

    /** Auto-complete a stop after stopping at it for the stop timer (v0.5). On by default since v0.13.0. */
    var autoComplete: Boolean
        get() = sp.getBoolean("autoComplete", true)
        set(v) = sp.edit().putBoolean("autoComplete", v).apply()

    /** Stop timer in seconds: 60, 90, 120, 150 or 180 (v0.5.3). */
    var arrivalDwellSeconds: Int
        get() = sp.getInt("arrivalDwellSeconds", DEFAULT_STOP_TIMER_SECONDS).takeIf { it in ArrivalRules.DWELL_CHOICES_SECONDS } ?: DEFAULT_STOP_TIMER_SECONDS
        set(v) = sp.edit().putInt("arrivalDwellSeconds", v).apply()

    /** Arrival zone radius in metres: 100, 150 or 250. */
    var arrivalRadiusM: Int
        get() = sp.getInt("arrivalRadiusM", ArrivalRules.DEFAULT_RADIUS_M).takeIf { it in ArrivalRules.RADIUS_CHOICES } ?: ArrivalRules.DEFAULT_RADIUS_M
        set(v) = sp.edit().putInt("arrivalRadiusM", v).apply()

    /** v0.7.0: next-stop card folded down to one line, so more of the run fits on screen. */
    var headerCollapsed: Boolean
        get() = sp.getBoolean("headerCollapsed", false)
        set(v) = sp.edit().putBoolean("headerCollapsed", v).apply()

    /** v0.8.0: in split screen, open Maps/Waze in the other half so Truckie stays on screen. On by default. */
    var splitScreenAdjacent: Boolean
        get() = sp.getBoolean("splitScreenAdjacent", true)
        set(v) = sp.edit().putBoolean("splitScreenAdjacent", v).apply()

    /** v0.10.0: show the voice check list before adding. Off: each spoken stop is added straight away. */
    var voiceCheckList: Boolean
        get() = sp.getBoolean("voiceCheckList", false)
        set(v) = sp.edit().putBoolean("voiceCheckList", v).apply()

    /** v0.13.0: the one-time "Let Truckie open Maps by itself?" question has been asked. */
    var openMapsAsked: Boolean
        get() = sp.getBoolean("openMapsAsked", false)
        set(v) = sp.edit().putBoolean("openMapsAsked", v).apply()

    /** 1.16: a shift is on (GPS driving log running) from Start/Continue until End shift. */
    var shiftOn: Boolean
        get() = sp.getBoolean("shiftOn", false)
        set(v) = sp.edit().putBoolean("shiftOn", v).apply()

    /** 1.21: the range typed at Start/Continue (km; 0 = none), the day it was typed, and that day's logged metres then. */
    var rangeKm: Int
        get() = sp.getInt("rangeKm", 0)
        set(v) = sp.edit().putInt("rangeKm", v).apply()
    var rangeDate: String
        get() = sp.getString("rangeDate", "") ?: ""
        set(v) = sp.edit().putString("rangeDate", v).apply()
    var rangeMetresAtSet: Float
        get() = sp.getFloat("rangeMetresAtSet", 0f)
        set(v) = sp.edit().putFloat("rangeMetresAtSet", v).apply()

    companion object {
        /** v0.13.0: the app starts with a 1:00 stop timer (the core rules keep 2:00 for their tests). */
        const val DEFAULT_STOP_TIMER_SECONDS = 60
    }
}
