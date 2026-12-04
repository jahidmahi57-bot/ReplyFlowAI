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
        var uploadedCount = 0

        // 1. Sync comments, auto-like & auto-reply across all active Facebook Pages
        for (account in accounts) {
            if (account.platform != ConnectedPlatform.FACEBOOK_PAGE.name) continue
            if (!account.autoReplyEnabled) continue

            try {
                val comments = metaClient.fetchRecentPageComments(
                    pageId = account.externalAccountId,
                    pageAccessToken = account.accessToken
                )

                var pageReplies = 0L
                for (item in comments) {
                    // Never reply twice to the same comment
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

                repository.recordAccountSyncStats(userId, account.id, pageReplies)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Auto-reply sync error for ${account.accountName}", e)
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

                if (targetAccount != null && targetAccount.platform == ConnectedPlatform.FACEBOOK_PAGE.name) {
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
            accounts.isEmpty() -> "Online • Connect a Facebook Page to start live auto-replies."
            totalHandled > 0 || uploadedCount > 0 ->
                "Synced ${accounts.size} page(s): $totalHandled comment(s) liked & replied, $uploadedCount video(s) uploaded."
            else -> "24/7 Active • Watching ${accounts.size} connected page(s). No new comments yet."
        }

        return AutoPilotCycleSummary(
            online = true,
            commentsHandled = totalHandled,
            videosUploaded = uploadedCount,
            message = summaryText
        )
    }
}
