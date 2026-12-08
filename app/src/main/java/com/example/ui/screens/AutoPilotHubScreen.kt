package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.ActivityActionType
import com.example.model.ActivityLog
import com.example.model.ConnectedAccount
import com.example.model.ConnectedPlatform
import com.example.model.QueuedVideo
import com.example.model.TokenDurability
import com.example.model.UiState
import com.example.model.VideoQueueStatus
import com.example.service.AutoPilotForegroundService
import com.example.service.AutoPilotRuntimeState
import com.example.ui.AiStatusState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseAlert
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AutoPilotHubScreen(
    isOnline: Boolean,
    runtimeState: AutoPilotRuntimeState,
    accountsState: UiState<List<ConnectedAccount>>,
    videoQueueState: UiState<List<QueuedVideo>>,
    activityLogsState: UiState<List<ActivityLog>>,
    aiState: AiStatusState,
    onDiscoverPages: (appId: String, appSecret: String, token: String, onDone: () -> Unit) -> Unit,
    onAddManualAccount: (ConnectedPlatform, String, String, String, () -> Unit) -> Unit,
    onToggleAccountFlags: (String, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onActivateAllChannels: (() -> Unit) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onSyncNow: () -> Unit,
    onSendWhatsAppReply: (ConnectedAccount, String, String, String, () -> Unit) -> Unit,
    onDraftPostWithAi: (String, String, (String) -> Unit) -> Unit,
    onPublishPagePost: (ConnectedAccount, String, String, Uri?, () -> Unit) -> Unit,
    onOpenAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showDiscoverDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var showQuickPostDialog by remember { mutableStateOf(false) }
    var whatsappTarget by remember { mutableStateOf<ConnectedAccount?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        AutoPilotForegroundService.start(context)
    }

    val startServiceWithPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                AutoPilotForegroundService.start(context)
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            AutoPilotForegroundService.start(context)
        }
    }

    val accounts = (accountsState as? UiState.Success)?.data.orEmpty()
    val queuedVideos = (videoQueueState as? UiState.Success)?.data.orEmpty()
    val logs = (activityLogsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!isOnline) {
            item {
                Surface(
                    color = RoseAlert.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_guard_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiOff,
                            contentDescription = "Offline",
                            tint = RoseAlert
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.titleSmall,
                                color = RoseAlert,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Internet required. Auto-Pilot paused.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 24/7 Auto-Pilot Master Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_brand_poster),
                            contentDescription = "ReplyFlow AI Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ReplyFlow 24/7",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = if (runtimeState.isRunning && isOnline) EmeraldSuccess else AmberGold,
                                    shape = CircleShape,
                                    modifier = Modifier.size(9.dp)
                                ) {}
                                Text(
                                    text = if (!isOnline) {
                                        "Offline • Waiting"
                                    } else if (runtimeState.isRunning) {
                                        "Active 24/7"
                                    } else {
                                        "Stopped"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (runtimeState.isRunning && isOnline) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = runtimeState.statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (runtimeState.isRunning) {
                                    AutoPilotForegroundService.stop(context)
                                } else {
                                    startServiceWithPermission()
                                }
                            },
                            enabled = isOnline || runtimeState.isRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (runtimeState.isRunning) RoseAlert else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("autopilot_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (runtimeState.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (runtimeState.isRunning) "Stop 24/7" else "Start 24/7")
                        }

                        OutlinedButton(
                            onClick = onSyncNow,
                            enabled = isOnline && !aiState.isAutomationBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("autopilot_sync_now_button")
                        ) {
                            if (aiState.isAutomationBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Sync, contentDescription = "Sync now")
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Sync")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatBadge(
                            label = "Pages",
                            value = accounts.count { it.active }.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            label = "Replies",
                            value = accounts.sumOf { it.totalRepliesSent }.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            label = "Queued",
                            value = queuedVideos.count { it.status == VideoQueueStatus.QUEUED.name }.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Connected Pages / Accounts Header + Quick Connect Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Connected Accounts",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onOpenAssistant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("hub_open_assistant_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Ask A-to-Z AI",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { showDiscoverDialog = true },
                        enabled = isOnline,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("discover_fb_pages_button")
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Find FB Pages", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = { showManualDialog = true },
                        enabled = isOnline,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_manual_account_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Manual", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showPermissionsDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_permissions_center_button")
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Permissions", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = { showQuickPostDialog = true },
                        enabled = isOnline && accounts.any { it.platform == ConnectedPlatform.FACEBOOK_PAGE.name },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_quick_post_button")
                    ) {
                        Icon(Icons.Filled.Campaign, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Auto-Post", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        when (accountsState) {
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
                    Text(accountsState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                if (accounts.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "No accounts connected",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Tap Find FB Pages or Add Manual to connect.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(accounts, key = { it.id }) { account ->
                        ConnectedAccountCard(
                            account = account,
                            onToggleActive = { onToggleAccountFlags(account.id, it, null, null, null, null) },
                            onToggleAutoLike = { onToggleAccountFlags(account.id, null, it, null, null, null) },
                            onToggleAutoReply = { onToggleAccountFlags(account.id, null, null, it, null, null) },
                            onToggleMessenger = { onToggleAccountFlags(account.id, null, null, null, it, null) },
                            onToggleAutoPost = { onToggleAccountFlags(account.id, null, null, null, null, it) },
                            onOpenWhatsAppDesk = { whatsappTarget = account },
                            onDelete = { onDeleteAccount(account.id) }
                        )
                    }
                }
            }
        }

        // Recent Activity Logs Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Activity Log",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (logs.isEmpty()) {
            item {
                Text(
                    text = "No activity yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(logs.take(25), key = { it.id }) { log ->
                ActivityLogCard(log = log)
            }
        }
    }

    if (showDiscoverDialog) {
        AutoDiscoverPagesDialog(
            isBusy = aiState.isAutomationBusy,
            isOnline = isOnline,
            onDismiss = { showDiscoverDialog = false },
            onSubmit = { appId, appSecret, token ->
                onDiscoverPages(appId, appSecret, token) {
                    showDiscoverDialog = false
                }
            }
        )
    }

    if (showManualDialog) {
        ManualAccountDialog(
            isBusy = aiState.isAutomationBusy,
            isOnline = isOnline,
            onDismiss = { showManualDialog = false },
            onSubmit = { platform, name, extId, token ->
                onAddManualAccount(platform, name, extId, token) {
                    showManualDialog = false
                }
            }
        )
    }

    whatsappTarget?.let { waAccount ->
        WhatsAppDeskDialog(
            account = waAccount,
            isBusy = aiState.isAutomationBusy,
            isOnline = isOnline,
            onDismiss = { whatsappTarget = null },
            onSendAiReply = { sender, phone, message ->
                onSendWhatsAppReply(waAccount, sender, phone, message) {
                    whatsappTarget = null
                }
            }
        )
    }

    if (showPermissionsDialog) {
        PermissionsCenterDialog(
            hasConnectedAccounts = accounts.isNotEmpty(),
            isOnline = isOnline,
            onDismiss = { showPermissionsDialog = false },
            onActivateAllAndStart = {
                onActivateAllChannels {
                    startServiceWithPermission()
                    showPermissionsDialog = false
                }
            }
        )
    }

    if (showQuickPostDialog) {
        val fbPages = accounts.filter { it.platform == ConnectedPlatform.FACEBOOK_PAGE.name }
        QuickPagePostDialog(
            fbPages = fbPages,
            isBusy = aiState.isAutomationBusy,
            isOnline = isOnline,
            onDismiss = { showQuickPostDialog = false },
            onDraftWithAi = onDraftPostWithAi,
            onPublishPost = { target, message, link, imageUri ->
                onPublishPagePost(target, message, link, imageUri) {
                    showQuickPostDialog = false
                }
            }
        )
    }
}

@Composable
private fun StatBadge(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ConnectedAccountCard(
    account: ConnectedAccount,
    onToggleActive: (Boolean) -> Unit,
    onToggleAutoLike: (Boolean) -> Unit,
    onToggleAutoReply: (Boolean) -> Unit,
    onToggleMessenger: (Boolean) -> Unit,
    onToggleAutoPost: (Boolean) -> Unit,
    onOpenWhatsAppDesk: () -> Unit,
    onDelete: () -> Unit
) {
    val platform = ConnectedPlatform.fromRaw(account.platform)
    val durability = TokenDurability.fromRaw(account.tokenType)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.accountName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${platform.label} • ID: ${account.externalAccountId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = account.active,
                        onCheckedChange = onToggleActive
                    )
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remove account",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (durability == TokenDurability.PERMANENT) EmeraldSuccess.copy(alpha = 0.16f) else AmberGold.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = durability.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (durability == TokenDurability.PERMANENT) EmeraldSuccess else AmberGold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "Replies: ${account.totalRepliesSent}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (platform == ConnectedPlatform.WHATSAPP) {
                Button(
                    onClick = onOpenWhatsAppDesk,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_whatsapp_desk_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("WhatsApp AI Reply")
                }
            } else if (platform == ConnectedPlatform.FACEBOOK_PAGE) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-Like", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = account.autoLikeEnabled,
                                onCheckedChange = onToggleAutoLike
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Comments", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = account.autoReplyEnabled,
                                onCheckedChange = onToggleAutoReply
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Messenger", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = account.messengerReplyEnabled,
                                onCheckedChange = onToggleMessenger
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-Post", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = account.autoPostEnabled,
                                onCheckedChange = onToggleAutoPost
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-Reply Comments", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = account.autoReplyEnabled,
                        onCheckedChange = onToggleAutoReply
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityLogCard(log: ActivityLog) {
    val action = ActivityActionType.fromRaw(log.actionType)
    val badgeColor = when (action) {
        ActivityActionType.COMMENT_LIKED_REPLIED -> EmeraldSuccess
        ActivityActionType.NEGATIVE_COMMENT_REPLIED -> AmberGold
        ActivityActionType.MESSENGER_REPLIED -> MaterialTheme.colorScheme.primary
        ActivityActionType.INSTAGRAM_REPLIED -> EmeraldSuccess
        ActivityActionType.POST_PUBLISHED -> MaterialTheme.colorScheme.primary
        ActivityActionType.VIDEO_UPLOADED -> MaterialTheme.colorScheme.primary
        ActivityActionType.WHATSAPP_REPLIED -> EmeraldSuccess
        ActivityActionType.ERROR -> RoseAlert
        else -> MaterialTheme.colorScheme.secondary
    }
    val timeText = remember(log.createdAt) {
        log.createdAt?.toDate()?.let {
            SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).format(it)
        } ?: "Just now"
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${action.label} • ${log.accountName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (log.targetAuthor.isNotBlank() || log.incomingText.isNotBlank()) {
                Text(
                    text = "${log.targetAuthor}: ${log.incomingText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (log.outgoingText.isNotBlank()) {
                Text(
                    text = "AI: ${log.outgoingText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
