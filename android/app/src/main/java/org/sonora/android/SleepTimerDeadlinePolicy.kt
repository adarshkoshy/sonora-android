package org.sonora.android

/** Pure wall-clock deadline arithmetic for restoring a timer after service recreation. */
internal object SleepTimerDeadlinePolicy {
    fun remainingMs(deadlineEpochMs: Long, nowEpochMs: Long): Long =
        (deadlineEpochMs - nowEpochMs).coerceIn(0L, SleepTimerPolicy.MAX_DURATION_MS)
}
