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
 * REST client mirroring all Part 6 /api/family/... endpoints (familyRoutes.ts).
 */
class FamilyApiClient(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    private suspend fun post(path: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, path))
                .post(body.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) JSONObject() else JSONObject(raw)
            }
        }.getOrNull()
    }

    private suspend fun patch(path: String, body: JSONObject): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, path))
                .patch(body.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, path))
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun createFamily(body: JSONObject) = post("/api/family", body)
    suspend fun updateFamily(familyId: String, body: JSONObject) = patch("/api/family/$familyId", body)
    suspend fun inviteMembers(familyId: String, userIds: List<String>) =
        post("/api/family/$familyId/invites", JSONObject().put("userIds", JSONArray(userIds)))
    suspend fun respondInvite(inviteId: String, accept: Boolean) =
        post("/api/family/invites/$inviteId/respond", JSONObject().put("accept", accept))
    suspend fun joinByCode(code: String) =
        post("/api/family/join", JSONObject().put("code", code))
    suspend fun reviewRequest(familyId: String, userId: String, approve: Boolean) =
        post("/api/family/$familyId/requests/$userId", JSONObject().put("approve", approve))
    suspend fun reviewAllRequests(familyId: String, approve: Boolean) =
        post("/api/family/$familyId/requests/bulk", JSONObject().put("approve", approve))
    suspend fun updateRole(familyId: String, userId: String, role: String) =
        patch("/api/family/$familyId/members/$userId/role", JSONObject().put("role", role))
    suspend fun updateRelationTag(familyId: String, userId: String, tag: String) =
        patch("/api/family/$familyId/members/$userId/relation", JSONObject().put("relationTag", tag))
    suspend fun removeMember(familyId: String, userId: String) =
        delete("/api/family/$familyId/members/$userId")
    suspend fun allowRejoin(familyId: String, userId: String) =
        post("/api/family/$familyId/members/$userId/allow-rejoin", JSONObject())
    suspend fun transferOwnership(familyId: String, newOwnerId: String) =
        post("/api/family/$familyId/transfer-ownership", JSONObject().put("newOwnerId", newOwnerId))
    suspend fun leaveFamily(familyId: String) =
        post("/api/family/$familyId/leave", JSONObject())
    suspend fun deleteFamily(familyId: String) =
        delete("/api/family/$familyId")
    suspend fun muteFamily(familyId: String, seconds: Long?) =
        patch("/api/family/$familyId/mute", JSONObject().put("seconds", seconds ?: 0L))
    suspend fun resetInviteLink(familyId: String) =
        post("/api/family/$familyId/invite-link/reset", JSONObject())
    suspend fun setInviteLinkEnabled(familyId: String, enabled: Boolean) =
        patch("/api/family/$familyId/invite-link", JSONObject().put("enabled", enabled))
    suspend fun sendMessage(familyId: String, body: JSONObject) =
        post("/api/family/$familyId/messages", body)
    suspend fun reactMessage(familyId: String, messageId: String, emoji: String) =
        post("/api/family/$familyId/messages/$messageId/react", JSONObject().put("emoji", emoji))
    suspend fun pinMessage(familyId: String, messageId: String, pin: Boolean) =
        post("/api/family/$familyId/messages/$messageId/pin", JSONObject().put("pin", pin))
    suspend fun deleteMessage(familyId: String, messageId: String) =
        delete("/api/family/$familyId/messages/$messageId")
    suspend fun markRead(familyId: String, messageId: String) =
        post("/api/family/$familyId/messages/$messageId/read", JSONObject())
    suspend fun reportFamily(familyId: String, body: JSONObject) =
        post("/api/family/$familyId/report", body)
}
