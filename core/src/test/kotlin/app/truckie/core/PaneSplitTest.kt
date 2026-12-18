package app.truckie.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PaneSplitTest {
    @Test fun phonePortraitKeepsTheNormalLayout() {
        assertNull(PaneSplit.stopsWidthDp(412, tabletFullScreen = false))
        assertNull(PaneSplit.stopsWidthDp(599, tabletFullScreen = true))
    }

    @Test fun phoneLandscapeAndSplitScreenAreHalfAndHalf() {
        assertEquals(457, PaneSplit.stopsWidthDp(915, tabletFullScreen = false))
        assertEquals(320, PaneSplit.stopsWidthDp(640, tabletFullScreen = false))
    }

    @Test fun tabletFullScreenGivesTheMapTwoThirds() {
        assertEquals(426, PaneSplit.stopsWidthDp(1280, tabletFullScreen = true))
    }

    @Test fun tabletStopsNeverNarrowerThanAPhone() {
        // Tablet in portrait: a third would be 266 dp, so the stops keep a phone's width.
        assertEquals(360, PaneSplit.stopsWidthDp(800, tabletFullScreen = true))
        // Tiny "tablet": never more than half.
        assertEquals(310, PaneSplit.stopsWidthDp(620, tabletFullScreen = true))
    }
}
