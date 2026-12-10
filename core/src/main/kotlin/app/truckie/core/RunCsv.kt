package app.truckie.core

import java.util.Locale

/** One row read back from a CSV: [location] is null when the sheet only has an address. */
data class CsvStop(val address: String, val type: StopType, val location: LatLng?)

/** What an import found: the stops, plus a note for each line it couldn't read. */
data class CsvImport(val stops: List<CsvStop>, val skipped: List<String>)

/**
 * 1.15b: the to-do stops as a CSV, so the run can be fixed by hand in Sheets or Excel and read
 * back in if the app glitches. Columns: order, type, address, lat, lng. On import, order sorts the
 * rows (blank = where it sits), type is "pickup" or anything else for a delivery, and lat/lng may
 * be left blank to have Truckie look the address up.
 */
object RunCsv {
    val HEADER = listOf("order", "type", "address", "lat", "lng")

    fun export(stops: List<Stop>): String = buildString {
        appendLine(HEADER.joinToString(","))
        stops.forEachIndexed { i, s ->
            val row = listOf(
                (i + 1).toString(),
                if (s.type == StopType.PICKUP) "pickup" else "delivery",
                s.address,
                String.format(Locale.US, "%.6f", s.location.lat),
                String.format(Locale.US, "%.6f", s.location.lng),
            )
            appendLine(row.joinToString(",") { quote(it) })
        }
    }

    fun import(text: String): CsvImport {
        val rows = parse(text.removePrefix("﻿")).filter { r -> r.any { it.isNotBlank() } }
        if (rows.isEmpty()) return CsvImport(emptyList(), listOf("The file is empty."))
        // Header is optional: without one, assume the export's column order.
        val first = rows[0].map { it.trim().lowercase(Locale.US) }
        val hasHeader = "address" in first
        val col = if (hasHeader) first else HEADER
        fun idx(vararg names: String) = names.firstNotNullOfOrNull { n -> col.indexOf(n).takeIf { it >= 0 } }
        val iOrder = idx("order", "#", "stop")
        val iType = idx("type")
        val iAddr = idx("address") ?: return CsvImport(emptyList(), listOf("No address column."))
        val iLat = idx("lat", "latitude")
        val iLng = idx("lng", "lon", "long", "longitude")

        val skipped = mutableListOf<String>()
        val read = mutableListOf<Triple<Double, Int, CsvStop>>()
        rows.drop(if (hasHeader) 1 else 0).forEachIndexed { n, r ->
            val line = n + (if (hasHeader) 2 else 1)
            fun cell(i: Int?) = i?.let { r.getOrNull(it) }?.trim().orEmpty()
            val address = cell(iAddr)
            if (address.isEmpty()) { skipped += "Line $line: no address"; return@forEachIndexed }
            val type = if (cell(iType).lowercase(Locale.US).replace("-", "").replace(" ", "") in PICKUP) StopType.PICKUP else StopType.DELIVERY
            val lat = cell(iLat).toDoubleOrNull()
            val lng = cell(iLng).toDoubleOrNull()
            val location = if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) LatLng(lat, lng) else null
            val order = cell(iOrder).toDoubleOrNull() ?: Double.MAX_VALUE
            read += Triple(order, n, CsvStop(address, type, location))
        }
        // Stable: rows with the same (or no) order number keep the sheet's order.
        val stops = read.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
        return CsvImport(stops, skipped)
    }

    private val PICKUP = setOf("pickup", "p", "pickedup")

    private fun quote(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    /** RFC 4180 reader: quoted fields, doubled quotes, commas and line breaks inside quotes. */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (text.getOrNull(i + 1) == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row += field.toString(); field.clear() }
                '\r' -> {}
                '\n' -> { row += field.toString(); field.clear(); rows += row; row = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
        return rows
    }
}
