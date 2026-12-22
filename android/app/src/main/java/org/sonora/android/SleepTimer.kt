package org.sonora.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Process-local sleep timer primitive.
 *
 * The owner must call [cancel] when its playback session is intentionally torn down.
 * The callback is always delivered on the main thread so it can safely issue a
 * MediaController pause command. This class does not create a second playback state.
 */
class SleepTimer(
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
) {
    private var deadlineMs: Long? = null
    private var onFinished: (() -> Unit)? = null

    private val finishRunnable = Runnable {
        val callback = synchronized(this) {
            if (deadlineMs == null) return@Runnable
            deadlineMs = null
            val current = onFinished
            onFinished = null
            current
        }
        callback?.invoke()
    }

    @Synchronized
    fun start(durationMs: Long, onFinished: () -> Unit) {
        require(durationMs in MIN_DURATION_MS..MAX_DURATION_MS) {
            "Sleep timer duration must be between 1 second and 24 hours"
        }
        handler.removeCallbacks(finishRunnable)
        deadlineMs = elapsedRealtime() + durationMs
        this.onFinished = onFinished
        handler.postDelayed(finishRunnable, durationMs)
    }

    @Synchronized
    fun cancel(): Boolean {
        val wasRunning = deadlineMs != null
        deadlineMs = null
        onFinished = null
        handler.removeCallbacks(finishRunnable)
        return wasRunning
    }

    @Synchronized
    fun remainingMs(): Long? = deadlineMs?.let { (it - elapsedRealtime()).coerceAtLeast(0L) }

    @Synchronized
    fun isRunning(): Boolean = deadlineMs != null

    companion object {
        const val MIN_DURATION_MS = 1_000L
        const val MAX_DURATION_MS = 24 * 60 * 60 * 1_000L
    }
}
