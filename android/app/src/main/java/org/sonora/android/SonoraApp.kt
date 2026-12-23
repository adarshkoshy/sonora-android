package org.sonora.android

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SonoraCanvas = SonoraColors.Canvas
private val SonoraPanel = SonoraColors.Panel
private val SonoraRaised = SonoraColors.Raised
private val SonoraLine = SonoraColors.Line
private val SonoraInk = SonoraColors.Ink
private val SonoraMuted = SonoraColors.Muted

private enum class SonoraDestination { Home, Search, Library, Sessions, Settings }
private enum class SonoraLibrarySection { Songs, Albums, Artists, Favorites, Playlists }

@Composable
fun SonoraApp(controller: MediaController?, hasPermission: Boolean) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("sonora_library", Context.MODE_PRIVATE) }
    val playlistStore = remember { PlaylistStore(context) }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var destination by remember { mutableStateOf(SonoraDestination.Home) }
    var section by remember { mutableStateOf(SonoraLibrarySection.Songs) }
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AudioTrack?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var favoriteIds by remember { mutableStateOf(preferences.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var playlistNames by remember { mutableStateOf(playlistStore.names()) }
    var activePlaylist by remember { mutableStateOf<String?>(null) }
    var playlistRevision by remember { mutableIntStateOf(0) }
    var createPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var renamePlaylist by remember { mutableStateOf(false) }
    var renamedPlaylistName by remember { mutableStateOf("") }
    var playlistMessage by remember { mutableStateOf<String?>(null) }
    val playlistScope = rememberCoroutineScope()
    val m3uFiles = remember { M3uPlaylistFileRepository(context) }
    val m3uResolver = remember { M3uMediaStoreResolver(context) }
    var playlistForTrack by remember { mutableStateOf<AudioTrack?>(null) }
    val lyricsRepository = remember { LocalLyricsRepository(context) }
    var lyrics by remember { mutableStateOf<List<TimedLyricLine>>(emptyList()) }
    var lyricsMessage by remember { mutableStateOf<String?>(null) }
    var lyricsPickerTrackId by remember { mutableStateOf<Long?>(null) }
    val lyricsScope = rememberCoroutineScope()
    val lyricsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val documentUri = result.data?.data
        val trackId = lyricsPickerTrackId
        lyricsPickerTrackId = null
        if (result.resultCode == android.app.Activity.RESULT_OK && documentUri != null && trackId != null) {
            val displayName = runCatching {
                context.contentResolver.query(
                    documentUri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (displayName.isNullOrBlank() || !displayName.endsWith(".lrc", ignoreCase = true)) {
                lyricsMessage = "Choose a file with the .lrc extension."
                if (selected?.id == trackId) lyrics = emptyList()
                return@rememberLauncherForActivityResult
            }
            val flags = result.data?.flags ?: 0
            if (lyricsRepository.associate(trackId, documentUri, flags)) {
                lyricsMessage = null
                lyricsScope.launch {
                    val loadedLyrics = lyricsRepository.load(trackId).orEmpty()
                    if (selected?.id == trackId) lyrics = loadedLyrics
                }
            } else {
                lyricsMessage = "Could not keep access to that document. Choose it again from a document provider."
                if (selected?.id == trackId) lyrics = emptyList()
            }
        }
    }

    val m3uImportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            val displayName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull().orEmpty()
            if (!displayName.endsWith(".m3u", true) && !displayName.endsWith(".m3u8", true)) {
                playlistMessage = "Choose an .m3u or .m3u8 playlist."
            } else {
                playlistScope.launch {
                    val entries = m3uFiles.import(uri)
                    if (entries == null) {
                        playlistMessage = "Could not read this playlist. Check that it is a valid UTF-8 M3U file."
                    } else {
                        val resolution = runCatching { m3uResolver.resolve(entries) }.getOrNull()
                        if (resolution == null) {
                            playlistMessage = "Could not match playlist entries against your local music library."
                        } else {
                            val proposedName = displayName.substringBeforeLast('.').trim().take(80).ifBlank { "Imported playlist" }
                            val existingNames = playlistStore.names()
                            var playlistName = proposedName
                            var suffix = 2
                            while (playlistName in existingNames) {
                                playlistName = "$proposedName ($suffix)"
                                suffix++
                            }
                            if (playlistStore.create(playlistName)) {
                                resolution.matchedTrackIds.forEach { playlistStore.addTrack(playlistName, it) }
                                playlistNames = playlistStore.names()
                                activePlaylist = playlistName
                                section = SonoraLibrarySection.Playlists
                                destination = SonoraDestination.Library
                                playlistRevision++
                                playlistMessage = "Imported ${resolution.matchedTrackIds.size} tracks. ${resolution.unmatchedLocations.size} unmatched and ${resolution.ambiguousLocations.size} ambiguous entries were skipped."
                            } else {
                                playlistMessage = "Could not create the imported playlist."
                            }
                        }
                    }
                }
            }
        }
    }
    val m3uExportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        val name = activePlaylist
        if (uri != null && name != null) {
            playlistScope.launch {
                val entries = m3uResolver.exportEntries(playlistStore.trackIds(name), tracks)
                val saved = m3uFiles.export(uri, entries)
                playlistMessage = if (saved) "Exported ${entries.size} tracks." else "Could not export this playlist."
            }
        }
    }

    fun chooseM3uImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl",
                "application/x-mpegURL", "text/plain", "application/octet-stream"
            ))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        m3uImportPicker.launch(intent)
    }

    fun chooseM3uExport() {
        val name = activePlaylist ?: return
        m3uExportPicker.launch("$name.m3u")
    }

    fun chooseLyrics() {
        val trackId = selected?.id ?: return
        lyricsPickerTrackId = trackId
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/plain", "application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        lyricsPicker.launch(intent)
    }

    LaunchedEffect(selected?.id) {
        val trackId = selected?.id
        lyrics = if (trackId == null) emptyList() else lyricsRepository.load(trackId).orEmpty()
        lyricsMessage = null
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) tracks = AudioLibrary.load(context)
    }

    // Keep the local library in sync when Android MediaStore discovers, removes,
    // or updates audio files while Sonora is running.
    val libraryScope = rememberCoroutineScope()
    var mediaStoreRefresh by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(context, hasPermission) {
        if (!hasPermission) {
            onDispose { mediaStoreRefresh?.cancel() }
        } else {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                    mediaStoreRefresh?.cancel()
                    mediaStoreRefresh = libraryScope.launch {
                        delay(400)
                        tracks = AudioLibrary.load(context)
                    }
                }
            }
            val audioUri = android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
            context.contentResolver.registerContentObserver(audioUri, true, observer)
            onDispose {
                context.contentResolver.unregisterContentObserver(observer)
                mediaStoreRefresh?.cancel()
            }
        }
    }
    DisposableEffect(controller, tracks) {
        fun syncSelectedTrack() {
            val mediaId = controller?.currentMediaItem?.mediaId
            selected = tracks.firstOrNull { it.id.toString() == mediaId }
        }

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                selected = mediaItem?.mediaId?.let { id ->
                    tracks.firstOrNull { it.id.toString() == id }
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncSelectedTrack()
            }
        }
        controller?.addListener(listener)
        syncSelectedTrack()
        onDispose { controller?.removeListener(listener) }
    }

    fun toggleFavorite(track: AudioTrack) {
        favoriteIds = if (track.id.toString() in favoriteIds) favoriteIds - track.id.toString()
        else favoriteIds + track.id.toString()
        preferences.edit().putStringSet("favorites", favoriteIds).apply()
    }
    fun start(track: AudioTrack, queue: List<AudioTrack> = tracks) {
        selected = track
        playTrack(controller, track, queue)
    }
    fun createNewPlaylist() {
        val name = newPlaylistName.trim()
        if (playlistStore.create(name)) {
            playlistNames = playlistStore.names()
            activePlaylist = name
            section = SonoraLibrarySection.Playlists
            destination = SonoraDestination.Library
            newPlaylistName = ""
            createPlaylist = false
        }
    }
    fun commitPlaylistRename() {
        val currentName = activePlaylist ?: return
        if (playlistStore.rename(currentName, renamedPlaylistName)) {
            playlistNames = playlistStore.names()
            activePlaylist = renamedPlaylistName.trim()
            playlistRevision++
            renamePlaylist = false
            renamedPlaylistName = ""
        }
    }
    fun addToPlaylist(name: String, track: AudioTrack) {
        if (playlistStore.addTrack(name, track.id)) playlistRevision++
        playlistForTrack = null
    }

    SonoraTheme {
        Scaffold(
            containerColor = SonoraCanvas,
            bottomBar = {
                Column(Modifier.background(SonoraCanvas.copy(alpha = 0.94f))) {
                    selected?.let { track ->
                        SonoraMiniPlayer(
                            track = track,
                            controller = controller,
                            onOpen = { showPlayer = true }
                        )
                    }
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(76.dp).sonoraGlass(shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), emphasis = 0.9f)
                    ) {
                        listOf(
                            Triple(SonoraDestination.Home, "Home", Icons.Rounded.Home),
                            Triple(SonoraDestination.Search, "Search", Icons.Rounded.Search),
                            Triple(SonoraDestination.Library, "Library", Icons.Rounded.LibraryMusic),
                            Triple(SonoraDestination.Sessions, "Sessions", Icons.Rounded.Groups),
                            Triple(SonoraDestination.Settings, "Settings", Icons.Rounded.Settings)
                        ).forEach { (target, label, icon) ->
                            NavigationBarItem(
                                selected = destination == target,
                                onClick = { destination = target; activePlaylist = null },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SonoraInk,
                                    selectedTextColor = SonoraInk,
                                    indicatorColor = SonoraRaised,
                                    unselectedIconColor = SonoraMuted,
                                    unselectedTextColor = SonoraMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                modifier = Modifier.padding(padding).fillMaxSize(),
                targetState = destination,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "sonora-destination"
            ) { page ->
                when (page) {
                    SonoraDestination.Home -> SonoraHome(
                        tracks = tracks,
                        hasPermission = hasPermission,
                        selected = selected,
                        favorites = favoriteIds,
                        onPlay = { start(it) },
                        onOpenLibrary = { destination = SonoraDestination.Library },
                        onToggleFavorite = ::toggleFavorite,
                        onAddToPlaylist = { playlistForTrack = it }
                    )
                    SonoraDestination.Search -> SonoraSearch(
                        tracks = tracks,
                        query = search,
                        onQuery = { search = it },
                        selected = selected,
                        favorites = favoriteIds,
                        onPlay = { start(it) },
                        onToggleFavorite = ::toggleFavorite,
                        onAddToPlaylist = { playlistForTrack = it }
                    )
                    SonoraDestination.Library -> SonoraLibrary(
                        tracks = tracks,
                        hasPermission = hasPermission,
                        section = section,
                        onSection = { section = it; activePlaylist = null },
                        selected = selected,
                        favorites = favoriteIds,
                        playlists = playlistNames,
                        activePlaylist = activePlaylist,
                        playlistRevision = playlistRevision,
                        onOpenPlaylist = { activePlaylist = it },
                        onCreatePlaylist = { createPlaylist = true },
                        onImportPlaylist = ::chooseM3uImport,
                        onExportPlaylist = ::chooseM3uExport,
                        playlistMessage = playlistMessage,
                        onDeletePlaylist = { name ->
                            if (playlistStore.delete(name)) {
                                playlistNames = playlistStore.names()
                                playlistRevision++
                            }
                            if (activePlaylist == name) activePlaylist = null
                        },
                        onRenamePlaylist = { name ->
                            renamedPlaylistName = name
                            renamePlaylist = true
                        },
                        onPlay = { track, queue -> start(track, queue) },
                        onToggleFavorite = ::toggleFavorite,
                        onAddToPlaylist = { playlistForTrack = it },
                        playlistStore = playlistStore
                    )
                    SonoraDestination.Sessions -> SonoraSessions()
                    SonoraDestination.Settings -> SonoraSettings(hasPermission = hasPermission, trackCount = tracks.size)
                }
            }
        }
    }

    if (showPlayer && selected != null) {
        SonoraNowPlaying(
            track = selected!!,
            controller = controller,
            favorites = favoriteIds,
            isFavorite = selected!!.id.toString() in favoriteIds,
            onToggleFavorite = { toggleFavorite(selected!!) },
            onClose = { showPlayer = false },
            onQueue = { showQueue = true },
            lyrics = lyrics,
            lyricsMessage = lyricsMessage,
            onChooseLyrics = ::chooseLyrics
        )
    }
    if (showQueue) {
        SonoraQueueDialog(controller = controller, tracks = tracks, onDismiss = { showQueue = false })
    }
    if (createPlaylist) {
        AlertDialog(
            onDismissRequest = { createPlaylist = false },
            containerColor = SonoraPanel,
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true,
                    placeholder = { Text("Playlist name") }
                )
            },
            confirmButton = { TextButton(onClick = ::createNewPlaylist) { Text("Create") } },
            dismissButton = { TextButton(onClick = { createPlaylist = false }) { Text("Cancel") } }
        )
    }
    if (renamePlaylist && activePlaylist != null) {
        AlertDialog(
            onDismissRequest = { renamePlaylist = false },
            containerColor = SonoraPanel,
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renamedPlaylistName,
                    onValueChange = { renamedPlaylistName = it },
                    singleLine = true,
                    placeholder = { Text("Playlist name") }
                )
            },
            confirmButton = {
                TextButton(onClick = ::commitPlaylistRename, enabled = renamedPlaylistName.isNotBlank()) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { renamePlaylist = false }) { Text("Cancel") } }
        )
    }
    playlistForTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { playlistForTrack = null },
            containerColor = SonoraPanel,
            title = { Text("Add to playlist") },
            text = {
                if (playlistNames.isEmpty()) Text("Create a playlist first.")
                else Column {
                    playlistNames.sorted().forEach { name ->
                        TextButton(onClick = { addToPlaylist(name, track) }, modifier = Modifier.fillMaxWidth()) {
                            Text(name, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.Add, null)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { playlistForTrack = null }) { Text("Done") } }
        )
    }
}

@Composable
private fun SonoraHome(
    tracks: List<AudioTrack>,
    hasPermission: Boolean,
    selected: AudioTrack?,
    favorites: Set<String>,
    onPlay: (AudioTrack) -> Unit,
    onOpenLibrary: () -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            SonoraPageHeader(
                eyebrow = "Your collection",
                title = "Listen now",
                trailing = {
                    IconButton(onClick = onOpenLibrary) {
                        Icon(Icons.Rounded.Tune, "Open library", tint = SonoraMuted)
                    }
                }
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onOpenLibrary, label = { Text("Local files") }, leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) })
                AssistChip(onClick = onOpenLibrary, label = { Text("Favourites") }, leadingIcon = { Icon(Icons.Rounded.Favorite, null, modifier = Modifier.size(16.dp)) })
                AssistChip(onClick = onOpenLibrary, label = { Text("Playlists") }, leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, modifier = Modifier.size(16.dp)) })
            }
        }
        item {
            Surface(modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard)), color = Color.Transparent, shape = RoundedCornerShape(SonoraCorners.Standard), border = androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Groups, null, tint = SonoraMuted)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("Sonora Sessions", fontWeight = FontWeight.SemiBold)
                        Text("Shared listening is not available in this build yet.", color = SonoraMuted, fontSize = 11.sp)
                    }
                    Text("Coming later", color = SonoraMuted, fontSize = 10.sp)
                }
            }
        }
        if (!hasPermission) {
            item { SonoraEmptyState("Music access needed", "Allow audio access to browse music stored on this device.", Icons.Rounded.LibraryMusic) }
        } else if (tracks.isEmpty()) {
            item { SonoraEmptyState("Your library is quiet", "Add music to your device and it will appear here.", Icons.Rounded.MusicNote) }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quick picks", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onOpenLibrary) { Text("See all", color = SonoraMuted) }
                }
                Spacer(Modifier.height(10.dp))
                val picks = tracks.take(6)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    picks.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { track ->
                                SonoraQuickPick(track, Modifier.weight(1f), onClick = { onPlay(track) })
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                SonoraShelfTitle("Recently added", "Your newest tracks")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(tracks.take(12), key = { it.id }) { track ->
                        SonoraArtworkCard(track, onClick = { onPlay(track) })
                    }
                }
            }
            val albumGroups = tracks.groupBy { it.album }.entries.sortedBy { it.key }.take(10)
            if (albumGroups.isNotEmpty()) {
                item {
                    SonoraShelfTitle("Albums", "Browse by release")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(albumGroups, key = { it.key }) { entry ->
                            Column(Modifier.width(148.dp).clickable { onPlay(entry.value.first()) }) {
                                SonoraArtwork(
                                    model = entry.value.firstOrNull()?.artworkUri,
                                    contentDescription = entry.key,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                    cornerRadius = SonoraCorners.Small
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(entry.key, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.value.firstOrNull()?.artist.orEmpty(), color = SonoraMuted, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            item {
                SonoraProviderQuickStatus(hasPermission = hasPermission, trackCount = tracks.size)
            }
        }
    }
}

@Composable
private fun SonoraSearch(
    tracks: List<AudioTrack>,
    query: String,
    onQuery: (String) -> Unit,
    selected: AudioTrack?,
    favorites: Set<String>,
    onPlay: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit
) {
    val results = remember(tracks, query) {
        if (query.isBlank()) emptyList() else tracks.filter {
            it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        SonoraPageHeader("Find something", "Search")
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Songs, artists, albums", color = SonoraMuted) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = SonoraMuted) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Rounded.Close, "Clear search")
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color.White.copy(alpha = 0.055f),
                focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            )
        )
        Spacer(Modifier.height(16.dp))
        if (query.isBlank()) {
            SonoraEmptyState(
                "Search your library",
                "Find songs, artists and albums stored on this device.",
                Icons.Rounded.Search
            )
        } else if (results.isEmpty()) {
            SonoraEmptyState("No matches", "Try a different song, artist or album.", Icons.Rounded.SearchOff)
        } else {
            Text("${results.size} results", color = SonoraMuted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(results, key = { it.id }) { track ->
                    SonoraTrackRow(
                        track, selected?.id == track.id, track.id.toString() in favorites,
                        onClick = { onPlay(track) },
                        onFavorite = { onToggleFavorite(track) },
                        onPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SonoraLibrary(
    tracks: List<AudioTrack>,
    hasPermission: Boolean,
    section: SonoraLibrarySection,
    onSection: (SonoraLibrarySection) -> Unit,
    selected: AudioTrack?,
    favorites: Set<String>,
    playlists: Set<String>,
    activePlaylist: String?,
    playlistRevision: Int,
    onOpenPlaylist: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    onExportPlaylist: () -> Unit,
    playlistMessage: String?,
    onDeletePlaylist: (String) -> Unit,
    onRenamePlaylist: (String) -> Unit,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    playlistStore: PlaylistStore
) {
    val playlistTracks = remember(activePlaylist, playlistRevision, tracks) {
        activePlaylist?.let { name ->
            val ids = playlistStore.trackIds(name)
            tracks.filter { it.id in ids }
        }.orEmpty()
    }
    val grouped = remember(tracks, section) {
        when (section) {
            SonoraLibrarySection.Albums -> tracks.groupBy { it.album }.toSortedMap()
            SonoraLibrarySection.Artists -> tracks.groupBy { it.artist }.toSortedMap()
            else -> emptyMap()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        SonoraPageHeader(
            eyebrow = if (activePlaylist != null) "Playlist" else "Your collection",
            title = activePlaylist ?: "Library",
            trailing = {
                if (section == SonoraLibrarySection.Playlists && activePlaylist == null) {
                    IconButton(onClick = onImportPlaylist) { Icon(Icons.Rounded.LibraryMusic, "Import M3U playlist") }
                    IconButton(onClick = onCreatePlaylist) { Icon(Icons.Rounded.Add, "Create playlist") }
                }
            }
        )
        if (playlistMessage != null) {
            Text(playlistMessage, color = SonoraMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (!hasPermission) {
            SonoraEmptyState("Music access needed", "Allow audio access to see your local library.", Icons.Rounded.LibraryMusic)
            return@Column
        }
        if (activePlaylist != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onSection(SonoraLibrarySection.Playlists) }) {
                    Icon(Icons.Rounded.ArrowBack, null)
                    Spacer(Modifier.width(6.dp))
                    Text("All playlists")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onExportPlaylist) { Text("Export", color = SonoraMuted) }
                TextButton(onClick = { onRenamePlaylist(activePlaylist) }) { Text("Rename", color = SonoraMuted) }
                TextButton(onClick = { onDeletePlaylist(activePlaylist) }) { Text("Delete", color = SonoraMuted) }
            }
            if (playlistTracks.isEmpty()) {
                SonoraEmptyState("This playlist is empty", "Add tracks from the song menu.", Icons.Rounded.QueueMusic)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(playlistTracks, key = { it.id }) { track ->
                        SonoraTrackRow(track, selected?.id == track.id, track.id.toString() in favorites,
                            onClick = { onPlay(track, playlistTracks) },
                            onFavorite = { onToggleFavorite(track) },
                            onPlaylist = { onAddToPlaylist(track) })
                    }
                }
            }
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SonoraLibrarySection.entries.forEach { item ->
                FilterChip(
                    selected = section == item,
                    onClick = { onSection(item) },
                    label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.045f),
                        labelColor = SonoraMuted,
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                        selectedLabelColor = SonoraInk
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = section == item,
                        borderColor = Color.White.copy(alpha = 0.10f),
                        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        when (section) {
            SonoraLibrarySection.Songs -> {
                Text("${tracks.size} songs", color = SonoraMuted, fontSize = 12.sp,
                    modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(50), emphasis = 0.45f).padding(horizontal = 12.dp, vertical = 6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(tracks, key = { it.id }) { track ->
                        SonoraTrackRow(track, selected?.id == track.id, track.id.toString() in favorites,
                            onClick = { onPlay(track, tracks) },
                            onFavorite = { onToggleFavorite(track) },
                            onPlaylist = { onAddToPlaylist(track) })
                    }
                }
            }
            SonoraLibrarySection.Favorites -> {
                val liked = tracks.filter { it.id.toString() in favorites }
                Text("${liked.size} liked songs", color = SonoraMuted, fontSize = 12.sp,
                    modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(50), emphasis = 0.45f).padding(horizontal = 12.dp, vertical = 6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(liked, key = { it.id }) { track ->
                        SonoraTrackRow(track, selected?.id == track.id, true,
                            onClick = { onPlay(track, liked) },
                            onFavorite = { onToggleFavorite(track) },
                            onPlaylist = { onAddToPlaylist(track) })
                    }
                }
            }
            SonoraLibrarySection.Albums, SonoraLibrarySection.Artists -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(grouped.entries.toList(), key = { it.key }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard), emphasis = 0.72f)
                                .clickable { onPlay(entry.value.first(), entry.value) }
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SonoraArtwork(
                                model = entry.value.firstOrNull()?.artworkUri,
                                contentDescription = "${entry.key} artwork",
                                modifier = Modifier.size(58.dp),
                                cornerRadius = 7.dp
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(entry.key, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entry.value.size} tracks · ${entry.value.firstOrNull()?.artist.orEmpty()}",
                                    color = SonoraMuted, fontSize = 12.sp, maxLines = 1)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = SonoraMuted)
                        }
                    }
                }
            }
            SonoraLibrarySection.Playlists -> {
                if (playlists.isEmpty()) SonoraEmptyState("No playlists yet", "Create a playlist to collect tracks.", Icons.Rounded.QueueMusic)
                else LazyColumn {
                    items(playlists.sorted(), key = { it }) { name ->
                        Row(
                            Modifier.fillMaxWidth().sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard), emphasis = 0.82f)
                                .clickable { onOpenPlaylist(name) }.padding(vertical = 10.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(56.dp).sonoraGlass(shape = RoundedCornerShape(10.dp), emphasis = 0.9f), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.QueueMusic, null, tint = SonoraMuted, modifier = Modifier.size(26.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(name, fontWeight = FontWeight.Medium)
                                val count = playlistStore.trackIds(name).size
                                Text("$count songs", color = SonoraMuted, fontSize = 12.sp)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = SonoraMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SonoraMiniPlayer(track: AudioTrack, controller: MediaController?, onOpen: () -> Unit) {
    var playing by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var progress by remember(controller, track.id) { mutableFloatStateOf(0f) }
    var canPrevious by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) == true)
    }

    // Playback state and command availability are event-driven; only progress needs a ticker.
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                canPrevious = availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    LaunchedEffect(controller, track.id) {
        while (true) {
            val rawDuration = controller?.duration ?: track.durationMs
            val duration = rawDuration.takeIf {
                it > 0L && it != androidx.media3.common.C.TIME_UNSET
            } ?: track.durationMs.coerceAtLeast(1L)
            progress = ((controller?.currentPosition ?: 0L).toFloat() / duration)
                .coerceIn(0f, 1f)
            delay(if (controller?.isPlaying == true) 400L else 1_000L)
        }
    }

    Column(
        Modifier.padding(horizontal = SonoraSpacing.Medium, vertical = 6.dp)
            .sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard), emphasis = 1.15f)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Open now playing", onClick = onOpen)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SonoraArtwork(
                model = track.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(42.dp),
                cornerRadius = 6.dp
            )
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    track.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(track.artist, color = SonoraMuted, fontSize = 11.sp, maxLines = 1)
            }
            IconButton(
                enabled = canPrevious,
                onClick = { controller?.seekToPreviousMediaItem() }
            ) {
                Icon(Icons.Rounded.SkipPrevious, "Previous track", tint = SonoraInk)
            }
            IconButton(
                enabled = controller != null,
                onClick = {
                    controller?.let { if (it.isPlaying) it.pause() else it.play() }
                }
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (playing) "Pause" else "Play",
                    tint = SonoraInk
                )
            }
            IconButton(
                enabled = controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) == true,
                onClick = { controller?.seekToNextMediaItem() }
            ) {
                Icon(Icons.Rounded.SkipNext, "Next track", tint = SonoraInk)
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(2.dp)
                .semantics {
                    contentDescription = "Playback progress"
                    progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                },
            color = MaterialTheme.colorScheme.primary,
            trackColor = SonoraPanel
        )
    }
}

@Composable
private fun SonoraNowPlaying(
    track: AudioTrack,
    controller: MediaController?,
    favorites: Set<String>,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClose: () -> Unit,
    onQueue: () -> Unit,
    lyrics: List<TimedLyricLine>,
    lyricsMessage: String?,
    onChooseLyrics: () -> Unit
) {
    var playing by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var position by remember(controller, track.id) { mutableLongStateOf(0L) }
    var duration by remember(controller, track.id) { mutableLongStateOf(track.durationMs.coerceAtLeast(1L)) }
    var shuffle by remember(controller) { mutableStateOf(controller?.shuffleModeEnabled == true) }
    var repeat by remember(controller) { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var dragging by remember(controller, track.id) { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableIntStateOf(30) }
    var canPlayPause by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) == true)
    }
    var canSeek by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) == true)
    }
    var canPrevious by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) == true)
    }
    var canNext by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) == true)
    }
    var canShuffle by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE) == true)
    }
    var canRepeat by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE) == true)
    }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                shuffle = shuffleModeEnabled
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                repeat = repeatMode
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                canPlayPause = availableCommands.contains(Player.COMMAND_PLAY_PAUSE)
                canSeek = availableCommands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                canPrevious = availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                canNext = availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                canShuffle = availableCommands.contains(Player.COMMAND_SET_SHUFFLE_MODE)
                canRepeat = availableCommands.contains(Player.COMMAND_SET_REPEAT_MODE)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                playing = controller?.isPlaying == true
                shuffle = controller?.shuffleModeEnabled == true
                repeat = controller?.repeatMode ?: Player.REPEAT_MODE_OFF
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }

    LaunchedEffect(controller, track.id) {
        while (true) {
            val rawDuration = controller?.duration ?: track.durationMs
            if (rawDuration > 0L && rawDuration != androidx.media3.common.C.TIME_UNSET) {
                duration = rawDuration
            }
            if (!dragging) {
                position = (controller?.currentPosition ?: 0L).coerceIn(0L, duration)
            }
            delay(if (playing) 300L else 900L)
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), SonoraCanvas, SonoraCanvas)))) {
            val compactHeight = maxHeight < 700.dp
            val compactWidth = maxWidth < 360.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (compactWidth) 16.dp else 24.dp,
                        vertical = if (compactHeight) 8.dp else 16.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 10.dp else 18.dp)
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close now playing", tint = SonoraInk)
                }
                Spacer(Modifier.weight(1f))
                Text("NOW PLAYING", color = SonoraMuted, fontSize = 10.sp, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onQueue) {
                    Icon(Icons.Rounded.QueueMusic, "Open queue", tint = SonoraInk)
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (isFavorite) "Remove from favourites" else "Add to favourites",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else SonoraMuted
                    )
                }
            }
            SonoraArtwork(
                model = track.artworkUri,
                contentDescription = "Album artwork for ${track.album}",
                modifier = Modifier.fillMaxWidth()
                    .aspectRatio(1f).heightIn(max = if (compactHeight) 260.dp else 420.dp),
                cornerRadius = SonoraCorners.Standard
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    track.title,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SonoraInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(track.artist, fontSize = 15.sp, color = SonoraMuted, maxLines = 1)
                Text(track.album, fontSize = 12.sp, color = SonoraMuted, maxLines = 1)
            }
            Column(
                Modifier.fillMaxWidth().sonoraGlass(shape = RoundedCornerShape(16.dp), emphasis = 1.2f).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("LYRICS", color = SonoraMuted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                        Text(
                            if (lyrics.isEmpty()) "Add timed lyrics" else "Synced lyrics",
                            color = SonoraInk,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    TextButton(onClick = onChooseLyrics) {
                        Text(if (lyrics.isEmpty()) "Choose .lrc" else "Replace")
                    }
                }
                if (lyricsMessage != null) {
                    Text(lyricsMessage, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                } else if (lyrics.isEmpty()) {
                    Text(
                        "Select an LRC file for this track. Lyrics follow the playback position.",
                        color = SonoraMuted,
                        fontSize = 12.sp
                    )
                } else {
                    val activeIndex = lyrics.indexOfLast { it.timeMs <= position }
                    val visibleLines = (activeIndex - 1..activeIndex + 2)
                        .filter { it in lyrics.indices }
                    if (visibleLines.isEmpty()) {
                        Text(lyrics.first().text, color = SonoraMuted, fontSize = 15.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            visibleLines.forEach { index ->
                                Text(
                                    lyrics[index].text,
                                    color = if (index == activeIndex) SonoraInk else SonoraMuted,
                                    fontSize = if (index == activeIndex) 17.sp else 14.sp,
                                    fontWeight = if (index == activeIndex) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
            Column {
                Slider(
                    value = position.toFloat().coerceIn(0f, duration.coerceAtLeast(1L).toFloat()),
                    onValueChange = {
                        dragging = true
                        position = it.toLong()
                    },
                    onValueChangeFinished = {
                        if (canSeek) controller?.seekTo(position)
                        dragging = false
                    },
                    enabled = canSeek && duration > 1L,
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    modifier = Modifier.semantics {
                        contentDescription = "Track position"
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            position.toFloat().coerceIn(0f, duration.coerceAtLeast(1L).toFloat()),
                            0f..duration.coerceAtLeast(1L).toFloat()
                        )
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = SonoraInk,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = SonoraLine
                    )
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(sonoraTime(position), color = SonoraMuted, fontSize = 11.sp)
                    Text(sonoraTime(duration), color = SonoraMuted, fontSize = 11.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = canShuffle,
                    onClick = { controller?.shuffleModeEnabled = !shuffle }
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        "Shuffle",
                        tint = if (shuffle) SonoraInk else SonoraMuted
                    )
                }
                IconButton(
                    enabled = canRepeat,
                    onClick = {
                        controller?.repeatMode = when (repeat) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                ) {
                    Icon(
                        if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (repeat) {
                            Player.REPEAT_MODE_ONE -> "Repeat one"
                            Player.REPEAT_MODE_ALL -> "Repeat all"
                            else -> "Repeat off"
                        },
                        tint = if (repeat == Player.REPEAT_MODE_OFF) SonoraMuted else SonoraInk
                    )
                }
                IconButton(
                    enabled = canPrevious,
                    onClick = { controller?.seekToPreviousMediaItem() }
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous track", modifier = Modifier.size(34.dp), tint = SonoraInk)
                }
                FilledIconButton(
                    enabled = canPlayPause,
                    onClick = { controller?.let { if (it.isPlaying) it.pause() else it.play() } },
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SonoraInk,
                        contentColor = SonoraCanvas,
                        disabledContainerColor = SonoraRaised,
                        disabledContentColor = SonoraMuted
                    )
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playing) "Pause playback" else "Start playback",
                        modifier = Modifier.size(32.dp)
                    )
                }
                IconButton(
                    enabled = canNext,
                    onClick = { controller?.seekToNextMediaItem() }
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next track", modifier = Modifier.size(34.dp), tint = SonoraInk)
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onQueue, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Icon(Icons.Rounded.QueueMusic, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Queue (\${controller?.mediaItemCount ?: 0})", fontSize = 11.sp)
                }
                OutlinedButton(onClick = onChooseLyrics, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (lyrics.isEmpty()) "Choose lyrics" else "Replace lyrics", fontSize = 11.sp)
                }
                OutlinedButton(onClick = { showSleepTimerDialog = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Icon(Icons.Rounded.Bedtime, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sleep timer", fontSize = 11.sp)
                }
                OutlinedButton(onClick = {}, enabled = false, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Icon(Icons.Rounded.GraphicEq, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Audio settings unavailable", fontSize = 11.sp)
                }
            }
        }
        }
    }
    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            containerColor = SonoraPanel,
            title = { Text("Sleep timer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Pause playback automatically after", color = SonoraMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 45, 60).forEach { minutes ->
                            FilterChip(
                                selected = sleepTimerMinutes == minutes,
                                onClick = { sleepTimerMinutes = minutes },
                                label = { Text("${minutes}m") }
                            )
                        }
                    }
                    Text("The timer keeps counting while playback is paused.", color = SonoraMuted, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    controller?.sendCustomCommand(
                        SessionCommand(SleepTimerCommands.START, Bundle.EMPTY),
                        Bundle().apply {
                            putLong(SleepTimerCommands.KEY_DURATION_MS, sleepTimerMinutes * 60_000L)
                        }
                    )
                    showSleepTimerDialog = false
                }) { Text("Start timer") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        controller?.sendCustomCommand(
                            SessionCommand(SleepTimerCommands.CANCEL, Bundle.EMPTY),
                            Bundle.EMPTY
                        )
                        showSleepTimerDialog = false
                    }) { Text("Cancel timer") }
                    TextButton(onClick = { showSleepTimerDialog = false }) { Text("Close") }
                }
            }
        )
    }
}

@Composable
private fun SonoraQueueDialog(controller: MediaController?, tracks: List<AudioTrack>, onDismiss: () -> Unit) {
    var revision by remember(controller) { mutableIntStateOf(0) }
    var canEditQueue by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) == true)
    }
    var canClearQueue by remember(controller) {
        mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) == true)
    }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                revision++
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                revision++
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                canEditQueue = availableCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                canClearQueue = availableCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }

    val queue = remember(controller, revision, tracks) {
        (0 until (controller?.mediaItemCount ?: 0)).mapNotNull { index ->
            val id = controller?.getMediaItemAt(index)?.mediaId
            tracks.firstOrNull { it.id.toString() == id }
                ?.let { Triple(index, it, index == controller?.currentMediaItemIndex) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xE6191A20),
        title = { Text("Up next") },
        text = {
            if (queue.isEmpty()) {
                Text("Nothing queued.", color = SonoraMuted)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(queue, key = { it.first }) { (index, track, current) ->
                        Row(
                            Modifier.fillMaxWidth().sonoraGlass(
                                shape = RoundedCornerShape(12.dp),
                                emphasis = if (current) 1.2f else 0.62f
                            )
                                .semantics {
                                    contentDescription = "${track.title}, ${track.artist}"
                                    stateDescription = if (current) "Currently playing" else "In queue, position ${index + 1}"
                                }
                                .clickable(
                                    enabled = controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) == true,
                                    role = androidx.compose.ui.semantics.Role.Button,
                                    onClickLabel = "Play ${track.title}",
                                    onClick = {
                                        controller?.seekToDefaultPosition(index)
                                        controller?.play()
                                        onDismiss()
                                    }
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SonoraArtwork(
                                model = track.artworkUri,
                                contentDescription = null,
                                modifier = Modifier.size(42.dp),
                                cornerRadius = 5.dp
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(
                                    track.title,
                                    color = if (current) MaterialTheme.colorScheme.primary else SonoraInk,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(track.artist, color = SonoraMuted, fontSize = 11.sp, maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    enabled = canEditQueue && index > (controller?.currentMediaItemIndex ?: 0),
                                    onClick = {
                                        controller?.moveMediaItem(index, index - 1)
                                        revision++
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, "Move ${track.title} up", tint = SonoraMuted)
                                }
                                IconButton(
                                    enabled = canEditQueue && index < (controller?.mediaItemCount ?: 0) - 1,
                                    onClick = {
                                        controller?.moveMediaItem(index, index + 1)
                                        revision++
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, "Move ${track.title} down", tint = SonoraMuted)
                                }
                            }
                            IconButton(
                                enabled = canEditQueue,
                                onClick = {
                                    controller?.removeMediaItem(index)
                                    revision++
                                }
                            ) {
                                Icon(Icons.Rounded.Close, "Remove ${track.title} from queue", tint = SonoraMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(
                enabled = canClearQueue && queue.isNotEmpty(),
                onClick = { controller?.clearMediaItems(); revision++ }
            ) { Text("Clear queue") }
        }
    )
}

private fun sonoraTime(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun playTrack(controller: MediaController?, track: AudioTrack, queue: List<AudioTrack>) {
    controller ?: return
    val items = queue.map { item ->
        MediaItem.Builder()
            .setMediaId(item.id.toString())
            .setUri(item.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setDisplayTitle(item.title)
                    .setArtist(item.artist)
                    .setAlbumTitle(item.album)
                    .setArtworkUri(item.artworkUri)
                    .build()
            )
            .build()
    }
    val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
    controller.setMediaItems(items, index, 0L)
    controller.prepare()
    controller.play()
}
