package app.truckie.core

/**
 * 1.22: how wide the stops list is when the window has room for the map beside it.
 *
 * - Narrower than two phone columns: null, the normal phone layout (map behind the Map button).
 * - Wide enough for two phone columns (phone in landscape, a square or wide split-screen window):
 *   stops on the left half, map on the right half.
 * - A tablet using the whole screen: the map gets two thirds. The stops third never gets narrower
 *   than a phone, so the next-stop card reads the same as on the phone; on a narrow tablet the map
 *   simply takes whatever is left.
 */
object PaneSplit {
    /** About the narrowest phone in portrait. Below this the next-stop card starts to squash. */
    const val PHONE_DP = 360

    /** Room for two phone columns side by side. */
    const val TWO_PANE_DP = 600

    fun stopsWidthDp(windowWidthDp: Int, tabletFullScreen: Boolean): Int? {
        if (windowWidthDp < TWO_PANE_DP) return null
        val half = windowWidthDp / 2
        if (!tabletFullScreen) return half
        return (windowWidthDp / 3).coerceAtLeast(PHONE_DP).coerceAtMost(half)
    }
}
