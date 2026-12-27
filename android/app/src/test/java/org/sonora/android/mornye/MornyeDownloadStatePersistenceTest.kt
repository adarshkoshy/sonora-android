package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyeDownloadStatePersistenceTest {
    @Test
    fun lifecycleStateRoundTripsIncludingSourceAndFallbackMetadata() {
        val states = listOf(
            MornyeDownloadState(
                id = "download-1",
                trackId = "track-1",
                title = "Track",
                status = MornyeDownloadStatus.COMPLETED,
                progress = 100,
                message = "Saved",
                providerName = "Provider A",
                qualityLabel = "Lossless",
                usedFallback = true,
            ),
            MornyeDownloadState(
                id = "download-2",
                trackId = "track-2",
                title = "Track Two",
                status = MornyeDownloadStatus.DOWNLOADING,
                progress = 42,
            ),
        )

        assertEquals(states, MornyeDownloadStateRepository.decode(MornyeDownloadStateRepository.encode(states)))
    }

    @Test
    fun interruptedActiveDownloadReturnsToQueuedState() {
        val interrupted = MornyeDownloadState(
            id = "download",
            trackId = "track",
            title = "Track",
            status = MornyeDownloadStatus.DOWNLOADING,
            progress = 67,
            message = "Downloading",
        )

        val recovered = MornyeDownloadStateRepository.recoverInterrupted(listOf(interrupted)).single()

        assertEquals(MornyeDownloadStatus.QUEUED, recovered.status)
        assertEquals(0, recovered.progress)
        assertTrue(recovered.message.contains("resume", ignoreCase = true))
    }
}
