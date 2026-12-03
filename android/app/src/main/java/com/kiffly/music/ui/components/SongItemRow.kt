package com.kiffly.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kiffly.music.data.model.Song
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkSurfaceCard
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.ErrorRed
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.PrimaryPurpleLight
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackClearSemantics
import com.kiffly.music.ui.util.talkBackDescription
import com.kiffly.music.ui.util.talkBackRole
import com.kiffly.music.ui.util.talkBackSemantics

@Composable
fun SongItemRow(
    song: Song,
    isCurrentPlaying: Boolean = false,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit = {},
    onAddToPlaylistClick: () -> Unit = {},
    onPlayNextClick: () -> Unit = {},
    onShareClick: (() -> Unit)? = null,
    onRemoveFromPlaylistClick: (() -> Unit)? = null,
    onChannelClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val canOpenChannel = onChannelClick != null && !song.id.startsWith("local_")

    val talkBackDesc = if (screenReaderEnabled) {
        buildString {
            append(song.title)
            if (!canOpenChannel) append(", ${song.artist}")
            if (song.duration.isNotBlank() && song.duration != "00:00") append(", ${song.duration}")
            if (isCurrentPlaying) append(", sedang diputar")
        }
    } else ""

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isCurrentPlaying) PrimaryPurple.copy(alpha = 0.12f) else Color.Transparent)
            .then(
                if (!screenReaderEnabled) {
                    // Saat TalkBack mati, seluruh baris lagu selalu bisa disentuh langsung agar responsif
                    Modifier.clickable { onClick() }
                } else if (!canOpenChannel) {
                    Modifier
                        .clickable(role = Role.Button) { onClick() }
                        .talkBackSemantics(enabled = true, mergeDescendants = true) {
                            contentDescription = talkBackDesc
                        }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thumbnail
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurfaceElevated)
                .then(
                    if (screenReaderEnabled && canOpenChannel) {
                        Modifier
                            .clickable { onClick() }
                            .talkBackClearSemantics(enabled = true)
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (song.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(54.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = PrimaryPurple,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Title & Channel (Channel below title opens channel songs when tapped)
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = song.title,
                color = if (isCurrentPlaying) PrimaryPurple else TextPrimary,
                fontSize = 15.sp,
                fontWeight = if (isCurrentPlaying) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (screenReaderEnabled && canOpenChannel) {
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onClick() }
                        .talkBackSemantics(enabled = true) {
                            role = Role.Button
                            contentDescription = talkBackDesc
                        }
                } else {
                    Modifier
                }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canOpenChannel) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = talkBackRole(screenReaderEnabled)) { onChannelClick?.invoke() }
                            .talkBackSemantics(enabled = screenReaderEnabled, mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "Channel ${song.artist}"
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = song.artist,
                            color = CyanAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Text(
                        text = song.artist,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (song.duration.isNotBlank()) {
                    Text(
                        text = " • ${song.duration}",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                if (song.fileSizeFormatted.isNotBlank()) {
                    Text(
                        text = " • ${song.fileSizeFormatted}",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Offline status indicator (if already local/downloaded)
        if (song.isDownloaded) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = talkBackDescription(screenReaderEnabled, "Tersimpan offline"),
                tint = SuccessGreen,
                modifier = Modifier
                    .size(20.dp)
                    .padding(end = 4.dp)
            )
        }

        // More Options Menu
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = talkBackDescription(screenReaderEnabled, "Opsi"),
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(DarkSurfaceElevated)
            ) {
                // 1. Putar Sekarang
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = PrimaryPurple,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = { Text("Putar Sekarang", color = TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onClick()
                    }
                )

                if (canOpenChannel) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Buka Channel", color = TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onChannelClick?.invoke()
                        }
                    )
                }

                // 2. Tambahkan ke Antrian
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = PrimaryPurpleLight,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = { Text("Tambahkan ke Antrian", color = TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onPlayNextClick()
                    }
                )

                // 3. Tambahkan ke Playlist
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.PlaylistAdd,
                            contentDescription = null,
                            tint = PrimaryPurpleLight,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = { Text("Tambahkan ke Playlist", color = TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylistClick()
                    }
                )

                // 4. Bagikan Lagu
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = { Text("Bagikan", color = TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        if (onShareClick != null) {
                            onShareClick()
                        } else {
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, song.title)
                                val shareUrl = if (song.id.startsWith("local_")) {
                                    "Mendengarkan \"${song.title}\" oleh ${song.artist} di Aksesibel Music Player"
                                } else {
                                    "Dengarkan \"${song.title}\" oleh ${song.artist} di Aksesibel Music Player:\nhttps://youtu.be/${song.id}"
                                }
                                putExtra(android.content.Intent.EXTRA_TEXT, shareUrl)
                            }
                            context.startActivity(android.content.Intent.createChooser(shareIntent, "Bagikan Lagu"))
                        }
                    }
                )

                // 5. Hapus dari Playlist (hanya muncul di dalam detail playlist)
                if (onRemoveFromPlaylistClick != null) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = ErrorRed,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Hapus dari Playlist", color = ErrorRed) },
                        onClick = {
                            menuExpanded = false
                            onRemoveFromPlaylistClick()
                        }
                    )
                }
            }
        }
    }
}
