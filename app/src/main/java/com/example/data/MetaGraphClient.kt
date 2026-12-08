package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.ConnectedPlatform
import com.example.model.TokenDurability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DiscoveredAccount(
    val platform: ConnectedPlatform,
    val externalId: String,
    val name: String,
    val accessToken: String,
    val durability: TokenDurability
)

data class MetaCommentItem(
    val commentId: String,
    val postId: String,
    val postCaption: String,
    val authorName: String,
    val message: String,
    val alreadyLikedByPage: Boolean
)

data class MetaMessengerItem(
    val messageId: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val messageText: String
)

data class MetaInstagramCommentItem(
    val commentId: String,
    val mediaId: String,
    val mediaCaption: String,
    val username: String,
    val message: String
)

class MetaGraphClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val GRAPH_BASE = "https://graph.facebook.com/v27.0"
    }

    /**
     * Exchanges a short-lived User Access Token + App ID + App Secret for a 60-day Long-Lived User Token,
     * then retrieves ALL managed Facebook Pages (each Page receives a NEVER-EXPIRING Permanent Page Access Token)
     * plus any linked Instagram Business accounts.
     */
    suspend fun exchangeAndDiscoverPages(
        appId: String,
        appSecret: String,
        shortLivedToken: String
    ): List<DiscoveredAccount> = withContext(Dispatchers.IO) {
        val cleanAppId = appId.trim()
        val cleanSecret = appSecret.trim()
        val cleanToken = shortLivedToken.trim()

        val userTokenToUse = if (cleanAppId.isNotEmpty() && cleanSecret.isNotEmpty()) {
            val exchangeUrl = "$GRAPH_BASE/oauth/access_token".toHttpUrl().newBuilder()
                .addQueryParameter("grant_type", "fb_exchange_token")
                .addQueryParameter("client_id", cleanAppId)
                .addQueryParameter("client_secret", cleanSecret)
                .addQueryParameter("fb_exchange_token", cleanToken)
                .build()
            val exchangeJson = executeGet(exchangeUrl.toString())
            exchangeJson.optString("access_token").ifBlank { cleanToken }
        } else {
            cleanToken
        }

        val durability = if (cleanAppId.isNotEmpty() && cleanSecret.isNotEmpty()) {
            TokenDurability.PERMANENT
        } else {
            TokenDurability.LONG_LIVED
        }

        val accountsUrl = "$GRAPH_BASE/me/accounts".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id,name,access_token,instagram_business_account{id,username}")
            .addQueryParameter("limit", "100")
            .addQueryParameter("access_token", userTokenToUse)
            .build()

        val accountsJson = executeGet(accountsUrl.toString())
        val dataArray = accountsJson.optJSONArray("data")
            ?: throw IOException("No Facebook Pages returned by Graph API.")

        val discovered = mutableListOf<DiscoveredAccount>()
        for (i in 0 until dataArray.length()) {
            val pageObj = dataArray.optJSONObject(i) ?: continue
            val pageId = pageObj.optString("id")
            val pageName = pageObj.optString("name", "Facebook Page")
            val pageToken = pageObj.optString("access_token")
            if (pageId.isNotBlank() && pageToken.isNotBlank()) {
                discovered.add(
                    DiscoveredAccount(
                        platform = ConnectedPlatform.FACEBOOK_PAGE,
                        externalId = pageId,
                        name = pageName,
                        accessToken = pageToken,
                        durability = durability
                    )
                )
                val igObj = pageObj.optJSONObject("instagram_business_account")
                val igId = igObj?.optString("id").orEmpty()
                if (igId.isNotBlank()) {
                    val igName = igObj?.optString("username").orEmpty().ifBlank { "$pageName (IG)" }
                    discovered.add(
                        DiscoveredAccount(
                            platform = ConnectedPlatform.INSTAGRAM,
                            externalId = igId,
                            name = igName,
                            accessToken = pageToken,
                            durability = durability
                        )
                    )
                }
            }
        }
        discovered
    }

    suspend fun fetchRecentPageComments(
        pageId: String,
        pageAccessToken: String
    ): List<MetaCommentItem> = withContext(Dispatchers.IO) {
        val url = "$GRAPH_BASE/$pageId/published_posts".toHttpUrl().newBuilder()
            .addQueryParameter(
                "fields",
                "id,message,comments.limit(25){id,from,message,user_likes,created_time}"
            )
            .addQueryParameter("limit", "10")
            .addQueryParameter("access_token", pageAccessToken)
            .build()

        val root = executeGet(url.toString())
        val posts = root.optJSONArray("data") ?: return@withContext emptyList()
        val result = mutableListOf<MetaCommentItem>()

        for (i in 0 until posts.length()) {
            val postObj = posts.optJSONObject(i) ?: continue
            val postId = postObj.optString("id")
            val postMsg = postObj.optString("message", "")
            val commentsWrapper = postObj.optJSONObject("comments") ?: continue
            val commentsArr = commentsWrapper.optJSONArray("data") ?: continue
            for (j in 0 until commentsArr.length()) {
                val cObj = commentsArr.optJSONObject(j) ?: continue
                val cId = cObj.optString("id")
                val cText = cObj.optString("message").trim()
                val fromObj = cObj.optJSONObject("from")
                val fromId = fromObj?.optString("id").orEmpty()
                val fromName = fromObj?.optString("name").orEmpty().ifBlank { "Facebook User" }
                val liked = cObj.optBoolean("user_likes", false)
                // Skip comments authored by the Page itself
                if (cId.isNotBlank() && cText.isNotBlank() && fromId != pageId) {
                    result.add(
                        MetaCommentItem(
                            commentId = cId,
                            postId = postId,
                            postCaption = postMsg,
                            authorName = fromName,
                            message = cText,
                            alreadyLikedByPage = liked
                        )
                    )
                }
            }
        }
        result
    }

    suspend fun likeComment(commentId: String, accessToken: String): Boolean =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("access_token", accessToken)
                .build()
            val req = Request.Builder()
                .url("$GRAPH_BASE/$commentId/likes")
                .post(body)
                .build()
            val json = executeRequest(req)
            json.optBoolean("success", true)
        }

    suspend fun replyToComment(
        commentId: String,
        replyMessage: String,
        accessToken: String
    ): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("message", replyMessage)
            .add("access_token", accessToken)
            .build()
        val req = Request.Builder()
            .url("$GRAPH_BASE/$commentId/comments")
            .post(body)
            .build()
        val json = executeRequest(req)
        json.optString("id", commentId)
    }

    suspend fun uploadVideoToPage(
        context: Context,
        pageId: String,
        pageAccessToken: String,
        videoUri: Uri,
        title: String,
        description: String
    ): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = resolver.query(videoUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "video_upload.mp4"
        val mime = resolver.getType(videoUri) ?: "video/mp4"

        val streamRequestBody = object : RequestBody() {
            override fun contentType() = mime.toMediaType()
            override fun writeTo(sink: BufferedSink) {
                val input = resolver.openInputStream(videoUri)
                    ?: throw IOException("Cannot open selected video file on device.")
                input.use { stream ->
                    sink.writeAll(stream.source())
                }
            }
        }

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("title", title)
            .addFormDataPart("description", description)
            .addFormDataPart("access_token", pageAccessToken)
            .addFormDataPart("source", fileName, streamRequestBody)
            .build()

        val req = Request.Builder()
            .url("https://graph-video.facebook.com/v27.0/$pageId/videos")
            .post(multipart)
            .build()

        val json = executeRequest(req)
        json.optString("id").ifBlank { throw IOException("Upload succeeded without returning video ID.") }
    }

    suspend fun fetchRecentMessengerMessages(
        pageId: String,
        pageAccessToken: String
    ): List<MetaMessengerItem> = withContext(Dispatchers.IO) {
        val url = "$GRAPH_BASE/$pageId/conversations".toHttpUrl().newBuilder()
            .addQueryParameter("platform", "messenger")
            .addQueryParameter(
                "fields",
                "id,participants,messages.limit(3){id,message,from,created_time}"
            )
            .addQueryParameter("limit", "10")
            .addQueryParameter("access_token", pageAccessToken)
            .build()

        val root = executeGet(url.toString())
        val convs = root.optJSONArray("data") ?: return@withContext emptyList()
        val items = mutableListOf<MetaMessengerItem>()

        for (i in 0 until convs.length()) {
            val convObj = convs.optJSONObject(i) ?: continue
            val convId = convObj.optString("id")
            val messagesArr = convObj.optJSONObject("messages")?.optJSONArray("data") ?: continue
            val latestMsg = messagesArr.optJSONObject(0) ?: continue
            val msgId = latestMsg.optString("id")
            val msgText = latestMsg.optString("message").trim()
            val fromObj = latestMsg.optJSONObject("from")
            val fromId = fromObj?.optString("id").orEmpty()
            val fromName = fromObj?.optString("name").orEmpty().ifBlank { "Messenger User" }
            if (msgId.isNotBlank() && msgText.isNotBlank() && fromId.isNotBlank() && fromId != pageId) {
                items.add(
                    MetaMessengerItem(
                        messageId = msgId,
                        conversationId = convId,
                        senderId = fromId,
                        senderName = fromName,
                        messageText = msgText
                    )
                )
            }
        }
        items
    }

    suspend fun sendMessengerReply(
        pageId: String,
        recipientPsid: String,
        replyText: String,
        pageAccessToken: String
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("recipient", JSONObject().apply { put("id", recipientPsid.trim()) })
            put("messaging_type", "RESPONSE")
            put("message", JSONObject().apply { put("text", replyText) })
        }.toString()

        val url = "$GRAPH_BASE/$pageId/messages".toHttpUrl().newBuilder()
            .addQueryParameter("access_token", pageAccessToken)
            .build()
        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val json = executeRequest(req)
        json.optString("message_id", recipientPsid)
    }

    suspend fun fetchRecentInstagramComments(
        igAccountId: String,
        igAccountName: String,
        accessToken: String
    ): List<MetaInstagramCommentItem> = withContext(Dispatchers.IO) {
        val url = "$GRAPH_BASE/$igAccountId/media".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id,caption,comments.limit(15){id,text,username,timestamp}")
            .addQueryParameter("limit", "8")
            .addQueryParameter("access_token", accessToken)
            .build()

        val root = executeGet(url.toString())
        val mediaArr = root.optJSONArray("data") ?: return@withContext emptyList()
        val items = mutableListOf<MetaInstagramCommentItem>()

        for (i in 0 until mediaArr.length()) {
            val mediaObj = mediaArr.optJSONObject(i) ?: continue
            val mediaId = mediaObj.optString("id")
            val mediaCaption = mediaObj.optString("caption", "")
            val commentsArr = mediaObj.optJSONObject("comments")?.optJSONArray("data") ?: continue
            for (j in 0 until commentsArr.length()) {
                val cObj = commentsArr.optJSONObject(j) ?: continue
                val cId = cObj.optString("id")
                val cText = cObj.optString("text").trim()
                val username = cObj.optString("username").trim().ifBlank { "Instagram User" }
                if (cId.isNotBlank() && cText.isNotBlank() && !username.equals(igAccountName, ignoreCase = true)) {
                    items.add(
                        MetaInstagramCommentItem(
                            commentId = cId,
                            mediaId = mediaId,
                            mediaCaption = mediaCaption,
                            username = username,
                            message = cText
                        )
                    )
                }
            }
        }
        items
    }

    suspend fun replyToInstagramComment(
        commentId: String,
        replyMessage: String,
        accessToken: String
    ): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("message", replyMessage)
            .add("access_token", accessToken)
            .build()
        val req = Request.Builder()
            .url("$GRAPH_BASE/$commentId/replies")
            .post(body)
            .build()
        val json = executeRequest(req)
        json.optString("id", commentId)
    }

    suspend fun publishPageTextPost(
        pageId: String,
        pageAccessToken: String,
        message: String,
        linkUrl: String = ""
    ): String = withContext(Dispatchers.IO) {
        val builder = FormBody.Builder()
            .add("message", message.trim())
            .add("access_token", pageAccessToken)
        if (linkUrl.isNotBlank()) {
            builder.add("link", linkUrl.trim())
        }
        val req = Request.Builder()
            .url("$GRAPH_BASE/$pageId/feed")
            .post(builder.build())
            .build()
        val json = executeRequest(req)
        json.optString("id").ifBlank { throw IOException("Post published without returning post ID.") }
    }

    suspend fun publishPagePhotoPost(
        context: Context,
        pageId: String,
        pageAccessToken: String,
        imageUri: Uri,
        caption: String
    ): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = resolver.query(imageUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: "post_photo.jpg"
        val mime = resolver.getType(imageUri) ?: "image/jpeg"

        val streamBody = object : RequestBody() {
            override fun contentType() = mime.toMediaType()
            override fun writeTo(sink: BufferedSink) {
                val input = resolver.openInputStream(imageUri)
                    ?: throw IOException("Cannot open selected photo on device.")
                input.use { stream -> sink.writeAll(stream.source()) }
            }
        }

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("caption", caption.trim())
            .addFormDataPart("access_token", pageAccessToken)
            .addFormDataPart("source", fileName, streamBody)
            .build()

        val req = Request.Builder()
            .url("$GRAPH_BASE/$pageId/photos")
            .post(multipart)
            .build()
        val json = executeRequest(req)
        json.optString("post_id").ifBlank {
            json.optString("id").ifBlank { throw IOException("Photo post published without returning ID.") }
        }
    }

    suspend fun sendWhatsAppTextMessage(
        phoneNumberId: String,
        accessToken: String,
        recipientPhoneE164: String,
        text: String
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("messaging_product", "whatsapp")
            put("to", recipientPhoneE164.trim())
            put("type", "text")
            put("text", JSONObject().apply { put("body", text) })
        }.toString()

        val req = Request.Builder()
            .url("$GRAPH_BASE/$phoneNumberId/messages")
            .addHeader("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val json = executeRequest(req)
        json.optJSONArray("messages")?.optJSONObject(0)?.optString("id") ?: "sent"
    }

    private fun executeGet(url: String): JSONObject {
        val req = Request.Builder().url(url).get().build()
        return executeRequest(req)
    }

    private fun executeRequest(request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!response.isSuccessful) {
                val errMsg = json?.optJSONObject("error")?.optString("message")
                    ?: raw.ifBlank { "HTTP ${response.code}" }
                throw IOException("Meta API Error (${response.code}): $errMsg")
            }
            return json ?: JSONObject()
        }
    }
}
