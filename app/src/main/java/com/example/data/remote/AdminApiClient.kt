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
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * REST client mirroring /api/admin/... and user-side moderation/support/official endpoints.
 * Falls back cleanly when the remote backend is unreachable so local SQLite + Firestore remain consistent.
 */
class AdminApiClient(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    private suspend fun post(path: String, body: JSONObject, extraHeader: Pair<String, String>? = null): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = Request.Builder()
                    .url(ApiConfig.endpoint(context, path))
                    .post(body.toString().toRequestBody(jsonType))
                if (extraHeader != null) builder.header(extraHeader.first, extraHeader.second)
                client.newCall(builder.build()).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }

    suspend fun sendModerationEmail(to: String, subject: String, html: String, adminToken: String?) =
        post(
            "/api/admin/moderation/email",
            JSONObject().put("to", to).put("subject", subject).put("html", html),
            adminToken?.let { "X-Admin-Token" to it }
        )

    suspend fun syncModerationAction(userId: String, body: JSONObject, adminToken: String?) =
        post("/api/admin/users/$userId/moderate", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncReportAction(reportId: String, body: JSONObject, adminToken: String?) =
        post("/api/admin/reports/$reportId/action", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncFamilySuspend(familyId: String, body: JSONObject, adminToken: String?) =
        post("/api/admin/families/$familyId/suspend", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncAppealDecision(appealId: String, body: JSONObject, adminToken: String?) =
        post("/api/admin/appeals/$appealId/decide", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncTicketCreate(body: JSONObject) = post("/api/support/tickets", body)
    suspend fun syncTicketReply(ticketId: String, body: JSONObject, adminToken: String? = null) =
        post(
            if (adminToken != null) "/api/admin/tickets/$ticketId/reply" else "/api/support/tickets/$ticketId/reply",
            body,
            adminToken?.let { "X-Admin-Token" to it }
        )

    suspend fun syncOfficialMessage(body: JSONObject, adminToken: String?) =
        post("/api/admin/official-messages", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncVerificationDecision(requestId: String, body: JSONObject, adminToken: String?) =
        post("/api/admin/verifications/$requestId/decide", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncBannedWord(body: JSONObject, adminToken: String?) =
        post("/api/admin/banned-words", body, adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncAdminRole(userId: String, role: String, adminToken: String?) =
        post("/api/admin/roles", JSONObject().put("userId", userId).put("role", role), adminToken?.let { "X-Admin-Token" to it })

    suspend fun syncAppConfig(key: String, value: String, adminToken: String?) =
        post("/api/admin/settings", JSONObject().put("key", key).put("value", value), adminToken?.let { "X-Admin-Token" to it })
}
