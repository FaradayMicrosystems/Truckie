package app.truckie.core

/**
 * 1.19.1: keeps the house number the driver said.
 *
 * Geocoders answer "258 Leitchs Road Brendale" with "Leitchs Rd, Brendale" (the middle of the
 * street) or just "Brendale" (the middle of the suburb) when they don't know that house. Truckie
 * used to save that answer's label as the stop's address, and Navigate hands the address text to
 * Google Maps / Waze, so the driver got sent to the street or suburb instead of the house.
 */
object AddressMatch {
    // The number right before the street name: "258 Leitchs", "4/12 Smith" -> 12, "Unit 4, 8 Wattle" -> 8.
    private val HOUSE_NUMBER = Regex("""(?i)(?<![\w/])(\d+[a-z]?)(?:\s*[-–]\s*\d+[a-z]?)?\s+(?=[a-z])""")
    private val UNIT_WORD = Regex("""(?i)\b(?:unit|u|lot|shop|suite|level|factory|apt|apartment|flat)\s*$""")

    /** The house number in what was said or typed, or null when there isn't one. */
    fun houseNumber(text: String): String? =
        HOUSE_NUMBER.findAll(text).firstOrNull { !UNIT_WORD.containsMatchIn(text.substring(0, it.range.first)) }
            ?.groupValues?.get(1)?.lowercase()
            ?: Regex("""(?<!\d)\d+[a-z]?\s*/\s*(\d+[a-z]?)\s+(?=[a-zA-Z])""").find(text)?.groupValues?.get(1)?.lowercase()

    /** Does [label] (a geocoder answer) carry house number [n]? */
    fun hasNumber(label: String, n: String): Boolean =
        Regex("""(?i)(?<![\d])${Regex.escape(n)}(?![\d])""").containsMatchIn(label)

    /** Answers that keep the spoken house number first, the rest after, each group in the geocoder's order. */
    fun rank(said: String, found: List<Place>): List<Place> {
        val n = houseNumber(said) ?: return found
        val (exact, rest) = found.partition { hasNumber(it.label, n) }
        return exact + rest
    }

    /** True when [place] is as precise as what was said: no house number said, or the answer has it. */
    fun exact(said: String, place: Place): Boolean = houseNumber(said)?.let { hasNumber(place.label, it) } ?: true

    /**
     * The address to save for a stop. The geocoder's tidy label when it found the house, otherwise
     * what the driver said, so Google Maps / Waze look the full address up themselves at Navigate
     * (the pin on Truckie's map is then only near it).
     */
    fun addressFor(said: String, place: Place): String = if (exact(said, place)) place.label else tidy(said)

    /** "258 leitchs road brendale" -> "258 Leitchs Road Brendale". */
    fun tidy(said: String): String =
        said.trim().trim(',', '.', ' ').split(Regex("\\s+")).joinToString(" ") { w ->
            if (w.length > 3 && w.all { it.isLowerCase() || !it.isLetter() }) w.replaceFirstChar { it.uppercase() } else w
        }
}
