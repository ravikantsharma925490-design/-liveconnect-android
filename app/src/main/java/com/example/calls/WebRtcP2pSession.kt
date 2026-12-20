package com.example.calls

import android.content.Context
import android.util.Log
import com.example.config.ApiConfig
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.NetworkQuality
import com.example.security.CryptoUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Configurable STUN / TURN ICE configuration for 1-to-1 peer-to-peer WebRTC calls.
 * Fetches ephemeral TURN credentials securely from the configured backend — never hardcodes secrets.
 */
data class IceServerConfig(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

object WebRtcIceConfig {
    val DEFAULT_STUN_SERVERS: List<IceServerConfig> = listOf(
        IceServerConfig(listOf("stun:stun.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun1.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun2.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun3.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun4.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun.cloudflare.com:3478")),
        IceServerConfig(listOf("stun:stun.services.mozilla.com"))
    )

    @Volatile
    private var customTurnServers: List<IceServerConfig> = emptyList()

    @Volatile
    private var lastFetchAtMs: Long = 0L

    private const val TURN_CACHE_TTL_MS = 10 * 60 * 1000L

    fun configureTurnServers(turnServers: List<IceServerConfig>) {
        customTurnServers = turnServers
    }

    fun activeIceServers(): List<IceServerConfig> = DEFAULT_STUN_SERVERS + customTurnServers

    /**
     * Fetches ephemeral TURN ICE servers from the backend endpoint (`/api/webrtc/turn`).
     * Fails gracefully to STUN-only when offline or unconfigured.
     */
    suspend fun fetchTurnServersFromBackend(
        context: Context,
        bearerToken: String?,
        force: Boolean = false
    ): List<IceServerConfig> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && customTurnServers.isNotEmpty() && (now - lastFetchAtMs) < TURN_CACHE_TTL_MS) {
            return@withContext activeIceServers()
        }
        runCatching {
            val url = URL(ApiConfig.endpoint(context, "/api/webrtc/turn"))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("Accept", "application/json")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val arr = json.optJSONArray("iceServers") ?: return@runCatching
                val parsed = mutableListOf<IceServerConfig>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val urls = mutableListOf<String>()
                    val singleUrl = obj.optString("urls").takeIf { it.isNotBlank() && !it.startsWith("[") }
                    if (singleUrl != null) {
                        urls.add(singleUrl)
                    } else {
                        val urlArr = obj.optJSONArray("urls")
                        if (urlArr != null) {
                            for (j in 0 until urlArr.length()) {
                                val u = urlArr.optString(j)
                                if (u.isNotBlank()) urls.add(u)
                            }
                        }
                    }
                    if (urls.isNotEmpty()) {
                        parsed.add(
                            IceServerConfig(
                                urls = urls,
                                username = obj.optString("username").takeIf { it.isNotBlank() },
                                credential = obj.optString("credential").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                if (parsed.isNotEmpty()) {
                    customTurnServers = parsed
                    lastFetchAtMs = now
                }
            } finally {
                conn.disconnect()
            }
        }.onFailure {
            Log.d("WebRtcIceConfig", "TURN fetch skipped (using STUN fallback): ${it.message}")
        }
        activeIceServers()
    }
}

/**
 * Android counterpart of WebRTCP2PSession (src/lib/webrtc/p2p-session.ts).
 * Coordinates 1-to-1 SDP offer/answer and ICE candidate exchange via Firestore
 * (calls/{callId} + ice_candidates subcollection) with network-quality reporting.
 */
class WebRtcP2pSession(
    private val context: Context,
    private val callId: String,
    private val callerId: String,
    private val calleeId: String,
    private val localUserId: String,
    private val onRemoteOffer: (String) -> Unit = {},
    private val onRemoteAnswer: (String) -> Unit = {},
    private val onRemoteIceCandidate: (sdpMid: String?, sdpMLineIndex: Int, candidate: String) -> Unit = { _, _, _ -> },
    private val onNetworkQuality: (NetworkQuality) -> Unit = {}
) {
    private var iceListener: ListenerRegistration? = null
    private var isClosed = false
    private val seenCandidateIds = HashSet<String>()
    private val iceServers = WebRtcIceConfig.activeIceServers()

    val iceServerCount: Int get() = iceServers.size

    fun startSignalingListeners() {
        val fs = FirebaseClient.getFirestore(context) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        iceListener = fs.collection(FirestoreCollections.CALLS)
            .document(callId)
            .collection(FirestoreCollections.CALL_ICE_CANDIDATES)
            .addSnapshotListener { snap, _ ->
                if (snap == null || isClosed) return@addSnapshotListener
                for (change in snap.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED) continue
                    val doc = change.document
                    if (!seenCandidateIds.add(doc.id)) continue
                    val senderId = doc.getString("senderId") ?: continue
                    if (senderId == localUserId) continue
                    val candidate = doc.getString("candidate") ?: continue
                    val mid = doc.getString("sdpMid")
                    val mLine = (doc.getLong("sdpMLineIndex") ?: 0L).toInt()
                    onRemoteIceCandidate(mid, mLine, candidate)
                }
            }
        onNetworkQuality(NetworkQuality.GOOD)
    }

    suspend fun publishOfferSdp(offerSdp: String): Unit = withContext(Dispatchers.IO) {
        val fs = FirebaseClient.getFirestore(context) ?: return@withContext
        if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
        runCatching {
            fs.collection(FirestoreCollections.CALLS).document(callId)
                .update(
                    mapOf(
                        "offerSdp" to offerSdp.take(20000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        }.onFailure { Log.w("WebRtcP2pSession", "offerSdp update skipped: ${it.message}") }
    }

    suspend fun publishAnswerSdp(answerSdp: String, calleeDeviceId: String? = null): Unit =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
            val updates = hashMapOf<String, Any>(
                "status" to "accepted",
                "answerSdp" to answerSdp.take(20000),
                "answeredAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!calleeDeviceId.isNullOrBlank()) {
                updates["calleeDeviceId"] = calleeDeviceId.take(128)
            }
            runCatching {
                fs.collection(FirestoreCollections.CALLS).document(callId)
                    .update(updates).await()
            }.onFailure { Log.w("WebRtcP2pSession", "answerSdp update skipped: ${it.message}") }
        }

    suspend fun publishIceCandidate(sdpMid: String?, sdpMLineIndex: Int, candidate: String): Unit =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
            val candId = CryptoUtils.generateId("ice")
            val payload = hashMapOf<String, Any>(
                "id" to candId,
                "callId" to callId,
                "callerId" to callerId,
                "calleeId" to calleeId,
                "senderId" to localUserId,
                "sdpMLineIndex" to sdpMLineIndex,
                "candidate" to candidate,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!sdpMid.isNullOrBlank()) payload["sdpMid"] = sdpMid
            runCatching {
                fs.collection(FirestoreCollections.CALLS)
                    .document(callId)
                    .collection(FirestoreCollections.CALL_ICE_CANDIDATES)
                    .document(candId)
                    .set(payload)
                    .await()
            }
        }

    fun evaluateQualityFromRtt(rttMs: Long, packetLossRatio: Float): NetworkQuality {
        val q = when {
            rttMs < 0 -> NetworkQuality.RECONNECTING
            rttMs <= 160 && packetLossRatio < 0.02f -> NetworkQuality.GOOD
            rttMs <= 380 && packetLossRatio < 0.08f -> NetworkQuality.AVERAGE
            else -> NetworkQuality.POOR
        }
        onNetworkQuality(q)
        return q
    }

    fun notifyRemoteOffer(sdp: String) {
        if (!isClosed) onRemoteOffer(sdp)
    }

    fun notifyRemoteAnswer(sdp: String) {
        if (!isClosed) onRemoteAnswer(sdp)
    }

    fun close() {
        isClosed = true
        iceListener?.remove()
        iceListener = null
    }
}
