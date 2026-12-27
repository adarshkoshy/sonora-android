package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerDeadlinePolicyTest {
    @Test
    fun computesRemainingDurationFromPersistedDeadline() {
        assertEquals(15_000L, SleepTimerDeadlinePolicy.remainingMs(115_000L, 100_000L))
    }

    @Test
    fun expiredDeadlineRestoresAsZero() {
        assertEquals(0L, SleepTimerDeadlinePolicy.remainingMs(99_999L, 100_000L))
    }

    @Test
    fun deadlineAtCurrentTimeIsExpired() {
        assertEquals(0L, SleepTimerDeadlinePolicy.remainingMs(100_000L, 100_000L))
    }

    @Test
    fun restoredDurationCannotExceedSupportedMaximum() {
        assertEquals(
            SleepTimerPolicy.MAX_DURATION_MS,
            SleepTimerDeadlinePolicy.remainingMs(200_000_000L, 100_000L)
        )
    }
}
