package org.sonora.android

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.viewmodel.compose.viewModel
import org.sonora.android.mornye.MornyeDownloadCommands
import org.sonora.android.mornye.MornyeDownloadStateRepository
import org.sonora.android.mornye.MornyeDownloadViewModel
import org.sonora.android.mornye.MornyeDownloadStatus
import org.sonora.android.mornye.MornyeProviderCatalogViewModel

@Composable
internal fun SonoraMornyeDownloadsScreen(
    onBack: () -> Unit,
    hasMiniPlayer: Boolean,
    fromHome: Boolean = false,
    initialResult: org.sonora.android.mornye.MornyeMetadataSearchResult? = null,
    catalogStateForTest: org.sonora.android.mornye.MornyeProviderCatalogState? = null,
    downloadsForTest: List<org.sonora.android.mornye.MornyeDownloadState>? = null,
    onEnqueueForTest: ((MornyeDownloadCommands.Request) -> Unit)? = null,
    onCancelForTest: ((String) -> Unit)? = null,
    onClearFinishedForTest: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val catalogViewModel: MornyeProviderCatalogViewModel = viewModel()
    val downloadViewModel: MornyeDownloadViewModel = viewModel()
    val liveCatalog by catalogViewModel.state.collectAsStateWithLifecycle()
    val liveDownloads by downloadViewModel.downloads.collectAsStateWithLifecycle()
    val catalog = catalogStateForTest ?: liveCatalog
    val downloads = downloadsForTest ?: liveDownloads
    val useLiveServices = catalogStateForTest == null && downloadsForTest == null &&
        onEnqueueForTest == null && onCancelForTest == null && onClearFinishedForTest == null
    var selectedProviderId by remember { mutableStateOf("") }
    var selectedQualityId by remember { mutableStateOf("") }
    var trackId by remember { mutableStateOf("") }
    var trackTitle by remember { mutableStateOf("") }
    var trackArtist by remember { mutableStateOf("") }
    var trackAlbum by remember { mutableStateOf("") }
    var trackDurationMs by remember { mutableStateOf(0L) }
    var trackSourceProvider by remember { mutableStateOf("") }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var metadataQuery by remember { mutableStateOf("") }

    val packagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) catalogViewModel.installPackage(context, uri) },
    )

    LaunchedEffect(Unit) {
        if (useLiveServices) {
            MornyeDownloadStateRepository.initialize(context)
            catalogViewModel.refresh(context)
            MornyeDownloadCommands.resume(context)
        }
    }

    val selectedProvider = catalog.providers.firstOrNull { it.id == selectedProviderId }
    val selectedQuality = selectedProvider?.qualityOptions?.firstOrNull { it.id == selectedQualityId }

    LaunchedEffect(initialResult, catalog.providers) {
        initialResult?.let { result ->
            trackId = result.id
            trackTitle = result.name
            trackArtist = result.artists
            trackAlbum = result.albumName
            trackDurationMs = result.durationMs
            trackSourceProvider = result.providerId
            catalog.providers.firstOrNull { it.id == result.providerId }?.let { provider ->
                selectedProviderId = provider.id
                selectedQualityId = provider.qualityOptions.firstOrNull()?.id.orEmpty()
            }
        }
    }

    LaunchedEffect(catalog.providers) {
        if (catalog.providers.none { it.id == selectedProviderId }) {
            selectedProviderId = catalog.providers.firstOrNull()?.id.orEmpty()
        }
        val currentProvider = catalog.providers.firstOrNull { it.id == selectedProviderId }
        if (currentProvider?.qualityOptions?.none { it.id == selectedQualityId } != false) {
            selectedQualityId = currentProvider?.qualityOptions?.firstOrNull()?.id.orEmpty()
        }
    }

    Column(Modifier.fillMaxSize().testTag("destination-downloads").padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = if (fromHome) "Back to home" else "Back to settings")
            }
            Column(Modifier.weight(1f)) {
                Text("EXTENSIONS & SOURCES", color = SonoraColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                Text("Mornye downloads", color = SonoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = {
                if (useLiveServices) catalogViewModel.refresh(context)
            }, enabled = !catalog.loading && useLiveServices) {
                if (catalog.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, contentDescription = "Refresh providers")
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                color = androidx.compose.ui.graphics.Color.Transparent,
                shape = RoundedCornerShape(SonoraCorners.Standard),
            ) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text("Extension packages", color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold)
                            Text("Choose a trusted Mornye download package (.mornye-ext or .mext).", color = SonoraColors.Muted, fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { packagePicker.launch(arrayOf("*/*")) },
                        enabled = !catalog.installing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (catalog.installing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(17.dp))
                        Text(if (catalog.installing) "Installing extension…" else "Import extension package", modifier = Modifier.padding(start = 8.dp))
                    }
                    catalog.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                    catalog.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            }

            if (catalog.verificationRequests.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("ACCOUNT VERIFICATION", color = SonoraColors.Muted, fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                    catalog.verificationRequests.forEach { request ->
                        Surface(
                            modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(SonoraCorners.Standard),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(request.displayName, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold)
                                    Text("Sign in to complete provider verification",
                                        color = SonoraColors.Muted, fontSize = 11.sp)
                                }
                                Button(onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(request.authUrl)))
                                    }.onFailure {
                                        Toast.makeText(context, "Could not open the verification page", Toast.LENGTH_LONG).show()
                                    }
                                }, modifier = Modifier.testTag("mornye-verify-${request.extensionId}")) {
                                    Text("Verify")
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("AVAILABLE DOWNLOAD PROVIDERS", color = SonoraColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                when {
                    catalog.loading && catalog.providers.isEmpty() -> CircularProgressIndicator()
                    catalog.providers.isEmpty() -> MornyeEmptyCard(
                        "No active download providers",
                        "Import a Mornye package that advertises the download_provider capability. Only enabled providers with advertised quality options appear here.",
                    )
                    else -> catalog.providers.forEach { provider ->
                        Surface(
                            modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(SonoraCorners.Standard),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(provider.name, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold)
                                Text(provider.id, color = SonoraColors.Muted, fontSize = 10.sp)
                                if (provider.qualityOptions.isEmpty()) {
                                    Text("No quality options advertised", color = SonoraColors.Muted, fontSize = 11.sp)
                                } else {
                                    provider.qualityOptions.forEach { quality ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(quality.label, color = SonoraColors.Ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                            Text(
                                                quality.kind.ifBlank { "source-defined" }.uppercase(),
                                                color = MaterialTheme.colorScheme.primary,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        if (quality.description.isNotBlank()) {
                                            Text(quality.description, color = SonoraColors.Muted, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("LYRICS FROM INSTALLED EXTENSIONS", color = SonoraColors.Muted, fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                Surface(
                    modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    shape = RoundedCornerShape(SonoraCorners.Standard),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = trackArtist,
                            onValueChange = { trackArtist = it },
                            modifier = Modifier.fillMaxWidth().testTag("mornye-lyrics-artist"),
                            singleLine = true,
                            label = { Text("Artist") },
                            placeholder = { Text("Enter artist for lyrics lookup") },
                        )
                        if (catalog.lyricsExtensions.isEmpty()) {
                            Text(
                                "No enabled Mornye lyrics extensions are installed. Apple Music and Jellyfin are among the official extensions that provide lyrics.",
                                color = SonoraColors.Muted, fontSize = 11.sp,
                            )
                        } else {
                            catalog.lyricsExtensions.forEach { extension ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(extension.displayName, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold)
                                        Text(extension.id, color = SonoraColors.Muted, fontSize = 9.sp)
                                    }
                                    TextButton(
                                        onClick = {
                                            catalogViewModel.fetchLyricsFromExtension(
                                                context,
                                                extension.id,
                                                trackTitle,
                                                trackArtist,
                                            )
                                        },
                                        enabled = trackTitle.isNotBlank() && !catalog.fetchingLyrics && useLiveServices,
                                        modifier = Modifier.testTag("mornye-lyrics-${extension.id}"),
                                    ) {
                                        Text("Find lyrics")
                                    }
                                }
                            }
                        }
                        if (catalog.fetchingLyrics) CircularProgressIndicator()
                        catalog.lyricsError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                        }
                        catalog.lyricsResult?.let { result ->
                            Text(
                                listOf(result.source, result.syncType).filter { it.isNotBlank() }.joinToString(" · ")
                                    .ifBlank { result.extensionId },
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (result.instrumental) {
                                Text("Instrumental", color = SonoraColors.Muted, fontSize = 12.sp)
                            } else {
                                Text(
                                    result.lyrics.ifBlank { "No lyrics returned by this extension." },
                                    color = SonoraColors.Ink,
                                    fontSize = 12.sp,
                                    maxLines = 18,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("FIND ONLINE MUSIC", color = SonoraColors.Muted, fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                Surface(
                    modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    shape = RoundedCornerShape(SonoraCorners.Standard),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = metadataQuery,
                            onValueChange = { metadataQuery = it },
                            modifier = Modifier.fillMaxWidth().testTag("mornye-metadata-query"),
                            singleLine = true,
                            placeholder = { Text("Search across installed Mornye sources") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        )
                        Button(
                            onClick = { catalogViewModel.searchMetadata(context, metadataQuery) },
                            enabled = metadataQuery.isNotBlank() && !catalog.searchingMetadata && useLiveServices,
                            modifier = Modifier.fillMaxWidth().testTag("mornye-metadata-search"),
                        ) {
                            if (catalog.searchingMetadata) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Search, null, modifier = Modifier.size(17.dp))
                            }
                            Text("Search online sources", modifier = Modifier.padding(start = 8.dp))
                        }
                        catalog.metadataError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                        }
                        if (catalog.searchingMetadata) {
                            CircularProgressIndicator()
                        } else if (catalog.metadataResults.isNotEmpty()) {
                            catalog.metadataResults.forEach { result ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (result.coverUrl.isNotBlank()) {
                                        SonoraArtwork(
                                            model = Uri.parse(result.coverUrl),
                                            contentDescription = result.name,
                                            modifier = Modifier.size(48.dp),
                                            cornerRadius = 9.dp,
                                        )
                                    } else {
                                        Surface(
                                            modifier = Modifier.size(48.dp),
                                            color = SonoraGlassTokens.sonoraGlassFill,
                                            shape = RoundedCornerShape(9.dp),
                                        ) { Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.CloudDownload, null, tint = SonoraColors.Muted)
                                        } }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(result.name, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(result.artists, result.albumName).filter { it.isNotBlank() }.joinToString(" · ")
                                                .ifBlank { "Online extension result" },
                                            color = SonoraColors.Muted, fontSize = 10.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                        Text("Source: ${result.providerId.ifBlank { "Mornye" }}",
                                            color = SonoraColors.Muted, fontSize = 9.sp)
                                    }
                                    TextButton(onClick = {
                                        trackId = result.id
                                        trackTitle = result.name
                                        catalog.providers.firstOrNull { it.id == result.providerId }?.let { provider ->
                                            selectedProviderId = provider.id
                                            selectedQualityId = provider.qualityOptions.firstOrNull()?.id.orEmpty()
                                        }
                                    }) {
                                        Text("Use ID")
                                    }
                                }
                            }
                            Text(
                                "Use ID fills the download form below. Select a provider that accepts this source's track ID before starting the download.",
                                color = SonoraColors.Muted, fontSize = 10.sp,
                            )
                        } else if (metadataQuery.isNotBlank() && !catalog.loading) {
                            Text("No online results yet. Search will query enabled metadata-provider extensions.",
                                color = SonoraColors.Muted, fontSize = 11.sp)
                        } else {
                            Text("Search enabled Mornye metadata-provider extensions. Results can be passed into the download queue below.",
                                color = SonoraColors.Muted, fontSize = 11.sp)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("QUEUE A DOWNLOAD", color = SonoraColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp, modifier = Modifier.testTag("mornye-queue-download-heading"))
                Surface(
                    modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    shape = RoundedCornerShape(SonoraCorners.Standard),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Source track ID", color = SonoraColors.Ink, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                        OutlinedTextField(
                            value = trackId,
                            onValueChange = { trackId = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Paste the track ID from the source extension") },
                        )
                        OutlinedTextField(
                            value = trackTitle,
                            onValueChange = { trackTitle = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Track title (optional)") },
                            label = { Text("Display title") },
                        )
                        OutlinedTextField(
                            value = trackArtist,
                            onValueChange = { trackArtist = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Artist (optional)") },
                            label = { Text("Artist") },
                        )
                        OutlinedTextField(
                            value = trackAlbum,
                            onValueChange = { trackAlbum = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Album (optional)") },
                            label = { Text("Album") },
                        )
                        if (trackSourceProvider.isNotBlank() || trackDurationMs > 0L) {
                            val durationSeconds = trackDurationMs / 1000L
                            Text(
                                buildString {
                                    if (trackSourceProvider.isNotBlank()) append("Catalogue source: $trackSourceProvider")
                                    if (trackDurationMs > 0L) {
                                        if (isNotEmpty()) append(" · ")
                                        append("Duration: ${durationSeconds / 60}:${(durationSeconds % 60).toString().padStart(2, '0')}")
                                    }
                                },
                                color = SonoraColors.Muted,
                                fontSize = 11.sp,
                            )
                        }
                        Box {
                            OutlinedButton(onClick = { providerMenuExpanded = true }, enabled = catalog.providers.isNotEmpty(), modifier = Modifier.fillMaxWidth().testTag("mornye-provider-selector")) {
                                Text(selectedProvider?.name ?: "Select provider", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded = providerMenuExpanded, onDismissRequest = { providerMenuExpanded = false }) {
                                catalog.providers.forEach { provider ->
                                    DropdownMenuItem(
                                        text = { Text(provider.name) },
                                        modifier = Modifier.testTag("mornye-provider-${provider.id}"),
                                        onClick = {
                                            selectedProviderId = provider.id
                                            selectedQualityId = provider.qualityOptions.firstOrNull()?.id.orEmpty()
                                            providerMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { qualityMenuExpanded = true }, enabled = selectedProvider?.qualityOptions?.isNotEmpty() == true, modifier = Modifier.fillMaxWidth().testTag("mornye-quality-selector")) {
                                Text(
                                    selectedQuality?.let { "${it.label} · ${it.kind.ifBlank { "source-defined" }}" } ?: "Select advertised quality",
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DropdownMenu(expanded = qualityMenuExpanded, onDismissRequest = { qualityMenuExpanded = false }) {
                                selectedProvider?.qualityOptions?.forEach { quality ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(quality.label)
                                                Text(quality.kind.ifBlank { "Source-defined type" }, color = SonoraColors.Muted, fontSize = 10.sp)
                                            }
                                        },
                                        modifier = Modifier.testTag("mornye-quality-${quality.id}"),
                                        onClick = { selectedQualityId = quality.id; qualityMenuExpanded = false },
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val provider = selectedProvider ?: return@Button
                                val quality = selectedQuality ?: return@Button
                                val request = MornyeDownloadCommands.Request(
                                    trackId = trackId.trim(),
                                    qualityId = quality.id,
                                    priorityOrder = listOf(provider.id) + catalog.providers.filterNot { it.id == provider.id }.map { it.id },
                                    providerId = provider.id,
                                    title = trackTitle.trim(),
                                    artist = trackArtist.trim(),
                                    album = trackAlbum.trim(),
                                )
                                if (onEnqueueForTest != null) onEnqueueForTest.invoke(request)
                                else downloadViewModel.enqueue(context, request)
                                trackId = ""
                                trackTitle = ""
                                trackArtist = ""
                                trackAlbum = ""
                                trackDurationMs = 0L
                                trackSourceProvider = ""
                            },
                            enabled = trackId.isNotBlank() && selectedProvider != null && selectedQuality != null,
                            modifier = Modifier.fillMaxWidth().testTag("mornye-start-download"),
                        ) {
                            Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(18.dp))
                            Text("Start download", modifier = Modifier.padding(start = 8.dp))
                        }
                        Text(
                            "The selected source and its advertised quality are preferred. If unavailable, Sonora tries the next eligible provider/quality. Remote search is not connected to this form yet, so enter the source extension's track ID.",
                            color = SonoraColors.Muted,
                            fontSize = 10.sp,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DOWNLOAD QUEUE", color = SonoraColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f).testTag("mornye-download-queue-heading"))
                    if (downloads.isNotEmpty()) {
                        TextButton(onClick = {
                            if (onClearFinishedForTest != null) onClearFinishedForTest.invoke()
                            else downloadViewModel.clearFinished()
                        }) { Text("Clear finished") }
                    }
                }
                if (downloads.isEmpty()) {
                    MornyeEmptyCard("Nothing downloading", "Queued tracks and their progress will appear here.")
                } else {
                    downloads.forEach { item ->
                        Surface(
                            modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(SonoraCorners.Standard),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title.ifBlank { item.trackId }, color = SonoraColors.Ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.message, color = SonoraColors.Muted, fontSize = 10.sp)
                                    }
                                    if (item.status in ACTIVE_DOWNLOAD_STATES) {
                                        IconButton(onClick = {
                                            if (onCancelForTest != null) onCancelForTest.invoke(item.id)
                                            else downloadViewModel.cancel(context, item.id)
                                        }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel ${item.title}")
                                        }
                                    } else if (item.status == MornyeDownloadStatus.COMPLETED) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Completed", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (item.status in ACTIVE_DOWNLOAD_STATES) {
                                    LinearProgressIndicator(
                                        progress = { item.progress.coerceIn(0, 100) / 100f },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                val sourceSummary = listOfNotNull(item.providerName, item.qualityLabel).joinToString(" · ")
                                if (sourceSummary.isNotBlank()) {
                                    Text(
                                        sourceSummary + if (item.usedFallback) " · fallback source used" else "",
                                        color = SonoraColors.Muted,
                                        fontSize = 10.sp,
                                    )
                                }
                                Text(item.status.name.replace('_', ' '), color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            Spacer(
                Modifier.height(
                    if (hasMiniPlayer) SonoraSpacing.GlassChromeClearanceWithPlayer
                    else SonoraSpacing.GlassChromeClearance,
                ),
            )
        }
    }
}

private val ACTIVE_DOWNLOAD_STATES = setOf(
    MornyeDownloadStatus.QUEUED,
    MornyeDownloadStatus.PREPARING,
    MornyeDownloadStatus.DOWNLOADING,
    MornyeDownloadStatus.SAVING,
    MornyeDownloadStatus.CANCEL_REQUESTED,
)

@Composable
private fun MornyeEmptyCard(title: String, message: String) {
    Surface(
        modifier = Modifier.sonoraInsetPanel(SonoraCorners.Standard),
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(SonoraCorners.Standard),
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold)
            Text(message, color = SonoraColors.Muted, fontSize = 11.sp)
        }
    }
}
