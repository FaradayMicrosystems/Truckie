package app.truckie.core

/** One stop heard in a voice list, before it is looked up. */
data class SpokenStop(val text: String, val type: StopType = StopType.DELIVERY)

/**
 * v0.9.0: several stops said in one go, e.g.
 * "12 Smith Street Newtown next 40 King Street Penrith then pickup 5 Depot Road".
 *
 * Stops are split on "next", "next stop", "then", "and then", "new stop", full stops (1.19.1: not
 * when the next bit carries on the address, see [continues]),
 * semicolons and new lines. Not on plain "and" or commas: addresses carry those
 * ("Smith and Jones Road", "12 Smith St, Newtown"), and not on "stop" ("Truck Stop Lane"). A stop that starts with "pickup" / "pick up"
 * is a pickup. Order is kept exactly as spoken.
 *
 * v0.12.0: "pick up" / "pickup" / "pick-up" / "picked up" and "delivery" / "deliver" / "deliver to" /
 * "drop off" / "drop-off" also start a new stop AND tag it, so
 * "pick up 258 Leitchs Road Brendale delivery 207 Todds Road Lawnton" is two stops: a pickup, then a delivery.
 */
object VoiceStops {
    private val SPLIT = Regex(
        """(?i)(?:[;\n]+|\s*\b(?:and\s+then|then|next(?:\s+stop)?|new\s+stop)\b[\s,:]*)""",
    )
    // 1.19.1: full stops are only a maybe-split. Speech recognisers write "12 Smith St. Newtown" or put
    // a full stop at a pause ("258 Leitchs Road. Brendale."), and splitting there kept only the street.
    private val SENTENCE = Regex("""\.+(?=\s|$)""")
    private const val STREET_TYPE = """(?:street|st|road|rd|avenue|ave|av|drive|dr|court|ct|place|pl|lane|ln|way|crescent|cres|cr|parade|pde|highway|hwy|boulevard|blvd|bvd|close|cl|terrace|tce|circuit|cct|grove|gr|esplanade|esp|square|sq|parkway|pkwy|track|trail|loop|rise|row|mews|mount|mt|saint|point|pt|north|south|east|west|nth|sth)"""
    /** Said so far is a house number alone ("258", "Unit 4/12") or ends in a street type ("… Leitchs Road"): the suburb is still to come. */
    private val INCOMPLETE = Regex("""(?i)^(?:(?:unit|u|lot|shop|suite|level|factory)\s*)?\d+[a-z]?(?:\s*[/-]\s*\d+[a-z]?)?$|\b$STREET_TYPE$""")
    /** Just a state, postcode or country: always belongs to the address before it. */
    private val REGION_ONLY = Regex("""(?i)^(?:(?:qld|queensland|nsw|new\s+south\s+wales|vic|victoria|sa|south\s+australia|wa|western\s+australia|tas|tasmania|nt|northern\s+territory|act|australia|\d{4})[\s,.]*)+$""")
    // The words that start a tagged stop, as voice typing tends to write them.
    private const val PICKUP_WORD = """pick(?:ed)?\s*-?\s*ups?"""
    private const val DELIVERY_WORD = """(?:deliver(?:y|ies|ing|ed)?|drop\s*-?\s*off)"""
    // v0.12.0: split just before a pickup/delivery word (zero width, so the word stays for tagging).
    private val SPLIT_BEFORE_TAG = Regex("""(?i)(?<=\S)\s+(?=(?:$PICKUP_WORD|$DELIVERY_WORD)\b)""")
    private val PICKUP = Regex("""(?i)^(?:a\s+)?$PICKUP_WORD\b[\s,:.-]*(?:(?:at|from)\b)?\s*""")
    private val DELIVERY = Regex("""(?i)^(?:a\s+)?$DELIVERY_WORD\b[\s,:.-]*(?:(?:to|at)\b)?\s*""")
    // "…Brendale and deliver to…" leaves a dangling "and" on the stop before.
    // and "…St a delivery to…" a dangling lower-case "a" (a capital A is a block or unit letter: "Block A").
    private val TRAILING_JOIN = Regex("""(?:[\s,]+(?i:and|then)|\s+a)$""")
    private val FILLER = Regex("""(?i)^(?:(?:first|okay|ok|um|uh|right|so|number one)\b[\s,:]*)+""")

    /** v0.10.0: what one voice turn said: its stops, and whether the driver said they're finished. */
    data class Heard(val stops: List<SpokenStop>, val finished: Boolean)

    // "…12 Smith St, done" ends the session after adding. A bare "stop" only counts on its own
    // (addresses like "Truck Stop Lane" end in it), so it isn't in the trailing list.
    private val TRAILING_FINISH = Regex("""(?i)[\s,.]*\b(?:that[’']?s\s+it|that[’']?s\s+all|all\s+done|i[’']?m\s+done|done|finish(?:ed)?)[\s.!]*$""")
    private val ONLY_FINISH = Regex("""(?i)^\W*(?:stop|end|cancel|done|finish(?:ed)?|that[’']?s\s+it|that[’']?s\s+all|all\s+done|i[’']?m\s+done)\W*$""")

    // 1.17: "…12 Smith St, stop" ends it too, like "done". Not when "stop" is part of a name or a
    // separator: "Truck Stop", "Bus Stop", "next stop", "new stop" (then there's more to come).
    private val TRAILING_STOP = Regex("""(?i)(?:^|[\s,.]+)\bstop[\s.!]*$""")
    private val STOP_NAMES = setOf("next", "new", "truck", "bus", "tram", "train", "rest", "pit", "one", "last", "first", "full", "whistle", "non")

    private fun endsWithStop(t: String): Boolean {
        val m = TRAILING_STOP.find(t) ?: return false
        val before = t.substring(0, m.range.first).trimEnd().substringAfterLast(' ').trim(',', '.', '-').lowercase()
        return before !in STOP_NAMES
    }

    fun hear(transcript: String): Heard {
        if (ONLY_FINISH.matches(transcript)) return Heard(emptyList(), finished = true)
        if (endsWithStop(transcript)) return Heard(split(TRAILING_STOP.replace(transcript, "")), finished = true)
        val finished = TRAILING_FINISH.containsMatchIn(transcript)
        val rest = if (finished) TRAILING_FINISH.replace(transcript, "") else transcript
        return Heard(split(rest), finished)
    }

    /** 1.19.1: true when [said] looks like an address with its suburb still to come. */
    fun incomplete(said: String): Boolean = INCOMPLETE.containsMatchIn(said.trim().trim(',', '.', ' '))

    /**
     * 1.19.1: does [next] (as heard, before any tidying) carry on the address in [prev], rather than
     * start a new stop? Yes when [next] is only a state/postcode, or when [prev] is [incomplete] and
     * [next] doesn't start like a stop of its own (a number, "unit…", "next", "pick up", "deliver"…).
     */
    fun continues(prev: String, next: String): Boolean {
        val n = next.trim().trim(',', '.', ' ')
        if (n.isEmpty() || REGION_ONLY.matches(n)) return true
        if (NEW_START.containsMatchIn(n)) return false
        return incomplete(prev)
    }
    private val NEW_START = Regex("""(?i)^(?:\d|(?:unit|lot|shop|suite|level|factory|block|next|then|and\s+then|new\s+stop|$PICKUP_WORD|$DELIVERY_WORD)\b)""")

    /** Splits on full stops, but glues a piece back on when it carries on the address before it. */
    private fun sentences(part: String): List<String> {
        val out = mutableListOf<String>()
        for (piece in part.split(SENTENCE)) {
            if (piece.isBlank()) continue
            if (out.isNotEmpty() && continues(out.last(), piece)) out[out.size - 1] = out.last().trimEnd() + " " + piece.trim()
            else out += piece
        }
        return out
    }

    fun split(transcript: String): List<SpokenStop> =
        transcript.split(SPLIT).flatMap(::sentences).flatMap { it.split(SPLIT_BEFORE_TAG) }.mapNotNull { part ->
            var t = part.trim().trim(',', ' ')
            t = FILLER.replace(t, "")
            val type = if (PICKUP.containsMatchIn(t)) StopType.PICKUP else StopType.DELIVERY
            t = PICKUP.replace(t, "")
            t = DELIVERY.replace(t, "").trim().trim(',', ' ')
            t = TRAILING_JOIN.replace(t, "").trim().trim(',', ' ')
            // A lone word ("okay", "done") is not an address.
            if (t.length < 3 || ONLY_FINISH.matches(t)) null
            else SpokenStop(t, type)
        }
}
