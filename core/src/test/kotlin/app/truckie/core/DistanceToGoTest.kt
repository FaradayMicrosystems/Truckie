package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DistanceToGoTest {
    @Test fun routeUrlKeepsOrderLngFirst() {
        val url = DistanceToGo.routeUrl(listOf(LatLng(-33.5, 151.25), LatLng(-33.6, 151.3)))
        assertEquals("https://router.project-osrm.org/route/v1/driving/151.250000,-33.500000;151.300000,-33.600000?overview=false&steps=false", url)
    }

    @Test fun readsTotalRoadDistance() {
        val json = """{"code":"Ok","routes":[{"distance":142345.6,"duration":9000,"legs":[]}],"waypoints":[]}"""
        assertEquals(142345.6, DistanceToGo.parseRouteMeters(json))
    }

    @Test fun refusesAnOsrmError() {
        assertFailsWith<IllegalArgumentException> { DistanceToGo.parseRouteMeters("""{"code":"NoRoute","routes":[]}""") }
    }

    @Test fun straightLineSumsEveryLegInOrder() {
        val a = LatLng(-33.0, 151.00); val b = LatLng(-33.0, 151.10); val c = LatLng(-33.0, 151.00)
        val there = Geo.haversineMeters(a, b) * 1.3
        assertEquals(there * 2, DistanceToGo.straightLineMeters(listOf(a, b, c)), 0.001)
        assertEquals(0.0, DistanceToGo.straightLineMeters(listOf(a)))
    }

    @Test fun kmToDoCarriesATenPercentBuffer() {
        assertEquals(110_000.0, DistanceToGo.withBuffer(100_000.0), 0.001)
        assertEquals("110 km", DistanceToGo.label(DistanceToGo.withBuffer(100_000.0), estimate = false))
    }

    @Test fun labels() {
        assertEquals("142 km", DistanceToGo.label(142_400.0, estimate = false))
        assertEquals("~1,204 km", DistanceToGo.label(1_204_000.0, estimate = true))
        assertEquals("8.4 km", DistanceToGo.label(8_420.0, estimate = false))
        assertTrue(DistanceToGo.label(300.0, estimate = true).startsWith("~0.3"))
    }

    @Test fun headingPutsTheDistanceInFrontOfToDo() {
        assertEquals("142 km to do (12)", DistanceToGo.heading("142 km", 12))
        assertEquals("~8.4 km to do (1)", DistanceToGo.heading("~8.4 km", 1))
        assertEquals("To do (12)", DistanceToGo.heading(null, 12))
        assertEquals("To do (0)", DistanceToGo.heading("3 km", 0))
    }
}
