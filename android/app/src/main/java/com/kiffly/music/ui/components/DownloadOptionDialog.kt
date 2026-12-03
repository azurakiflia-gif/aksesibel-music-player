package com.kiffly.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.remote.dto.VideoDataDto
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackRole
import com.kiffly.music.ui.util.talkBackSemantics

@Composable
fun DownloadOptionDialog(
    song: Song,
    videoInfo: VideoDataDto?,
    isLoadingInfo: Boolean,
    onDismiss: () -> Unit,
    onConfirmDownload: (mediaType: String, format: String, quality: String) -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    var selectedMediaType by remember { mutableStateOf("audio") }
    var selectedAudioFormat by remember { mutableStateOf("mp3") }
    var selectedMp3Quality by remember { mutableStateOf("192 kbps") }
    var selectedM4aQuality by remember { mutableStateOf("128 kbps") }
    var selectedVideoQuality by remember { mutableStateOf("720p") }

    val audioFormats = listOf(
        "mp3" to "MP3 (Umum)",
        "m4a" to "M4A (AAC Cepat)"
    )

    val mp3QualityOptions = listOf(
        "320 kbps" to "320 kbps • Kualitas Studio (Terbaik)",
        "192 kbps" to "192 kbps • Kualitas Tinggi (Jernih)",
        "128 kbps" to "128 kbps • Standar (Hemat Ruang)"
    )

    val m4aQualityOptions = listOf(
        "128 kbps" to "128 kbps • Kualitas Tinggi (AAC Asli)",
        "48 kbps" to "48 kbps • Hemat Kuota (Ringan)"
    )

    val videoQualityOptions = listOf(
        "1080p" to "Full HD 1080p (MP4 • Tajam)",
        "720p" to "HD 720p (MP4 • Kualitas Jernih)",
        "480p" to "SD 480p (MP4 • Standar)",
        "360p" to "360p (MP4 • Hemat Kuota)"
    )

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Unduh Lagu & Video",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Song Summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.artist,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Format Type Selector (Audio vs Video)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DarkBackground)
                        .padding(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selectedMediaType == "audio") PrimaryPurple else Color.Transparent)
                            .clickable(role = talkBackRole(screenReaderEnabled)) { selectedMediaType = "audio" }
                            .talkBackSemantics(screenReaderEnabled) {
                                role = Role.Button
                                contentDescription = "Audio"
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = null,
                                tint = if (selectedMediaType == "audio") Color.White else TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Audio (Lagu)",
                                color = if (selectedMediaType == "audio") Color.White else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selectedMediaType == "video") PrimaryPurple else Color.Transparent)
                            .clickable(role = talkBackRole(screenReaderEnabled)) { selectedMediaType = "video" }
                            .talkBackSemantics(screenReaderEnabled) {
                                role = Role.Button
                                contentDescription = "Video MP4"
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = if (selectedMediaType == "video") Color.White else TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Video (MP4)",
                                color = if (selectedMediaType == "video") Color.White else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Format File Selector (MP3 vs M4A when Audio is selected)
                if (selectedMediaType == "audio") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Pilih Format File Audio:",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            audioFormats.forEach { (fmtKey, fmtLabel) ->
                                val isFmtSelected = selectedAudioFormat == fmtKey
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isFmtSelected) PrimaryPurple.copy(alpha = 0.22f) else DarkBackground)
                                        .border(
                                            width = 1.dp,
                                            color = if (isFmtSelected) CyanAccent else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable(role = talkBackRole(screenReaderEnabled)) { selectedAudioFormat = fmtKey }
                                        .talkBackSemantics(screenReaderEnabled) {
                                            role = Role.Button
                                            contentDescription = fmtLabel
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AudioFile,
                                        contentDescription = null,
                                        tint = if (isFmtSelected) CyanAccent else TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = fmtLabel,
                                        color = if (isFmtSelected) TextPrimary else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isFmtSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = when {
                            selectedMediaType == "video" -> "Pilih Kualitas Resolusi Video (MP4):"
                            selectedAudioFormat == "mp3" -> "Pilih Kualitas Bitrate MP3:"
                            else -> "Pilih Kualitas Audio M4A:"
                        },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val options = when {
                        selectedMediaType == "video" -> videoQualityOptions
                        selectedAudioFormat == "mp3" -> mp3QualityOptions
                        else -> m4aQualityOptions
                    }
                    val currentSelected = when {
                        selectedMediaType == "video" -> selectedVideoQuality
                        selectedAudioFormat == "mp3" -> selectedMp3Quality
                        else -> selectedM4aQuality
                    }

                    options.forEach { (key, label) ->
                        val isSelected = currentSelected == key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) PrimaryPurple.copy(alpha = 0.2f) else DarkBackground)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) PrimaryPurple else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable(role = talkBackRole(screenReaderEnabled)) {
                                    when {
                                        selectedMediaType == "video" -> selectedVideoQuality = key
                                        selectedAudioFormat == "mp3" -> selectedMp3Quality = key
                                        else -> selectedM4aQuality = key
                                    }
                                }
                                .talkBackSemantics(screenReaderEnabled) {
                                    role = Role.Button
                                    contentDescription = label
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (selectedMediaType == "audio") Icons.Default.Headphones else Icons.Default.Videocam,
                                contentDescription = null,
                                tint = if (isSelected) PrimaryPurple else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = label,
                                color = if (isSelected) TextPrimary else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Batal", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val format = if (selectedMediaType == "video") "mp4" else selectedAudioFormat
                            val quality = when {
                                selectedMediaType == "video" -> selectedVideoQuality
                                selectedAudioFormat == "mp3" -> selectedMp3Quality
                                else -> selectedM4aQuality
                            }
                            onConfirmDownload(selectedMediaType, format, quality)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (selectedMediaType == "video") "Unduh MP4"
                            else "Unduh ${selectedAudioFormat.uppercase()}"
                        )
                    }
                }
            }
        }
    }
}
