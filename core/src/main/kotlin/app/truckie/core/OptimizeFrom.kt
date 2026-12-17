package app.truckie.core

/** Where Optimize starts its nearest-next chain (1.18.2). */
enum class OptimizeFrom(val label: String, val short: String) {
    /** From the phone's location: the nearest stop to you becomes stop 1. */
    GPS("Optimize from GPS", "from GPS"),

    /** The stop at the top of the list stays stop 1; the rest are chained from it. */
    FIRST_IN_RUN("Optimize from first in run", "from first in run"),
}
