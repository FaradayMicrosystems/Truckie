package app.truckie.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * "~142 km to go" beside the done counter (1.15b): how far it is to drive from where you are
 * through every stop still to do, in the order on screen. Read-only, never tappable.
 */
object DistanceToGo {
    /** One OSRM route call through all the points in order; only the total distance is asked for. */
    fun routeUrl(points: List<LatLng>, base: String = "https://router.project-osrm.org"): String =
        "$base/route/v1/driving/" + points.joinToString(";") { p ->
            String.format(Locale.US, "%.6f,%.6f", p.lng, p.lat)
        } + "?overview=false&steps=false"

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
     * The label text. Road distance reads "142 km to go"; a straight-line estimate gets a "~".
     * Under 10 km shows one decimal so the last few stops still count down.
     */
    fun label(meters: Double, estimate: Boolean): String {
        val km = meters / 1000.0
        val num = when {
            km < 10 -> String.format(Locale.US, "%.1f", km)
            else -> String.format(Locale.US, "%,d", Math.round(km))
        }
        return (if (estimate) "~" else "") + "$num km to go"
    }

    @Serializable private data class Leg(val distance: Double = 0.0)
    @Serializable private data class Route(val code: String = "", val routes: List<Leg> = emptyList())

    private val JSON = Json { ignoreUnknownKeys = true }
}
