package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ConnectedAccount
import com.example.model.ConnectedPlatform
import com.example.model.QueuedVideo
import com.example.model.UiState
import com.example.model.VideoQueueStatus
import com.example.ui.AiStatusState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseAlert

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoQueueScreen(
    isOnline: Boolean,
    accountsState: UiState<List<ConnectedAccount>>,
    videoQueueState: UiState<List<QueuedVideo>>,
    aiState: AiStatusState,
    onEnqueueVideos: (
        items: List<Triple<String, String, String>>,
        targetAccountId: String,
        targetAccountName: String,
        scheduledHour: Int,
        scheduledMinute: Int
    ) -> Unit,
    onUpdateScheduleTime: (hour: Int, minute: Int) -> Unit,
    onUploadNextNow: () -> Unit,
    onRetryVideo: (videoId: String) -> Unit,
    onDeleteVideo: (videoId: String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accounts = (accountsState as? UiState.Success)?.data.orEmpty()
        .filter { it.platform == ConnectedPlatform.FACEBOOK_PAGE.name && it.active }
    val queue = (videoQueueState as? UiState.Success)?.data.orEmpty()

    var selectedPageId by rememberSaveable { mutableStateOf("") }
    var hourText by rememberSaveable { mutableStateOf("20") }
    var minuteText by rememberSaveable { mutableStateOf("00") }
    var defaultCaption by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(accounts) {
        if (selectedPageId.isBlank() && accounts.isNotEmpty()) {
            selectedPageId = accounts.first().id
        }
    }

    val selectedPage = accounts.firstOrNull { it.id == selectedPageId } ?: accounts.firstOrNull()

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val page = selectedPage
        if (page == null) {
            onShowMessage("Connect a Facebook Page first.")
            return@rememberLauncherForActivityResult
        }

        val items = uris.mapIndexed { idx, uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "Video #${idx + 1}"
            val cleanTitle = displayName.substringBeforeLast('.').ifBlank { "Video #${idx + 1}" }
            Triple(cleanTitle, defaultCaption.trim(), uri.toString())
        }

        val hour = hourText.toIntOrNull()?.coerceIn(0, 23) ?: 20
        val minute = minuteText.toIntOrNull()?.coerceIn(0, 59) ?: 0
        onEnqueueVideos(items, page.id, page.accountName, hour, minute)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Daily Video Queue",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "1 video per day at scheduled time. No duplicates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (accounts.isEmpty()) {
                        Surface(
                            color = AmberGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Connect a Facebook Page in Auto-Pilot first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberGold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else {
                        Text("Target Page", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            accounts.forEach { page ->
                                FilterChip(
                                    selected = selectedPage?.id == page.id,
                                    onClick = { selectedPageId = page.id },
                                    label = { Text(page.accountName) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = hourText,
                            onValueChange = { if (it.length <= 2) hourText = it.filter(Char::isDigit) },
                            label = { Text("Hour (0-23)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("schedule_hour_input")
                        )
                        OutlinedTextField(
                            value = minuteText,
                            onValueChange = { if (it.length <= 2) minuteText = it.filter(Char::isDigit) },
                            label = { Text("Min (0-59)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("schedule_minute_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val h = hourText.toIntOrNull()?.coerceIn(0, 23) ?: 20
                                val m = minuteText.toIntOrNull()?.coerceIn(0, 59) ?: 0
                                hourText = h.toString()
                                minuteText = "%02d".format(m)
                                onUpdateScheduleTime(h, m)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("save_schedule_time_button")
                        ) {
                            Text("Set Time")
                        }
                    }

                    OutlinedTextField(
                        value = defaultCaption,
                        onValueChange = { defaultCaption = it },
                        label = { Text("Caption (Optional)") },
                        placeholder = { Text("Watch and comment below...") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                            enabled = accounts.isNotEmpty() && !aiState.isAutomationBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("select_videos_queue_button")
                        ) {
                            Icon(Icons.Filled.VideoFile, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Videos", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onUploadNextNow,
                            enabled = isOnline && !aiState.isAutomationBusy && queue.any { it.status == VideoQueueStatus.QUEUED.name },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("upload_next_video_now_button")
                        ) {
                            if (aiState.isAutomationBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Upload Now")
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Queue (${queue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Duplicate Lock On",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldSuccess
                )
            }
        }

        when (videoQueueState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Text(videoQueueState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                if (queue.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Queue empty. Tap Add Videos to select 1-30+ videos.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(queue, key = { it.id }) { video ->
                        QueuedVideoCard(
                            video = video,
                            onRetry = { onRetryVideo(video.id) },
                            onDelete = { onDeleteVideo(video.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuedVideoCard(
    video: QueuedVideo,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val status = VideoQueueStatus.fromRaw(video.status)
    val badgeColor = when (status) {
        VideoQueueStatus.UPLOADED -> EmeraldSuccess
        VideoQueueStatus.UPLOADING -> MaterialTheme.colorScheme.primary
        VideoQueueStatus.FAILED -> RoseAlert
        VideoQueueStatus.QUEUED -> AmberGold
    }
    val statusLabel = when (status) {
        VideoQueueStatus.QUEUED -> "Queued • Day #${video.orderIndex}"
        VideoQueueStatus.UPLOADING -> "Uploading..."
        VideoQueueStatus.UPLOADED -> "Uploaded (${video.uploadedDateKey})"
        VideoQueueStatus.FAILED -> "Failed"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${video.orderIndex} • ${video.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${video.targetAccountName} • Daily %02d:%02d".format(
                            video.scheduledHour,
                            video.scheduledMinute
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete queued video",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (status == VideoQueueStatus.FAILED) {
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry")
                    }
                } else if (status == VideoQueueStatus.UPLOADED && video.uploadedPostId.isNotBlank()) {
                    Text(
                        text = "ID: ${video.uploadedPostId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldSuccess
                    )
                }
            }

            if (video.errorNote.isNotBlank()) {
                Text(
                    text = video.errorNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseAlert
                )
            }
        }
    }
}
