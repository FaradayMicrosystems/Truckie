package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunCsvTest {
    private val stops = listOf(
        Stop(1, "12 Smith St, Parramatta NSW", LatLng(-33.81, 151.0), StopType.DELIVERY),
        Stop(2, "Unit 4, \"Block A\" 9 Foo Rd", LatLng(-33.9, 151.1), StopType.PICKUP),
    )

    @Test fun exportThenImportRoundTrips() {
        val csv = RunCsv.export(stops)
        assertTrue(csv.startsWith("order,type,address,lat,lng\n"))
        val back = RunCsv.import(csv)
        assertEquals(emptyList(), back.skipped)
        assertEquals(stops.map { CsvStop(it.address, it.type, it.location) }, back.stops)
    }

    @Test fun quotesCommasAndQuotes() {
        val line = RunCsv.export(stops).lines()[2]
        assertEquals("2,pickup,\"Unit 4, \"\"Block A\"\" 9 Foo Rd\",-33.900000,151.100000", line)
    }

    @Test fun orderColumnSortsRowsEditedByHand() {
        val csv = "order,type,address,lat,lng\n3,delivery,C,,\n1,delivery,A,,\n2,Pick up,B,,\n"
        val r = RunCsv.import(csv)
        assertEquals(listOf("A", "B", "C"), r.stops.map { it.address })
        assertEquals(StopType.PICKUP, r.stops[1].type)
        assertNull(r.stops[0].location)
    }

    @Test fun sheetsExtrasAreTolerated() {
        // Windows line ends, a BOM, a blank line, a missing address, columns in another order.
        val csv = "﻿Address,Latitude,Longitude\r\nA St,-33.1,151.2\r\n\r\n,1,2\r\nB St,,\r\n"
        val r = RunCsv.import(csv)
        assertEquals(listOf("A St", "B St"), r.stops.map { it.address })
        assertEquals(LatLng(-33.1, 151.2), r.stops[0].location)
        assertEquals(1, r.skipped.size)
    }

    @Test fun noHeaderMeansExportColumns() {
        val r = RunCsv.import("1,delivery,X Rd,-33.5,151.5")
        assertEquals(listOf(CsvStop("X Rd", StopType.DELIVERY, LatLng(-33.5, 151.5))), r.stops)
    }

    @Test fun emptyFileSaysSo() {
        assertEquals(listOf("The file is empty."), RunCsv.import("").skipped)
    }
}
