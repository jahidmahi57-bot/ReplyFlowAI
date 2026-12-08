package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.ConnectedAccount
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSuccess

@Composable
fun PermissionsCenterDialog(
    hasConnectedAccounts: Boolean,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onActivateAllAndStart: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkNotifGranted(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    fun checkBatteryUnrestricted(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    var notifGranted by remember { mutableStateOf(checkNotifGranted()) }
    var batteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = checkNotifGranted()
                batteryUnrestricted = checkBatteryUnrestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
    }

    var metaAppId by remember { mutableStateOf("") }
    var allowFbComments by remember { mutableStateOf(true) }
    var allowMessengerDm by remember { mutableStateOf(true) }
    var allowAutoPost by remember { mutableStateOf(true) }
    var allowInstagram by remember { mutableStateOf(true) }
    var allowWhatsApp by remember { mutableStateOf(false) }

    val selectedScopes = remember(
        allowFbComments,
        allowMessengerDm,
        allowAutoPost,
        allowInstagram,
        allowWhatsApp
    ) {
        buildList {
            if (allowFbComments) {
                add("pages_show_list")
                add("pages_read_engagement")
                add("pages_manage_engagement")
            }
            if (allowMessengerDm) {
                add("pages_messaging")
            }
            if (allowAutoPost) {
                add("pages_manage_posts")
                add("publish_video")
            }
            if (allowInstagram) {
                add("instagram_basic")
                add("instagram_manage_comments")
            }
            if (allowWhatsApp) {
                add("whatsapp_business_messaging")
                add("whatsapp_business_management")
            }
        }.distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Permissions & Access", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Device Permissions",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                PermissionStatusRow(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Background Notifications",
                    granted = notifGranted,
                    actionLabel = if (notifGranted) "Granted" else "Allow",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    testTag = "perm_notifications_button"
                )

                PermissionStatusRow(
                    icon = Icons.Filled.BatteryChargingFull,
                    title = "24/7 Unrestricted Battery",
                    granted = batteryUnrestricted,
                    actionLabel = if (batteryUnrestricted) "Ready" else "Settings",
                    onAction = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(intent) }
                    },
                    testTag = "perm_battery_button"
                )

                PermissionStatusRow(
                    icon = Icons.Filled.Image,
                    title = "Photo & Video Picker",
                    granted = true,
                    actionLabel = "Ready",
                    onAction = {},
                    testTag = "perm_media_status"
                )

                Text(
                    text = "Meta & Channel Scopes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )

                ScopeCheckItem("FB Page Comments & Likes", allowFbComments) { allowFbComments = it }
                ScopeCheckItem("Messenger Inbox Auto-Reply", allowMessengerDm) { allowMessengerDm = it }
                ScopeCheckItem("FB Auto-Post & Daily Video", allowAutoPost) { allowAutoPost = it }
                ScopeCheckItem("Instagram Comments", allowInstagram) { allowInstagram = it }
                ScopeCheckItem("WhatsApp Business API", allowWhatsApp) { allowWhatsApp = it }

                OutlinedTextField(
                    value = metaAppId,
                    onValueChange = { metaAppId = it },
                    label = { Text("Meta App ID (Optional for OAuth)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("perm_meta_app_id_input")
                )

                OutlinedButton(
                    onClick = {
                        val scopeParam = selectedScopes.joinToString(",")
                        val cleanId = metaAppId.trim()
                        val targetUri = if (cleanId.isNotEmpty()) {
                            Uri.parse("https://www.facebook.com/v27.0/dialog/oauth").buildUpon()
                                .appendQueryParameter("client_id", cleanId)
                                .appendQueryParameter(
                                    "redirect_uri",
                                    "https://developers.facebook.com/tools/explorer/callback"
                                )
                                .appendQueryParameter("scope", scopeParam)
                                .appendQueryParameter("response_type", "token")
                                .build()
                        } else {
                            Uri.parse("https://developers.facebook.com/tools/explorer/")
                        }
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                        }
                    },
                    enabled = isOnline && selectedScopes.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("perm_open_meta_oauth_button")
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Authorize Meta Permissions")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onActivateAllAndStart,
                enabled = isOnline && hasConnectedAccounts,
                modifier = Modifier.testTag("perm_activate_all_button")
            ) {
                Text("Start All Channels")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun PermissionStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) EmeraldSuccess else AmberGold,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (granted) "Granted" else "Action needed",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) EmeraldSuccess else AmberGold
                )
            }
            if (granted) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Granted",
                    tint = EmeraldSuccess,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag(testTag)
                )
            } else {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.testTag(testTag)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ScopeCheckItem(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickPagePostDialog(
    fbPages: List<ConnectedAccount>,
    isBusy: Boolean,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onDraftWithAi: (pageName: String, topic: String, onDraftReady: (String) -> Unit) -> Unit,
    onPublishPost: (account: ConnectedAccount, message: String, linkUrl: String, imageUri: Uri?) -> Unit
) {
    var selectedAccount by remember(fbPages) { mutableStateOf(fbPages.firstOrNull()) }
    var aiTopic by remember { mutableStateOf("") }
    var postMessage by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) selectedImageUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Facebook Page Auto-Post", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (fbPages.isEmpty()) {
                    Text(
                        text = "Connect a Facebook Page first to publish posts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text("Target Page", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fbPages.forEach { page ->
                            FilterChip(
                                selected = selectedAccount?.id == page.id,
                                onClick = { selectedAccount = page },
                                label = { Text(page.accountName) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = aiTopic,
                        onValueChange = { aiTopic = it },
                        label = { Text("Topic for AI Draft (Optional)") },
                        placeholder = { Text("New collection launch / promo") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_ai_topic_input")
                    )

                    OutlinedButton(
                        onClick = {
                            val pageName = selectedAccount?.accountName ?: "Facebook Page"
                            onDraftWithAi(pageName, aiTopic) { draft ->
                                postMessage = draft
                            }
                        },
                        enabled = isOnline && !isBusy && aiTopic.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("post_ai_draft_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Write Post with AI")
                    }

                    OutlinedTextField(
                        value = postMessage,
                        onValueChange = { postMessage = it },
                        label = { Text("Post Caption / Message *") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_message_input")
                    )

                    if (selectedImageUri == null) {
                        OutlinedTextField(
                            value = linkUrl,
                            onValueChange = { linkUrl = it },
                            label = { Text("Link URL (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("post_attach_photo_button")
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (selectedImageUri != null) "Change Photo" else "Attach Photo")
                        }
                        if (selectedImageUri != null) {
                            IconButton(
                                onClick = { selectedImageUri = null },
                                modifier = Modifier.testTag("post_clear_photo_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove photo")
                            }
                        }
                    }

                    if (selectedImageUri != null) {
                        Text(
                            text = "Photo attached and ready to publish.",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSuccess
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = selectedAccount ?: return@Button
                    onPublishPost(target, postMessage, linkUrl, selectedImageUri)
                },
                enabled = isOnline && !isBusy && selectedAccount != null && (postMessage.isNotBlank() || selectedImageUri != null),
                modifier = Modifier.testTag("post_publish_now_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Publish Now")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
