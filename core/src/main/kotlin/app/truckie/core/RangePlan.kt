package app.truckie.core

/**
 * 1.21 (Aurora, EV range): at Start/Continue the driver types the range the dash shows. Truckie takes
 * off the km driven since then (from the shift's GPS log) and walks the to-do stops in order, leg by
 * leg by road plus the 10% km buffer, and puts a "Charge here" line after the last stop that still
 * leaves more than 30% of the typed range. It's an early nudge to start looking for a charger, not
 * the hard reserve. Works for any vehicle, because the reference is whatever the driver types.
 */
object RangePlan {
    /** The line goes where the range would drop under this share of the typed range. */
    const val CHARGE_AT = 0.30

    /** Ranges the box accepts, in km. */
    val VALID_KM = 10..2000

    /** Typed text to a range in km, or null if it isn't a sensible number. */
    fun parseKm(text: String): Int? = text.trim().filter { it.isDigit() }.takeIf { it.isNotEmpty() && it.length <= 5 }
        ?.toInt()?.takeIf { it in VALID_KM }

    /** Range left now: the typed range less the km driven since it was typed (never below 0). */
    fun kmLeftNow(rangeKm: Int, metresAtSet: Double, metresNow: Double): Double =
        maxOf(0.0, rangeKm - maxOf(0.0, metresNow - metresAtSet) / 1000.0)

    /**
     * Where the line goes. [afterIndex] is the to-do stop (0 = next stop) the line sits under;
     * -1 means above the next stop (already under 30%: charge now). [kmLeft] is the range left
     * at that point.
     */
    data class ChargeLine(val afterIndex: Int, val kmLeft: Double)

    /**
     * [legMeters] has one entry per to-do stop: the road metres to reach it from the one before
     * (the first from where you are, or 0 without GPS). Null when every stop fits above 30%.
     */
    fun chargeLine(rangeKm: Int, kmLeftNow: Double, legMeters: List<Double>, buffer: Double = DistanceToGo.BUFFER): ChargeLine? {
        val floor = rangeKm * CHARGE_AT
        var left = kmLeftNow
        if (left < floor) return ChargeLine(-1, left)
        legMeters.forEachIndexed { i, m ->
            val after = left - m * buffer / 1000.0
            if (after < floor) return ChargeLine(i - 1, left)
            left = after
        }
        return null
    }

    /** "~98 km left", whole km. */
    fun kmText(km: Double): String = "~${Math.round(km)} km left"
}
