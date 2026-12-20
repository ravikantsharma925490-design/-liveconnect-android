package com.example.data.remote

import android.content.Context
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * HTTP client wiring all Part 4 chat /api endpoints on the configured backend URL.
 * Gracefully degrades to null when offline so local SQLite + named Firestore sync stay instant.
 */
class ChatApiClient(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    private suspend fun get(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(ApiConfig.endpoint(context, path)).get().build())
                .execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }

    private suspend fun post(path: String, body: JSONObject = JSONObject()): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(
                Request.Builder()
                    .url(ApiConfig.endpoint(context, path))
                    .post(body.toString().toRequestBody(jsonType))
                    .build()
            ).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }

    private suspend fun delete(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(ApiConfig.endpoint(context, path)).delete().build())
                .execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }

    suspend fun listConversations() = get("/api/conversations")
    suspend fun createDirect(targetUserId: String) = post("/api/conversations/direct", JSONObject().put("targetUserId", targetUserId))
    suspend fun createGroup(name: String, memberIds: List<String>) = post(
        "/api/conversations/group",
        JSONObject().put("name", name).put("memberIds", JSONArray(memberIds))
    )
    suspend fun getMessages(conversationId: String, cursor: String? = null) =
        get("/api/conversations/$conversationId/messages${if (cursor != null) "?cursor=$cursor" else ""}")
    suspend fun sendMessage(conversationId: String, body: JSONObject) =
        post("/api/conversations/$conversationId/messages", body)
    suspend fun deleteMessage(conversationId: String, messageId: String, forEveryone: Boolean) =
        delete("/api/conversations/$conversationId/messages/$messageId?scope=${if (forEveryone) "everyone" else "me"}")
    suspend fun reactMessage(conversationId: String, messageId: String, emoji: String) =
        post("/api/conversations/$conversationId/messages/$messageId/react", JSONObject().put("emoji", emoji))
    suspend fun pinMessage(conversationId: String, messageId: String?) =
        post("/api/conversations/$conversationId/pin-message", JSONObject().put("messageId", messageId ?: JSONObject.NULL))
    suspend fun markRead(conversationId: String) = post("/api/conversations/$conversationId/read")
    suspend fun setTyping(conversationId: String, isTyping: Boolean) =
        post("/api/conversations/$conversationId/typing", JSONObject().put("isTyping", isTyping))
    suspend fun muteConversation(conversationId: String, seconds: Long?) =
        post("/api/conversations/$conversationId/mute", JSONObject().put("seconds", seconds ?: JSONObject.NULL))
    suspend fun pinConversation(conversationId: String, pinned: Boolean) =
        post("/api/conversations/$conversationId/pin", JSONObject().put("pinned", pinned))
    suspend fun clearConversation(conversationId: String) = post("/api/conversations/$conversationId/clear")
    suspend fun deleteConversation(conversationId: String) = delete("/api/conversations/$conversationId")
    suspend fun setDisappearing(conversationId: String, seconds: Int) =
        post("/api/conversations/$conversationId/disappearing", JSONObject().put("seconds", seconds))
    suspend fun setTheme(conversationId: String, themeId: String) =
        post("/api/conversations/$conversationId/theme", JSONObject().put("themeId", themeId))
    suspend fun setBubbleStyle(bubbleStyle: String) =
        post("/api/profile/bubble-style", JSONObject().put("bubbleStyle", bubbleStyle))
    suspend fun updateGroup(conversationId: String, body: JSONObject) =
        post("/api/conversations/$conversationId/group", body)
}
