package ru.monica.wear

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.ui.CountdownMorphPolygons
import ru.monica.wear.ui.countdownProgressEnd
import ru.monica.wear.ui.countdownProgressStart
import ru.monica.wear.ui.shouldSnapCountdownProgress

class CountdownMorphSyncTest {
    @Test fun morphSequenceFormsClosedSixStepCycleForSeamlessWrap() {
        assertEquals(7, CountdownMorphPolygons.size)
        assertSame(CountdownMorphPolygons.first(), CountdownMorphPolygons.last())
        assertTrue(CountdownMorphPolygons.dropLast(1).distinct().size == 6)
    }

    @Test fun countdownProgressBoundsTrackPeriodMonotonically() {
        assertEquals(1f, countdownProgressStart(30, 30), 1e-6f)
        assertEquals(29f / 30f, countdownProgressEnd(30, 30), 1e-6f)
        assertEquals(1f / 30f, countdownProgressStart(1, 30), 1e-6f)
        assertEquals(0f, countdownProgressEnd(1, 30), 1e-6f)
        assertEquals(0f, countdownProgressStart(0, 30), 1e-6f)
        assertEquals(0f, countdownProgressEnd(0, 30), 1e-6f)
        assertEquals(0.5f, countdownProgressStart(30, 60), 1e-6f)
        assertEquals(29f / 60f, countdownProgressEnd(30, 60), 1e-6f)
        assertEquals(1f, countdownProgressStart(99, 30), 1e-6f)
        assertEquals(1f, countdownProgressStart(1, 0), 1e-6f)
    }

    @Test fun snapsOnCycleWrapAndJumpsButPreservesConsecutiveTickContinuity() {
        // Normal consecutive 1s tick (30 -> 29): current is right at 29/30 == target.
        assertFalse(shouldSnapCountdownProgress(29f / 30f, 29f / 30f, 30))
        // Slight early tick (opened mid-second at 29.6/30 when remaining flips to 29).
        assertFalse(shouldSnapCountdownProgress(29.6f / 30f, 29f / 30f, 30))
        // Cycle wrap (1s finished at 0f, remaining wraps to 30 -> target = 1f).
        assertTrue(shouldSnapCountdownProgress(0f, 1f, 30))
        // Switching to a code with a very different remaining fraction.
        assertTrue(shouldSnapCountdownProgress(0.2f, 0.8f, 30))
    }
}
