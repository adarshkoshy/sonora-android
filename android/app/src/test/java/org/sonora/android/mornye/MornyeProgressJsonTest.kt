package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MornyeProgressJsonTest {
    @Test
    fun parsesSnapshotAndBoundsUntrustedProgressValues() {
        val snapshot = MornyeProgressJson.parseSnapshot(
            """{"items":{"download-1":{"item_id":"download-1","bytes_total":1000,"bytes_received":125,"progress":0.125,"speed_mbps":2.5,"is_downloading":true,"status":"downloading","stage":""},"download-2":{"progress":4.0,"speed_mbps":-1.0,"bytes_received":-3}}}"""
        )

        assertEquals(2, snapshot.size)
        assertEquals(0.125, snapshot.getValue("download-1").progress, 0.0001)
        assertEquals(125L, snapshot.getValue("download-1").bytesReceived)
        assertTrue(snapshot.getValue("download-1").isDownloading)
        assertEquals(1.0, snapshot.getValue("download-2").progress, 0.0)
        assertEquals(0.0, snapshot.getValue("download-2").speedMbps, 0.0)
        assertEquals(0L, snapshot.getValue("download-2").bytesReceived)
        assertFalse(snapshot.getValue("download-2").isDownloading)
    }

    @Test
    fun parsesDeltaSequenceResetAndRemovedItems() {
        val update = MornyeProgressJson.parseDelta(
            """{"seq":17,"reset":true,"items":{"item-a":{"status":"preparing"}},"removed":["item-b"]}"""
        )

        assertEquals(17L, update.sequence)
        assertTrue(update.reset)
        assertEquals("preparing", update.items.getValue("item-a").status)
        assertEquals(setOf("item-b"), update.removed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDeltaWithoutSequence() {
        MornyeProgressJson.parseDelta("""{"items":{}}""")
    }
}
