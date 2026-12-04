package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ConnectedAccount
import com.example.model.ConnectedPlatform

@Composable
fun AutoDiscoverPagesDialog(
    isBusy: Boolean,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (appId: String, appSecret: String, token: String) -> Unit
) {
    var appId by remember { mutableStateOf("") }
    var appSecret by remember { mutableStateOf("") }
    var shortToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Auto-Connect Facebook Pages",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Enter Meta App ID, App Secret, and Token to fetch all Pages with Permanent tokens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it },
                    label = { Text("Meta App ID (Optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("meta_app_id_input")
                )

                OutlinedTextField(
                    value = appSecret,
                    onValueChange = { appSecret = it },
                    label = { Text("Meta App Secret (Optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("meta_app_secret_input")
                )

                OutlinedTextField(
                    value = shortToken,
                    onValueChange = { shortToken = it },
                    label = { Text("Meta Access Token *") },
                    placeholder = { Text("EAAG...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("meta_user_token_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(appId, appSecret, shortToken) },
                enabled = isOnline && !isBusy && shortToken.isNotBlank(),
                modifier = Modifier.testTag("meta_discover_submit_button")
            ) {
                Text(if (isBusy) "Connecting..." else "Connect Pages")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualAccountDialog(
    isBusy: Boolean,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (platform: ConnectedPlatform, name: String, extId: String, token: String) -> Unit
) {
    var platform by remember { mutableStateOf(ConnectedPlatform.FACEBOOK_PAGE) }
    var accountName by remember { mutableStateOf("") }
    var externalId by remember { mutableStateOf("") }
    var accessToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Social Account") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Platform", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConnectedPlatform.entries.forEach { item ->
                        FilterChip(
                            selected = platform == item,
                            onClick = { platform = item },
                            label = { Text(item.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = accountName,
                    onValueChange = { accountName = it },
                    label = { Text("Page / Account Name *") },
                    placeholder = { Text("e.g., Official Brand Page") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_account_name_input")
                )

                val idLabel = when (platform) {
                    ConnectedPlatform.WHATSAPP -> "WhatsApp Phone Number ID *"
                    ConnectedPlatform.INSTAGRAM -> "Instagram Business ID *"
                    ConnectedPlatform.TIKTOK -> "TikTok Open ID *"
                    ConnectedPlatform.FACEBOOK_PAGE -> "Facebook Page ID *"
                }
                OutlinedTextField(
                    value = externalId,
                    onValueChange = { externalId = it },
                    label = { Text(idLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_account_id_input")
                )

                OutlinedTextField(
                    value = accessToken,
                    onValueChange = { accessToken = it },
                    label = { Text("Access Token *") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_account_token_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(platform, accountName, externalId, accessToken) },
                enabled = isOnline && !isBusy && accountName.isNotBlank() && externalId.isNotBlank() && accessToken.isNotBlank(),
                modifier = Modifier.testTag("manual_account_submit_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun WhatsAppDeskDialog(
    account: ConnectedAccount,
    isBusy: Boolean,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onSendAiReply: (senderName: String, phone: String, message: String) -> Unit
) {
    var senderName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var incomingMessage by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("WhatsApp AI Reply", fontWeight = FontWeight.Bold)
                Text(
                    text = account.accountName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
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
                    text = "Enter recipient number and message for an instant AI reply.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = senderName,
                    onValueChange = { senderName = it },
                    label = { Text("Sender Name (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("WhatsApp Number *") },
                    placeholder = { Text("15551234567") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whatsapp_phone_input")
                )
                OutlinedTextField(
                    value = incomingMessage,
                    onValueChange = { incomingMessage = it },
                    label = { Text("Incoming Message *") },
                    placeholder = { Text("Hi, what is the price?") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whatsapp_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSendAiReply(senderName, phoneNumber, incomingMessage) },
                enabled = isOnline && !isBusy && phoneNumber.isNotBlank() && incomingMessage.isNotBlank(),
                modifier = Modifier.testTag("whatsapp_send_ai_button")
            ) {
                Text(if (isBusy) "Sending..." else "Send AI Reply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
