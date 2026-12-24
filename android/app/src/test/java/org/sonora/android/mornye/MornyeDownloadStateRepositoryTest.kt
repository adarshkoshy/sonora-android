package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyeDownloadStateRepositoryTest {
    @Test
    fun enqueueAndUpdatePublishesObservableLifecycle() {
        val id = "test-download-state"
        MornyeDownloadStateRepository.enqueue(
            MornyeDownloadState(
                id = id,
                trackId = "track-1",
                title = "Test track",
                status = MornyeDownloadStatus.QUEUED,
            )
        )
        MornyeDownloadStateRepository.update(id) {
            it.copy(status = MornyeDownloadStatus.DOWNLOADING, progress = 42, message = "Downloading")
        }

        val state = MornyeDownloadStateRepository.downloads.value.single { it.id == id }
        assertEquals(MornyeDownloadStatus.DOWNLOADING, state.status)
        assertEquals(42, state.progress)
        assertEquals("Downloading", state.message)
    }

    @Test
    fun terminalCleanupRetainsActiveDownloads() {
        val activeId = "test-active-download"
        val completedId = "test-completed-download"
        MornyeDownloadStateRepository.enqueue(
            MornyeDownloadState(activeId, "active", "Active", MornyeDownloadStatus.QUEUED)
        )
        MornyeDownloadStateRepository.enqueue(
            MornyeDownloadState(completedId, "done", "Done", MornyeDownloadStatus.COMPLETED)
        )

        MornyeDownloadStateRepository.removeTerminal(keepMostRecent = 0)

        val ids = MornyeDownloadStateRepository.downloads.value.map { it.id }
        assertTrue(activeId in ids)
        assertTrue(completedId !in ids)
    }
}
