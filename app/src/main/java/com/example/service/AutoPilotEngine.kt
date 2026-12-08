package com.example.service

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.CreatorRepository
import com.example.data.GeminiAiRepository
import com.example.data.MetaGraphClient
import com.example.data.NetworkMonitor
import com.example.model.ActivityActionType
import com.example.model.CommentSentiment
import com.example.model.ConnectedPlatform
import com.example.model.QueuedVideo
import com.example.model.VideoQueueStatus
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AutoPilotCycleSummary(
    val online: Boolean,
    val commentsHandled: Int = 0,
    val messengerRepliesHandled: Int = 0,
    val instagramRepliesHandled: Int = 0,
    val videosUploaded: Int = 0,
    val message: String
)

class AutoPilotEngine(
    private val context: Context,
    private val repository: CreatorRepository,
    private val aiRepository: GeminiAiRepository,
    private val metaClient: MetaGraphClient
) {
    companion object {
        private const val TAG = "AutoPilotEngine"
    }

    suspend fun runFullCycle(
        userId: String,
        forceUploadNextVideo: Boolean = false
    ): AutoPilotCycleSummary {
        if (!NetworkMonitor.isOnline(context)) {
            return AutoPilotCycleSummary(
                online = false,
                message = "No internet connection. Auto-Pilot paused until online."
            )
        }

        val profile = repository.getProfileOnce(userId)
        val rules = repository.getRulesOnce(userId).filter { it.active }
        val accounts = repository.getConnectedAccountsOnce(userId).filter { it.active }

        var totalHandled = 0
        var totalMessenger = 0
        var totalInstagram = 0
        var uploadedCount = 0

        // 1. Sync comments, auto-like & auto-reply + Messenger inbox across active Facebook Pages & Instagram Business accounts
        for (account in accounts) {
            when (ConnectedPlatform.fromRaw(account.platform)) {
                ConnectedPlatform.FACEBOOK_PAGE -> {
                    var pageReplies = 0L

                    if (account.autoReplyEnabled) {
                        try {
                            val comments = metaClient.fetchRecentPageComments(
                                pageId = account.externalAccountId,
                                pageAccessToken = account.accessToken
                            )

                            for (item in comments) {
                                if (repository.hasHandledExternalRef(userId, item.commentId)) continue

                                val generated = aiRepository.generateHumanPageReply(
                                    pageName = account.accountName,
                                    platformLabel = "Facebook Page",
                                    postCaption = item.postCaption,
                                    commenterName = item.authorName,
                                    commentText = item.message,
                                    profile = profile,
                                    activeRules = rules
                                )

                                if (generated.sentiment == CommentSentiment.SPAM && (profile?.spamFilterEnabled == true)) {
                                    repository.logActivity(
                                        userId = userId,
                                        accountName = account.accountName,
                                        platform = account.platform,
                                        actionType = ActivityActionType.COMMENT_SKIPPED,
                                        targetAuthor = item.authorName,
                                        incomingText = item.message,
                                        outgoingText = "Spam comment skipped automatically.",
                                        externalRefId = item.commentId
                                    )
                                    continue
                                }

                                if (account.autoLikeEnabled && !item.alreadyLikedByPage) {
                                    runCatching {
                                        metaClient.likeComment(item.commentId, account.accessToken)
                                    }.onFailure { err ->
                                        Log.w(TAG, "Like failed for ${item.commentId}: ${err.message}")
                                    }
                                }

                                metaClient.replyToComment(
                                    commentId = item.commentId,
                                    replyMessage = generated.replyText,
                                    accessToken = account.accessToken
                                )

                                val action = if (generated.sentiment == CommentSentiment.NEGATIVE) {
                                    ActivityActionType.NEGATIVE_COMMENT_REPLIED
                                } else {
                                    ActivityActionType.COMMENT_LIKED_REPLIED
                                }

                                repository.logActivity(
                                    userId = userId,
                                    accountName = account.accountName,
                                    platform = account.platform,
                                    actionType = action,
                                    targetAuthor = item.authorName,
                                    incomingText = item.message,
                                    outgoingText = generated.replyText,
                                    externalRefId = item.commentId
                                )
                                pageReplies++
                                totalHandled++
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e(TAG, "Comment sync error for ${account.accountName}", e)
                            repository.logActivity(
                                userId = userId,
                                accountName = account.accountName,
                                platform = account.platform,
                                actionType = ActivityActionType.ERROR,
                                targetAuthor = "System",
                                incomingText = "Comment sync",
                                outgoingText = e.localizedMessage ?: "Failed to sync page comments"
                            )
                        }
                    }

                    if (account.messengerReplyEnabled) {
                        try {
                            val dms = metaClient.fetchRecentMessengerMessages(
                                pageId = account.externalAccountId,
                                pageAccessToken = account.accessToken
                            )

                            for (dm in dms) {
                                val refKey = "msg_${dm.messageId}"
                                if (repository.hasHandledExternalRef(userId, refKey)) continue

                                val replyText = aiRepository.generateMessengerReply(
                                    pageName = account.accountName,
                                    senderName = dm.senderName,
                                    incomingMessage = dm.messageText,
                                    profile = profile,
                                    activeRules = rules
                                )

                                metaClient.sendMessengerReply(
                                    pageId = account.externalAccountId,
                                    recipientPsid = dm.senderId,
                                    replyText = replyText,
                                    pageAccessToken = account.accessToken
                                )

                                repository.logActivity(
                                    userId = userId,
                                    accountName = account.accountName,
                                    platform = account.platform,
                                    actionType = ActivityActionType.MESSENGER_REPLIED,
                                    targetAuthor = dm.senderName,
                                    incomingText = dm.messageText,
                                    outgoingText = replyText,
                                    externalRefId = refKey
                                )
                                pageReplies++
                                totalMessenger++
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e(TAG, "Messenger sync error for ${account.accountName}", e)
                            repository.logActivity(
                                userId = userId,
                                accountName = account.accountName,
                                platform = account.platform,
                                actionType = ActivityActionType.ERROR,
                                targetAuthor = "Messenger",
                                incomingText = "Messenger inbox sync",
                                outgoingText = e.localizedMessage ?: "Check pages_messaging permission"
                            )
                        }
                    }

                    repository.recordAccountSyncStats(userId, account.id, pageReplies)
                }

                ConnectedPlatform.INSTAGRAM -> {
                    if (!account.autoReplyEnabled) continue
                    try {
                        val igComments = metaClient.fetchRecentInstagramComments(
                            igAccountId = account.externalAccountId,
                            igAccountName = account.accountName,
                            accessToken = account.accessToken
                        )
                        var igReplies = 0L
                        for (item in igComments) {
                            val refKey = "ig_${item.commentId}"
                            if (repository.hasHandledExternalRef(userId, refKey)) continue

                            val generated = aiRepository.generateHumanPageReply(
                                pageName = account.accountName,
                                platformLabel = "Instagram",
                                postCaption = item.mediaCaption,
                                commenterName = item.username,
                                commentText = item.message,
                                profile = profile,
                                activeRules = rules
                            )

                            if (generated.sentiment == CommentSentiment.SPAM && (profile?.spamFilterEnabled == true)) {
                                repository.logActivity(
                                    userId = userId,
                                    accountName = account.accountName,
                                    platform = account.platform,
                                    actionType = ActivityActionType.COMMENT_SKIPPED,
                                    targetAuthor = item.username,
                                    incomingText = item.message,
                                    outgoingText = "Spam Instagram comment skipped.",
                                    externalRefId = refKey
                                )
                                continue
                            }

                            metaClient.replyToInstagramComment(
                                commentId = item.commentId,
                                replyMessage = generated.replyText,
                                accessToken = account.accessToken
                            )

                            repository.logActivity(
                                userId = userId,
                                accountName = account.accountName,
                                platform = account.platform,
                                actionType = ActivityActionType.INSTAGRAM_REPLIED,
                                targetAuthor = item.username,
                                incomingText = item.message,
                                outgoingText = generated.replyText,
                                externalRefId = refKey
                            )
                            igReplies++
                            totalInstagram++
                        }
                        repository.recordAccountSyncStats(userId, account.id, igReplies)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Instagram sync error for ${account.accountName}", e)
                        repository.logActivity(
                            userId = userId,
                            accountName = account.accountName,
                            platform = account.platform,
                            actionType = ActivityActionType.ERROR,
                            targetAuthor = "Instagram",
                            incomingText = "IG comment sync",
                            outgoingText = e.localizedMessage ?: "Check instagram_manage_comments permission"
                        )
                    }
                }

                ConnectedPlatform.WHATSAPP, ConnectedPlatform.TIKTOK -> Unit
            }
        }

        // 2. Duplicate-free Daily Scheduled Video Uploader (1 video per day at scheduled time)
        val queue = repository.getVideoQueueOnce(userId)
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val alreadyUploadedToday = queue.any {
            it.status == VideoQueueStatus.UPLOADED.name && it.uploadedDateKey == todayKey
        }

        val nextCandidate: QueuedVideo? = queue.firstOrNull {
            it.status == VideoQueueStatus.QUEUED.name
        }

        if (nextCandidate != null) {
            val now = Calendar.getInstance()
            val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val scheduledMinutes = (nextCandidate.scheduledHour.toInt() * 60) + nextCandidate.scheduledMinute.toInt()

            val shouldUpload = forceUploadNextVideo || (!alreadyUploadedToday && nowMinutes >= scheduledMinutes)
            if (shouldUpload) {
                val targetAccount = accounts.firstOrNull { it.id == nextCandidate.targetAccountId }
                    ?: repository.getConnectedAccountsOnce(userId)
                        .firstOrNull { it.id == nextCandidate.targetAccountId }

                if (
                    targetAccount != null &&
                    targetAccount.platform == ConnectedPlatform.FACEBOOK_PAGE.name &&
                    (forceUploadNextVideo || targetAccount.autoPostEnabled)
                ) {
                    try {
                        repository.updateVideoStatus(
                            userId = userId,
                            videoId = nextCandidate.id,
                            status = VideoQueueStatus.UPLOADING
                        )
                        val uploadedId = metaClient.uploadVideoToPage(
                            context = context,
                            pageId = targetAccount.externalAccountId,
                            pageAccessToken = targetAccount.accessToken,
                            videoUri = Uri.parse(nextCandidate.videoUri),
                            title = nextCandidate.title,
                            description = nextCandidate.caption
                        )
                        repository.updateVideoStatus(
                            userId = userId,
                            videoId = nextCandidate.id,
                            status = VideoQueueStatus.UPLOADED,
                            uploadedPostId = uploadedId,
                            uploadedDateKey = todayKey
                        )
                        repository.logActivity(
                            userId = userId,
                            accountName = targetAccount.accountName,
                            platform = targetAccount.platform,
                            actionType = ActivityActionType.VIDEO_UPLOADED,
                            targetAuthor = "Video #${nextCandidate.orderIndex}",
                            incomingText = nextCandidate.title,
                            outgoingText = "Uploaded to ${targetAccount.accountName} (Post ID: $uploadedId)",
                            externalRefId = uploadedId
                        )
                        uploadedCount++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Video upload failed for ${nextCandidate.title}", e)
                        repository.updateVideoStatus(
                            userId = userId,
                            videoId = nextCandidate.id,
                            status = VideoQueueStatus.FAILED,
                            errorNote = e.localizedMessage ?: "Upload failed"
                        )
                        repository.logActivity(
                            userId = userId,
                            accountName = nextCandidate.targetAccountName,
                            platform = ConnectedPlatform.FACEBOOK_PAGE.name,
                            actionType = ActivityActionType.ERROR,
                            targetAuthor = "Video #${nextCandidate.orderIndex}",
                            incomingText = nextCandidate.title,
                            outgoingText = e.localizedMessage ?: "Video upload failed"
                        )
                    }
                }
            }
        }

        val summaryText = when {
            accounts.isEmpty() -> "Online • Connect a Page or account to start 24/7 automation."
            totalHandled > 0 || totalMessenger > 0 || totalInstagram > 0 || uploadedCount > 0 ->
                "Synced ${accounts.size} account(s): $totalHandled FB comment(s), $totalMessenger Messenger DM(s), $totalInstagram IG comment(s), $uploadedCount video(s)."
            else -> "24/7 Unlimited Active • Watching ${accounts.size} account(s)."
        }

        return AutoPilotCycleSummary(
            online = true,
            commentsHandled = totalHandled,
            messengerRepliesHandled = totalMessenger,
            instagramRepliesHandled = totalInstagram,
            videosUploaded = uploadedCount,
            message = summaryText
        )
    }
}
