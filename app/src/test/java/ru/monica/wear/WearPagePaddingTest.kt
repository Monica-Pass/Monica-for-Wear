package ru.monica.wear

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.ui.wearPageInsetsFor

class WearPagePaddingTest {
    @Test fun roundWatchInsetsProvideGenerousTopAndBottomBufferSpace() {
        val small = wearPageInsetsFor(192f, 192f, compactHeader = false, hasEdgeButton = false)
        assertTrue("192dp top buffer must clear TimeText and top arc", small.topDp >= 36f)
        assertTrue("192dp bottom buffer must clear bottom arc", small.bottomDp >= 56f)
        assertTrue("192dp horizontal inset must keep cards inside circle", small.horizontalDp >= 10f)

        val large = wearPageInsetsFor(227f, 227f, compactHeader = false, hasEdgeButton = false)
        assertTrue("227dp top buffer scales up", large.topDp > small.topDp)
        assertTrue("227dp bottom buffer scales up", large.bottomDp > small.bottomDp)
        assertTrue("227dp horizontal inset scales up", large.horizontalDp > small.horizontalDp)

        val compact = wearPageInsetsFor(227f, 227f, compactHeader = true, hasEdgeButton = false)
        assertTrue("Compact-header pages need extra top buffer for item 0", compact.topDp > large.topDp)

        val edge = wearPageInsetsFor(227f, 227f, compactHeader = false, hasEdgeButton = true)
        assertTrue("Edge-button pages need extra bottom buffer", edge.bottomDp > large.bottomDp)
    }
}
