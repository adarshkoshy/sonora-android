package org.sonora.android

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.sonora.android.mornye.MornyeDownloadCommands
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SonoraCanvas = SonoraColors.Canvas
private val SonoraRaised = SonoraColors.Raised
private val SonoraLine = SonoraColors.Line
private val SonoraInk = SonoraColors.Ink
private val SonoraMuted = SonoraColors.Muted

private enum class SonoraDestination { Home, Search, Library, Radio, Repo, Sessions, Settings, Appearance, Playback, Downloads, Echo }
internal enum class SonoraLibrarySection { Index, Songs, Albums, Artists, Favorites, Playlists, Genres, Folders }

@Composable
fun SonoraApp(controller: MediaController?, hasPermission: Boolean, tracksForTest: List<AudioTrack>? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MornyeDownloadCommands.resume(context) }
    var destination by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SonoraDestination.Home) }
    var sourceParent by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SonoraDestination.Settings) }
    fun openSource(target: SonoraDestination) {
        sourceParent = destination
        destination = target
    }
    BackHandler(enabled = destination == SonoraDestination.Appearance || destination == SonoraDestination.Playback) { destination = SonoraDestination.Settings }
    BackHandler(enabled = destination == SonoraDestination.Downloads || destination == SonoraDestination.Sessions) {
        destination = sourceParent
    }
    BackHandler(destination == SonoraDestination.Settings) { destination = SonoraDestination.Repo }
    var switching by remember { mutableStateOf(false) }
    val preferences = remember { context.getSharedPreferences("sonora_library", Context.MODE_PRIVATE) }
    var appearanceAccent by remember { mutableStateOf(preferences.getString("appearance_accent", "system") ?: "system") }
    var glassOpacity by remember { mutableFloatStateOf(preferences.getFloat("glass_opacity", 0.76f).coerceIn(0.48f, 0.96f)) }
    var glassReflections by remember { mutableStateOf(preferences.getBoolean("glass_reflections", true)) }
    var glassRefraction by remember { mutableStateOf(preferences.getBoolean("glass_refraction", true)) }
    var playbackSpeed by remember { mutableFloatStateOf(preferences.getFloat("playback_speed", 1f).coerceIn(0.5f, 2f)) }
    LaunchedEffect(controller, playbackSpeed) { controller?.setPlaybackParameters(androidx.media3.common.PlaybackParameters(playbackSpeed, 1f)) }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var recentlyPlayedIds by remember { mutableStateOf(preferences.getString("recently_played_ids", "").orEmpty().split(",").filter { it.isNotBlank() }) }
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SonoraLibrarySection.Index) }
    var search by remember { mutableStateOf("") }
    val radio: RadioModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val radioState by radio.state.collectAsStateWithLifecycle()
    val echo: EchoBrowserModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val echoState by echo.state.collectAsStateWithLifecycle()
    val catalog: org.sonora.android.mornye.MornyeProviderCatalogViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val catalogState by catalog.state.collectAsStateWithLifecycle()
    var onlineSearch by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(preferences.getBoolean("online_search_enabled", false))
    }
    val setOnlineSearch: (Boolean) -> Unit = { enabled ->
        onlineSearch = enabled
        preferences.edit().putBoolean("online_search_enabled", enabled).apply()
    }
    var pendingMornyeResult by remember { mutableStateOf<org.sonora.android.mornye.MornyeMetadataSearchResult?>(null) }
    val remote = echoState.nowPlaying != null
    val activeController = if (remote) echo.browser else controller
    var opened by remember { mutableStateOf<AudioTrack?>(null) }
    var localSelection by remember { mutableStateOf<AudioTrack?>(null) }
    val selected = echoState.nowPlaying ?: localSelection
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var favoriteIds by remember { mutableStateOf(preferences.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var playlistNames by remember { mutableStateOf(preferences.getStringSet("playlist_names", emptySet())?.toSet() ?: emptySet()) }
    var activePlaylist by remember { mutableStateOf<String?>(null) }
    var playlistRevision by remember { mutableIntStateOf(0) }
    var createPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var playlistForTrack by remember { mutableStateOf<AudioTrack?>(null) }

    LaunchedEffect(hasPermission, tracksForTest) {
        tracks = tracksForTest ?: if (hasPermission) AudioLibrary.load(context) else emptyList()
    }

    // Keep the local library in sync when Android MediaStore discovers, removes,
    // or updates audio files while Sonora is running.
    val libraryScope = rememberCoroutineScope()
    var mediaStoreRefresh by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(context, hasPermission, tracksForTest) {
        if (!hasPermission || tracksForTest != null) {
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
    DisposableEffect(controller, tracks, radioState.stations) {
        fun syncSelectedTrack() {
            val mediaId = controller?.currentMediaItem?.mediaId
            localSelection = radioState.stations.firstOrNull { it.mediaId == mediaId }?.asTrack()
                ?: tracks.firstOrNull { it.id.toString() == mediaId }
                ?: opened?.takeIf { it.id.toString() == mediaId }
        }

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncSelectedTrack()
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
        echo.returnToLocal()
        localSelection = track
        recentlyPlayedIds = (listOf(track.id.toString()) + recentlyPlayedIds.filterNot { it == track.id.toString() }).take(30)
        preferences.edit().putString("recently_played_ids", recentlyPlayedIds.joinToString(",")).apply()
        playTrack(controller, track, queue)
    }
    val openAudio = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) libraryScope.launch {
            val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val name = runCatching {
                    context.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull()
                AudioTrack(Long.MAX_VALUE - uri.hashCode().toUInt().toLong(), name ?: "Audio", "Open audio", "", uri, null, 0)
            }
            opened = file
            start(file, listOf(file))
        }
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

    val hazeState = rememberHazeState()
    SonoraTheme(accentOverride = if (appearanceAccent == "neutral") SonoraColors.Accent else null) {
        Scaffold(containerColor = SonoraCanvas) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                AnimatedContent(
                    modifier = Modifier.fillMaxSize()
                        .testTag("destination-state-" + destination.name.lowercase())
                        .hazeSource(hazeState).sonoraBackdrop(),
                    targetState = destination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "sonora-destination"
                ) { page ->
                    when (page) {
                        SonoraDestination.Home -> SonoraHome(
                            tracks = tracks,
                            onlineMode = onlineSearch,
                            recentlyPlayed = recentlyPlayedIds.mapNotNull { id -> tracks.firstOrNull { it.id.toString() == id } },
                            hasPermission = hasPermission,
                            selected = selected,
                            favorites = favoriteIds,
                            onPlay = { start(it) },
                            onSource = ::openSource,
                            onSwitch = { switching = true },
                            onOpenLibrary = { targetSection ->
                                section = targetSection
                                activePlaylist = null
                                destination = SonoraDestination.Library
                            },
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
                            onAddToPlaylist = { playlistForTrack = it },
                            echo = echo,
                            echoState = echoState,
                            localController = controller,
                            onlineMode = onlineSearch,
                            onOnlineMode = setOnlineSearch,
                            mornyeState = catalogState,
                            onSearchOnline = { query ->
                                if (onlineSearch) echo.search(query)
                                catalog.searchMetadata(context, query)
                            },
                            onDownloadMornye = { result ->
                                pendingMornyeResult = result
                                openSource(SonoraDestination.Downloads)
                            }
                        )
                        SonoraDestination.Repo -> RepoPage(
                            echo, echoState, { switching = true },
                            { if (onlineSearch) openSource(SonoraDestination.Echo) },
                            { openSource(SonoraDestination.Downloads) },
                            { destination = SonoraDestination.Settings },
                            onlineMode = onlineSearch
                        )
                        SonoraDestination.Library -> if (section == SonoraLibrarySection.Index) {
                            LibraryIndex(tracks, hasPermission, onSwitch = { switching = true },
                                search = { destination = SonoraDestination.Search },
                                choose = { section = it },
                                downloads = { openSource(SonoraDestination.Downloads) },
                                open = { openAudio.launch(arrayOf("audio/*")) },
                                play = { start(it, listOf(it)) })
                        } else SonoraLibrary(
                            tracks = tracks,
                            hasPermission = hasPermission,
                            section = section,
                            onSection = { section = it; activePlaylist = null },
                            selected = selected,
                            favorites = favoriteIds,
                            playlists = playlistNames,
                            activePlaylist = activePlaylist,
                            playlistRevision = playlistRevision,
                            refreshPlaylist = { playlistRevision++ },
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
                        SonoraDestination.Radio -> RadioScreen(
                            radio, radioState, controller, selected != null, hazeState
                        ) { station ->
                            echo.returnToLocal()
                            radio.play(controller, station.id)
                        }
                        SonoraDestination.Sessions -> SonoraSessions()
                        SonoraDestination.Settings -> SonoraSettings(
                            hasPermission = hasPermission,
                            trackCount = tracks.size,
                            onAppearance = { destination = SonoraDestination.Appearance },
                            onPlayback = { destination = SonoraDestination.Playback },
                            onSessions = { openSource(SonoraDestination.Sessions) },
                            onOpenMornyeDownloads = { openSource(SonoraDestination.Downloads) },
                            onOpenEcho = { if (onlineSearch) openSource(SonoraDestination.Echo) },
                            onClose = { destination = SonoraDestination.Repo },
                            onlineMode = onlineSearch,
                            onOnlineModeChange = { setOnlineSearch(onlineSearch == false) },
                        )
                        SonoraDestination.Appearance -> SonoraAppearanceSettings(
                            selectedAccent = appearanceAccent,
                            onAccentChanged = { value -> appearanceAccent = value; preferences.edit().putString("appearance_accent", value).apply() },
                            glassOpacity = glassOpacity,
                            onGlassOpacityChanged = { value ->
                                glassOpacity = value.coerceIn(0.48f, 0.96f)
                                preferences.edit().putFloat("glass_opacity", glassOpacity).apply()
                            },
                            glassReflections = glassReflections,
                            onGlassReflectionsChanged = { value ->
                                glassReflections = value
                                preferences.edit().putBoolean("glass_reflections", value).apply()
                            },
                            glassRefraction = glassRefraction,
                            onGlassRefractionChanged = { value ->
                                glassRefraction = value
                                preferences.edit().putBoolean("glass_refraction", value).apply()
                            },
                            onBack = { destination = SonoraDestination.Settings }
                        )
                        SonoraDestination.Playback -> SonoraPlaybackSettings(
                            playbackSpeed = playbackSpeed,
                            onPlaybackSpeedChanged = { value -> playbackSpeed = value; preferences.edit().putFloat("playback_speed", value).apply() },
                            onBack = { destination = SonoraDestination.Settings }
                        )
                        SonoraDestination.Echo -> EchoScreen(
                            echo, echoState, controller, selected != null, onSwitch = { switching = true },
                            onExit = { destination = sourceParent }
                        )
                        SonoraDestination.Downloads -> SonoraMornyeDownloadsScreen(
                            onBack = { pendingMornyeResult = null; destination = sourceParent },
                            fromHome = sourceParent == SonoraDestination.Home,
                            hasMiniPlayer = selected != null,
                            initialResult = pendingMornyeResult,
                        )
                    }
                }
                IndexTheme {
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        selected?.let { track ->
                            SonoraMiniPlayer(
                                track = track,
                                controller = activeController,
                                hazeState = hazeState,
                                onOpen = { showPlayer = true }
                            )
                        }
                        val pages = listOf(
                            SonoraDestination.Home, SonoraDestination.Library, SonoraDestination.Radio,
                            SonoraDestination.Repo, SonoraDestination.Search
                        )
                        val activeTab = when {
                            destination in pages -> destination
                            destination == SonoraDestination.Settings || sourceParent == SonoraDestination.Settings -> SonoraDestination.Repo
                            else -> sourceParent
                        }
                        SonoraDock(hazeState, pages.indexOf(activeTab)) {
                            destination = pages[it]
                            section = SonoraLibrarySection.Index
                            activePlaylist = null
                        }
                    }
                }
            }
        }

        val review by catalog.review.collectAsStateWithLifecycle()
        review?.let { (id, permissions) ->
            val blocked = permissions.unsupported.isNotEmpty()
            AlertDialog(onDismissRequest = { catalog.respond(false) },
                title = { Text("Review " + id) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(if (blocked) "Installation blocked by unsupported permissions."
                            else "Only install extensions you trust. The native runtime handles these requests.")
                        if (permissions.requests.isEmpty()) Text("No permissions declared.")
                        permissions.requests.forEach { request ->
                            Text(request.id, fontWeight = FontWeight.Bold)
                            request.description?.let { Text(it) }
                        }
                    }
                },
                confirmButton = {
                    if (!blocked) TextButton({ catalog.respond(true) }) { Text("Allow and install") }
                },
                dismissButton = { TextButton({ catalog.respond(false) }) { Text("Cancel") } })
        }
        if (switching) EchoChooser(echoState, { switching = false }) { extensionId ->
            switching = false
            if (extensionId == null) {
                if (destination != SonoraDestination.Repo) openSource(SonoraDestination.Repo)
            } else {
                if (destination != SonoraDestination.Echo) openSource(SonoraDestination.Echo)
                val label = echoState.items.firstOrNull { it.mediaId == "root/$extensionId" }
                    ?.mediaMetadata?.title?.toString()
                    ?: org.sonora.android.echo.EchoPackage.entries.firstOrNull { it.id == extensionId }?.label
                    ?: org.sonora.android.echo.EchoDynamicPackages.installed(context)
                        .firstOrNull { it.id == extensionId }?.label
                    ?: extensionId
                echo.browse(listOf(
                    EchoFolder("root", "Echo extensions"),
                    EchoFolder("root/$extensionId", label)
                ))
            }
        }
        if (showPlayer && selected != null) {
            SonoraNowPlaying(
                track = selected,
                controller = activeController,
                isFavorite = selected.id.toString() in favoriteIds,
                onToggleFavorite = { toggleFavorite(selected) },
                remote = remote || selected.id < 0,
                customRadio = !remote && selected.id < 0,
                onClose = { showPlayer = false },
                onQueue = { showQueue = true }
            )
        }
        if (showQueue) {
            SonoraQueueDialog(controller = controller, tracks = tracks, hazeState = hazeState, onDismiss = { showQueue = false })
        }
        if (createPlaylist) {
            AlertDialog(
                onDismissRequest = { createPlaylist = false },
                modifier = Modifier.sonoraGlassSurface(hazeState, SonoraGlassTokens.glassBlurDialog, SonoraGlassTokens.sonoraGlassFillStrong),
                shape = RoundedCornerShape(SonoraCorners.Large),
                containerColor = Color.Transparent,
                title = { Text("New playlist") },
                text = {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },                    singleLine = true,                    placeholder = { Text("Playlist name") }
                    )
                },
                confirmButton = { TextButton(onClick = ::createNewPlaylist) { Text("Create") } },
                dismissButton = { TextButton(onClick = { createPlaylist = false }) { Text("Cancel") } }
            )
        }
        playlistForTrack?.let { track ->
            AlertDialog(
                onDismissRequest = { playlistForTrack = null },
                modifier = Modifier.sonoraGlassSurface(hazeState, SonoraGlassTokens.glassBlurDialog, SonoraGlassTokens.sonoraGlassFillStrong),
                containerColor = Color.Transparent,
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
}

@Composable
private fun SonoraHome(
    tracks: List<AudioTrack>,
    onlineMode: Boolean,
    recentlyPlayed: List<AudioTrack>,
    hasPermission: Boolean,
    selected: AudioTrack?,
    favorites: Set<String>,
    onPlay: (AudioTrack) -> Unit,
    onSource: (SonoraDestination) -> Unit,
    onSwitch: () -> Unit,
    onOpenLibrary: (SonoraLibrarySection) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit
) {
    val context = LocalContext.current
    val homePreferences = remember { context.getSharedPreferences("sonora_home", Context.MODE_PRIVATE) }
    val sectionKeys = listOf("top_picks", "recently_played", "quick_play", "recently_added", "stations", "recommended", "on_repeat")
    val sectionLabels = listOf(
        "Top Picks for You", "Recently Played", "Quick play", "Recently added",
        "Your stations", "Recommended for you", "On repeat"
    )
    val defaultSections = sectionKeys.toSet()
    var visibleSections by remember {
        mutableStateOf(homePreferences.getStringSet("visible_sections", null)?.toSet() ?: defaultSections)
    }
    var editing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val recent = remember(recentlyPlayed, selected) {
        (listOfNotNull(selected) + recentlyPlayed).distinctBy { it.id }
    }
    val newest = remember(tracks) { tracks.sortedByDescending { it.added }.take(12) }
    val liked = remember(tracks, favorites) { tracks.filter { it.id.toString() in favorites } }
    val recommended = remember(tracks, favorites) { tracks.filter { it.id.toString() !in favorites }.take(8) }
    val picks = remember(tracks) { tracks.take(8) }

    if (editing) {
        Column(
            Modifier.fillMaxSize().background(SonoraCanvas)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 10.dp)
                .padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { editing = false }) { Icon(Icons.Rounded.ArrowBack, "Back to Home") }
                Text("Edit Home", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("Choose which shelves appear on your Home feed.", color = SonoraMuted, fontSize = 13.sp)
            sectionKeys.forEachIndexed { index, key ->
                val enabled = key in visibleSections
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(SonoraRaised).padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(sectionLabels[index], fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            when (key) {
                                "top_picks" -> "Personalized mixes and collection highlights"
                                "recently_played" -> "Continue listening to recent tracks"
                                "quick_play" -> "Fast access to frequently surfaced tracks"
                                "recently_added" -> "The newest music in your library"
                                "stations" -> "Open your saved radio stations"
                                "recommended" -> "More music from your local collection"
                                else -> "Your liked tracks"
                            },
                            color = SonoraMuted, fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            visibleSections = if (checked) visibleSections + key else visibleSections - key
                            homePreferences.edit().putStringSet("visible_sections", visibleSections).apply()
                        }
                    )
                }
            }
            TextButton(onClick = { editing = false }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 18.dp, end = 18.dp,
            bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance
        ),
        verticalArrangement = Arrangement.spacedBy(23.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Home", Modifier.weight(1f), fontSize = 31.sp, lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp)
                IconButton(onClick = { editing = true }) {
                    Icon(Icons.Rounded.Tune, "Edit Home", tint = SonoraMuted)
                }
                if (onlineMode) EchoSwitch(onSwitch)
            }
        }

        if (!hasPermission || tracks.isEmpty()) {
            item {
                SonoraEmptyState(
                    if (!hasPermission) "Music access needed" else "Your library is quiet",
                    if (!hasPermission) "Allow audio access to browse music stored on this device."
                    else "Add music to your device and your Home feed will fill with albums and mixes.",
                    Icons.Rounded.LibraryMusic
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onlineMode) {
                        SourceShortcut(Modifier.weight(1f), "Echo", "Browse music", Icons.Rounded.Extension) {
                            onSource(SonoraDestination.Echo)
                        }
                    }
                    SourceShortcut(Modifier.weight(1f), "Mornye", "Downloads", Icons.Rounded.CloudDownload) {
                        onSource(SonoraDestination.Downloads)
                    }
                }
            }
        } else {
            if ("top_picks" in visibleSections) {
                item {
                    HomeShelfHeading("Top Picks for You", "Made from your collection")
                    Spacer(Modifier.height(11.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(picks, key = { "top-${it.id}" }) { track ->
                            Box(
                                Modifier.width(224.dp).height(174.dp).clip(RoundedCornerShape(17.dp))
                                    .background(Color(0xFF5141A8)).clickable { onPlay(track) }
                            ) {
                                SonoraArtwork(
                                    model = track.artworkUri,
                                    contentDescription = "${track.album} artwork",
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 0.dp
                                )
                                Box(
                                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                        .background(Color(0xCC09090D)).padding(13.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("SONORA MIX", color = Color(0xFFD7CCFF), fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                        Text(track.album.ifBlank { track.title }, color = Color.White,
                                            fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis)
                                        Text("Made for your library", color = Color.White.copy(alpha = .78f), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if ("recently_played" in visibleSections && recent.isNotEmpty()) {
                item {
                    HomeShelfHeading("Recently Played", "Pick up where you left off")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recent.take(12), key = { "played-${it.id}" }) { track ->
                            SonoraArtworkCard(track, onClick = { onPlay(track) })
                        }
                    }
                }
            }

            if ("quick_play" in visibleSections) {
                item {
                    HomeShelfHeading("Quick play", "One tap to start listening")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        picks.take(6).chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                pair.forEach { track ->
                                    SonoraQuickPick(track, Modifier.weight(1f), onClick = { onPlay(track) })
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if ("recently_added" in visibleSections && newest.isNotEmpty()) {
                item {
                    HomeShelfHeading("Recently added", "New music in your library")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(newest, key = { "added-${it.id}" }) { track ->
                            SonoraArtworkCard(track, onClick = { onPlay(track) })
                        }
                    }
                }
            }

            if ("stations" in visibleSections) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(SonoraRaised).clickable { onSource(SonoraDestination.Radio) }
                            .padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Radio, null, tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(25.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Your stations", fontWeight = FontWeight.SemiBold)
                            Text("Open saved radio stations", color = SonoraMuted, fontSize = 11.sp)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = SonoraMuted)
                    }
                }
            }

            if ("recommended" in visibleSections && recommended.isNotEmpty()) {
                item {
                    HomeShelfHeading("Recommended for you", "More from your library")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recommended, key = { "recommended-${it.id}" }) { track ->
                            SonoraArtworkCard(track, onClick = { onPlay(track) })
                        }
                    }
                }
            }

            if ("on_repeat" in visibleSections && liked.isNotEmpty()) {
                item {
                    HomeShelfHeading("On repeat", "Your favourites")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(liked, key = { "liked-${it.id}" }) { track ->
                            SonoraArtworkCard(track, onClick = { onPlay(track) })
                        }
                    }
                }
            }

            item {
                TextButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Home")
                }
            }
        }
    }
}

@Composable
private fun HomeShelfHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, fontSize = 11.sp, color = SonoraMuted)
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
    onAddToPlaylist: (AudioTrack) -> Unit,
    echo: EchoBrowserModel,
    echoState: EchoState,
    localController: MediaController?,
    onlineMode: Boolean,
    onOnlineMode: (Boolean) -> Unit,
    mornyeState: org.sonora.android.mornye.MornyeProviderCatalogState,
    onSearchOnline: (String) -> Unit,
    onDownloadMornye: (org.sonora.android.mornye.MornyeMetadataSearchResult) -> Unit,
) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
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
            modifier = Modifier.fillMaxWidth().testTag("sonora-search-field"),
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
                unfocusedContainerColor = SonoraGlassTokens.sonoraGlassFill,
                focusedContainerColor = SonoraGlassTokens.sonoraGlassFillStrong,
                unfocusedBorderColor = SonoraLine,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            )
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onlineMode) {
                OutlinedButton(onClick = { onOnlineMode(false) }, modifier = Modifier.weight(1f)) { Text("Local") }
                Button(onClick = { onOnlineMode(true) }, modifier = Modifier.weight(1f)) { Text("Online") }
            } else {
                Button(onClick = { onOnlineMode(false) }, modifier = Modifier.weight(1f)) { Text("Local") }
                OutlinedButton(onClick = { onOnlineMode(true) }, modifier = Modifier.weight(1f)) { Text("Online") }
            }
        }
        Button(
            onClick = { focus.clearFocus(); onSearchOnline(query) },
            enabled = query.isNotBlank() && !mornyeState.searchingMetadata,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("sonora-search-catalogue"),
        ) {
            if (mornyeState.searchingMetadata || (onlineMode && echoState.loading)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (onlineMode) "Search Echo and Mornye" else "Search Mornye catalogue")
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("Local library", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("search-local-heading"))
                if (query.isBlank()) {
                    Text("Search songs, artists and albums stored on this device.",
                        color = SonoraMuted, fontSize = 12.sp)
                } else if (results.isEmpty()) {
                    Text("No local matches.", color = SonoraMuted, fontSize = 12.sp,
                        modifier = Modifier.testTag("search-local-empty"))
                } else {
                    Text("${results.size} local result${if (results.size == 1) "" else "s"}",
                        color = SonoraMuted, fontSize = 11.sp)
                }
            }
            items(results, key = { "local-${it.id}" }) { track ->
                SonoraTrackRow(
                    track, selected?.id == track.id, track.id.toString() in favorites,
                    onClick = { focus.clearFocus(); onPlay(track) },
                    onFavorite = { onToggleFavorite(track) },
                    onPlaylist = { onAddToPlaylist(track) }
                )
            }
            if (onlineMode) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Echo · Online", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("search-echo-heading"))
                    Text("Results from the currently selected Echo music extension.",
                        color = SonoraMuted, fontSize = 11.sp)
                    echoState.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                            modifier = Modifier.testTag("search-echo-error"))
                        TextButton(onClick = { onSearchOnline(query) }) { Text("Retry") }
                    }
                    if (echoState.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (echoState.items.isEmpty() && !echoState.loading && query.isNotBlank() && echoState.error == null) {
                        Text("No Echo results returned.", color = SonoraMuted, fontSize = 12.sp,
                            modifier = Modifier.testTag("search-echo-empty"))
                    }
                }
                items(echoState.items, key = { "echo-${it.mediaId}" }) { item ->
                    val title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { "Untitled result" }
                    val artist = item.mediaMetadata.artist?.toString().orEmpty()
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = item.mediaMetadata.isPlayable == true) {
                            echo.play(item, localController)
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(artist.ifBlank { "Echo extension result" }, color = SonoraMuted, fontSize = 12.sp)
                        }
                        if (item.mediaMetadata.isPlayable == true) {
                            IconButton(onClick = { echo.play(item, localController) }) {
                                Icon(Icons.Rounded.PlayArrow, "Play $title")
                            }
                        } else {
                            Text("Browse", color = SonoraMuted, fontSize = 11.sp)
                        }
                    }
                    HorizontalDivider(color = SonoraLine)
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Mornye · Catalogue", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("search-mornye-heading"))
                Text("Catalogue hits are metadata, not playable tracks. Use Download to open an installed provider's quality flow.",
                    color = SonoraMuted, fontSize = 11.sp)
                mornyeState.metadataError?.let { error ->
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                        modifier = Modifier.testTag("search-mornye-error"))
                    TextButton(onClick = { onSearchOnline(query) }) { Text("Retry") }
                }
                if (mornyeState.searchingMetadata) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (mornyeState.metadataResults.isEmpty() && !mornyeState.searchingMetadata &&
                    query.isNotBlank() && mornyeState.metadataError == null) {
                    Text("No Mornye catalogue results. Run a catalogue search or try another query.",
                        color = SonoraMuted, fontSize = 12.sp, modifier = Modifier.testTag("search-mornye-empty"))
                }
            }
            items(mornyeState.metadataResults, key = { "mornye-${it.providerId}-${it.id}" }) { result ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(result.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(result.artists, result.albumName).filter { it.isNotBlank() }.joinToString(" · "),
                            color = SonoraMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("Source: ${result.providerId}", color = SonoraMuted, fontSize = 10.sp)
                    }
                    TextButton(onClick = { onDownloadMornye(result) },
                        modifier = Modifier.testTag("mornye-search-download-${result.id}")) {
                        Text("Download")
                    }
                }
                HorizontalDivider(color = SonoraLine)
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
    refreshPlaylist: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    preferences: android.content.SharedPreferences
) {
    BackHandler { onSection(if (activePlaylist == null) SonoraLibrarySection.Index else SonoraLibrarySection.Playlists) }
    val playlistTracks = remember(activePlaylist, playlistRevision, tracks) {
        activePlaylist?.let { name ->
            val ids = preferences.getStringSet("playlist_$name", emptySet()).orEmpty()
            tracks.filter { it.id.toString() in ids }
        }.orEmpty()
    }
    val grouped = remember(tracks, section) {
        when (section) {
            SonoraLibrarySection.Albums -> tracks.groupBy { it.album }.toSortedMap()
            SonoraLibrarySection.Folders -> tracks.groupBy { it.folder.ifBlank { "Other folders" } }.toSortedMap()
            SonoraLibrarySection.Genres -> tracks.groupBy { it.genre.ifBlank { "Unknown genre" } }.toSortedMap()
            SonoraLibrarySection.Artists -> tracks.groupBy { it.artist }.toSortedMap()
            else -> emptyMap()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        SonoraPageHeader(
            eyebrow = if (activePlaylist != null) "Playlist" else "Your collection",
            title = activePlaylist ?: "Library",
            trailing = {
                IconButton(onClick = { onSection(SonoraLibrarySection.Index) }) { Icon(Icons.Rounded.ArrowBack, "All categories") }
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
            key(activePlaylist) { PlaylistFiles(activePlaylist, tracks, refreshPlaylist) }
            if (playlistTracks.isEmpty()) {
                SonoraEmptyState("This playlist is empty", "Add tracks from the song menu.", Icons.Rounded.QueueMusic)
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            SonoraLibrarySection.entries.drop(1).forEach { item ->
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
                LazyColumn(contentPadding = PaddingValues(bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                LazyColumn(contentPadding = PaddingValues(bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance), verticalArrangement = Arrangement.spacedBy(2.dp)) {                    items(liked, key = { it.id }) { track ->
                        SonoraTrackRow(track, selected?.id == track.id, true,                            onClick = { onPlay(track, liked) },
                            onFavorite = { onToggleFavorite(track) },
                            onPlaylist = { onAddToPlaylist(track) })
                    }
                }
            }
            SonoraLibrarySection.Index -> Unit
            SonoraLibrarySection.Folders, SonoraLibrarySection.Genres, SonoraLibrarySection.Albums, SonoraLibrarySection.Artists -> {
                LazyColumn(contentPadding = PaddingValues(bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(grouped.entries.toList(), key = { it.key }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(SonoraCorners.Standard))
                                .clickable { onPlay(entry.value.first(), entry.value) }
                                .padding(vertical = 8.dp),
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
                if (playlists.isEmpty()) SonoraEmptyState("No playlists yet", "Create a playlist to collect tracks.", Icons.Rounded.QueueMusic, actionLabel = "Create playlist", onAction = onCreatePlaylist)
                else LazyColumn(
                    contentPadding = PaddingValues(
                        bottom = if (selected != null) SonoraSpacing.GlassChromeClearanceWithPlayer
                        else SonoraSpacing.GlassChromeClearance
                    )
                ) {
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
private fun SonoraMiniPlayer(track: AudioTrack, controller: MediaController?, hazeState: HazeState, onOpen: () -> Unit) {
    var playing by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var playbackState by remember(controller) { mutableIntStateOf(controller?.playbackState ?: Player.STATE_IDLE) }
    var playbackError by remember(controller) { mutableStateOf(controller?.playerError?.errorCodeName) }
    var canNext by remember(controller) { mutableStateOf(controller?.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) == true) }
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

            override fun onPlaybackStateChanged(playbackStateValue: Int) {
                playbackState = playbackStateValue
                if (playbackStateValue == Player.STATE_READY) playbackError = null
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackError = error.errorCodeName
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                canNext = availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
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
            progress = if (track.id < 0 && rawDuration <= 0) 0f else ((controller?.currentPosition ?: 0L).toFloat() / duration)
                .coerceIn(0f, 1f)
            delay(if (controller?.isPlaying == true) 400L else 1_000L)
        }
    }

    SonoraMiniCard(track, controller, hazeState, playing, playbackState, playbackError, progress, canPrevious, canNext, onOpen)
}

@Composable
private fun SonoraNowPlaying(
    track: AudioTrack,
    controller: MediaController?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    remote: Boolean,
    customRadio: Boolean,
    onClose: () -> Unit,
    onQueue: () -> Unit
) {
    var playing by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var playbackState by remember(controller) { mutableIntStateOf(controller?.playbackState ?: Player.STATE_IDLE) }
    var playbackError by remember(controller) { mutableStateOf(controller?.playerError?.errorCodeName) }
    var position by remember(controller, track.id) { mutableLongStateOf(0L) }
    var duration by remember(controller, track.id) { mutableLongStateOf(track.durationMs.coerceAtLeast(1L)) }
    var shuffle by remember(controller) { mutableStateOf(controller?.shuffleModeEnabled == true) }
    var repeat by remember(controller) { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var dragging by remember(controller, track.id) { mutableStateOf(false) }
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

            override fun onPlaybackStateChanged(playbackStateValue: Int) {
                playbackState = playbackStateValue
                if (playbackStateValue == Player.STATE_READY) playbackError = null
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackError = error.errorCodeName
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

    val context = LocalContext.current
    var details by remember { mutableStateOf(false) }
    var volume by remember(controller) { mutableFloatStateOf(controller?.volume ?: 1f) }
    val white = Color.White
    val soft = white.copy(.72f)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(Color(0xff242434))
                .pointerInput(onClose) {
                    // Observe the Initial pointer pass so the parent can recognize a
                    // downward dismissal before the vertically scrollable player content
                    // consumes the same gesture.
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        if (down.position.y <= size.height * .68f) {
                            var downwardDrag = 0f
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val delta = change.positionChange().y
                                if (delta > 0f) {
                                    downwardDrag += delta
                                    if (downwardDrag >= 80.dp.toPx()) {
                                        change.consume()
                                        onClose()
                                        break
                                    }
                                } else if (delta < -12.dp.toPx()) {
                                    break
                                }
                            }
                        }
                    }
                }
                .semantics { contentDescription = "Now playing surface" }
        ) {
            val height = maxHeight
            val art = track.artworkUri
            val wash = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.Transparent, .43f to Color.Transparent, .62f to Color.Black.copy(.32f), 1f to Color.Black.copy(.52f))
            var missing by remember(art) { mutableStateOf(false) }
            if (art != null && !missing) {
                coil.compose.AsyncImage(art, null, Modifier.matchParentSize().blur(46.dp),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                coil.compose.AsyncImage(art, null, Modifier.fillMaxWidth().height(height * .61f)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                            .76f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    onError = { missing = true })
            } else {
                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(MaterialTheme.colorScheme.primary.copy(.6f), MaterialTheme.colorScheme.tertiary.copy(.32f)))))
                Icon(if (remote) Icons.Rounded.Sensors else Icons.Rounded.MusicNote, null,
                    Modifier.align(Alignment.TopCenter).padding(top = height * .21f).size(112.dp), tint = soft)
            }
            Box(Modifier.matchParentSize().background(wash))
            Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
                .heightIn(min = (height - 80.dp).coerceAtLeast(340.dp)).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height((height * .57f - 44.dp).coerceAtMost((height - 420.dp).coerceAtLeast(96.dp))))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(track.title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = white,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = soft, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!remote) IconButton(onToggleFavorite) {
                        Icon(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (isFavorite) "Remove favorite" else "Add favorite", tint = white)
                    }
                    IconButton({ details = true }) { Icon(Icons.Rounded.MoreHoriz, "Track details", tint = white) }
                }
                if (playbackError != null) Text("Playback error · $playbackError", color = white)
                else if (playbackState == Player.STATE_BUFFERING) Text("Buffering audio…", color = soft)
                if (remote && duration <= 1L) Text("Live radio", color = soft, modifier = Modifier.padding(vertical = 18.dp))
                else {
                    PlayerSlider(value = position.coerceIn(0, duration).toFloat(), onValueChange = {
                        dragging = true
                        position = it.toLong()
                    }, onValueChangeFinished = {
                        if (canSeek) controller?.seekTo(position)
                        dragging = false
                    }, enabled = canSeek && duration > 1, valueRange = 0f..duration.toFloat(),
                        modifier = Modifier.semantics { contentDescription = "Track position" })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(sonoraTime(position), color = soft, fontSize = 12.sp)
                        Text(if (remote) "Streaming" else "Local audio", Modifier.background(white.copy(.12f),
                            RoundedCornerShape(6.dp)).padding(horizontal = 8.dp), color = soft, fontSize = 12.sp)
                        Text("-" + sonoraTime((duration - position).coerceAtLeast(0)), color = soft, fontSize = 12.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().height((height * .135f).coerceIn(76.dp, 136.dp)),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ controller?.seekToPreviousMediaItem() }, enabled = canPrevious) {
                        Icon(Icons.Rounded.FastRewind, if (customRadio) "Previous station" else "Previous track",
                            Modifier.size(42.dp), tint = if (canPrevious) white else soft.copy(.35f))
                    }
                    IconButton({
                        controller?.let { if (it.isPlaying) it.pause() else {
                            if (it.playbackState == Player.STATE_IDLE) it.prepare()
                            it.play()
                        } }
                    }, Modifier.size(72.dp), enabled = canPlayPause) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playing) "Pause" else "Play", Modifier.size(62.dp), tint = white)
                    }
                    IconButton({ controller?.seekToNextMediaItem() }, enabled = canNext) {
                        Icon(Icons.Rounded.FastForward, if (customRadio) "Next station" else "Next track",
                            Modifier.size(42.dp), tint = if (canNext) white else soft.copy(.35f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VolumeMute, null, tint = soft)
                    PlayerSlider(volume, { volume = it; controller?.volume = it },
                        Modifier.weight(1f).semantics { contentDescription = "Player volume" },
                        enabled = controller?.isCommandAvailable(Player.COMMAND_SET_VOLUME) == true)
                    Icon(Icons.Rounded.VolumeUp, null, tint = soft)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (!remote) IconButton(
                        enabled = canShuffle,
                        onClick = { controller?.shuffleModeEnabled = !shuffle }
                    ) {
                        Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) MaterialTheme.colorScheme.primary else soft)
                    }
                    if (!remote) IconButton(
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
                            tint = if (repeat == Player.REPEAT_MODE_OFF) SonoraInk else MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton({ openOutput(context) }) { Icon(Icons.Rounded.PhoneAndroid, "Audio output", tint = white) }
                    if (!remote) key(track.id) { LocalLyricsButton(track.id, position) }
                    if (!remote) IconButton(onQueue) { Icon(Icons.Rounded.FormatListBulleted, "Open queue", tint = white) }
                }
                Text(when {
                    customRadio -> "Live radio"
                    remote -> "Echo extension"
                    else -> "Playing on " + android.os.Build.MODEL
                }, color = white, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            IconButton(onClose, Modifier.align(Alignment.TopCenter).statusBarsPadding().width(72.dp)
                .semantics { contentDescription = "Close now playing; swipe down to minimize" }) {
                Box(Modifier.size(36.dp, 5.dp).background(soft, CircleShape))
            }
        }
    }
    if (details) AlertDialog({ details = false }, title = { Text(track.title) },
        text = { Text(listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString("\n")) },
        confirmButton = { TextButton({ details = false }) { Text("Close") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean, valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Slider(value, onValueChange, modifier, enabled = enabled, valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished, thumb = {}, track = { state ->
            val fraction = ((state.value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(.22f), CircleShape)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White.copy(if (enabled) .82f else .38f), CircleShape))
            }
        })
}

internal fun openOutput(context: Context) {
    runCatching { context.startActivity(android.content.Intent(android.provider.Settings.Panel.ACTION_VOLUME)) }
        .onFailure { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
}

@Composable
private fun SonoraQueueDialog(controller: MediaController?, tracks: List<AudioTrack>, hazeState: HazeState, onDismiss: () -> Unit) {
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
        modifier = Modifier.sonoraGlassSurface(hazeState, SonoraGlassTokens.glassBlurDialog, SonoraGlassTokens.sonoraGlassFillStrong),
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SonoraCorners.Large),
        containerColor = Color.Transparent,
        title = { Text("Up next") },
        text = {
            if (queue.isEmpty()) {
                Text("Nothing queued.", color = SonoraInk)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(queue, key = { it.first }) { (index, track, current) ->
                        Row(
                            Modifier.fillMaxWidth()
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
                                Text(track.artist, color = SonoraInk, fontSize = 11.sp, maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    enabled = canEditQueue && index > (controller?.currentMediaItemIndex ?: 0),
                                    onClick = {
                                        controller?.moveMediaItem(index, index - 1)
                                        revision++
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, "Move ${track.title} up", tint = SonoraInk)
                                }
                                IconButton(
                                    enabled = canEditQueue && index < (controller?.mediaItemCount ?: 0) - 1,
                                    onClick = {
                                        controller?.moveMediaItem(index, index + 1)
                                        revision++
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, "Move ${track.title} down", tint = SonoraInk)
                                }
                            }
                            IconButton(
                                enabled = canEditQueue,
                                onClick = {
                                    controller?.removeMediaItem(index)
                                    revision++
                                }
                            ) {
                                Icon(Icons.Rounded.Close, "Remove ${track.title} from queue", tint = SonoraInk)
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
