package org.sonora.android

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SonoraCanvas = Color(0xFF101113)
private val SonoraPanel = Color(0xFF191A1D)
private val SonoraRaised = Color(0xFF222428)
private val SonoraLine = Color(0xFF303237)
private val SonoraInk = Color(0xFFF2F1EF)
private val SonoraMuted = Color(0xFF9A9BA1)
private val SonoraAccent = Color(0xFFE5E0D7)

private enum class SonoraDestination { Home, Search, Library }
private enum class SonoraLibrarySection { Songs, Albums, Artists, Favorites, Playlists }

@Composable
fun SonoraApp(controller: MediaController?, hasPermission: Boolean) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("sonora_library", Context.MODE_PRIVATE) }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var destination by remember { mutableStateOf(SonoraDestination.Home) }
    var section by remember { mutableStateOf(SonoraLibrarySection.Songs) }
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AudioTrack?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var favoriteIds by remember { mutableStateOf(preferences.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var playlistNames by remember { mutableStateOf(preferences.getStringSet("playlist_names", emptySet())?.toSet() ?: emptySet()) }
    var activePlaylist by remember { mutableStateOf<String?>(null) }
    var playlistRevision by remember { mutableIntStateOf(0) }
    var createPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var playlistForTrack by remember { mutableStateOf<AudioTrack?>(null) }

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
    LaunchedEffect(controller, tracks) {
        while (true) {
            val id = controller?.currentMediaItem?.mediaId
            tracks.firstOrNull { it.id.toString() == id }?.let { selected = it }
            delay(500)
        }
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
        if (name.isNotEmpty() && name !in playlistNames) {
            playlistNames = playlistNames + name
            preferences.edit().putStringSet("playlist_names", playlistNames).apply()
            activePlaylist = name
            section = SonoraLibrarySection.Playlists
            destination = SonoraDestination.Library
            newPlaylistName = ""
            createPlaylist = false
        }
    }
    fun addToPlaylist(name: String, track: AudioTrack) {
        val key = "playlist_" + name
        val ids = preferences.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.add(track.id.toString())
        preferences.edit().putStringSet(key, ids).apply()
        playlistRevision++
        playlistForTrack = null
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SonoraAccent,
            onPrimary = SonoraCanvas,
            background = SonoraCanvas,
            onBackground = SonoraInk,
            surface = SonoraPanel,
            onSurface = SonoraInk,
            surfaceVariant = SonoraRaised,
            onSurfaceVariant = SonoraMuted,
            outline = SonoraLine
        ),
        typography = Typography(
            headlineLarge = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp),
            headlineMedium = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.45).sp),
            titleLarge = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
        )
    ) {
        Scaffold(
            containerColor = SonoraCanvas,
            bottomBar = {
                Column(Modifier.background(SonoraCanvas)) {
                    selected?.let { track ->
                        SonoraMiniPlayer(
                            track = track,
                            controller = controller,
                            onOpen = { showPlayer = true }
                        )
                    }
                    NavigationBar(
                        containerColor = SonoraCanvas,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(68.dp)
                    ) {
                        listOf(
                            Triple(SonoraDestination.Home, "Home", Icons.Rounded.Home),
                            Triple(SonoraDestination.Search, "Search", Icons.Rounded.Search),
                            Triple(SonoraDestination.Library, "Library", Icons.Rounded.LibraryMusic)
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
                        onDeletePlaylist = { name ->
                            preferences.edit().remove("playlist_$name")
                                .putStringSet("playlist_names", playlistNames - name).apply()
                            playlistNames = playlistNames - name
                            if (activePlaylist == name) activePlaylist = null
                        },
                        onPlay = { track, queue -> start(track, queue) },
                        onToggleFavorite = ::toggleFavorite,
                        onAddToPlaylist = { playlistForTrack = it },
                        preferences = preferences
                    )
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
            onQueue = { showQueue = true }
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
private fun SonoraPageHeader(
    eyebrow: String,
    title: String,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("sonora", color = SonoraInk, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Spacer(Modifier.height(24.dp))
        Text(eyebrow.uppercase(), color = SonoraMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.8.sp)
        Spacer(Modifier.height(5.dp))
        Text(title, color = SonoraInk, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.1).sp)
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
                        Icon(Icons.Rounded.Tune, "Library", tint = SonoraMuted)
                    }
                }
            )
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
                                AsyncImage(
                                    model = entry.value.firstOrNull()?.artworkUri,
                                    contentDescription = entry.key,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(SonoraRaised),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(entry.key, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.value.firstOrNull()?.artist.orEmpty(), color = SonoraMuted, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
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
                unfocusedContainerColor = SonoraPanel,
                focusedContainerColor = SonoraPanel,
                unfocusedBorderColor = SonoraLine,
                focusedBorderColor = SonoraMuted
            )
        )
        Spacer(Modifier.height(16.dp))
        if (query.isBlank()) {
            Text("Search your music library", color = SonoraMuted, fontSize = 14.sp)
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
    onDeletePlaylist: (String) -> Unit,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    preferences: android.content.SharedPreferences
) {
    val playlistTracks = remember(activePlaylist, playlistRevision, tracks) {
        activePlaylist?.let { name ->
            val ids = preferences.getStringSet("playlist_$name", emptySet()).orEmpty()
            tracks.filter { it.id.toString() in ids }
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
                    IconButton(onClick = onCreatePlaylist) { Icon(Icons.Rounded.Add, "Create playlist") }
                }
            }
        )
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
                    shape = RoundedCornerShape(50)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        when (section) {
            SonoraLibrarySection.Songs -> {
                Text("${tracks.size} songs", color = SonoraMuted, fontSize = 12.sp)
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
                Text("${liked.size} liked songs", color = SonoraMuted, fontSize = 12.sp)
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
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable { onPlay(entry.value.first(), entry.value) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = entry.value.firstOrNull()?.artworkUri,
                                contentDescription = null,
                                modifier = Modifier.size(58.dp).clip(RoundedCornerShape(7.dp)).background(SonoraRaised),
                                contentScale = ContentScale.Crop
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
                            Modifier.fillMaxWidth().clickable { onOpenPlaylist(name) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(SonoraRaised), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.QueueMusic, null, tint = SonoraMuted, modifier = Modifier.size(26.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(name, fontWeight = FontWeight.Medium)
                                val count = preferences.getStringSet("playlist_$name", emptySet())?.size ?: 0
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
private fun SonoraShelfTitle(title: String, subtitle: String) {
    Column {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = SonoraMuted, fontSize = 12.sp)
    }
}

@Composable
private fun SonoraQuickPick(track: AudioTrack, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(68.dp).clip(RoundedCornerShape(8.dp)).background(SonoraPanel)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(68.dp),
            contentScale = ContentScale.Crop
        )
        Text(track.title, modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            fontWeight = FontWeight.Medium, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SonoraArtworkCard(track: AudioTrack, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).clickable(onClick = onClick)) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = "Album artwork for ${track.album}",
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(SonoraRaised),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(8.dp))
        Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, color = SonoraMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SonoraTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onPlaylist: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(SonoraRaised),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(track.title, color = if (isCurrent) SonoraAccent else SonoraInk,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = SonoraMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onFavorite) {
            Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                "Like", tint = if (isFavorite) SonoraAccent else SonoraMuted, modifier = Modifier.size(19.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreHoriz, "More", tint = SonoraMuted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; onPlaylist() },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) })
                DropdownMenuItem(text = { Text(if (isFavorite) "Remove from favourites" else "Add to favourites") },
                    onClick = { menu = false; onFavorite() },
                    leadingIcon = { Icon(Icons.Rounded.FavoriteBorder, null) })
            }
        }
    }
}

@Composable
private fun SonoraMiniPlayer(track: AudioTrack, controller: MediaController?, onOpen: () -> Unit) {
    var playing by remember { mutableStateOf(controller?.isPlaying == true) }
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(controller, track.id) {
        while (true) {
            playing = controller?.isPlaying == true
            val duration = (controller?.duration ?: track.durationMs).coerceAtLeast(1L)
            progress = ((controller?.currentPosition ?: 0L).toFloat() / duration).coerceIn(0f, 1f)
            delay(400)
        }
    }
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp))
            .background(SonoraPanel).clickable(onClick = onOpen)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = track.artworkUri, contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(track.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = SonoraMuted, fontSize = 11.sp, maxLines = 1)
            }
            IconButton(onClick = { controller?.seekToPreviousMediaItem() }) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = SonoraInk)
            }
            IconButton(onClick = {
                controller?.let { if (it.isPlaying) it.pause() else it.play() }
                playing = controller?.isPlaying == true
            }) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", tint = SonoraInk)
            }
            IconButton(onClick = { controller?.seekToNextMediaItem() }) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = SonoraInk)
            }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp),
            color = SonoraAccent, trackColor = SonoraPanel)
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
    onQueue: () -> Unit
) {
    var playing by remember { mutableStateOf(controller?.isPlaying == true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(track.durationMs.coerceAtLeast(1L)) }
    var shuffle by remember { mutableStateOf(controller?.shuffleModeEnabled == true) }
    var repeat by remember { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    LaunchedEffect(controller, track.id) {
        while (true) {
            playing = controller?.isPlaying == true
            shuffle = controller?.shuffleModeEnabled == true
            repeat = controller?.repeatMode ?: Player.REPEAT_MODE_OFF
            val d = controller?.duration ?: track.durationMs
            if (d > 0L && d != androidx.media3.common.C.TIME_UNSET) duration = d
            position = (controller?.currentPosition ?: 0L).coerceIn(0L, duration)
            delay(350)
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(SonoraCanvas).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = SonoraInk) }
                Spacer(Modifier.weight(1f))
                Text("NOW PLAYING", color = SonoraMuted, fontSize = 10.sp, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onQueue) { Icon(Icons.Rounded.QueueMusic, "Queue", tint = SonoraInk) }
                IconButton(onClick = onToggleFavorite) {
                    Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favourite", tint = if (isFavorite) SonoraAccent else SonoraMuted)
                }
            }
            AsyncImage(
                model = track.artworkUri,
                contentDescription = "Album artwork",
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(SonoraRaised),
                contentScale = ContentScale.Crop
            )
            Column {
                Text(track.title, fontSize = 25.sp, fontWeight = FontWeight.SemiBold, color = SonoraInk, maxLines = 2)
                Text(track.artist, fontSize = 15.sp, color = SonoraMuted)
                Text(track.album, fontSize = 12.sp, color = SonoraMuted)
            }
            Column {
                Slider(
                    value = position.toFloat(),
                    onValueChange = { position = it.toLong() },
                    onValueChangeFinished = { controller?.seekTo(position) },
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    colors = SliderDefaults.colors(thumbColor = SonoraInk, activeTrackColor = SonoraAccent, inactiveTrackColor = SonoraLine)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(sonoraTime(position), color = SonoraMuted, fontSize = 11.sp)
                    Text(sonoraTime(duration), color = SonoraMuted, fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller?.shuffleModeEnabled = !shuffle; shuffle = controller?.shuffleModeEnabled == true }) {
                    Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) SonoraInk else SonoraMuted)
                }
                IconButton(onClick = {
                    controller?.repeatMode = when (repeat) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                        Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                        else -> Player.REPEAT_MODE_OFF
                    }
                    repeat = controller?.repeatMode ?: Player.REPEAT_MODE_OFF
                }) {
                    Icon(if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        "Repeat", tint = if (repeat == Player.REPEAT_MODE_OFF) SonoraMuted else SonoraInk)
                }
                IconButton(onClick = { controller?.seekToPreviousMediaItem() }) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", modifier = Modifier.size(34.dp), tint = SonoraInk)
                }
                FilledIconButton(
                    onClick = { controller?.let { if (it.isPlaying) it.pause() else it.play() }; playing = controller?.isPlaying == true },
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = SonoraInk, contentColor = SonoraCanvas)
                ) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", modifier = Modifier.size(32.dp))
                }
                IconButton(onClick = { controller?.seekToNextMediaItem() }) {
                    Icon(Icons.Rounded.SkipNext, "Next", modifier = Modifier.size(34.dp), tint = SonoraInk)
                }
            }
        }
    }
}

@Composable
private fun SonoraQueueDialog(controller: MediaController?, tracks: List<AudioTrack>, onDismiss: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    val queue = remember(controller, revision, tracks) {
        (0 until (controller?.mediaItemCount ?: 0)).mapNotNull { index ->
            val id = controller?.getMediaItemAt(index)?.mediaId
            tracks.firstOrNull { it.id.toString() == id }?.let { Triple(index, it, index == controller?.currentMediaItemIndex) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonoraPanel,
        title = { Text("Up next") },
        text = {
            if (queue.isEmpty()) Text("Nothing queued.", color = SonoraMuted)
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(queue, key = { it.first }) { (index, track, current) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        controller?.seekToDefaultPosition(index)
                        controller?.play()
                        onDismiss()
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = track.artworkUri, contentDescription = null,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(5.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(track.title, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                            Text(track.artist, color = SonoraMuted, fontSize = 11.sp, maxLines = 1)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                enabled = index > (controller?.currentMediaItemIndex ?: 0),
                                onClick = {
                                    controller?.moveMediaItem(index, index - 1)
                                    revision++
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Move up", tint = SonoraMuted)
                            }
                            IconButton(
                                enabled = index < (controller?.mediaItemCount ?: 0) - 1,
                                onClick = {
                                    controller?.moveMediaItem(index, index + 1)
                                    revision++
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Move down", tint = SonoraMuted)
                            }
                        }
                        IconButton(onClick = { controller?.removeMediaItem(index); revision++ }) {
                            Icon(Icons.Rounded.Close, "Remove", tint = SonoraMuted)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(onClick = { controller?.clearMediaItems(); revision++ }) { Text("Clear queue") }
        }
    )
}

@Composable
private fun SonoraEmptyState(title: String, message: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(58.dp).clip(CircleShape).background(SonoraPanel), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = SonoraMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.height(5.dp))
        Text(message, color = SonoraMuted, fontSize = 13.sp)
    }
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
