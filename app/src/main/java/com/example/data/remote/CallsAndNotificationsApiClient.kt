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
 * REST client covering all Part 5 /api endpoints for calls, ICE exchange,
 * call history, notifications, and notification settings.
 */
class CallsAndNotificationsApiClient(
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

    suspend fun startCall(callId: String, calleeId: String, callType: String, roomName: String): JSONObject? =
        post(
            "/api/calls/start",
            JSONObject()
                .put("callId", callId)
                .put("calleeId", calleeId)
                .put("callType", callType)
                .put("roomName", roomName)
        )

    suspend fun updateCallStatus(callId: String, status: String, sdp: String? = null): Boolean =
        patch(
            "/api/calls/$callId/status",
            JSONObject().apply {
                put("status", status)
                if (!sdp.isNullOrBlank()) put("sdp", sdp)
            }
        )

    suspend fun sendIceCandidate(callId: String, sdpMid: String?, sdpMLineIndex: Int, candidate: String): Boolean =
        post(
            "/api/calls/$callId/ice",
            JSONObject()
                .put("sdpMid", sdpMid.orEmpty())
                .put("sdpMLineIndex", sdpMLineIndex)
                .put("candidate", candidate)
        ) != null

    suspend fun deleteCallForMe(callId: String): Boolean = delete("/api/calls/$callId")

    suspend fun clearAllCallsForMe(): Boolean = delete("/api/calls")

    suspend fun markNotificationRead(notificationId: String): Boolean =
        patch("/api/notifications/$notificationId/read", JSONObject().put("isRead", true))

    suspend fun markAllNotificationsRead(): Boolean =
        post("/api/notifications/read-all", JSONObject()) != null

    suspend fun deleteNotification(notificationId: String): Boolean =
        delete("/api/notifications/$notificationId")

    suspend fun saveNotificationSettings(
        messageSounds: Boolean,
        callRingtones: Boolean,
        vibration: Boolean,
        pushAlerts: Boolean
    ): Boolean = patch(
        "/api/notifications/settings",
        JSONObject()
            .put("messageSounds", messageSounds)
            .put("callRingtones", callRingtones)
            .put("vibration", vibration)
            .put("pushAlerts", pushAlerts)
    )

    suspend fun sendPresenceHeartbeat(): Boolean =
        post("/api/presence/heartbeat", JSONObject().put("isOnline", true)) != null

    suspend fun sendPresenceOffline(): Boolean =
        post("/api/presence/offline", JSONObject().put("isOnline", false)) != null
}
