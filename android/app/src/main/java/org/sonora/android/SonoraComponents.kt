package org.sonora.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp

/** Shared artwork surface keeps cropping, clipping and missing-art backgrounds consistent. */
@Composable
internal fun SonoraArtwork(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 0.dp,
    placeholderColor: Color = SonoraColors.Raised,
    contentScale: ContentScale = ContentScale.Crop
) {
    Box(
        modifier.clip(RoundedCornerShape(cornerRadius)).background(placeholderColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.MusicNote, null, modifier = Modifier.size(30.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = .6f)
        )
        AsyncImage(
            model = model, contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(), contentScale = contentScale
        )
    }
}

/** Shared section heading used by Home and Library shelves. */
@Composable
internal fun SonoraShelfTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.Ink)
        Text(subtitle, color = SonoraColors.Muted, fontSize = 12.sp)
    }
}

/** Consistent empty and permission states across the Android destinations. */
@Composable
internal fun SonoraEmptyState(
    title: String,
    message: String,
    icon: ImageVector,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = SonoraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(58.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.height(5.dp))
        Text(message, color = SonoraColors.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onAction) { Text(actionLabel, color = MaterialTheme.colorScheme.primary) }
        }
    }
}


@Composable
internal fun SonoraQuickPick(track: AudioTrack, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(SonoraCorners.Standard)).background(SonoraColors.Panel)
            .clickable(role = Role.Button, onClickLabel = "Play ${track.title}", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SonoraArtwork(
            model = track.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            placeholderColor = SonoraColors.Panel
        )
        Text(track.title, modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SonoraArtworkCard(track: AudioTrack, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).clickable(role = Role.Button, onClickLabel = "Play ${track.title}", onClick = onClick)) {
        SonoraArtwork(
            model = track.artworkUri,
            contentDescription = "Album artwork for ${track.album}",
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            cornerRadius = SonoraCorners.Small
        )
        Spacer(Modifier.height(8.dp))
        Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, color = SonoraColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SonoraTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onPlaylist: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(SonoraCorners.Standard))
            .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = .08f) else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = "Play ${track.title}", onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SonoraArtwork(
            model = track.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            cornerRadius = SonoraCorners.Small
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(track.title, color = if (isCurrent) MaterialTheme.colorScheme.primary else SonoraColors.Ink,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = SonoraColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onFavorite) {
            Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (isFavorite) "Remove ${track.title} from favourites" else "Add ${track.title} to favourites", tint = if (isFavorite) MaterialTheme.colorScheme.primary else SonoraColors.Muted, modifier = Modifier.size(19.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreHoriz, "More actions for ${track.title}", tint = SonoraColors.Muted) }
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
internal fun SonoraPageHeader(
    eyebrow: String,
    title: String,
    uppercaseEyebrow: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().padding(top = SonoraSpacing.Section, bottom = SonoraSpacing.Large)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("sonora", color = MaterialTheme.colorScheme.primary, fontSize = 31.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.1).sp)
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Spacer(Modifier.height(SonoraSpacing.Section))
        Text(
            if (uppercaseEyebrow) eyebrow.uppercase() else eyebrow,
            color = MaterialTheme.colorScheme.primary, fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = if (uppercaseEyebrow) 1.5.sp else .2.sp
        )
        Spacer(Modifier.height(SonoraSpacing.Small))
        Text(title, color = SonoraColors.Ink, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.1).sp)
    }
}

