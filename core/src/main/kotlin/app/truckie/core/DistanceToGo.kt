package app.truckie.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * "142 km to do (12)" as the to-do heading (1.15b beside the done counter, 1.15.1b in front of "to do"): how far it is to drive from where you are
 * through every stop still to do, in the order on screen. Read-only, never tappable.
 */
object DistanceToGo {
    /**
     * One OSRM route call through all the points in order; only the total distance is asked for.
     * 1.21.1: continue_straight=false lets the route turn around at a stop. The car profile's default
     * forbids a U-turn at every stop, so after each drop the route had to carry on and find a way
     * back (a motorway the pin sat beside, a one-way, an industrial loop): Aurora saw 108 km to do
     * for a 23 km run around the port. Optimize uses OSRM's table, which never had this, so the
     * order was right while the km were not.
     */
    fun routeUrl(points: List<LatLng>, base: String = "https://router.project-osrm.org"): String =
        "$base/route/v1/driving/" + points.joinToString(";") { p ->
            String.format(Locale.US, "%.6f,%.6f", p.lng, p.lat)
        } + "?overview=false&steps=false&continue_straight=false"

    /** Metres by road for the whole route in a [routeUrl] answer. */
    fun parseRouteMeters(json: String): Double {
        val res = JSON.decodeFromString(Route.serializer(), json)
        require(res.code == "Ok") { "OSRM answered ${res.code}" }
        return res.routes.firstOrNull()?.distance ?: error("OSRM sent no route")
    }

    /** Offline estimate: each leg's straight line times 1.3 (roads wind), the same factor Optimize uses. */
    fun straightLineMeters(points: List<LatLng>): Double =
        points.zipWithNext { a, b -> Geo.haversineMeters(a, b) * 1.3 }.sum()

    /**
     * The distance text, e.g. "142 km"; a straight-line estimate gets a "~".
     * Under 10 km shows one decimal so the last few stops still count down.
     */
    fun label(meters: Double, estimate: Boolean): String {
        val km = meters / 1000.0
        val num = when {
            km < 10 -> String.format(Locale.US, "%.1f", km)
            else -> String.format(Locale.US, "%,d", Math.round(km))
        }
        return (if (estimate) "~" else "") + "$num km"
    }

    /**
     * 1.15.1b: the to-do heading itself carries the distance, so it reads "142 km to do (12)".
     * Without a distance yet (no stops measured, or no GPS and one stop) it stays "To do (12)".
     */
    fun heading(distance: String?, open: Int): String =
        if (distance != null && open > 0) "$distance to do ($open)" else "To do ($open)"

    /** 1.19: metres and seconds by road for the whole route in a [routeUrl] answer (the time is for the ETA). */
    fun parseRoute(json: String): RoadRoute {
        val res = JSON.decodeFromString(Route.serializer(), json)
        require(res.code == "Ok") { "OSRM answered ${res.code}" }
        val leg = res.routes.firstOrNull() ?: error("OSRM sent no route")
        return RoadRoute(leg.distance, leg.duration, leg.legs.map { it.distance })
    }

    /** 1.21: [legMeters] is each leg between the points in order (one fewer than the points), for the charge line. */
    data class RoadRoute(val meters: Double, val seconds: Double, val legMeters: List<Double> = emptyList())

    /** 1.21: offline legs, each straight line times 1.3, like [straightLineMeters]. */
    fun straightLineLegs(points: List<LatLng>): List<Double> =
        points.zipWithNext { a, b -> Geo.haversineMeters(a, b) * 1.3 }

    @Serializable private data class LegPart(val distance: Double = 0.0)
    @Serializable private data class Leg(val distance: Double = 0.0, val duration: Double = 0.0, val legs: List<LegPart> = emptyList())
    @Serializable private data class Route(val code: String = "", val routes: List<Leg> = emptyList())

    private val JSON = Json { ignoreUnknownKeys = true }
}
