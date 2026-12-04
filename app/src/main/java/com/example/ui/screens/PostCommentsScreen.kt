package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CommentIntent
import com.example.model.CommentSentiment
import com.example.model.MediaType
import com.example.model.PostComment
import com.example.model.ReplyStatus
import com.example.model.ReplyTone
import com.example.model.SocialPlatform
import com.example.model.SocialPost
import com.example.model.UiState
import com.example.ui.AiStatusState

private enum class CommentFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    REPLIED("Replied"),
    ORDERS_QA("Questions / Orders"),
    SPAM("Spam")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostCommentsScreen(
    post: SocialPost?,
    commentsState: UiState<List<PostComment>>,
    aiState: AiStatusState,
    onBack: () -> Unit,
    onUpdatePost: (
        postId: String,
        title: String,
        platform: SocialPlatform,
        mediaType: MediaType,
        caption: String,
        videoContext: String
    ) -> Unit,
    onAddComments: (
        postId: String,
        entries: List<Pair<String, String>>,
        autoGenerateImmediately: Boolean,
        attachedVisual: Bitmap?
    ) -> Unit,
    onAutoReplyAll: (SocialPost, List<PostComment>, Bitmap?) -> Unit,
    onGenerateSingleReply: (SocialPost, PostComment, ReplyTone?, Bitmap?) -> Unit,
    onSaveManualReply: (String, PostComment, String, ReplyStatus) -> Unit,
    onDeleteComment: (String, PostComment) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showAddCommentDialog by rememberSaveable { mutableStateOf(false) }
    var showEditPostDialog by rememberSaveable { mutableStateOf(false) }
    var activeFilter by rememberSaveable { mutableStateOf(CommentFilter.ALL) }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedBitmap = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            }.getOrNull()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = post?.title ?: "Post Studio",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (post != null) {
                            Text(
                                text = "${SocialPlatform.fromRaw(post.platform).label} • ${MediaType.fromRaw(post.mediaType).label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("post_detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (post != null) {
                        IconButton(
                            onClick = { showEditPostDialog = true },
                            modifier = Modifier.testTag("edit_post_context_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit post context")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (post == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Post not found.")
            }
            return@Scaffold
        }

        when (commentsState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(commentsState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                val allComments = commentsState.data
                val pendingComments = allComments.filter {
                    it.replyStatus == ReplyStatus.PENDING.name
                }
                val filteredComments = allComments.filter { comment ->
                    when (activeFilter) {
                        CommentFilter.ALL -> true
                        CommentFilter.PENDING -> comment.replyStatus == ReplyStatus.PENDING.name
                        CommentFilter.REPLIED -> comment.replyStatus == ReplyStatus.REPLIED.name ||
                            comment.replyStatus == ReplyStatus.DRAFTED.name
                        CommentFilter.ORDERS_QA -> comment.intent == CommentIntent.PRICE_ORDER.name ||
                            comment.intent == CommentIntent.QUESTION.name
                        CommentFilter.SPAM -> comment.sentiment == CommentSentiment.SPAM.name
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        PostContextCard(
                            post = post,
                            attachedBitmap = attachedBitmap,
                            onPickThumbnail = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onClearThumbnail = { attachedBitmap = null },
                            onEditContext = { showEditPostDialog = true }
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { showAddCommentDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("add_comments_button")
                            ) {
                                Icon(Icons.Filled.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Comments")
                            }

                            Button(
                                onClick = { onAutoReplyAll(post, pendingComments, attachedBitmap) },
                                enabled = pendingComments.isNotEmpty() && !aiState.batchProgress.active,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("auto_reply_all_button")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reply All (${pendingComments.size})")
                            }
                        }
                    }

                    if (aiState.batchProgress.active) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Gemini 4 Hydrogen replying (${aiState.batchProgress.completed}/${aiState.batchProgress.total}) • ${aiState.batchProgress.currentAuthor}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    val frac = if (aiState.batchProgress.total > 0) {
                                        aiState.batchProgress.completed.toFloat() / aiState.batchProgress.total.toFloat()
                                    } else 0f
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(CommentFilter.entries) { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { activeFilter = filter },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }

                    if (filteredComments.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No Comments Yet",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Add or paste comments to generate AI replies.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(onClick = { showAddCommentDialog = true }) {
                                        Text("Add or Paste Comments")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredComments, key = { it.id }) { comment ->
                            CommentReplyCard(
                                comment = comment,
                                isGenerating = comment.id in aiState.generatingCommentIds,
                                onGenerate = { tone ->
                                    onGenerateSingleReply(post, comment, tone, attachedBitmap)
                                },
                                onCopy = { textToCopy ->
                                    clipboard.setText(AnnotatedString(textToCopy))
                                    onShowMessage("Reply copied to clipboard!")
                                },
                                onSaveEditedReply = { edited ->
                                    onSaveManualReply(post.id, comment, edited, ReplyStatus.REPLIED)
                                },
                                onDelete = {
                                    onDeleteComment(post.id, comment)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddCommentDialog && post != null) {
        AddCommentsDialog(
            onDismiss = { showAddCommentDialog = false },
            onAdd = { entries, autoGenerate ->
                onAddComments(post.id, entries, autoGenerate, attachedBitmap)
                showAddCommentDialog = false
            }
        )
    }

    if (showEditPostDialog && post != null) {
        CreateOrEditPostDialog(
            titleLabel = "Edit Video / Post Context",
            initialTitle = post.title,
            initialPlatform = SocialPlatform.fromRaw(post.platform),
            initialMediaType = MediaType.fromRaw(post.mediaType),
            initialCaption = post.caption,
            initialVideoContext = post.videoContext,
            onDismiss = { showEditPostDialog = false },
            onSave = { title, platform, mediaType, caption, contextText ->
                onUpdatePost(post.id, title, platform, mediaType, caption, contextText)
                showEditPostDialog = false
            }
        )
    }
}

@Composable
private fun PostContextCard(
    post: SocialPost,
    attachedBitmap: Bitmap?,
    onPickThumbnail: () -> Unit,
    onClearThumbnail: () -> Unit,
    onEditContext: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                Text(
                    text = "Video / Post Context for AI",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = onEditContext) {
                    Text("Edit")
                }
            }
            if (post.caption.isNotBlank()) {
                Text(
                    text = post.caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (post.videoContext.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = post.videoContext,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (attachedBitmap != null) {
                    Image(
                        bitmap = attachedBitmap.asImageBitmap(),
                        contentDescription = "Attached post visual",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    TextButton(onClick = onClearThumbnail) {
                        Text("Remove Image")
                    }
                } else {
                    OutlinedButton(
                        onClick = onPickThumbnail,
                        modifier = Modifier.height(42.dp)
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Attach Frame / Photo for AI Vision", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentReplyCard(
    comment: PostComment,
    isGenerating: Boolean,
    onGenerate: (ReplyTone?) -> Unit,
    onCopy: (String) -> Unit,
    onSaveEditedReply: (String) -> Unit,
    onDelete: () -> Unit
) {
    val sentiment = CommentSentiment.fromRaw(comment.sentiment)
    val intent = CommentIntent.fromRaw(comment.intent)
    val status = ReplyStatus.fromRaw(comment.replyStatus)
    var isEditing by remember(comment.id, comment.aiReply) { mutableStateOf(false) }
    var draftText by remember(comment.id, comment.aiReply) { mutableStateOf(comment.aiReply) }

    val statusColor = when (status) {
        ReplyStatus.REPLIED -> Color(0xFF10B981)
        ReplyStatus.DRAFTED -> MaterialTheme.colorScheme.primary
        ReplyStatus.SKIPPED -> Color(0xFFF43F5E)
        ReplyStatus.PENDING -> Color(0xFFF59E0B)
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("comment_card_${comment.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comment.authorName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        MiniBadge(text = status.label, color = statusColor)
                        if (intent != CommentIntent.GENERAL) {
                            MiniBadge(text = intent.label, color = MaterialTheme.colorScheme.secondary)
                        }
                        if (comment.detectedLanguage.isNotBlank()) {
                            MiniBadge(
                                text = comment.detectedLanguage,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (sentiment == CommentSentiment.SPAM) {
                            MiniBadge(text = "SPAM", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Delete comment",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = comment.commentText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (isGenerating) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Gemini 4 Hydrogen writing smart reply...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else if (comment.aiReply.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "AI Reply",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(
                                onClick = { isEditing = !isEditing },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(if (isEditing) "Cancel" else "Edit")
                            }
                        }

                        if (isEditing) {
                            OutlinedTextField(
                                value = draftText,
                                onValueChange = { if (it.length <= 1500) draftText = it },
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onSaveEditedReply(draftText)
                                    isEditing = false
                                },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Reply")
                            }
                        } else {
                            Text(
                                text = comment.aiReply,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onGenerate(null) },
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("generate_reply_${comment.id}")
                ) {
                    Icon(
                        imageVector = if (comment.aiReply.isBlank()) Icons.Filled.AutoAwesome else Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (comment.aiReply.isBlank()) "AI Reply" else "Regenerate")
                }

                if (comment.aiReply.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onCopy(comment.aiReply) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("copy_reply_${comment.id}")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy reply", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(ReplyTone.FRIENDLY, ReplyTone.SALES, ReplyTone.WITTY, ReplyTone.PROFESSIONAL)) { tone ->
                    FilterChip(
                        selected = false,
                        enabled = !isGenerating,
                        onClick = { onGenerate(tone) },
                        label = { Text(tone.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(
    text: String,
    color: Color
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun AddCommentsDialog(
    onDismiss: () -> Unit,
    onAdd: (entries: List<Pair<String, String>>, autoGenerate: Boolean) -> Unit
) {
    var bulkMode by remember { mutableStateOf(false) }
    var authorName by remember { mutableStateOf("") }
    var singleComment by remember { mutableStateOf("") }
    var bulkText by remember { mutableStateOf("") }
    var autoReplyImmediately by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Viewer Comments", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !bulkMode,
                        onClick = { bulkMode = false },
                        label = { Text("Single") }
                    )
                    FilterChip(
                        selected = bulkMode,
                        onClick = { bulkMode = true },
                        label = { Text("Bulk Paste") }
                    )
                }

                if (!bulkMode) {
                    OutlinedTextField(
                        value = authorName,
                        onValueChange = { if (it.length <= 80) authorName = it },
                        label = { Text("Commenter Name") },
                        placeholder = { Text("e.g., Tanvir Hasan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = singleComment,
                        onValueChange = { if (it.length <= 1000) singleComment = it },
                        label = { Text("Comment Text *") },
                        placeholder = { Text("e.g., Price and delivery details?") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("single_comment_input")
                    )
                } else {
                    OutlinedTextField(
                        value = bulkText,
                        onValueChange = { bulkText = it },
                        label = { Text("Paste Multiple Comments (1 per line)") },
                        placeholder = { Text("Rahim: Dam koto bhai?\nSadia: Darun video!\nAwesome explanation!") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bulk_comments_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Auto-reply immediately with Gemini",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoReplyImmediately,
                        onCheckedChange = { autoReplyImmediately = it }
                    )
                }
            }
        },
        confirmButton = {
            val entries = remember(bulkMode, authorName, singleComment, bulkText) {
                if (!bulkMode) {
                    if (singleComment.isBlank()) emptyList()
                    else listOf(authorName.ifBlank { "Viewer" } to singleComment.trim())
                } else {
                    bulkText.lines().mapNotNull { line ->
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) null
                        else {
                            val colonIdx = trimmed.indexOf(':')
                            if (colonIdx in 1..30) {
                                trimmed.substring(0, colonIdx).trim() to trimmed.substring(colonIdx + 1).trim()
                            } else {
                                "Viewer" to trimmed
                            }
                        }
                    }
                }
            }
            Button(
                onClick = {
                    if (entries.isNotEmpty()) {
                        onAdd(entries, autoReplyImmediately)
                    }
                },
                enabled = entries.isNotEmpty(),
                modifier = Modifier.testTag("confirm_add_comments_button")
            ) {
                Text(if (autoReplyImmediately) "Add & Auto-Reply" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
