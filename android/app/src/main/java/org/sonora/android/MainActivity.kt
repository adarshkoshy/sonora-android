package org.sonora.android

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

private val Background = Color(0xFF0B0D0F)
private val SurfaceDark = Color(0xFF191D21)
private val Lime = Color(0xFFC1F27A)
private val SecondaryText = Color(0xFF9BA5AE)

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController by mutableStateOf<MediaController?>(null)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) recreate()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestAudioPermissionIfNeeded()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            runCatching { mediaController = controllerFuture?.get() }
        }, ContextCompat.getMainExecutor(this))

        setContent {
            SonoraTheme {
                SonoraScreen(
                    controllerProvider = { mediaController },
                    hasPermission = hasAudioPermission()
                )
            }
        }
    }

    private fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAudioPermissionIfNeeded() {
        if (!hasAudioPermission()) {
            val permission = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            permissionLauncher.launch(permission)
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onDestroy()
    }
}

@Composable
private fun SonoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lime,
            onPrimary = Background,
            background = Background,
            surface = SurfaceDark,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

@Composable
private fun SonoraScreen(
    controllerProvider: () -> MediaController?,
    hasPermission: Boolean
) {
    var tab by remember { mutableStateOf("Home") }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var libraryMode by remember { mutableStateOf("Songs") }
    var libraryFilter by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<AudioTrack?>(null) }
    var showFullPlayer by remember { mutableStateOf(false) }
    var activePlaylist by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showAddSongs by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showRenamePlaylist by remember { mutableStateOf(false) }
    var renamePlaylistName by remember { mutableStateOf("") }
    var renameSourceName by remember { mutableStateOf<String?>(null) }
    var playlistMenuFor by remember { mutableStateOf<String?>(null) }
    var pendingDeletePlaylist by remember { mutableStateOf<String?>(null) }
    var playlistRevision by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("sonora_library", android.content.Context.MODE_PRIVATE) }
    var favoriteIds by remember { mutableStateOf(preferences.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var playlistNames by remember {
        mutableStateOf(preferences.getStringSet("playlist_names", emptySet())?.toSet() ?: emptySet())
    }
    fun toggleFavorite(track: AudioTrack) {
        favoriteIds = if (track.id.toString() in favoriteIds) favoriteIds - track.id.toString() else favoriteIds + track.id.toString()
        preferences.edit().putStringSet("favorites", favoriteIds).apply()
    }
    fun createPlaylist() {
        val name = newPlaylistName.trim()
        if (name.isNotEmpty()) {
            playlistNames = playlistNames + name
            preferences.edit().putStringSet("playlist_names", playlistNames).apply()
            activePlaylist = name
            newPlaylistName = ""
            showCreatePlaylist = false
        }
    }
    fun addTrackToPlaylist(name: String, track: AudioTrack) {
        val key = "playlist_" + name
        val ids = preferences.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.add(track.id.toString())
        preferences.edit().putStringSet(key, ids).apply()
        playlistRevision++
    }
    fun renamePlaylist(oldName: String) {
        val newName = renamePlaylistName.trim()
        if (newName.isNotEmpty() && newName != oldName && newName !in playlistNames) {
            val ids = preferences.getStringSet("playlist_" + oldName, emptySet())?.toSet() ?: emptySet()
            preferences.edit()
                .remove("playlist_" + oldName)
                .putStringSet("playlist_" + newName, ids)
                .putStringSet("playlist_names", (playlistNames - oldName) + newName)
                .apply()
            playlistNames = (playlistNames - oldName) + newName
            if (activePlaylist == oldName) activePlaylist = newName
            playlistRevision++
        }
        showRenamePlaylist = false
        renamePlaylistName = ""
    }
    fun deletePlaylist(name: String) {
        preferences.edit()
            .remove("playlist_" + name)
            .putStringSet("playlist_names", playlistNames - name)
            .apply()
        playlistNames = playlistNames - name
        if (activePlaylist == name) activePlaylist = null
        playlistMenuFor = null
        playlistRevision++
    }
    val controller = controllerProvider()

    LaunchedEffect(hasPermission) {
        if (hasPermission) tracks = AudioLibrary.load(context)
    }
    LaunchedEffect(controller, tracks) {
        while (true) {
            val currentId = controller?.currentMediaItem?.mediaId
            val currentTrack = tracks.firstOrNull { it.id.toString() == currentId }
            if (currentTrack != null && selected?.id != currentTrack.id) selected = currentTrack
            kotlinx.coroutines.delay(400)
        }
    }
    Scaffold(
        containerColor = Background,
        bottomBar = {
            Column(Modifier.background(Background)) {
                selected?.let { track ->
                    MiniPlayer(track, controller, onOpen = { showFullPlayer = true }, onClear = { selected = null })
                }
                NavigationBar(containerColor = SurfaceDark) {
                    listOf(
                        "Home" to Icons.Default.Home,
                        "Search" to Icons.Default.Search,
                        "Library" to Icons.Default.LibraryMusic,
                        "Favorites" to Icons.Default.Favorite,
                        "Playlists" to Icons.Default.QueueMusic
                    ).forEach { (name, icon) ->
                        NavigationBarItem(
                            selected = tab == name,
                            onClick = { tab = name },
                            icon = { Icon(icon, contentDescription = name) },
                            label = { Text(name) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Lime,
                                selectedTextColor = Lime,
                                indicatorColor = Color(0xFF303D25),
                                unselectedTextColor = SecondaryText
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("SONORA", color = Lime, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = SecondaryText)
            }
            when (tab) {
                "Home" -> {
                    Text("Your music.", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("All your listening, in one place.", color = SecondaryText)
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        QuickCard("Your library", "Music on this device", Modifier.weight(1f))
                        QuickCard("Now playing", "Pick up the vibe", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("Recently added", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    if (!hasPermission) PermissionHint()
                    else TrackList(tracks.take(12), selected, favoriteIds, onToggleFavorite = ::toggleFavorite) { track ->
                        selected = track
                        playTrack(controller, track, tracks)
                    }
                }
                "Search" -> {
                    Text("Find your sound", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Songs, artists, albums") },
                        leadingIcon = { Icon(Icons.Default.Search, null) }
                    )
                    Spacer(Modifier.height(12.dp))
                    TrackList(
                        tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) },
                        selected, favoriteIds, onToggleFavorite = ::toggleFavorite
                    ) { track ->
                        selected = track
                        playTrack(controller, track, tracks)
                    }
                }
                "Library" -> {
                    Text("Your library", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("${tracks.size} tracks on this device", color = SecondaryText)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Songs", "Albums", "Artists").forEach { mode ->
                            if (libraryMode == mode) {
                                Button(onClick = { libraryMode = mode; libraryFilter = null }) { Text(mode) }
                            } else {
                                OutlinedButton(onClick = { libraryMode = mode; libraryFilter = null }) { Text(mode) }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (!hasPermission) {
                        PermissionHint()
                    } else if (libraryFilter != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { libraryFilter = null }) {
                                Icon(Icons.Default.ArrowBack, "Back to ${libraryMode.lowercase()}")
                            }
                            Text(libraryFilter.orEmpty(), fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        val filteredTracks = when (libraryMode) {
                            "Albums" -> tracks.filter { it.album == libraryFilter }
                            "Artists" -> tracks.filter { it.artist == libraryFilter }
                            else -> tracks
                        }
                        TrackList(filteredTracks, selected, favoriteIds, onToggleFavorite = ::toggleFavorite) { track ->
                            selected = track
                            playTrack(controller, track, filteredTracks)
                        }
                    } else if (libraryMode == "Songs") {
                        TrackList(tracks, selected, favoriteIds, onToggleFavorite = ::toggleFavorite) { track ->
                            selected = track
                            playTrack(controller, track, tracks)
                        }
                    } else {
                        val groupedTracks = if (libraryMode == "Albums") tracks.groupBy { it.album } else tracks.groupBy { it.artist }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(groupedTracks.keys.sorted(), key = { it }) { groupName ->
                                val group = groupedTracks[groupName].orEmpty()
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(SurfaceDark, RoundedCornerShape(14.dp))
                                        .clickable { libraryFilter = groupName }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = group.firstOrNull()?.artworkUri,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp).background(Background, RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(groupName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text("${group.size} songs", color = SecondaryText, fontSize = 12.sp)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = SecondaryText)
                                }
                            }
                        }
                    }
                }
                "Favorites" -> {
                    Text("Your favourites", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("${favoriteIds.size} saved tracks", color = SecondaryText)
                    Spacer(Modifier.height(16.dp))
                    TrackList(tracks.filter { it.id.toString() in favoriteIds }, selected, favoriteIds, onToggleFavorite = ::toggleFavorite) { track ->
                        selected = track
                        playTrack(controller, track, tracks)
                    }
                }
                "Playlists" -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (activePlaylist != null) {
                            IconButton(onClick = { activePlaylist = null; showAddSongs = false }) {
                                Icon(Icons.Default.ArrowBack, "All playlists")
                            }
                        }
                        Text(activePlaylist ?: "Your playlists", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (activePlaylist == null) {
                            IconButton(onClick = { showCreatePlaylist = true }) {
                                Icon(Icons.Default.Add, "Create playlist", tint = Lime)
                            }
                        }
                    }
                    if (activePlaylist == null) {
                        if (playlistNames.isEmpty()) {
                            Text("Create a playlist to collect your favourite tracks.", color = SecondaryText, modifier = Modifier.padding(top = 12.dp))
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(playlistNames.sorted()) { name ->
                                    Row(
                                        Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp))
                                            .clickable { activePlaylist = name }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.QueueMusic, null, tint = Lime)
                                        Text(name, modifier = Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                                        Icon(Icons.Default.ChevronRight, null, tint = SecondaryText)
                                        Box {
                                            IconButton(onClick = { playlistMenuFor = name }) {
                                                Icon(Icons.Default.MoreVert, "Playlist options", tint = SecondaryText)
                                            }
                                            DropdownMenu(
                                                expanded = playlistMenuFor == name,
                                                onDismissRequest = { playlistMenuFor = null }
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Rename") },
                                                    onClick = {
                                                        playlistMenuFor = null
                                                        renameSourceName = name
                                                        renamePlaylistName = name
                                                        showRenamePlaylist = true
                                                    },
                                                    leadingIcon = { Icon(Icons.Default.Edit, null) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Delete") },
                                                    onClick = { playlistMenuFor = null; pendingDeletePlaylist = name },
                                                    leadingIcon = { Icon(Icons.Default.Delete, null) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val playlistIds = remember(activePlaylist, playlistRevision) {
                            preferences.getStringSet("playlist_" + activePlaylist, emptySet())?.toSet() ?: emptySet()
                        }
                        val playlistTracks = tracks.filter { it.id.toString() in playlistIds }
                        Text("${playlistTracks.size} tracks", color = SecondaryText)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showAddSongs = !showAddSongs }) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (showAddSongs) "Done adding" else "Add songs")
                        }
                        if (showAddSongs) {
                            LazyColumn {
                                items(tracks, key = { it.id }) { track ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(track.artist, color = SecondaryText, fontSize = 12.sp)
                                        }
                                        IconButton(onClick = { addTrackToPlaylist(activePlaylist!!, track) }) {
                                            Icon(
                                                if (track.id.toString() in playlistIds) Icons.Default.Check else Icons.Default.Add,
                                                "Add to playlist",
                                                tint = Lime
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            TrackList(playlistTracks, selected, favoriteIds, onToggleFavorite = ::toggleFavorite) { track ->
                                selected = track
                                playTrack(controller, track, playlistTracks)
                            }
                        }
                    }
                }
            }
        }
    }
    if (pendingDeletePlaylist != null) {
        AlertDialog(
            onDismissRequest = { pendingDeletePlaylist = null },
            title = { Text("Delete playlist?") },
            text = { Text("“${pendingDeletePlaylist}” and its saved track list will be deleted. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeletePlaylist?.let { deletePlaylist(it) }
                    pendingDeletePlaylist = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePlaylist = null }) { Text("Cancel") }
            }
        )
    }
    if (showRenamePlaylist) {
        AlertDialog(
            onDismissRequest = { showRenamePlaylist = false },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renamePlaylistName,
                    onValueChange = { renamePlaylistName = it },
                    label = { Text("New playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { renameSourceName?.let { renamePlaylist(it) } ?: run { showRenamePlaylist = false } },
                    enabled = renamePlaylistName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenamePlaylist = false }) { Text("Cancel") } }
        )
    }
    if (showCreatePlaylist) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = ::createPlaylist, enabled = newPlaylistName.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") } }
        )
    }
    if (showFullPlayer && selected != null) {
        FullPlayerDialog(
            track = selected!!,
            controller = controller,
            libraryTracks = tracks,
            isFavorite = selected!!.id.toString() in favoriteIds,
            onToggleFavorite = { toggleFavorite(selected!!) },
            onDismiss = { showFullPlayer = false }
        )
    }
}

@Composable
private fun QuickCard(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.background(SurfaceDark, RoundedCornerShape(18.dp)).padding(16.dp)) {
        Icon(Icons.Default.MusicNote, null, tint = Lime)
        Spacer(Modifier.height(20.dp))
        Text(title, fontWeight = FontWeight.Bold)
        Text(subtitle, color = SecondaryText, fontSize = 12.sp)
    }
}

@Composable
private fun PermissionHint() {
    Column(
        Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(16.dp)).padding(18.dp)
    ) {
        Text("Allow music access", fontWeight = FontWeight.Bold)
        Text("Sonora needs audio permission to show music stored on this device.", color = SecondaryText)
    }
}

@Composable
private fun TrackList(
    tracks: List<AudioTrack>,
    selected: AudioTrack?,
    favoriteIds: Set<String>,
    onToggleFavorite: (AudioTrack) -> Unit,
    onSelect: (AudioTrack) -> Unit
) {
    if (tracks.isEmpty()) {
        Text("No music found yet.", color = SecondaryText, modifier = Modifier.padding(vertical = 20.dp))
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(tracks, key = { it.id }) { track ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSelect(track) }.padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = "Album artwork for ${track.album}",
                        modifier = Modifier.size(48.dp).background(SurfaceDark, RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(track.artist, color = SecondaryText, fontSize = 13.sp, maxLines = 1)
                    }
                    if (selected?.id == track.id) Icon(Icons.Default.Equalizer, null, tint = Lime)
                    IconButton(onClick = { onToggleFavorite(track) }) {
                        Icon(if (track.id.toString() in favoriteIds) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Toggle favourite", tint = if (track.id.toString() in favoriteIds) Lime else SecondaryText)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer(track: AudioTrack, controller: MediaController?, onOpen: () -> Unit, onClear: () -> Unit) {
    var isPlaying by remember { mutableStateOf(controller?.isPlaying == true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    val durationMs = track.durationMs.coerceAtLeast(1L)
    LaunchedEffect(controller) {
        while (true) {
            isPlaying = controller?.isPlaying == true
            positionMs = (controller?.currentPosition ?: 0L).coerceIn(0L, durationMs)
            kotlinx.coroutines.delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .background(SurfaceDark, RoundedCornerShape(16.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = "Album artwork",
            modifier = Modifier.size(42.dp).clickable(onClick = onOpen),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(onClick = onOpen)) {
            Text(track.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            Text(track.artist, color = SecondaryText, fontSize = 12.sp, maxLines = 1)
        }
        IconButton(onClick = { controller?.seekToPreviousMediaItem() }) {
            Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White)
        }
        IconButton(onClick = {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
            isPlaying = controller?.isPlaying == true
        }) {
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Lime)
        }
        IconButton(onClick = { controller?.seekToNextMediaItem() }) {
            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
        }
        IconButton(onClick = onClear) { Icon(Icons.Default.Close, null, tint = SecondaryText) }
    }
    Slider(
        value = positionMs.toFloat(),
        onValueChange = { positionMs = it.toLong() },
        onValueChangeFinished = { controller?.seekTo(positionMs) },
        valueRange = 0f..durationMs.toFloat(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(18.dp)
    )
}


@Composable
private fun FullPlayerDialog(
    track: AudioTrack,
    controller: MediaController?,
    libraryTracks: List<AudioTrack>,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit
) {
    var isPlaying by remember { mutableStateOf(controller?.isPlaying == true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(track.durationMs.coerceAtLeast(1L)) }
    var shuffleEnabled by remember { mutableStateOf(controller?.shuffleModeEnabled == true) }
    var repeatMode by remember { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var showQueue by remember { mutableStateOf(false) }
    var queueRevision by remember { mutableIntStateOf(0) }
    var confirmClearQueue by remember { mutableStateOf(false) }

    LaunchedEffect(controller, track.id) {
        while (true) {
            isPlaying = controller?.isPlaying == true
            shuffleEnabled = controller?.shuffleModeEnabled == true
            repeatMode = controller?.repeatMode ?: Player.REPEAT_MODE_OFF
            queueRevision++
            val liveDuration = controller?.duration ?: track.durationMs
            if (liveDuration > 0L && liveDuration != androidx.media3.common.C.TIME_UNSET) durationMs = liveDuration
            positionMs = (controller?.currentPosition ?: 0L).coerceIn(0L, durationMs)
            kotlinx.coroutines.delay(500)
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(Background).padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.KeyboardArrowDown, "Close player", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                Text("NOW PLAYING", color = SecondaryText, fontSize = 11.sp, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showQueue = true }) {
                    Icon(Icons.Default.QueueMusic, "Open playback queue", tint = Lime)
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Toggle favourite", tint = Lime)
                }
            }
            AsyncImage(
                model = track.artworkUri,
                contentDescription = "Album artwork for \${track.album}",
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(SurfaceDark, RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
            Column(Modifier.fillMaxWidth()) {
                Text(track.title, fontSize = 25.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(track.artist, color = SecondaryText, fontSize = 16.sp)
                Text(track.album, color = SecondaryText, fontSize = 13.sp)
            }
            Column(Modifier.fillMaxWidth()) {
                Slider(
                    value = positionMs.toFloat(),
                    onValueChange = { positionMs = it.toLong() },
                    onValueChangeFinished = { controller?.seekTo(positionMs) },
                    valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(positionMs), color = SecondaryText, fontSize = 12.sp)
                    Text(formatTime(durationMs), color = SecondaryText, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    controller?.let {
                        it.shuffleModeEnabled = !it.shuffleModeEnabled
                        shuffleEnabled = it.shuffleModeEnabled
                    }
                }) {
                    Icon(Icons.Default.Shuffle, "Toggle shuffle", tint = if (shuffleEnabled) Lime else SecondaryText)
                }
                IconButton(onClick = {
                    controller?.let {
                        it.repeatMode = when (it.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                        repeatMode = it.repeatMode
                    }
                }) {
                    Icon(
                        if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        "Change repeat mode",
                        tint = if (repeatMode == Player.REPEAT_MODE_OFF) SecondaryText else Lime
                    )
                }
                IconButton(onClick = { controller?.seekToPreviousMediaItem() }) {
                    Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                FilledIconButton(
                    onClick = {
                        controller?.let { if (it.isPlaying) it.pause() else it.play() }
                        isPlaying = controller?.isPlaying == true
                    },
                    modifier = Modifier.size(68.dp)
                ) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause", modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { controller?.seekToNextMediaItem() }) {
                    Icon(Icons.Default.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
    }
    if (showQueue) {
        val queueItems = remember(controller, queueRevision, libraryTracks) {
            (0 until (controller?.mediaItemCount ?: 0)).mapNotNull { index ->
                val mediaId = controller?.getMediaItemAt(index)?.mediaId
                val queuedTrack = libraryTracks.firstOrNull { it.id.toString() == mediaId }
                queuedTrack?.let { Triple(index, it, index == controller?.currentMediaItemIndex) }
            }
        }
        AlertDialog(
            onDismissRequest = { showQueue = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Playback queue", modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = (controller?.mediaItemCount ?: 0) > 0,
                        onClick = { confirmClearQueue = true }
                    ) { Text("Clear") }
                }
            },
            text = {
                if (queueItems.isEmpty()) Text("The queue is empty.", color = SecondaryText)
                else LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(queueItems, key = { it.first }) { (index, queuedTrack, isCurrent) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            controller?.seekToDefaultPosition(index)
                            controller?.play()
                            showQueue = false
                        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (isCurrent) Icons.Default.Equalizer else Icons.Default.MusicNote, null, tint = if (isCurrent) Lime else SecondaryText)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(queuedTrack.title, maxLines = 1, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal)
                                Text(queuedTrack.artist, color = SecondaryText, fontSize = 12.sp, maxLines = 1)
                            }
                            IconButton(
                                enabled = index > 0,
                                onClick = { controller?.moveMediaItem(index, index - 1); queueRevision++ }
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, "Move up", tint = SecondaryText)
                            }
                            IconButton(
                                enabled = index < (controller?.mediaItemCount ?: 0) - 1,
                                onClick = { controller?.moveMediaItem(index, index + 1); queueRevision++ }
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, "Move down", tint = SecondaryText)
                            }
                            IconButton(onClick = { controller?.removeMediaItem(index); queueRevision++ }) {
                                Icon(Icons.Default.Close, "Remove from queue", tint = SecondaryText)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQueue = false }) { Text("Done") } }
        )
    }
    if (confirmClearQueue) {
        AlertDialog(
            onDismissRequest = { confirmClearQueue = false },
            title = { Text("Clear playback queue?") },
            text = { Text("All queued tracks, including the current track, will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    controller?.clearMediaItems()
                    queueRevision++
                    confirmClearQueue = false
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearQueue = false }) { Text("Cancel") }
            }
        )
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1000L).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun playTrack(controller: MediaController?, track: AudioTrack, queue: List<AudioTrack>) {
    controller ?: return
    val items = queue.map { track ->
        MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setDisplayTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setArtworkUri(track.artworkUri).build())
            .build()
    }
    val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
    controller.setMediaItems(items, index, 0L)
    controller.prepare()
    controller.play()
}
