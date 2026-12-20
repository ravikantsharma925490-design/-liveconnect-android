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
 * HTTP client wiring all Part 3 social /api endpoints on the configured backend URL.
 * Gracefully returns null/failure when offline or when the remote backend is unreachable
 * so local SQLite + named Firestore sync stay responsive.
 */
class SocialApiClient(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    private fun url(path: String): String = ApiConfig.endpoint(context, path)

    private suspend fun post(path: String, body: JSONObject = JSONObject()): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url(path))
                .post(body.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private suspend fun get(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url(path)).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private suspend fun delete(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url(path)).delete().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    suspend fun searchUsers(query: String): String? =
        get("/api/users/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    suspend fun getPublicProfile(userId: String): String? =
        get("/api/users/$userId/profile")

    suspend fun followUser(targetId: String): String? =
        post("/api/follows/$targetId")

    suspend fun unfollowUser(targetId: String): String? =
        delete("/api/follows/$targetId")

    suspend fun getFollowRequests(): String? =
        get("/api/follows/requests")

    suspend fun acceptFollowRequest(requesterId: String): String? =
        post("/api/follows/requests/$requesterId/accept")

    suspend fun declineFollowRequest(requesterId: String): String? =
        post("/api/follows/requests/$requesterId/decline")

    suspend fun cancelFollowRequest(targetId: String): String? =
        delete("/api/follows/requests/$targetId")

    suspend fun getFollowers(userId: String): String? =
        get("/api/users/$userId/followers")

    suspend fun getFollowing(userId: String): String? =
        get("/api/users/$userId/following")

    suspend fun blockUser(targetId: String, reason: String? = null): String? =
        post("/api/blocks/$targetId", JSONObject().apply { if (!reason.isNullOrBlank()) put("reason", reason) })

    suspend fun unblockUser(targetId: String): String? =
        delete("/api/blocks/$targetId")

    suspend fun getBlockedUsers(): String? =
        get("/api/blocks")

    suspend fun getSuggestions(): String? =
        get("/api/friends/suggestions")

    suspend fun dismissSuggestion(targetId: String): String? =
        post("/api/friends/suggestions/$targetId/dismiss")

    suspend fun matchContacts(phoneHashes: List<String>): String? {
        val arr = JSONArray()
        phoneHashes.forEach { arr.put(it) }
        return post("/api/friends/contacts-match", JSONObject().put("hashes", arr))
    }

    suspend fun updateLocation(country: String?, region: String?, city: String?, source: String): String? =
        post(
            "/api/profile/location",
            JSONObject().apply {
                put("country", country)
                put("region", region)
                put("city", city)
                put("source", source)
            }
        )

    suspend fun toggleFindFriends(enabled: Boolean): String? =
        post("/api/profile/find-friends", JSONObject().put("enabled", enabled))

    suspend fun togglePrivateAccount(isPrivate: Boolean): String? =
        post("/api/profile/privacy", JSONObject().put("isPrivate", isPrivate))

    suspend fun createVerificationRequest(fullName: String, category: String, reason: String, link: String?): String? =
        post(
            "/api/verification-requests",
            JSONObject().apply {
                put("fullName", fullName)
                put("category", category)
                put("reason", reason)
                if (!link.isNullOrBlank()) put("link", link)
            }
        )

    suspend fun getVerificationStatus(): String? =
        get("/api/verification-requests/status")
}
