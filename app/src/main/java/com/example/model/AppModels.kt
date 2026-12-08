package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class SocialPlatform(val label: String) {
    FACEBOOK("Facebook"),
    INSTAGRAM("Instagram"),
    YOUTUBE("YouTube"),
    TIKTOK("TikTok"),
    ALL("All Platforms");

    companion object {
        fun fromRaw(raw: String): SocialPlatform =
            entries.firstOrNull { it.name == raw } ?: FACEBOOK
    }
}

enum class ConnectedPlatform(val label: String) {
    FACEBOOK_PAGE("Facebook Page"),
    INSTAGRAM("Instagram Business"),
    WHATSAPP("WhatsApp Business"),
    TIKTOK("TikTok");

    companion object {
        fun fromRaw(raw: String): ConnectedPlatform =
            entries.firstOrNull { it.name == raw } ?: FACEBOOK_PAGE
    }
}

enum class TokenDurability(val label: String) {
    PERMANENT("Permanent (Never Expire)"),
    LONG_LIVED("Long-Lived"),
    MANUAL("Manual Token");

    companion object {
        fun fromRaw(raw: String): TokenDurability =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class VideoQueueStatus(val label: String) {
    QUEUED("Queued"),
    UPLOADING("Uploading"),
    UPLOADED("Uploaded"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String): VideoQueueStatus =
            entries.firstOrNull { it.name == raw } ?: QUEUED
    }
}

enum class ActivityActionType(val label: String) {
    COMMENT_LIKED_REPLIED("Liked & Replied"),
    NEGATIVE_COMMENT_REPLIED("Handled Negative Comment"),
    COMMENT_SKIPPED("Spam Skipped"),
    MESSENGER_REPLIED("Messenger Replied"),
    INSTAGRAM_REPLIED("Instagram Replied"),
    POST_PUBLISHED("Post Published"),
    VIDEO_UPLOADED("Video Auto-Uploaded"),
    WHATSAPP_REPLIED("WhatsApp Replied"),
    AUTOPILOT_CYCLE("Auto-Pilot Sync"),
    ERROR("Issue Logged");

    companion object {
        fun fromRaw(raw: String): ActivityActionType =
            entries.firstOrNull { it.name == raw } ?: AUTOPILOT_CYCLE
    }
}

enum class MediaType(val label: String) {
    REEL_VIDEO("Reel / Short"),
    LONG_VIDEO("Video"),
    PHOTO_POST("Photo Post"),
    TEXT_POST("Text Post");

    companion object {
        fun fromRaw(raw: String): MediaType =
            entries.firstOrNull { it.name == raw } ?: REEL_VIDEO
    }
}

enum class ReplyLanguage(val label: String) {
    ENGLISH("English"),
    BENGALI("Bengali"),
    BILINGUAL("Mixed"),
    AUTO_DETECT("Auto-Match");

    companion object {
        fun fromRaw(raw: String): ReplyLanguage =
            entries.firstOrNull { it.name == raw } ?: AUTO_DETECT
    }
}

enum class ReplyTone(val label: String) {
    FRIENDLY("Friendly"),
    PROFESSIONAL("Professional"),
    WITTY("Witty"),
    SALES("Sales"),
    EMPATHETIC("Empathetic");

    companion object {
        fun fromRaw(raw: String): ReplyTone =
            entries.firstOrNull { it.name == raw } ?: FRIENDLY
    }
}

enum class CommentSentiment(val label: String) {
    POSITIVE("Positive"),
    NEUTRAL("Neutral"),
    NEGATIVE("Negative"),
    SPAM("Spam"),
    PENDING("Pending");

    companion object {
        fun fromRaw(raw: String): CommentSentiment =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class CommentIntent(val label: String) {
    PRAISE("Praise"),
    QUESTION("Question"),
    PRICE_ORDER("Price / Order"),
    FEEDBACK("Feedback"),
    SUPPORT("Support"),
    SPAM("Spam"),
    GENERAL("General");

    companion object {
        fun fromRaw(raw: String): CommentIntent =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

enum class ReplyStatus(val label: String) {
    PENDING("Pending"),
    DRAFTED("AI Draft"),
    REPLIED("Replied"),
    SKIPPED("Skipped");

    companion object {
        fun fromRaw(raw: String): ReplyStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class AssistantToolCategory(val label: String, val promptHint: String) {
    GENERAL("A-to-Z AI", "Ask about your work log, replies, or content..."),
    SCRIPT("Video Script", "Topic for your Reel/YouTube/TikTok script..."),
    CAPTION("Captions & Tags", "Describe your video or photo for viral captions..."),
    REPLY_STRATEGY("Reply Coach", "Ask how Auto-Pilot handled comments or replies..."),
    TRANSLATE("Translate", "Paste text to translate..."),
    VISION("Visual Audit", "Attach a thumbnail/screenshot & ask AI to analyze...");

    companion object {
        fun fromRaw(raw: String): AssistantToolCategory =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

enum class MessageRole {
    USER,
    MODEL;

    companion object {
        fun fromRaw(raw: String): MessageRole =
            entries.firstOrNull { it.name == raw } ?: USER
    }
}

@Keep
@IgnoreExtraProperties
data class CreatorProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val creatorName: String = "Creator Studio",
    val niche: String = "Social Video & Reels",
    val defaultLanguage: String = ReplyLanguage.AUTO_DETECT.name,
    val defaultTone: String = ReplyTone.FRIENDLY.name,
    val brandInstructions: String = "Reply like a real human creator. Match the commenter's language (Bengali, Banglish, or English). If someone posts a negative/rude comment, politely ask why they left a negative comment on our page.",
    val autoReplyEnabled: Boolean = true,
    val spamFilterEnabled: Boolean = true,
    val signature: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SocialPost(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val platform: String = SocialPlatform.FACEBOOK.name,
    val mediaType: String = MediaType.REEL_VIDEO.name,
    val caption: String = "",
    val videoContext: String = "",
    val totalComments: Long = 0L,
    val repliedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostComment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val postId: String = "",
    val authorName: String = "",
    val commentText: String = "",
    val aiReply: String = "",
    val sentiment: String = CommentSentiment.PENDING.name,
    val intent: String = CommentIntent.GENERAL.name,
    val detectedLanguage: String = "",
    val replyStatus: String = ReplyStatus.PENDING.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReplyRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val triggerKeywords: String = "",
    val replyGuidance: String = "",
    val tone: String = ReplyTone.FRIENDLY.name,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AssistantMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.USER.name,
    val content: String = "",
    val toolCategory: String = AssistantToolCategory.GENERAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConnectedAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val platform: String = ConnectedPlatform.FACEBOOK_PAGE.name,
    val accountName: String = "",
    val externalAccountId: String = "",
    val accessToken: String = "",
    val tokenType: String = TokenDurability.PERMANENT.name,
    val active: Boolean = true,
    val autoLikeEnabled: Boolean = true,
    val autoReplyEnabled: Boolean = true,
    val messengerReplyEnabled: Boolean = true,
    val autoPostEnabled: Boolean = true,
    val lastSyncedAtMillis: Long = 0L,
    val totalRepliesSent: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QueuedVideo(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderIndex: Long = 1L,
    val title: String = "",
    val caption: String = "",
    val videoUri: String = "",
    val targetAccountId: String = "",
    val targetAccountName: String = "",
    val scheduledHour: Long = 20L,
    val scheduledMinute: Long = 0L,
    val status: String = VideoQueueStatus.QUEUED.name,
    val uploadedPostId: String = "",
    val uploadedDateKey: String = "",
    val errorNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val accountName: String = "",
    val platform: String = "",
    val actionType: String = ActivityActionType.AUTOPILOT_CYCLE.name,
    val targetAuthor: String = "",
    val incomingText: String = "",
    val outgoingText: String = "",
    val externalRefId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
