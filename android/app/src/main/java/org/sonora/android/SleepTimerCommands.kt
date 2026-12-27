package org.sonora.android

/** Stable MediaSession custom-command contract for the sleep timer UI. */
object SleepTimerCommands {
    const val START = "org.sonora.android.SLEEP_TIMER_START"
    const val CANCEL = "org.sonora.android.SLEEP_TIMER_CANCEL"
    const val KEY_DURATION_MS = "duration_ms"
}
