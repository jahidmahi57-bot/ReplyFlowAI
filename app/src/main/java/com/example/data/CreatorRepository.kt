package com.example.data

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
import com.example.model.VideoQueueStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CreatorRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun checkUserMatch(userId: String) {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user operation." }
    }

    // ---- Creator Profile / Brand Voice ----

    fun observeProfile(userId: String): Flow<CreatorProfile?> = flow {
        checkUserMatch(userId)
        val docRef = db.collection("users").document(userId)
            .collection("profile").document(PROFILE_DOC_ID)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CreatorProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun getProfileOnce(userId: String): CreatorProfile? = try {
        checkUserMatch(userId)
        val snap = db.collection("users").document(userId)
            .collection("profile").document(PROFILE_DOC_ID)
            .get().await()
        if (snap.exists()) {
            snap.toObject(CreatorProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "users/$userId/profile/$PROFILE_DOC_ID")
        null
    }

    suspend fun saveProfile(
        userId: String,
        creatorName: String,
        niche: String,
        defaultLanguage: ReplyLanguage,
        defaultTone: ReplyTone,
        brandInstructions: String,
        autoReplyEnabled: Boolean,
        spamFilterEnabled: Boolean,
        signature: String
    ): Result<Unit> {
        val path = "users/$userId/profile/$PROFILE_DOC_ID"
        return try {
            checkUserMatch(userId)
            val safeName = creatorName.trim().ifEmpty { "Creator Studio" }.take(80)
            val safeNiche = niche.trim().take(120)
            val safeInstructions = brandInstructions.trim().take(600)
            val safeSignature = signature.trim().take(100)

            val docRef = db.document(path)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "creatorName" to safeName,
                        "niche" to safeNiche,
                        "defaultLanguage" to defaultLanguage.name,
                        "defaultTone" to defaultTone.name,
                        "brandInstructions" to safeInstructions,
                        "autoReplyEnabled" to autoReplyEnabled,
                        "spamFilterEnabled" to spamFilterEnabled,
                        "signature" to safeSignature,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to userId,
                        "creatorName" to safeName,
                        "niche" to safeNiche,
                        "defaultLanguage" to defaultLanguage.name,
                        "defaultTone" to defaultTone.name,
                        "brandInstructions" to safeInstructions,
                        "autoReplyEnabled" to autoReplyEnabled,
                        "spamFilterEnabled" to spamFilterEnabled,
                        "signature" to safeSignature,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // ---- Connected Social Accounts ----

    fun observeConnectedAccounts(userId: String): Flow<List<ConnectedAccount>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/connected_accounts"
        emitAll(
            db.collection("users").document(userId).collection("connected_accounts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConnectedAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getConnectedAccountsOnce(userId: String): List<ConnectedAccount> = try {
        checkUserMatch(userId)
        db.collection("users").document(userId).collection("connected_accounts")
            .get().await()
            .toObjects(ConnectedAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "users/$userId/connected_accounts")
        emptyList()
    }

    suspend fun upsertConnectedAccount(
        userId: String,
        platform: ConnectedPlatform,
        accountName: String,
        externalAccountId: String,
        accessToken: String,
        tokenType: TokenDurability
    ): Result<String> {
        val cleanExtId = externalAccountId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        val docId = "${platform.name.lowercase()}_$cleanExtId".take(128)
        val path = "users/$userId/connected_accounts/$docId"
        return try {
            checkUserMatch(userId)
            val safeName = accountName.trim().take(120)
            val safeExt = externalAccountId.trim().take(128)
            val safeToken = accessToken.trim().take(2000)
            require(safeName.isNotEmpty() && safeExt.isNotEmpty() && safeToken.isNotEmpty()) {
                "Account name, ID, and Access Token are required."
            }
            val docRef = db.document(path)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "accountName" to safeName,
                        "accessToken" to safeToken,
                        "tokenType" to tokenType.name,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to userId,
                        "platform" to platform.name,
                        "accountName" to safeName,
                        "externalAccountId" to safeExt,
                        "accessToken" to safeToken,
                        "tokenType" to tokenType.name,
                        "active" to true,
                        "autoLikeEnabled" to true,
                        "autoReplyEnabled" to true,
                        "messengerReplyEnabled" to true,
                        "autoPostEnabled" to true,
                        "lastSyncedAtMillis" to 0L,
                        "totalRepliesSent" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleAccountFlags(
        userId: String,
        accountId: String,
        active: Boolean? = null,
        autoLikeEnabled: Boolean? = null,
        autoReplyEnabled: Boolean? = null,
        messengerReplyEnabled: Boolean? = null,
        autoPostEnabled: Boolean? = null
    ): Result<Unit> {
        val path = "users/$userId/connected_accounts/$accountId"
        return try {
            checkUserMatch(userId)
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (active != null) updates["active"] = active
            if (autoLikeEnabled != null) updates["autoLikeEnabled"] = autoLikeEnabled
            if (autoReplyEnabled != null) updates["autoReplyEnabled"] = autoReplyEnabled
            if (messengerReplyEnabled != null) updates["messengerReplyEnabled"] = messengerReplyEnabled
            if (autoPostEnabled != null) updates["autoPostEnabled"] = autoPostEnabled
            db.document(path).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordAccountSyncStats(
        userId: String,
        accountId: String,
        repliesAdded: Long
    ): Result<Unit> {
        val path = "users/$userId/connected_accounts/$accountId"
        return try {
            checkUserMatch(userId)
            val updates = mutableMapOf<String, Any>(
                "lastSyncedAtMillis" to System.currentTimeMillis(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (repliesAdded > 0L) {
                updates["totalRepliesSent"] = FieldValue.increment(repliesAdded)
            }
            db.document(path).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConnectedAccount(userId: String, accountId: String): Result<Unit> {
        val path = "users/$userId/connected_accounts/$accountId"
        return try {
            checkUserMatch(userId)
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Scheduled 30-Day Video Queue (Duplicate-Free) ----

    fun observeVideoQueue(userId: String): Flow<List<QueuedVideo>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/video_queue"
        emitAll(
            db.collection("users").document(userId).collection("video_queue")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QueuedVideo::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getVideoQueueOnce(userId: String): List<QueuedVideo> = try {
        checkUserMatch(userId)
        db.collection("users").document(userId).collection("video_queue")
            .orderBy("orderIndex", Query.Direction.ASCENDING)
            .get().await()
            .toObjects(QueuedVideo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "users/$userId/video_queue")
        emptyList()
    }

    suspend fun addQueuedVideos(
        userId: String,
        items: List<Triple<String, String, String>>, // (title, caption, uriString)
        targetAccountId: String,
        targetAccountName: String,
        scheduledHour: Int,
        scheduledMinute: Int
    ): Result<Int> {
        val colPath = "users/$userId/video_queue"
        return try {
            checkUserMatch(userId)
            require(items.isNotEmpty()) { "Select at least one video." }
            require(targetAccountId.isNotBlank() && targetAccountName.isNotBlank()) {
                "Select a target Facebook Page or account first."
            }

            val existing = getVideoQueueOnce(userId)
            var nextOrder = (existing.maxOfOrNull { it.orderIndex } ?: 0L) + 1L
            val existingUris = existing.map { it.videoUri }.toSet()

            val colRef = db.collection("users").document(userId).collection("video_queue")
            val batch = db.batch()
            var addedCount = 0
            for ((title, caption, uriStr) in items) {
                if (uriStr in existingUris) continue // Prevent duplicate queuing of same video URI
                val docRef = colRef.document()
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to userId,
                        "orderIndex" to nextOrder++,
                        "title" to title.trim().ifEmpty { "Scheduled Video #${nextOrder - 1}" }.take(140),
                        "caption" to caption.trim().take(1500),
                        "videoUri" to uriStr.take(1000),
                        "targetAccountId" to targetAccountId.take(128),
                        "targetAccountName" to targetAccountName.take(120),
                        "scheduledHour" to scheduledHour.coerceIn(0, 23).toLong(),
                        "scheduledMinute" to scheduledMinute.coerceIn(0, 59).toLong(),
                        "status" to VideoQueueStatus.QUEUED.name,
                        "uploadedPostId" to "",
                        "uploadedDateKey" to "",
                        "errorNote" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                addedCount++
            }
            if (addedCount > 0) {
                batch.commit().await()
            }
            Result.success(addedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, colPath)
            Result.failure(e)
        }
    }

    suspend fun updateVideoScheduleTime(
        userId: String,
        hour: Int,
        minute: Int
    ): Result<Unit> {
        val colPath = "users/$userId/video_queue"
        return try {
            checkUserMatch(userId)
            val queued = getVideoQueueOnce(userId).filter { it.status == VideoQueueStatus.QUEUED.name }
            if (queued.isNotEmpty()) {
                val batch = db.batch()
                val colRef = db.collection("users").document(userId).collection("video_queue")
                for (video in queued) {
                    batch.update(
                        colRef.document(video.id),
                        mapOf(
                            "scheduledHour" to hour.coerceIn(0, 23).toLong(),
                            "scheduledMinute" to minute.coerceIn(0, 59).toLong(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, colPath)
            Result.failure(e)
        }
    }

    suspend fun updateVideoStatus(
        userId: String,
        videoId: String,
        status: VideoQueueStatus,
        uploadedPostId: String = "",
        uploadedDateKey: String = "",
        errorNote: String = ""
    ): Result<Unit> {
        val path = "users/$userId/video_queue/$videoId"
        return try {
            checkUserMatch(userId)
            db.document(path).update(
                mapOf(
                    "status" to status.name,
                    "uploadedPostId" to uploadedPostId.take(200),
                    "uploadedDateKey" to uploadedDateKey.take(20),
                    "errorNote" to errorNote.take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteQueuedVideo(userId: String, videoId: String): Result<Unit> {
        val path = "users/$userId/video_queue/$videoId"
        return try {
            checkUserMatch(userId)
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Activity Logs (24/7 Work Report & Deduplication) ----

    fun observeActivityLogs(userId: String): Flow<List<ActivityLog>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/activity_logs"
        emitAll(
            db.collection("users").document(userId).collection("activity_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ActivityLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getRecentActivityLogsOnce(userId: String, limitCount: Long = 50): List<ActivityLog> = try {
        checkUserMatch(userId)
        db.collection("users").document(userId).collection("activity_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount)
            .get().await()
            .toObjects(ActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "users/$userId/activity_logs")
        emptyList()
    }

    suspend fun hasHandledExternalRef(userId: String, externalRefId: String): Boolean {
        if (externalRefId.isBlank()) return false
        return try {
            checkUserMatch(userId)
            val snap = db.collection("users").document(userId).collection("activity_logs")
                .whereEqualTo("externalRefId", externalRefId)
                .limit(1)
                .get().await()
            !snap.isEmpty
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun logActivity(
        userId: String,
        accountName: String,
        platform: String,
        actionType: ActivityActionType,
        targetAuthor: String,
        incomingText: String,
        outgoingText: String,
        externalRefId: String = ""
    ): Result<Unit> {
        var path = "users/$userId/activity_logs"
        return try {
            checkUserMatch(userId)
            val docRef = db.collection("users").document(userId).collection("activity_logs").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to userId,
                    "accountName" to accountName.trim().ifEmpty { "Studio" }.take(120),
                    "platform" to platform.trim().ifEmpty { "SYSTEM" }.take(40),
                    "actionType" to actionType.name,
                    "targetAuthor" to targetAuthor.trim().take(120),
                    "incomingText" to incomingText.trim().take(1000),
                    "outgoingText" to outgoingText.trim().take(1500),
                    "externalRefId" to externalRefId.trim().take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // ---- Social Posts & Videos ----

    fun observePosts(userId: String): Flow<List<SocialPost>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/posts"
        emitAll(
            db.collection("users").document(userId).collection("posts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SocialPost::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createPost(
        userId: String,
        title: String,
        platform: SocialPlatform,
        mediaType: MediaType,
        caption: String,
        videoContext: String
    ): Result<String> {
        var path = "users/$userId/posts"
        return try {
            checkUserMatch(userId)
            val safeTitle = title.trim().take(140)
            require(safeTitle.isNotEmpty()) { "Post or video title is required." }
            val docRef = db.collection("users").document(userId).collection("posts").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to userId,
                    "title" to safeTitle,
                    "platform" to platform.name,
                    "mediaType" to mediaType.name,
                    "caption" to caption.trim().take(1500),
                    "videoContext" to videoContext.trim().take(1000),
                    "totalComments" to 0L,
                    "repliedCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePostDetails(
        userId: String,
        postId: String,
        title: String,
        platform: SocialPlatform,
        mediaType: MediaType,
        caption: String,
        videoContext: String
    ): Result<Unit> {
        val path = "users/$userId/posts/$postId"
        return try {
            checkUserMatch(userId)
            require(postId.isNotBlank()) { "Post ID required" }
            val safeTitle = title.trim().take(140)
            require(safeTitle.isNotEmpty()) { "Title cannot be empty" }
            db.document(path).update(
                mapOf(
                    "title" to safeTitle,
                    "platform" to platform.name,
                    "mediaType" to mediaType.name,
                    "caption" to caption.trim().take(1500),
                    "videoContext" to videoContext.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePost(userId: String, postId: String): Result<Unit> {
        val path = "users/$userId/posts/$postId"
        return try {
            checkUserMatch(userId)
            require(postId.isNotBlank()) { "Post ID required" }
            val commentsSnap = db.collection("users").document(userId)
                .collection("posts").document(postId)
                .collection("comments").get().await()
            val batch = db.batch()
            for (doc in commentsSnap.documents) {
                batch.delete(doc.reference)
            }
            batch.delete(db.document(path))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- Comments & AI Replies ----

    fun observeComments(userId: String, postId: String): Flow<List<PostComment>> = flow {
        checkUserMatch(userId)
        require(postId.isNotBlank()) { "Post ID required" }
        val path = "users/$userId/posts/$postId/comments"
        emitAll(
            db.collection("users").document(userId)
                .collection("posts").document(postId)
                .collection("comments")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PostComment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addComments(
        userId: String,
        postId: String,
        entries: List<Pair<String, String>>
    ): Result<List<String>> {
        val postPath = "users/$userId/posts/$postId"
        return try {
            checkUserMatch(userId)
            require(postId.isNotBlank()) { "Post ID required" }
            val validEntries = entries.mapNotNull { (author, text) ->
                val cleanText = text.trim().take(1000)
                if (cleanText.isEmpty()) null
                else author.trim().ifEmpty { "Viewer" }.take(80) to cleanText
            }
            require(validEntries.isNotEmpty()) { "Enter at least one comment." }

            val postRef = db.document(postPath)
            val commentsCol = postRef.collection("comments")
            val createdIds = mutableListOf<String>()

            val batch = db.batch()
            for ((author, text) in validEntries) {
                val docRef = commentsCol.document()
                createdIds.add(docRef.id)
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to userId,
                        "postId" to postId,
                        "authorName" to author,
                        "commentText" to text,
                        "aiReply" to "",
                        "sentiment" to CommentSentiment.PENDING.name,
                        "intent" to CommentIntent.GENERAL.name,
                        "detectedLanguage" to "",
                        "replyStatus" to ReplyStatus.PENDING.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.update(
                postRef,
                mapOf(
                    "totalComments" to FieldValue.increment(validEntries.size.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(createdIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$postPath/comments")
            Result.failure(e)
        }
    }

    suspend fun updateCommentAiReply(
        userId: String,
        postId: String,
        commentId: String,
        wasAlreadyReplied: Boolean,
        aiReply: String,
        sentiment: CommentSentiment,
        intent: CommentIntent,
        detectedLanguage: String,
        replyStatus: ReplyStatus
    ): Result<Unit> {
        val commentPath = "users/$userId/posts/$postId/comments/$commentId"
        val postPath = "users/$userId/posts/$postId"
        return try {
            checkUserMatch(userId)
            require(postId.isNotBlank() && commentId.isNotBlank()) { "IDs required" }
            val batch = db.batch()
            batch.update(
                db.document(commentPath),
                mapOf(
                    "aiReply" to aiReply.trim().take(1500),
                    "sentiment" to sentiment.name,
                    "intent" to intent.name,
                    "detectedLanguage" to detectedLanguage.trim().take(40),
                    "replyStatus" to replyStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val isNowReplied = replyStatus == ReplyStatus.REPLIED || replyStatus == ReplyStatus.DRAFTED
            if (!wasAlreadyReplied && isNowReplied) {
                batch.update(
                    db.document(postPath),
                    mapOf(
                        "repliedCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else if (wasAlreadyReplied && !isNowReplied) {
                batch.update(
                    db.document(postPath),
                    mapOf(
                        "repliedCount" to FieldValue.increment(-1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, commentPath)
            Result.failure(e)
        }
    }

    suspend fun deleteComment(
        userId: String,
        postId: String,
        commentId: String,
        wasReplied: Boolean
    ): Result<Unit> {
        val commentPath = "users/$userId/posts/$postId/comments/$commentId"
        val postPath = "users/$userId/posts/$postId"
        return try {
            checkUserMatch(userId)
            val batch = db.batch()
            batch.delete(db.document(commentPath))
            val postUpdates = mutableMapOf<String, Any>(
                "totalComments" to FieldValue.increment(-1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (wasReplied) {
                postUpdates["repliedCount"] = FieldValue.increment(-1L)
            }
            batch.update(db.document(postPath), postUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, commentPath)
            Result.failure(e)
        }
    }

    // ---- Auto-Reply Rules ----

    fun observeRules(userId: String): Flow<List<ReplyRule>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/rules"
        emitAll(
            db.collection("users").document(userId).collection("rules")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ReplyRule::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getRulesOnce(userId: String): List<ReplyRule> = try {
        checkUserMatch(userId)
        db.collection("users").document(userId).collection("rules")
            .get().await()
            .toObjects(ReplyRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "users/$userId/rules")
        emptyList()
    }

    suspend fun createRule(
        userId: String,
        name: String,
        triggerKeywords: String,
        replyGuidance: String,
        tone: ReplyTone
    ): Result<Unit> {
        var path = "users/$userId/rules"
        return try {
            checkUserMatch(userId)
            val safeName = name.trim().take(80)
            val safeKeywords = triggerKeywords.trim().take(300)
            val safeGuidance = replyGuidance.trim().take(600)
            require(safeName.isNotEmpty() && safeKeywords.isNotEmpty() && safeGuidance.isNotEmpty()) {
                "Rule name, keywords, and reply guidance are required."
            }
            val docRef = db.collection("users").document(userId).collection("rules").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to userId,
                    "name" to safeName,
                    "triggerKeywords" to safeKeywords,
                    "replyGuidance" to safeGuidance,
                    "tone" to tone.name,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRuleActive(userId: String, ruleId: String, active: Boolean): Result<Unit> {
        val path = "users/$userId/rules/$ruleId"
        return try {
            checkUserMatch(userId)
            db.document(path).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRule(userId: String, ruleId: String): Result<Unit> {
        val path = "users/$userId/rules/$ruleId"
        return try {
            checkUserMatch(userId)
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- A-to-Z AI Assistant Chat History ----

    fun observeAssistantMessages(userId: String): Flow<List<AssistantMessage>> = flow {
        checkUserMatch(userId)
        val path = "users/$userId/assistant_messages"
        emitAll(
            db.collection("users").document(userId).collection("assistant_messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssistantMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addAssistantMessage(
        userId: String,
        role: MessageRole,
        content: String,
        toolCategory: AssistantToolCategory
    ): Result<Unit> {
        var path = "users/$userId/assistant_messages"
        return try {
            checkUserMatch(userId)
            val safeContent = content.trim().take(8000)
            require(safeContent.isNotEmpty()) { "Message cannot be empty." }
            val docRef = db.collection("users").document(userId)
                .collection("assistant_messages").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to userId,
                    "role" to role.name,
                    "content" to safeContent,
                    "toolCategory" to toolCategory.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAssistantMessages(userId: String): Result<Unit> {
        val path = "users/$userId/assistant_messages"
        return try {
            checkUserMatch(userId)
            val snap = db.collection("users").document(userId)
                .collection("assistant_messages").get().await()
            val batch = db.batch()
            for (doc in snap.documents) {
                batch.delete(doc.reference)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    companion object {
        const val PROFILE_DOC_ID = "settings"
    }
}
