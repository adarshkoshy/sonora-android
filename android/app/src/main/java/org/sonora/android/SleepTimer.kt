package org.sonora.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Validates duration bounds shared by timer UI and playback service callers. */
object SleepTimerPolicy {
    const val MIN_DURATION_MS = 1_000L
    const val MAX_DURATION_MS = 24 * 60 * 60 * 1_000L

    fun isValid(durationMs: Long): Boolean =
        durationMs in MIN_DURATION_MS..MAX_DURATION_MS
}

/**
 * Process-local sleep timer primitive. The owner should retain this instance for
 * the playback service lifetime and cancel it when the service is destroyed.
 */
class SleepTimer(
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
) {
    private var deadlineMs: Long? = null
    private var pending: Runnable? = null

    @Synchronized
    fun start(durationMs: Long, onFinished: () -> Unit) {
        require(SleepTimerPolicy.isValid(durationMs)) {
            "Sleep timer duration must be between 1 second and 24 hours"
        }
        pending?.let(handler::removeCallbacks)
        deadlineMs = elapsedRealtime() + durationMs

        // A distinct runnable per start prevents an already-dispatched old timer
        // from accidentally completing a newly-started timer.
        val task = Runnable {
            val shouldFinish = synchronized(this) {
                if (pending !== taskReference.get()) return@Runnable
                pending = null
                deadlineMs = null
                true
            }
            if (shouldFinish) onFinished()
        }
        taskReference.set(task)
        pending = task
        handler.postDelayed(task, durationMs)
    }

    @Synchronized
    fun cancel(): Boolean {
        val wasRunning = pending != null
        pending?.let(handler::removeCallbacks)
        pending = null
        deadlineMs = null
        return wasRunning
    }

    @Synchronized
    fun remainingMs(): Long? = deadlineMs?.let { (it - elapsedRealtime()).coerceAtLeast(0L) }

    @Synchronized
    fun isRunning(): Boolean = pending != null

    companion object {
        private val taskReference = ThreadLocal<Runnable?>()
    }
}
