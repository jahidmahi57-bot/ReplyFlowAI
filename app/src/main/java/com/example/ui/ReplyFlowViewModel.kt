package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CreatorRepository
import com.example.data.GeminiAiRepository
import com.example.data.MetaGraphClient
import com.example.data.NetworkMonitor
import com.example.model.ActivityActionType
import com.example.model.ActivityLog
import com.example.model.AssistantMessage
import com.example.model.AssistantToolCategory
import com.example.model.CommentIntent
import com.example.model.CommentSentiment
import com.example.model.ConnectedAccount
import com.example.model.ConnectedPlatform
import com.example.model.CreatorProfile
import com.example.model.MediaType
import com.example.model.MessageRole
import com.example.model.PostComment
import com.example.model.QueuedVideo
import com.example.model.ReplyLanguage
import com.example.model.ReplyRule
import com.example.model.ReplyStatus
import com.example.model.ReplyTone
import com.example.model.SocialPlatform
import com.example.model.SocialPost
import com.example.model.TokenDurability
import com.example.model.UiState
import com.example.model.VideoQueueStatus
import com.example.service.AutoPilotEngine
import com.example.service.AutoPilotForegroundService
import com.example.service.AutoPilotRuntimeState
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BatchProgress(
    val active: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val currentAuthor: String = ""
)

data class AiStatusState(
    val streamingText: String = "",
    val isAssistantBusy: Boolean = false,
    val isAutomationBusy: Boolean = false,
    val generatingCommentIds: Set<String> = emptySet(),
    val batchProgress: BatchProgress = BatchProgress(),
    val errorMessage: String? = null,
    val statusBanner: String? = null
)

class ReplyFlowViewModel(
    private val appContext: Context,
    private val repository: CreatorRepository,
    private val aiRepository: GeminiAiRepository,
    private val metaClient: MetaGraphClient,
    private val autoPilotEngine: AutoPilotEngine,
    private val currentUserId: String
) : ViewModel() {

    companion object {
        private const val TAG = "ReplyFlowVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }

    private val _selectedPostId = MutableStateFlow<String?>(null)
    val selectedPostId: StateFlow<String?> = _selectedPostId.asStateFlow()

    private val _aiState = MutableStateFlow(AiStatusState())
    val aiState: StateFlow<AiStatusState> = _aiState.asStateFlow()

    val isOnlineState: StateFlow<Boolean> =
        NetworkMonitor.observeOnline(appContext)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = NetworkMonitor.isOnline(appContext)
            )

    val autoPilotRuntimeState: StateFlow<AutoPilotRuntimeState> =
        AutoPilotForegroundService.runtimeState

    val profileState: StateFlow<UiState<CreatorProfile?>> =
        repository.observeProfile(currentUserId)
            .map<CreatorProfile?, UiState<CreatorProfile?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing profile", root)
                emit(UiState.Error(root.message ?: "Failed to load profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val connectedAccountsState: StateFlow<UiState<List<ConnectedAccount>>> =
        repository.observeConnectedAccounts(currentUserId)
            .map<List<ConnectedAccount>, UiState<List<ConnectedAccount>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing connected accounts", root)
                emit(UiState.Error(root.message ?: "Failed to load connected accounts"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val videoQueueState: StateFlow<UiState<List<QueuedVideo>>> =
        repository.observeVideoQueue(currentUserId)
            .map<List<QueuedVideo>, UiState<List<QueuedVideo>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing video queue", root)
                emit(UiState.Error(root.message ?: "Failed to load video queue"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val activityLogsState: StateFlow<UiState<List<ActivityLog>>> =
        repository.observeActivityLogs(currentUserId)
            .map<List<ActivityLog>, UiState<List<ActivityLog>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing activity logs", root)
                emit(UiState.Error(root.message ?: "Failed to load activity logs"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val postsState: StateFlow<UiState<List<SocialPost>>> =
        repository.observePosts(currentUserId)
            .map<List<SocialPost>, UiState<List<SocialPost>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing posts", root)
                emit(UiState.Error(root.message ?: "Failed to load posts"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    @OptIn(ExperimentalCoroutinesApi::class)
    val commentsState: StateFlow<UiState<List<PostComment>>> =
        _selectedPostId
            .flatMapLatest { postId ->
                if (postId.isNullOrBlank()) {
                    flowOf<UiState<List<PostComment>>>(UiState.Success(emptyList()))
                } else {
                    repository.observeComments(currentUserId, postId)
                        .map<List<PostComment>, UiState<List<PostComment>>> { UiState.Success(it) }
                        .catch { error ->
                            val firestoreError = unwrapFirestoreException(error)
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Error observing comments for $postId", root)
                            emit(UiState.Error(root.message ?: "Failed to load comments"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val rulesState: StateFlow<UiState<List<ReplyRule>>> =
        repository.observeRules(currentUserId)
            .map<List<ReplyRule>, UiState<List<ReplyRule>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing rules", root)
                emit(UiState.Error(root.message ?: "Failed to load rules"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val assistantMessagesState: StateFlow<UiState<List<AssistantMessage>>> =
        repository.observeAssistantMessages(currentUserId)
            .map<List<AssistantMessage>, UiState<List<AssistantMessage>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreException(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing assistant messages", root)
                emit(UiState.Error(root.message ?: "Failed to load chat"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    fun selectPost(postId: String?) {
        _selectedPostId.value = postId
    }

    fun clearFeedback() {
        _aiState.update { it.copy(errorMessage = null, statusBanner = null) }
    }

    private fun requireOnlineOrReport(): Boolean {
        if (!NetworkMonitor.isOnline(appContext)) {
            _aiState.update {
                it.copy(
                    errorMessage = "No internet. Enable Wi-Fi or Mobile Data."
                )
            }
            return false
        }
        return true
    }

    // ---- Connected Accounts & Permanent Meta Tokens ----

    fun discoverAndSaveFacebookPages(
        appId: String,
        appSecret: String,
        shortLivedToken: String,
        onComplete: () -> Unit = {}
    ) {
        if (!requireOnlineOrReport()) return
        if (shortLivedToken.isBlank()) {
            _aiState.update { it.copy(errorMessage = "Enter Meta Access Token.") }
            return
        }

        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val discovered = metaClient.exchangeAndDiscoverPages(
                    appId = appId,
                    appSecret = appSecret,
                    shortLivedToken = shortLivedToken
                )
                if (discovered.isEmpty()) {
                    _aiState.update {
                        it.copy(errorMessage = "No Facebook Pages found. Check token permissions.")
                    }
                    return@launch
                }

                var saved = 0
                for (item in discovered) {
                    repository.upsertConnectedAccount(
                        userId = currentUserId,
                        platform = item.platform,
                        accountName = item.name,
                        externalAccountId = item.externalId,
                        accessToken = item.accessToken,
                        tokenType = item.durability
                    ).onSuccess { saved++ }
                }

                val permanentText = if (appId.isNotBlank() && appSecret.isNotBlank()) {
                    "Permanent"
                } else {
                    "Long-Lived"
                }
                repository.logActivity(
                    userId = currentUserId,
                    accountName = "${discovered.size} Account(s)",
                    platform = "META",
                    actionType = ActivityActionType.AUTOPILOT_CYCLE,
                    targetAuthor = "Account Setup",
                    incomingText = "Auto-discovered Meta Pages",
                    outgoingText = "Connected $saved account(s) ($permanentText)."
                )
                _aiState.update {
                    it.copy(statusBanner = "Connected $saved account(s) ($permanentText).")
                }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Page discovery failed", e)
                _aiState.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Failed to connect pages.")
                }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    fun addManualConnectedAccount(
        platform: ConnectedPlatform,
        accountName: String,
        externalAccountId: String,
        accessToken: String,
        onComplete: () -> Unit = {}
    ) {
        if (!requireOnlineOrReport()) return
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            val result = repository.upsertConnectedAccount(
                userId = currentUserId,
                platform = platform,
                accountName = accountName,
                externalAccountId = externalAccountId,
                accessToken = accessToken,
                tokenType = TokenDurability.MANUAL
            )
            result.onSuccess {
                _aiState.update { it.copy(statusBanner = "$accountName added.") }
                onComplete()
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Account add failed.") }
            }
            _aiState.update { it.copy(isAutomationBusy = false) }
        }
    }

    fun toggleAccountFlags(
        accountId: String,
        active: Boolean? = null,
        autoLikeEnabled: Boolean? = null,
        autoReplyEnabled: Boolean? = null,
        messengerReplyEnabled: Boolean? = null,
        autoPostEnabled: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.toggleAccountFlags(
                userId = currentUserId,
                accountId = accountId,
                active = active,
                autoLikeEnabled = autoLikeEnabled,
                autoReplyEnabled = autoReplyEnabled,
                messengerReplyEnabled = messengerReplyEnabled,
                autoPostEnabled = autoPostEnabled
            ).onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Update failed.") }
            }
        }
    }

    fun enableAllConnectedAccounts(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val accounts = (connectedAccountsState.value as? UiState.Success)?.data.orEmpty()
            var updated = 0
            for (acc in accounts) {
                if (!acc.active) {
                    repository.toggleAccountFlags(
                        userId = currentUserId,
                        accountId = acc.id,
                        active = true
                    ).onSuccess { updated++ }
                }
            }
            if (updated > 0) {
                _aiState.update { it.copy(statusBanner = "Activated $updated account(s) for 24/7 automation.") }
            }
            onDone()
        }
    }

    fun deleteConnectedAccount(accountId: String) {
        viewModelScope.launch {
            repository.deleteConnectedAccount(currentUserId, accountId)
                .onSuccess {
                    _aiState.update { it.copy(statusBanner = "Connected account removed.") }
                }
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Delete failed.") }
                }
        }
    }

    // ---- 24/7 Auto-Pilot & WhatsApp Cloud Auto-Reply ----

    fun runAutoPilotSyncNow() {
        if (!requireOnlineOrReport()) return
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val summary = autoPilotEngine.runFullCycle(currentUserId, forceUploadNextVideo = false)
                _aiState.update { it.copy(statusBanner = summary.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Manual sync cycle failed", e)
                _aiState.update { it.copy(errorMessage = formatAiError(e)) }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    fun sendWhatsAppAiReply(
        account: ConnectedAccount,
        senderName: String,
        recipientPhone: String,
        incomingMessage: String,
        onComplete: () -> Unit = {}
    ) {
        if (!requireOnlineOrReport()) return
        if (recipientPhone.isBlank() || incomingMessage.isBlank()) {
            _aiState.update { it.copy(errorMessage = "Enter phone number and message.") }
            return
        }
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val aiReply = aiRepository.generateWhatsAppReply(
                    accountName = account.accountName,
                    senderName = senderName.ifBlank { "Customer" },
                    incomingMessage = incomingMessage,
                    profile = profile
                )
                metaClient.sendWhatsAppTextMessage(
                    phoneNumberId = account.externalAccountId,
                    accessToken = account.accessToken,
                    recipientPhoneE164 = recipientPhone,
                    text = aiReply
                )
                repository.logActivity(
                    userId = currentUserId,
                    accountName = account.accountName,
                    platform = account.platform,
                    actionType = ActivityActionType.WHATSAPP_REPLIED,
                    targetAuthor = senderName.ifBlank { recipientPhone },
                    incomingText = incomingMessage,
                    outgoingText = aiReply
                )
                repository.recordAccountSyncStats(currentUserId, account.id, 1L)
                _aiState.update { it.copy(statusBanner = "WhatsApp AI reply sent to $recipientPhone!") }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "WhatsApp reply failed", e)
                _aiState.update { it.copy(errorMessage = e.localizedMessage ?: "WhatsApp send failed.") }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    fun draftPagePostWithAi(
        accountName: String,
        topic: String,
        onDraftReady: (String) -> Unit
    ) {
        if (!requireOnlineOrReport()) return
        if (topic.isBlank()) {
            _aiState.update { it.copy(errorMessage = "Enter a topic for AI post writing.") }
            return
        }
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val draft = aiRepository.generatePagePostText(
                    pageName = accountName,
                    topic = topic,
                    profile = profile
                )
                if (draft.isNotBlank()) {
                    onDraftReady(draft)
                } else {
                    _aiState.update { it.copy(errorMessage = "AI returned an empty post draft.") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI post draft failed", e)
                _aiState.update { it.copy(errorMessage = formatAiError(e)) }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    fun publishPagePostNow(
        account: ConnectedAccount,
        postMessage: String,
        linkUrl: String,
        imageUri: Uri?,
        onComplete: () -> Unit = {}
    ) {
        if (!requireOnlineOrReport()) return
        if (postMessage.isBlank() && imageUri == null) {
            _aiState.update { it.copy(errorMessage = "Enter post text or attach a photo.") }
            return
        }
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val publishedId = if (imageUri != null) {
                    metaClient.publishPagePhotoPost(
                        context = appContext,
                        pageId = account.externalAccountId,
                        pageAccessToken = account.accessToken,
                        imageUri = imageUri,
                        caption = postMessage
                    )
                } else {
                    metaClient.publishPageTextPost(
                        pageId = account.externalAccountId,
                        pageAccessToken = account.accessToken,
                        message = postMessage,
                        linkUrl = linkUrl
                    )
                }
                repository.logActivity(
                    userId = currentUserId,
                    accountName = account.accountName,
                    platform = account.platform,
                    actionType = ActivityActionType.POST_PUBLISHED,
                    targetAuthor = if (imageUri != null) "Photo Post" else "Page Post",
                    incomingText = postMessage.take(160).ifBlank { "Photo post" },
                    outgoingText = "Published to ${account.accountName} (Post ID: $publishedId)",
                    externalRefId = publishedId
                )
                repository.recordAccountSyncStats(currentUserId, account.id, 0L)
                _aiState.update { it.copy(statusBanner = "Published post to ${account.accountName}!") }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Page post publish failed", e)
                _aiState.update { it.copy(errorMessage = e.localizedMessage ?: "Failed to publish post.") }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    // ---- 30-Day Duplicate-Free Video Queue Actions ----

    fun enqueueVideos(
        items: List<Triple<String, String, String>>,
        targetAccountId: String,
        targetAccountName: String,
        scheduledHour: Int,
        scheduledMinute: Int
    ) {
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            repository.addQueuedVideos(
                userId = currentUserId,
                items = items,
                targetAccountId = targetAccountId,
                targetAccountName = targetAccountName,
                scheduledHour = scheduledHour,
                scheduledMinute = scheduledMinute
            ).onSuccess { added ->
                val msg = if (added > 0) {
                    "$added video(s) queued."
                } else {
                    "Videos already queued."
                }
                _aiState.update { it.copy(statusBanner = msg) }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to queue videos.") }
            }
            _aiState.update { it.copy(isAutomationBusy = false) }
        }
    }

    fun updateDailyScheduleTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            repository.updateVideoScheduleTime(currentUserId, hour, minute)
                .onSuccess {
                    _aiState.update {
                        it.copy(statusBanner = "Daily upload time updated to %02d:%02d.".format(hour, minute))
                    }
                }
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to update time.") }
                }
        }
    }

    fun uploadNextVideoNow() {
        if (!requireOnlineOrReport()) return
        viewModelScope.launch {
            _aiState.update { it.copy(isAutomationBusy = true, errorMessage = null) }
            try {
                val summary = autoPilotEngine.runFullCycle(currentUserId, forceUploadNextVideo = true)
                _aiState.update { it.copy(statusBanner = summary.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Immediate video upload failed", e)
                _aiState.update { it.copy(errorMessage = e.localizedMessage ?: "Video upload failed.") }
            } finally {
                _aiState.update { it.copy(isAutomationBusy = false) }
            }
        }
    }

    fun retryFailedVideo(videoId: String) {
        viewModelScope.launch {
            repository.updateVideoStatus(
                userId = currentUserId,
                videoId = videoId,
                status = VideoQueueStatus.QUEUED,
                errorNote = ""
            ).onSuccess {
                _aiState.update { it.copy(statusBanner = "Video re-queued for next upload.") }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not retry video.") }
            }
        }
    }

    fun deleteQueuedVideo(videoId: String) {
        viewModelScope.launch {
            repository.deleteQueuedVideo(currentUserId, videoId)
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to remove video.") }
                }
        }
    }

    // ---- Posts & Comments Actions ----

    fun createPost(
        title: String,
        platform: SocialPlatform,
        mediaType: MediaType,
        caption: String,
        videoContext: String,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.createPost(
                userId = currentUserId,
                title = title,
                platform = platform,
                mediaType = mediaType,
                caption = caption,
                videoContext = videoContext
            )
            result.onSuccess { postId ->
                _aiState.update { it.copy(statusBanner = "Post added to ReplyFlow Studio.") }
                onCreated(postId)
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to create post.") }
            }
        }
    }

    fun updatePostDetails(
        postId: String,
        title: String,
        platform: SocialPlatform,
        mediaType: MediaType,
        caption: String,
        videoContext: String
    ) {
        viewModelScope.launch {
            val result = repository.updatePostDetails(
                userId = currentUserId,
                postId = postId,
                title = title,
                platform = platform,
                mediaType = mediaType,
                caption = caption,
                videoContext = videoContext
            )
            result.onSuccess {
                _aiState.update { it.copy(statusBanner = "Video context updated for smarter AI replies.") }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to update post.") }
            }
        }
    }

    fun deletePost(postId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deletePost(currentUserId, postId)
            result.onSuccess {
                if (_selectedPostId.value == postId) {
                    _selectedPostId.value = null
                }
                _aiState.update { it.copy(statusBanner = "Post deleted.") }
                onDeleted()
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to delete post.") }
            }
        }
    }

    fun addComments(
        postId: String,
        entries: List<Pair<String, String>>,
        autoGenerateImmediately: Boolean = true,
        post: SocialPost? = null,
        attachedVisual: Bitmap? = null
    ) {
        viewModelScope.launch {
            val result = repository.addComments(currentUserId, postId, entries)
            result.onSuccess { createdIds ->
                _aiState.update {
                    it.copy(statusBanner = "${createdIds.size} comment(s) added.")
                }
                if (autoGenerateImmediately && post != null && createdIds.isNotEmpty() && NetworkMonitor.isOnline(appContext)) {
                    val tempComments = createdIds.zip(entries).map { (id, pair) ->
                        PostComment(
                            id = id,
                            userId = currentUserId,
                            postId = postId,
                            authorName = pair.first.ifBlank { "Viewer" },
                            commentText = pair.second,
                            replyStatus = ReplyStatus.PENDING.name
                        )
                    }
                    autoReplyBatch(post, tempComments, attachedVisual)
                }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to add comments.") }
            }
        }
    }

    fun generateSingleReply(
        post: SocialPost,
        comment: PostComment,
        toneOverride: ReplyTone? = null,
        extraInstruction: String = "",
        attachedVisual: Bitmap? = null
    ) {
        if (!requireOnlineOrReport()) return
        viewModelScope.launch {
            _aiState.update {
                it.copy(
                    generatingCommentIds = it.generatingCommentIds + comment.id,
                    errorMessage = null
                )
            }
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val rules = (rulesState.value as? UiState.Success)?.data
                    ?.filter { it.active }.orEmpty()

                val generated = aiRepository.generateReplyForComment(
                    post = post,
                    comment = comment,
                    profile = profile,
                    activeRules = rules,
                    toneOverride = toneOverride,
                    extraInstruction = extraInstruction,
                    attachedVisual = attachedVisual
                )

                val wasReplied = comment.replyStatus == ReplyStatus.REPLIED.name ||
                    comment.replyStatus == ReplyStatus.DRAFTED.name

                val targetStatus = if (generated.sentiment == CommentSentiment.SPAM &&
                    (profile?.spamFilterEnabled == true)
                ) {
                    ReplyStatus.SKIPPED
                } else {
                    ReplyStatus.REPLIED
                }

                repository.updateCommentAiReply(
                    userId = currentUserId,
                    postId = post.id,
                    commentId = comment.id,
                    wasAlreadyReplied = wasReplied,
                    aiReply = generated.replyText,
                    sentiment = generated.sentiment,
                    intent = generated.intent,
                    detectedLanguage = generated.detectedLanguage,
                    replyStatus = targetStatus
                ).onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to save AI reply.") }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Reply generation timed out", e)
                _aiState.update { it.copy(errorMessage = "Gemini timed out while replying. Please try again.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate reply", e)
                _aiState.update { it.copy(errorMessage = formatAiError(e)) }
            } finally {
                _aiState.update {
                    it.copy(generatingCommentIds = it.generatingCommentIds - comment.id)
                }
            }
        }
    }

    fun autoReplyBatch(
        post: SocialPost,
        pendingComments: List<PostComment>,
        attachedVisual: Bitmap? = null
    ) {
        if (!requireOnlineOrReport()) return
        if (pendingComments.isEmpty()) {
            _aiState.update { it.copy(statusBanner = "No pending comments to reply to.") }
            return
        }
        viewModelScope.launch {
            val profile = (profileState.value as? UiState.Success)?.data
            val rules = (rulesState.value as? UiState.Success)?.data
                ?.filter { it.active }.orEmpty()

            _aiState.update {
                it.copy(
                    batchProgress = BatchProgress(
                        active = true,
                        completed = 0,
                        total = pendingComments.size,
                        currentAuthor = pendingComments.first().authorName
                    ),
                    errorMessage = null
                )
            }

            var successCount = 0
            try {
                for ((index, comment) in pendingComments.withIndex()) {
                    _aiState.update {
                        it.copy(
                            generatingCommentIds = it.generatingCommentIds + comment.id,
                            batchProgress = it.batchProgress.copy(
                                completed = index,
                                currentAuthor = comment.authorName
                            )
                        )
                    }

                    val generated = aiRepository.generateReplyForComment(
                        post = post,
                        comment = comment,
                        profile = profile,
                        activeRules = rules,
                        attachedVisual = attachedVisual
                    )

                    val wasReplied = comment.replyStatus == ReplyStatus.REPLIED.name ||
                        comment.replyStatus == ReplyStatus.DRAFTED.name

                    val targetStatus = if (generated.sentiment == CommentSentiment.SPAM &&
                        (profile?.spamFilterEnabled == true)
                    ) {
                        ReplyStatus.SKIPPED
                    } else {
                        ReplyStatus.REPLIED
                    }

                    repository.updateCommentAiReply(
                        userId = currentUserId,
                        postId = post.id,
                        commentId = comment.id,
                        wasAlreadyReplied = wasReplied,
                        aiReply = generated.replyText,
                        sentiment = generated.sentiment,
                        intent = generated.intent,
                        detectedLanguage = generated.detectedLanguage,
                        replyStatus = targetStatus
                    ).onSuccess {
                        successCount++
                    }

                    _aiState.update {
                        it.copy(
                            generatingCommentIds = it.generatingCommentIds - comment.id,
                            batchProgress = it.batchProgress.copy(completed = index + 1)
                        )
                    }
                }
                _aiState.update {
                    it.copy(statusBanner = "Gemini 4 Hydrogen replied to $successCount comment(s)!")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Batch auto-reply timed out", e)
                _aiState.update {
                    it.copy(errorMessage = "Timed out after $successCount replies. Tap Auto-Reply All to finish remaining.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch auto-reply failed", e)
                _aiState.update { it.copy(errorMessage = formatAiError(e)) }
            } finally {
                _aiState.update {
                    it.copy(
                        generatingCommentIds = it.generatingCommentIds - pendingComments.map { c -> c.id }.toSet(),
                        batchProgress = BatchProgress()
                    )
                }
            }
        }
    }

    fun updateManualReply(
        postId: String,
        comment: PostComment,
        newReplyText: String,
        newStatus: ReplyStatus
    ) {
        viewModelScope.launch {
            val wasReplied = comment.replyStatus == ReplyStatus.REPLIED.name ||
                comment.replyStatus == ReplyStatus.DRAFTED.name
            repository.updateCommentAiReply(
                userId = currentUserId,
                postId = postId,
                commentId = comment.id,
                wasAlreadyReplied = wasReplied,
                aiReply = newReplyText,
                sentiment = CommentSentiment.fromRaw(comment.sentiment),
                intent = CommentIntent.fromRaw(comment.intent),
                detectedLanguage = comment.detectedLanguage,
                replyStatus = newStatus
            ).onSuccess {
                _aiState.update { it.copy(statusBanner = "Reply saved.") }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to save reply.") }
            }
        }
    }

    fun deleteComment(postId: String, comment: PostComment) {
        viewModelScope.launch {
            val wasReplied = comment.replyStatus == ReplyStatus.REPLIED.name ||
                comment.replyStatus == ReplyStatus.DRAFTED.name
            repository.deleteComment(currentUserId, postId, comment.id, wasReplied)
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to delete comment.") }
                }
        }
    }

    // ---- Rules & Profile Actions ----

    fun saveProfile(
        creatorName: String,
        niche: String,
        defaultLanguage: ReplyLanguage,
        defaultTone: ReplyTone,
        brandInstructions: String,
        autoReplyEnabled: Boolean,
        spamFilterEnabled: Boolean,
        signature: String
    ) {
        viewModelScope.launch {
            repository.saveProfile(
                userId = currentUserId,
                creatorName = creatorName,
                niche = niche,
                defaultLanguage = defaultLanguage,
                defaultTone = defaultTone,
                brandInstructions = brandInstructions,
                autoReplyEnabled = autoReplyEnabled,
                spamFilterEnabled = spamFilterEnabled,
                signature = signature
            ).onSuccess {
                _aiState.update { it.copy(statusBanner = "Brand voice & AI settings saved.") }
            }.onFailure { err ->
                _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to save settings.") }
            }
        }
    }

    fun createRule(
        name: String,
        triggerKeywords: String,
        replyGuidance: String,
        tone: ReplyTone
    ) {
        viewModelScope.launch {
            repository.createRule(currentUserId, name, triggerKeywords, replyGuidance, tone)
                .onSuccess {
                    _aiState.update { it.copy(statusBanner = "Auto-reply rule added.") }
                }
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to add rule.") }
                }
        }
    }

    fun toggleRuleActive(ruleId: String, active: Boolean) {
        viewModelScope.launch {
            repository.toggleRuleActive(currentUserId, ruleId, active)
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to update rule.") }
                }
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            repository.deleteRule(currentUserId, ruleId)
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to delete rule.") }
                }
        }
    }

    // ---- A-to-Z AI Assistant Chat (Work-Log Aware) ----

    fun sendAssistantPrompt(
        promptText: String,
        category: AssistantToolCategory,
        attachedBitmap: Bitmap? = null
    ) {
        if (!requireOnlineOrReport()) return
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty() && attachedBitmap == null) return
        val effectivePrompt = cleanPrompt.ifEmpty {
            "Analyze this image for my social media post/video and suggest captions, hooks, and comment reply tips."
        }

        viewModelScope.launch {
            val historySnapshot = (assistantMessagesState.value as? UiState.Success)?.data.orEmpty()
            val accountsSnapshot = (connectedAccountsState.value as? UiState.Success)?.data.orEmpty()
            val queueSnapshot = (videoQueueState.value as? UiState.Success)?.data.orEmpty()
            val logsSnapshot = (activityLogsState.value as? UiState.Success)?.data.orEmpty()

            _aiState.update {
                it.copy(isAssistantBusy = true, streamingText = "", errorMessage = null)
            }

            repository.addAssistantMessage(
                userId = currentUserId,
                role = MessageRole.USER,
                content = if (attachedBitmap != null) "[Attached Image] $effectivePrompt" else effectivePrompt,
                toolCategory = category
            ).onFailure { err ->
                _aiState.update {
                    it.copy(
                        isAssistantBusy = false,
                        errorMessage = err.localizedMessage ?: "Failed to save prompt."
                    )
                }
                return@launch
            }

            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val reply = aiRepository.streamAssistantChat(
                    historyMessages = historySnapshot,
                    userPrompt = effectivePrompt,
                    category = category,
                    profile = profile,
                    accounts = accountsSnapshot,
                    queuedVideos = queueSnapshot,
                    recentLogs = logsSnapshot,
                    attachedBitmap = attachedBitmap,
                    onDelta = { partial ->
                        _aiState.update { it.copy(streamingText = partial) }
                    }
                )
                if (reply.isNotBlank()) {
                    repository.addAssistantMessage(
                        userId = currentUserId,
                        role = MessageRole.MODEL,
                        content = reply,
                        toolCategory = category
                    )
                } else {
                    _aiState.update { it.copy(errorMessage = "Gemini returned an empty response.") }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant stream timed out", e)
                _aiState.update { it.copy(errorMessage = "Assistant timed out. Please try again.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant chat failed", e)
                _aiState.update { it.copy(errorMessage = formatAiError(e)) }
            } finally {
                _aiState.update {
                    it.copy(isAssistantBusy = false, streamingText = "")
                }
            }
        }
    }

    fun clearAssistantChat() {
        viewModelScope.launch {
            repository.clearAssistantMessages(currentUserId)
                .onSuccess {
                    _aiState.update { it.copy(statusBanner = "Assistant chat cleared.") }
                }
                .onFailure { err ->
                    _aiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to clear chat.") }
                }
        }
    }

    private fun formatAiError(e: Exception): String = when (e) {
        is QuotaExceededException -> "Gemini rate limit reached. Please wait a moment and try again."
        is RequestTimeoutException -> "AI request timed out. Please check your connection and retry."
        else -> e.localizedMessage ?: "Gemini AI encountered an error."
    }
}
