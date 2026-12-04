package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.CreatorProfile
import com.example.model.ReplyLanguage
import com.example.model.ReplyRule
import com.example.model.ReplyTone
import com.example.model.UiState

@Composable
fun RulesAndVoiceScreen(
    userEmail: String?,
    profileState: UiState<CreatorProfile?>,
    rulesState: UiState<List<ReplyRule>>,
    onSaveProfile: (
        creatorName: String,
        niche: String,
        defaultLanguage: ReplyLanguage,
        defaultTone: ReplyTone,
        brandInstructions: String,
        autoReplyEnabled: Boolean,
        spamFilterEnabled: Boolean,
        signature: String
    ) -> Unit,
    onCreateRule: (
        name: String,
        triggerKeywords: String,
        replyGuidance: String,
        tone: ReplyTone
    ) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val existingProfile = (profileState as? UiState.Success)?.data
    var creatorName by remember { mutableStateOf(existingProfile?.creatorName ?: "My Creator Studio") }
    var niche by remember { mutableStateOf(existingProfile?.niche ?: "") }
    var language by remember {
        mutableStateOf(ReplyLanguage.fromRaw(existingProfile?.defaultLanguage ?: ReplyLanguage.AUTO_DETECT.name))
    }
    var tone by remember {
        mutableStateOf(ReplyTone.fromRaw(existingProfile?.defaultTone ?: ReplyTone.FRIENDLY.name))
    }
    var brandInstructions by remember {
        mutableStateOf(
            existingProfile?.brandInstructions
                ?: "Reply warmly and accurately in Bengali, Banglish, or English depending on the comment."
        )
    }
    var autoReplyEnabled by remember { mutableStateOf(existingProfile?.autoReplyEnabled ?: true) }
    var spamFilterEnabled by remember { mutableStateOf(existingProfile?.spamFilterEnabled ?: true) }
    var signature by remember { mutableStateOf(existingProfile?.signature ?: "") }
    var showAddRuleDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(existingProfile) {
        if (existingProfile != null) {
            creatorName = existingProfile.creatorName
            niche = existingProfile.niche
            language = ReplyLanguage.fromRaw(existingProfile.defaultLanguage)
            tone = ReplyTone.fromRaw(existingProfile.defaultTone)
            brandInstructions = existingProfile.brandInstructions
            autoReplyEnabled = existingProfile.autoReplyEnabled
            spamFilterEnabled = existingProfile.spamFilterEnabled
            signature = existingProfile.signature
        }
    }

    val rules = (rulesState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Brand Voice & AI Persona",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Configure how AI replies across your Pages.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = creatorName,
                        onValueChange = { if (it.length <= 80) creatorName = it },
                        label = { Text("Creator / Page Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = niche,
                        onValueChange = { if (it.length <= 120) niche = it },
                        label = { Text("Content Niche (e.g., Tech, Fashion, Vlogs)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Reply Language", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReplyLanguage.entries) { item ->
                            FilterChip(
                                selected = language == item,
                                onClick = { language = item },
                                label = { Text(item.label) }
                            )
                        }
                    }

                    Text("Default Tone", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReplyTone.entries) { item ->
                            FilterChip(
                                selected = tone == item,
                                onClick = { tone = item },
                                label = { Text(item.label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = brandInstructions,
                        onValueChange = { if (it.length <= 600) brandInstructions = it },
                        label = { Text("Custom AI Instructions") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = signature,
                        onValueChange = { if (it.length <= 100) signature = it },
                        label = { Text("Optional Signature (e.g., - Team Studio)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable Batch Auto-Reply", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = autoReplyEnabled, onCheckedChange = { autoReplyEnabled = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Flag Spam & Scam Comments", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = spamFilterEnabled, onCheckedChange = { spamFilterEnabled = it })
                    }

                    Button(
                        onClick = {
                            onSaveProfile(
                                creatorName,
                                niche,
                                language,
                                tone,
                                brandInstructions,
                                autoReplyEnabled,
                                spamFilterEnabled,
                                signature
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_profile_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Brand Voice")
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
                    text = "Smart Auto-Reply Rules (${rules.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = { showAddRuleDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("add_rule_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Rule")
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Rule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Add keyword rules for automatic replies.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Keywords: ${rule.triggerKeywords}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Switch(
                                checked = rule.active,
                                onCheckedChange = { onToggleRule(rule.id, it) }
                            )
                            IconButton(
                                onClick = { onDeleteRule(rule.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete rule")
                            }
                        }
                        Text(
                            text = rule.replyGuidance,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Google Account", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = userEmail ?: "Signed in",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }

    if (showAddRuleDialog) {
        AddRuleDialog(
            onDismiss = { showAddRuleDialog = false },
            onSave = { name, keywords, guidance, ruleTone ->
                onCreateRule(name, keywords, guidance, ruleTone)
                showAddRuleDialog = false
            }
        )
    }
}

@Composable
private fun AddRuleDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, keywords: String, guidance: String, tone: ReplyTone) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var guidance by remember { mutableStateOf("") }
    var tone by remember { mutableStateOf(ReplyTone.SALES) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Auto-Reply Rule") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Rule Name *") },
                    placeholder = { Text("e.g., Price & Order Inquiry") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { if (it.length <= 300) keywords = it },
                    label = { Text("Trigger Keywords (comma-separated) *") },
                    placeholder = { Text("price, dam, koto, order, link") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = guidance,
                    onValueChange = { if (it.length <= 600) guidance = it },
                    label = { Text("AI Reply Guidance *") },
                    placeholder = { Text("Give exact price from video context & invite to inbox.") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Rule Tone", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReplyTone.entries) { item ->
                        FilterChip(
                            selected = tone == item,
                            onClick = { tone = item },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, keywords, guidance, tone) },
                enabled = name.isNotBlank() && keywords.isNotBlank() && guidance.isNotBlank(),
                modifier = Modifier.testTag("save_rule_button")
            ) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
