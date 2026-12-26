package org.sonora.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import dev.chrisbanes.haze.HazeState

private val tabs = listOf(
    "Home" to Icons.Rounded.Home,
    "Library" to Icons.Rounded.LibraryMusic,
    "Radio" to Icons.Rounded.Sensors,
    "Repo" to Icons.Rounded.GridView,
    "Search" to Icons.Rounded.Search
)

/** The parent Scaffold already applies navigation bar insets. */
@Composable
internal fun SonoraDock(hazeState: HazeState, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = SonoraSpacing.Medium)
            .padding(bottom = SonoraSpacing.Small),
        contentAlignment = Alignment.Center
    ) {
        val labelled = maxWidth.coerceAtMost(SonoraSpacing.DockWidth) >=
            300.dp * LocalDensity.current.fontScale
        val accent = MaterialTheme.colorScheme.primary
        Row(
            Modifier.widthIn(max = SonoraSpacing.DockWidth).fillMaxWidth()
                .height(SonoraSpacing.NavigationBarHeight)
                .sonoraGlassSurface(hazeState, shape = RoundedCornerShape(32.dp), borderCornerRadius = 32.dp)
                .selectableGroup().padding(6.dp)
        ) {
            tabs.forEachIndexed { index, (label, icon) ->
                val selected = index == selectedIndex
                val fill by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onBackground.copy(alpha = .12f) else accent.copy(alpha = 0f),
                    label = "tab highlight"
                )
                val ink = if (selected) accent else MaterialTheme.colorScheme.onBackground
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp))
                        .background(fill)
                        .selectable(selected, role = Role.Tab, onClick = { onSelect(index) })
                        .semantics { if (!labelled) text = AnnotatedString(label) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Icon(icon, null, tint = ink, modifier = Modifier.size(if (labelled) 22.dp else 24.dp))
                    if (labelled) {
                        Text(
                            label, color = ink, fontSize = 11.sp, lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SonoraMiniCard(
    track: AudioTrack,
    controller: MediaController?,
    hazeState: HazeState,
    playing: Boolean,
    playbackState: Int,
    playbackError: String?,
    progress: Float,
    canPrevious: Boolean,
    canNext: Boolean,
    onOpen: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = SonoraSpacing.Medium)
            .padding(bottom = SonoraSpacing.Small),
        contentAlignment = Alignment.Center
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        Box(
            Modifier.widthIn(max = SonoraSpacing.DockWidth).fillMaxWidth()
                .sonoraGlassSurface(hazeState, shape = CircleShape, borderCornerRadius = 26.dp)
                .pointerInput(controller, canPrevious, canNext) {
                    var distance = 0f
                    val threshold = 56.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onHorizontalDrag = { _, amount -> distance += amount },
                        onDragEnd = {
                            if (distance >= threshold && canPrevious) controller?.seekToPreviousMediaItem()
                            if (distance <= -threshold && canNext) controller?.seekToNextMediaItem()
                        }
                    )
                }
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onOpen)
                        .semantics {
                            contentDescription = "Open now playing"
                            if (canPrevious) {
                                customActions = listOf(CustomAccessibilityAction("Previous track") {
                                    controller?.seekToPreviousMediaItem()
                                    true
                                })
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (track.id < 0 && track.artworkUri == null) StationArt(Modifier.size(39.dp))
                    else SonoraArtwork(track.artworkUri, null, Modifier.size(39.dp), 9.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                        Text(
                            track.title, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = when {
                            playbackError != null -> "Playback error · $playbackError"
                            playbackState == Player.STATE_BUFFERING -> "Buffering…"
                            playbackState == Player.STATE_ENDED -> "Playback ended"
                            else -> track.artist
                        }
                        Text(
                            subtitle, color = if (playbackError != null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onBackground.copy(alpha = .84f),
                            fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { openOutput(context) }) {
                    Icon(Icons.Rounded.PhoneAndroid, "Audio output")
                }
                IconButton(
                    enabled = controller != null,
                    onClick = { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
                ) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playing) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                if (track.id >= 0 || canNext) IconButton(onClick = { controller?.seekToNextMediaItem() }, enabled = canNext) {
                    Icon(Icons.Rounded.FastForward, "Next track")
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)
                    .background(Color.White.copy(alpha = .12f))
                    .semantics {
                        contentDescription = "Playback progress"
                        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                    }
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(accent))
            }
        }
    }
}
