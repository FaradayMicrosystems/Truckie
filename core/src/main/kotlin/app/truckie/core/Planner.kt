package app.truckie.core

/** Turns the open stops plus where you are into an optimized driving order. */
object Planner {
    /**
     * Points to send for a travel-time grid: your position first (or, without one, the current
     * next stop, which then stays first), followed by the other open stops.
     */
    fun gridPoints(open: List<Stop>, here: LatLng?): List<LatLng> =
        if (here != null) listOf(here) + open.map { it.location } else open.map { it.location }

    /** Open stop ids in optimized order, given the grid for [gridPoints]. */
    fun optimizedOrder(open: List<Stop>, here: LatLng?, matrix: Array<DoubleArray>): List<Long> {
        if (open.size <= 1) return open.map { it.id }
        val order = RouteOptimizer.solve(matrix)
        return if (here != null) order.map { open[it - 1].id }
        else listOf(open[0].id) + order.map { open[it].id }
    }

    /**
     * Optimize as used in v0.2: open stops sorted nearest to farthest from where you are.
     * [distances] holds the distance from you to each open stop, in the same order as [open].
     * Stops at the same distance keep the order they were added.
     */
    fun nearestFirst(open: List<Stop>, distances: DoubleArray): List<Long> {
        require(distances.size == open.size) { "One distance per open stop" }
        return open.indices.sortedBy { distances[it] }.map { open[it].id }
    }

    /** Straight-line distance from [here] to each open stop, for when there is no road data. */
    fun straightLineDistances(open: List<Stop>, here: LatLng): DoubleArray =
        DoubleArray(open.size) { Geo.haversineMeters(here, open[it].location) }

    /**
     * Optimize from v0.4.1: a chain by road. From [here] go to the nearest open stop, then from
     * that stop to the nearest one left, and so on. [matrix] is the grid for
     * `listOf(here) + open.map { it.location }` (metres or seconds; only comparisons matter).
     */
    fun nearestNextOrder(open: List<Stop>, matrix: Array<DoubleArray>): List<Long> {
        require(matrix.size == open.size + 1) { "Grid must cover your position plus every open stop" }
        return RouteOptimizer.nearestNext(matrix).map { open[it - 1].id }
    }

    /**
     * Optimize from first in run (1.18.2): the top open stop stays stop 1, then nearest next from it.
     * [matrix] is the grid for `open.map { it.location }` (index 0 = the first stop).
     */
    fun fromFirstOrder(open: List<Stop>, matrix: Array<DoubleArray>): List<Long> {
        require(matrix.size == open.size) { "Grid must cover every open stop" }
        if (open.isEmpty()) return emptyList()
        return listOf(open[0].id) + RouteOptimizer.nearestNext(matrix).map { open[it].id }
    }
}
