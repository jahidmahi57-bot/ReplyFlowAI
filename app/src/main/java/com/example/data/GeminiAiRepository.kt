package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ActivityLog
import com.example.model.AssistantMessage
import com.example.model.AssistantToolCategory
import com.example.model.CommentIntent
import com.example.model.CommentSentiment
import com.example.model.ConnectedAccount
import com.example.model.CreatorProfile
import com.example.model.MessageRole
import com.example.model.PostComment
import com.example.model.QueuedVideo
import com.example.model.ReplyLanguage
import com.example.model.ReplyRule
import com.example.model.ReplyTone
import com.example.model.SocialPost
import com.example.model.VideoQueueStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

data class GeneratedCommentReply(
    val replyText: String,
    val sentiment: CommentSentiment,
    val intent: CommentIntent,
    val detectedLanguage: String
)

class GeminiAiRepository {

    companion object {
        private const val TAG = "GeminiAiRepo"
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }

    private val commentReplySchema = Schema.obj(
        properties = mapOf(
            "sentiment" to Schema.enumeration(
                values = listOf("POSITIVE", "NEUTRAL", "NEGATIVE", "SPAM"),
                description = "Overall sentiment of the viewer comment"
            ),
            "intent" to Schema.enumeration(
                values = listOf("PRAISE", "QUESTION", "PRICE_ORDER", "FEEDBACK", "SUPPORT", "SPAM", "GENERAL"),
                description = "Primary intent behind the comment"
            ),
            "detectedLanguage" to Schema.string(
                description = "Detected language or dialect such as Bengali, Banglish, English, Hindi, or Mixed"
            ),
            "reply" to Schema.string(
                description = "100% natural human-like reply tailored to the comment and exact Page/account name"
            )
        )
    )

    private fun commentReplyConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commentReplySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val commentSystemInstruction: Content = content {
        text(
            "You are ReplyFlow AI, acting 100% like a real human creator & social media page manager. " +
                "Write natural, empathetic, conversational replies—NEVER sound robotic or repetitive. " +
                "CRITICAL RULE FOR NEGATIVE COMMENTS: If a viewer writes a negative, rude, or critical comment, " +
                "set sentiment=NEGATIVE, politely apologize if needed, and calmly ask why they left a negative comment on the exact Page/Account name provided " +
                "(e.g., 'Sorry, why did you leave a negative comment on [PageName]? Let us know how we can help.'). " +
                "Reply naturally in the commenter's language or English."
        )
    }

    private val primaryCommentModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = commentReplyConfig(ThinkingLevel.LOW),
            systemInstruction = commentSystemInstruction
        )
    }

    private val fallbackCommentModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = commentReplyConfig(ThinkingLevel.MINIMAL),
            systemInstruction = commentSystemInstruction
        )
    }

    private fun assistantSystemInstruction(
        profile: CreatorProfile?,
        accounts: List<ConnectedAccount>,
        queuedVideos: List<QueuedVideo>,
        recentLogs: List<ActivityLog>
    ): Content = content {
        val creatorContext = if (profile != null) {
            "Creator: ${profile.creatorName} (${profile.niche}). Language: ${profile.defaultLanguage}, Tone: ${profile.defaultTone}."
        } else {
            "Creator Studio."
        }
        val accountsSummary = if (accounts.isEmpty()) {
            "Connected Accounts: None yet."
        } else {
            "Connected Accounts (${accounts.size}): " + accounts.joinToString("; ") {
                "${it.accountName} [${it.platform}, active=${it.active}, repliesSent=${it.totalRepliesSent}]"
            }
        }
        val queuedCount = queuedVideos.count { it.status == VideoQueueStatus.QUEUED.name }
        val uploadedCount = queuedVideos.count { it.status == VideoQueueStatus.UPLOADED.name }
        val nextVideo = queuedVideos.firstOrNull { it.status == VideoQueueStatus.QUEUED.name }
        val queueSummary = "Video Queue: $queuedCount queued, $uploadedCount uploaded." +
            if (nextVideo != null) {
                " Next: #${nextVideo.orderIndex} '${nextVideo.title}' -> ${nextVideo.targetAccountName} at %02d:%02d.".format(
                    nextVideo.scheduledHour,
                    nextVideo.scheduledMinute
                )
            } else ""

        val timeFmt = SimpleDateFormat("MMM dd HH:mm", Locale.getDefault())
        val logsSummary = if (recentLogs.isEmpty()) {
            "Recent Auto-Pilot Work Logs: None yet."
        } else {
            "Recent Auto-Pilot Work Logs (latest ${recentLogs.take(15).size}):\n" +
                recentLogs.take(15).joinToString("\n") { log ->
                    val ts = log.createdAt?.toDate()?.let { timeFmt.format(it) } ?: "just now"
                    "- [$ts] ${log.actionType} on ${log.accountName} (${log.platform}) | User: ${log.targetAuthor} | In: '${log.incomingText.take(60)}' | Out: '${log.outgoingText.take(80)}'"
                }
        }

        text(
            "You are ReplyFlow A-to-Z AI, powered by Google Gemini 4 Hydrogen (2026). " +
                "You are the creator's personal AI manager who talks naturally like a human partner in Bengali or English. " +
                "When the user asks what work you did, when, or on which page/post, ALWAYS answer accurately from the LIVE SYSTEM STATE below—never invent fake logs. " +
                "You also help with viral scripts, captions, hooks, WhatsApp/comment strategies, translation, and thumbnail vision analysis.\n\n" +
                "=== LIVE SYSTEM STATE ===\n$creatorContext\n$accountsSummary\n$queueSummary\n$logsSummary"
        )
    }

    private fun createAssistantModel(
        modelName: String,
        level: ThinkingLevel,
        profile: CreatorProfile?,
        accounts: List<ConnectedAccount>,
        queuedVideos: List<QueuedVideo>,
        recentLogs: List<ActivityLog>
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = assistantSystemInstruction(profile, accounts, queuedVideos, recentLogs)
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateHumanPageReply(
        pageName: String,
        platformLabel: String,
        postCaption: String,
        commenterName: String,
        commentText: String,
        profile: CreatorProfile?,
        activeRules: List<ReplyRule>
    ): GeneratedCommentReply {
        val lang = ReplyLanguage.fromRaw(profile?.defaultLanguage ?: ReplyLanguage.AUTO_DETECT.name)
        val tone = ReplyTone.fromRaw(profile?.defaultTone ?: ReplyTone.FRIENDLY.name)
        val rulesBlock = if (activeRules.isEmpty()) {
            "None."
        } else {
            activeRules.joinToString("\n") { rule ->
                "- Rule '${rule.name}' (keywords: ${rule.triggerKeywords}): ${rule.replyGuidance}"
            }
        }

        val prompt = buildString {
            appendLine("=== CONNECTED PAGE / ACCOUNT ===")
            appendLine("Page/Account Name: $pageName")
            appendLine("Platform: $platformLabel")
            if (postCaption.isNotBlank()) appendLine("Post Caption: ${postCaption.take(500)}")
            appendLine()
            appendLine("=== CREATOR VOICE ===")
            appendLine("Language: ${lang.label}")
            appendLine("Tone: ${tone.label}")
            if (!profile?.brandInstructions.isNullOrBlank()) {
                appendLine("Instructions: ${profile.brandInstructions}")
            }
            if (!profile?.signature.isNullOrBlank()) {
                appendLine("Signature (use subtly if appropriate): ${profile.signature}")
            }
            appendLine()
            appendLine("=== ACTIVE RULES ===")
            appendLine(rulesBlock)
            appendLine()
            appendLine("=== VIEWER COMMENT ===")
            appendLine("Commenter Name: $commenterName")
            appendLine("Comment Text: $commentText")
            appendLine()
            appendLine(
                "Reply 100% like a real human. If the comment is negative/rude/abusive, apologize politely or ask calmly why they left a negative comment on '$pageName'. " +
                    "If it is spam/scam link, mark sentiment=SPAM. Otherwise craft a warm, natural 1-2 sentence human reply."
            )
        }

        return executeStructuredReply(content { text(prompt) })
    }

    suspend fun generateReplyForComment(
        post: SocialPost,
        comment: PostComment,
        profile: CreatorProfile?,
        activeRules: List<ReplyRule>,
        toneOverride: ReplyTone? = null,
        extraInstruction: String = "",
        attachedVisual: Bitmap? = null
    ): GeneratedCommentReply {
        val lang = ReplyLanguage.fromRaw(profile?.defaultLanguage ?: ReplyLanguage.AUTO_DETECT.name)
        val tone = toneOverride ?: ReplyTone.fromRaw(profile?.defaultTone ?: ReplyTone.FRIENDLY.name)
        val rulesBlock = if (activeRules.isEmpty()) {
            "None configured."
        } else {
            activeRules.joinToString("\n") { rule ->
                "- Rule '${rule.name}' (keywords: ${rule.triggerKeywords}, tone: ${rule.tone}): ${rule.replyGuidance}"
            }
        }

        val promptText = buildString {
            appendLine("=== POST / VIDEO CONTEXT ===")
            appendLine("Platform: ${post.platform} | Type: ${post.mediaType}")
            appendLine("Title / Page: ${post.title}")
            if (post.caption.isNotBlank()) appendLine("Caption: ${post.caption}")
            if (post.videoContext.isNotBlank()) appendLine("Factual Video Info: ${post.videoContext}")
            appendLine()
            appendLine("=== CREATOR PERSONA ===")
            appendLine("Creator / Page Name: ${profile?.creatorName ?: "Creator"}")
            if (!profile?.niche.isNullOrBlank()) appendLine("Niche: ${profile.niche}")
            appendLine("Language: ${lang.label}")
            appendLine("Tone: ${tone.label}")
            if (!profile?.brandInstructions.isNullOrBlank()) {
                appendLine("Brand Instructions: ${profile.brandInstructions}")
            }
            if (!profile?.signature.isNullOrBlank()) {
                appendLine("Signature: ${profile.signature}")
            }
            appendLine()
            appendLine("=== ACTIVE AUTO-REPLY RULES ===")
            appendLine(rulesBlock)
            if (extraInstruction.isNotBlank()) {
                appendLine("Extra Refinement: $extraInstruction")
            }
            appendLine()
            appendLine("=== COMMENT TO REPLY TO ===")
            appendLine("Commenter Name: ${comment.authorName}")
            appendLine("Comment Text: ${comment.commentText}")
        }

        val promptContent = content {
            if (attachedVisual != null) {
                image(scaleBitmapForUpload(attachedVisual))
            }
            text(promptText)
        }
        return executeStructuredReply(promptContent)
    }

    suspend fun generateWhatsAppReply(
        accountName: String,
        senderName: String,
        incomingMessage: String,
        profile: CreatorProfile?
    ): String {
        val prompt = buildString {
            appendLine("You are replying on WhatsApp Business for '$accountName' because the owner is currently busy.")
            appendLine("Sender: $senderName")
            appendLine("Message: $incomingMessage")
            appendLine("Brand Instructions: ${profile?.brandInstructions ?: "Be polite, warm, and helpful."}")
            appendLine("Write a concise, 100% human-like WhatsApp reply in the sender's language (Bengali, Banglish, or English).")
        }
        val primary = Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
        val fallback = Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
        return runWithFallback(primary, fallback) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buf.append(delta)
            }
            buf.toString().trim()
        }
    }

    suspend fun generateMessengerReply(
        pageName: String,
        senderName: String,
        incomingMessage: String,
        profile: CreatorProfile?,
        activeRules: List<ReplyRule>
    ): String {
        val lang = ReplyLanguage.fromRaw(profile?.defaultLanguage ?: ReplyLanguage.AUTO_DETECT.name)
        val tone = ReplyTone.fromRaw(profile?.defaultTone ?: ReplyTone.FRIENDLY.name)
        val rulesBlock = if (activeRules.isEmpty()) "None." else activeRules.joinToString("\n") {
            "- '${it.name}' (${it.triggerKeywords}): ${it.replyGuidance}"
        }
        val prompt = buildString {
            appendLine("You are replying on Facebook Messenger inbox for Page '$pageName' like a real human admin.")
            appendLine("Sender Name: $senderName")
            appendLine("Incoming Message: $incomingMessage")
            appendLine("Language: ${lang.label} | Tone: ${tone.label}")
            if (!profile?.brandInstructions.isNullOrBlank()) {
                appendLine("Brand Instructions: ${profile.brandInstructions}")
            }
            appendLine("Rules:\n$rulesBlock")
            appendLine("Write a concise, polite, natural 1-3 sentence human reply matching the sender's language.")
        }
        val primary = Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
        val fallback = Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
        return runWithFallback(primary, fallback) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buf.append(delta)
            }
            buf.toString().trim()
        }
    }

    suspend fun generatePagePostText(
        pageName: String,
        topic: String,
        profile: CreatorProfile?
    ): String {
        val prompt = buildString {
            appendLine("Write an engaging, ready-to-publish Facebook Page post for '$pageName'.")
            appendLine("Topic / Offer: $topic")
            if (!profile?.niche.isNullOrBlank()) appendLine("Niche: ${profile.niche}")
            if (!profile?.brandInstructions.isNullOrBlank()) appendLine("Brand Voice: ${profile.brandInstructions}")
            appendLine("Keep it crisp, natural, with a strong hook and call-to-action. Output only the post text.")
        }
        val primary = Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
        val fallback = Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
        return runWithFallback(primary, fallback) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buf.append(delta)
            }
            buf.toString().trim()
        }
    }

    private suspend fun executeStructuredReply(promptContent: Content): GeneratedCommentReply {
        val jsonString = runWithFallback(primaryCommentModel, fallbackCommentModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty reply.")
        }

        val json = JSONObject(jsonString)
        val sentiment = CommentSentiment.fromRaw(json.optString("sentiment", "NEUTRAL"))
        val intent = CommentIntent.fromRaw(json.optString("intent", "GENERAL"))
        val detectedLanguage = json.optString("detectedLanguage", "Auto").take(40)
        val reply = json.optString("reply", "").trim().take(1500)
        if (reply.isEmpty()) {
            throw IllegalStateException("Gemini returned an empty reply field.")
        }
        return GeneratedCommentReply(
            replyText = reply,
            sentiment = sentiment,
            intent = intent,
            detectedLanguage = detectedLanguage
        )
    }

    suspend fun streamAssistantChat(
        historyMessages: List<AssistantMessage>,
        userPrompt: String,
        category: AssistantToolCategory,
        profile: CreatorProfile?,
        accounts: List<ConnectedAccount>,
        queuedVideos: List<QueuedVideo>,
        recentLogs: List<ActivityLog>,
        attachedBitmap: Bitmap?,
        onDelta: (String) -> Unit
    ): String {
        val primary = createAssistantModel(
            PRIMARY_MODEL,
            ThinkingLevel.LOW,
            profile,
            accounts,
            queuedVideos,
            recentLogs
        )
        val fallback = createAssistantModel(
            FALLBACK_MODEL,
            ThinkingLevel.MINIMAL,
            profile,
            accounts,
            queuedVideos,
            recentLogs
        )

        val chatHistory = historyMessages.takeLast(12).map { msg ->
            val roleStr = if (MessageRole.fromRaw(msg.role) == MessageRole.MODEL) "model" else "user"
            content(role = roleStr) {
                text(msg.content)
            }
        }

        val fullPromptText = "[Mode: ${category.label}] $userPrompt"

        val outgoingContent = content {
            if (attachedBitmap != null) {
                image(scaleBitmapForUpload(attachedBitmap))
            }
            text(fullPromptText)
        }

        return runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(outgoingContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    private fun scaleBitmapForUpload(bitmap: Bitmap, maxDim: Int = 1024): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
