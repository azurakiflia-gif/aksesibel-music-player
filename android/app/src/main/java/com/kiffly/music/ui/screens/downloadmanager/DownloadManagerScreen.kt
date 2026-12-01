package com.kiffly.music.ui.screens.downloadmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kiffly.music.data.model.DownloadTaskInfo
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.ErrorRed
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.theme.WarningOrange
import com.kiffly.music.ui.viewmodel.DownloadViewModel

@Composable
fun DownloadManagerScreen(
    viewModel: DownloadViewModel,
    onBack: () -> Unit
) {
    val tasks by viewModel.activeTasks.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "Pengelola Unduhan",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "${tasks.size} proses unduhan",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (tasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = TextMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Tidak ada proses unduhan aktif",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                items(tasks) { task ->
                    DownloadTaskCard(
                        task = task,
                        onCancel = { viewModel.cancelTask(task.taskId) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
fun DownloadTaskCard(
    task: DownloadTaskInfo,
    onCancel: () -> Unit
) {
    val statusColor = when (task.status) {
        "DOWNLOADING" -> PrimaryPurple
        "CONVERTING" -> CyanAccent
        "COMPLETED" -> SuccessGreen
        "FAILED" -> ErrorRed
        "CANCELLED" -> WarningOrange
        else -> TextMuted
    }

    val isCancellable = task.status == "QUEUED" || task.status == "DOWNLOADING" || task.status == "CONVERTING"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Thumbnail
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF222230)),
                    contentAlignment = Alignment.Center
                ) {
                    if (task.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = task.thumbnailUrl,
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (task.mediaType == "video") Icons.Default.Videocam else Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = PrimaryPurple,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Title & Details
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title.ifBlank { "Downloading item..." },
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val statusLabel = when (task.status) {
                            "DOWNLOADING" -> "MENGUNDUH"
                            "CONVERTING" -> "MEMPROSES"
                            "COMPLETED" -> "SELESAI"
                            "FAILED" -> "GAGAL"
                            "CANCELLED" -> "BATAL"
                            "QUEUED" -> "MENUNGGU"
                            else -> task.status
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(statusColor.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${task.mediaType.uppercase()} • ${task.quality}",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }

                if (isCancellable) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Task",
                            tint = TextMuted
                        )
                    }
                }
            }

            // Real-time Progress Bar & Stats
            if (isCancellable) {
                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = (task.percent / 100f).coerceIn(0f, 1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = PrimaryPurple,
                    trackColor = TextMuted.copy(alpha = 0.2f)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${task.percent.toInt()}% • ${task.downloadedFormatted}",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Row {
                        if (task.speedFormatted.isNotBlank()) {
                            Text(
                                text = "${task.speedFormatted} • ",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                        if (task.etaFormatted.isNotBlank()) {
                            Text(
                                text = "ETA ${task.etaFormatted}",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }
                }
            }

            // Error Message (if failed)
            if (task.status == "FAILED" && !task.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Error: ${task.errorMessage}",
                    color = ErrorRed,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
