package org.sonora.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPolicyTest {
    @Test
    fun acceptsInclusiveSupportedDurationBounds() {
        assertTrue(SleepTimerPolicy.isValid(SleepTimerPolicy.MIN_DURATION_MS))
        assertTrue(SleepTimerPolicy.isValid(SleepTimerPolicy.MAX_DURATION_MS))
        assertTrue(SleepTimerPolicy.isValid(15 * 60 * 1_000L))
    }

    @Test
    fun rejectsZeroNegativeAndOverDayDurations() {
        assertFalse(SleepTimerPolicy.isValid(0L))
        assertFalse(SleepTimerPolicy.isValid(-1L))
        assertFalse(SleepTimerPolicy.isValid(SleepTimerPolicy.MAX_DURATION_MS + 1L))
    }
}
