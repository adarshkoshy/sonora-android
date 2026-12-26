package org.sonora.android

import android.net.Uri

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val uri: Uri,
    val artworkUri: Uri?,
    val durationMs: Long,
    val folder: String = "",
    val genre: String = "",
    val added: Long = 0
)
