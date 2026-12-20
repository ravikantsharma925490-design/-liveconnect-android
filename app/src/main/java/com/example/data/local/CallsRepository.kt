package com.example.data.local

import android.content.Context
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.CallRecord
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.MUTUAL_FOLLOW_LOCK_MESSAGE
import com.example.data.model.canChatOrCall
import com.example.data.remote.CallsAndNotificationsApiClient
import com.example.security.CryptoUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

/**
 * Call signaling & history repository backed by the EXACT existing SQLite tables
 * (`calls`, `deleted_calls`) and Firestore (`calls`, `users/{id}/deleted_calls`).
 * Enforces mutual follow, block checks, busy checks, and terminal-state locks.
 */
class CallsRepository(
    private val context: Context,
    private val socialRepo: SocialRepository,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = CallsAndNotificationsApiClient(context, tokenProvider)
    private val prefs = context.getSharedPreferences("liveconnect_call_device", Context.MODE_PRIVATE)
    val deviceId: String = prefs.getString("device_id", null)?.takeIf { it.isNotBlank() }
        ?: CryptoUtils.generateId("and").also { prefs.edit().putString("device_id", it).apply() }

    private fun nowIso(): String = Instant.now().toString()
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    suspend fun startCall(
        callerId: String,
        calleeId: String,
        callType: CallType,
        callerDisplayName: String,
        callerUsername: String,
        callerAvatarUrl: String?
    ): Result<CallRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val relation = socialRepo.getFollowRelation(callerId, calleeId)
            require(canChatOrCall(callerId, calleeId, relation)) { MUTUAL_FOLLOW_LOCK_MESSAGE }

            // Busy check: if callee is already in a non-terminal call locally
            val db = dbHelper.writableDatabase
            val busy = db.rawQuery(
                """SELECT 1 FROM calls
                   WHERE (caller_id = ? OR callee_id = ?)
                     AND status IN ('calling', 'ringing', 'accepted', 'connected')
                   LIMIT 1""",
                arrayOf(calleeId, calleeId)
            ).use { it.moveToFirst() }
            require(!busy) { "User is busy" }

            val peer = socialRepo.getPublicProfileCard(callerId, calleeId)
            val callId = CryptoUtils.generateId("call")
            val roomName = "lc_${CryptoUtils.sha256Hex("$callId:$callerId:$calleeId").take(18)}"
            val now = nowIso()

            db.execSQL(
                """INSERT INTO calls
                   (id, caller_id, callee_id, call_type, status, room_name, caller_device_id, callee_device_id,
                    started_at, answered_at, ended_at, created_at, updated_at)
                   VALUES (?, ?, ?, ?, 'calling', ?, ?, NULL, ?, NULL, NULL, ?, ?)""",
                arrayOf<Any>(callId, callerId, calleeId, callType.wire, roomName, deviceId, now, now, now)
            )

            // Sync to Firestore matching isValidCall exactly
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val payload = hashMapOf<String, Any>(
                    "id" to callId,
                    "callerId" to callerId,
                    "calleeId" to calleeId,
                    "callerDeviceId" to deviceId.take(128),
                    "callerDisplayName" to callerDisplayName.take(80),
                    "callerUsername" to callerUsername.take(32),
                    "callType" to callType.wire,
                    "status" to CallStatus.CALLING.wire,
                    "roomName" to roomName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!callerAvatarUrl.isNullOrBlank()) payload["callerAvatarUrl"] = callerAvatarUrl.take(1024)
                if (peer != null) {
                    payload["calleeDisplayName"] = peer.displayName.take(80)
                    payload["calleeUsername"] = peer.username.take(32)
                    if (!peer.avatarUrl.isNullOrBlank()) {
                        payload["calleeAvatarUrl"] = peer.avatarUrl.take(1024)
                    }
                }
                runCatching {
                    fs.collection(FirestoreCollections.CALLS).document(callId).set(payload).await()
                }
            }

            api.startCall(callId, calleeId, callType.wire, roomName)

            CallRecord(
                id = callId,
                callerId = callerId,
                calleeId = calleeId,
                peerUserId = calleeId,
                peerDisplayName = peer?.displayName ?: "LiveConnect User",
                peerUsername = peer?.username.orEmpty(),
                peerAvatarUrl = peer?.avatarUrl,
                peerIsVerified = peer?.isVerified == true,
                callType = callType,
                status = CallStatus.CALLING,
                isOutgoing = true,
                roomName = roomName,
                startedAt = now
            )
        }
    }

    /**
     * Upserts a remote Firestore call snapshot into local SQLite so outgoing/incoming history
     * updates in real time across devices.
     */
    suspend fun upsertCallFromRemote(
        callId: String,
        callerId: String,
        calleeId: String,
        callType: CallType,
        status: CallStatus,
        roomName: String,
        callerDeviceId: String?,
        calleeDeviceId: String?,
        startedAtIso: String,
        answeredAtIso: String?,
        endedAtIso: String?,
        peerUserId: String,
        peerDisplayName: String?,
        peerUsername: String?,
        peerAvatarUrl: String?
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        db.execSQL(
            """INSERT OR REPLACE INTO calls
               (id, caller_id, callee_id, call_type, status, room_name, caller_device_id, callee_device_id,
                started_at, answered_at, ended_at, created_at, updated_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any?>(
                callId, callerId, calleeId, callType.wire, status.wire, roomName,
                callerDeviceId, calleeDeviceId, startedAtIso, answeredAtIso, endedAtIso,
                startedAtIso, now
            )
        )
        if (!peerDisplayName.isNullOrBlank() || !peerUsername.isNullOrBlank()) {
            val hasRow = db.rawQuery("SELECT 1 FROM profiles WHERE id = ? LIMIT 1", arrayOf(peerUserId))
                .use { it.moveToFirst() }
            if (!hasRow) {
                db.execSQL(
                    """INSERT OR IGNORE INTO profiles
                       (id, display_name, username, avatar_url, is_online, is_verified, updated_at)
                       VALUES (?, ?, ?, ?, 0, 0, ?)""",
                    arrayOf<Any?>(
                        peerUserId,
                        peerDisplayName ?: "LiveConnect User",
                        peerUsername.orEmpty(),
                        peerAvatarUrl,
                        now
                    )
                )
            }
        }
    }

    suspend fun markDeletedLocally(userId: String, callId: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO deleted_calls (user_id, call_id, deleted_at) VALUES (?, ?, ?)",
            arrayOf(userId, callId, nowIso())
        )
    }

    /**
     * Updates call status respecting terminal-state lock: once ended/rejected/cancelled/missed/failed,
     * no further state transitions are permitted.
     */
    suspend fun updateCallStatus(
        callId: String,
        newStatus: CallStatus,
        actorId: String
    ): Boolean = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val currentRaw = db.rawQuery("SELECT status FROM calls WHERE id = ?", arrayOf(callId))
            .use { if (it.moveToFirst()) it.getString(0) else null }
        if (currentRaw != null && CallStatus.fromWire(currentRaw).isTerminal) {
            return@withContext false
        }

        val now = nowIso()
        if (currentRaw != null) {
            when {
                newStatus == CallStatus.ACCEPTED || newStatus == CallStatus.CONNECTED -> {
                    db.execSQL(
                        "UPDATE calls SET status = ?, callee_device_id = ?, answered_at = COALESCE(answered_at, ?), updated_at = ? WHERE id = ?",
                        arrayOf(newStatus.wire, deviceId, now, now, callId)
                    )
                }
                newStatus.isTerminal -> {
                    db.execSQL(
                        "UPDATE calls SET status = ?, ended_at = ?, updated_at = ? WHERE id = ?",
                        arrayOf(newStatus.wire, now, now, callId)
                    )
                }
                else -> {
                    db.execSQL(
                        "UPDATE calls SET status = ?, updated_at = ? WHERE id = ?",
                        arrayOf(newStatus.wire, now, callId)
                    )
                }
            }
        }

        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            val updates = hashMapOf<String, Any>(
                "status" to newStatus.wire,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == CallStatus.ACCEPTED || newStatus == CallStatus.CONNECTED) {
                updates["answeredAt"] = FieldValue.serverTimestamp()
                updates["calleeDeviceId"] = deviceId.take(128)
            }
            if (newStatus.isTerminal) {
                updates["endedBy"] = actorId
                updates["endedAt"] = FieldValue.serverTimestamp()
            }
            runCatching {
                fs.collection(FirestoreCollections.CALLS).document(callId).update(updates).await()
            }
        }

        api.updateCallStatus(callId, newStatus.wire)
        true
    }

    suspend fun listCallHistory(currentUserId: String, query: String = ""): List<CallRecord> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val list = ArrayList<CallRecord>()
            db.rawQuery(
                """SELECT c.id, c.caller_id, c.callee_id, c.call_type, c.status, c.room_name,
                          c.started_at, c.answered_at, c.ended_at,
                          p.display_name, p.username, p.avatar_url, p.is_verified
                   FROM calls c
                   LEFT JOIN deleted_calls dc ON dc.user_id = ? AND dc.call_id = c.id
                   LEFT JOIN profiles p ON p.id = CASE WHEN c.caller_id = ? THEN c.callee_id ELSE c.caller_id END
                   WHERE (c.caller_id = ? OR c.callee_id = ?) AND dc.call_id IS NULL
                   ORDER BY c.started_at DESC
                   LIMIT 200""",
                arrayOf(currentUserId, currentUserId, currentUserId, currentUserId)
            ).use { c ->
                while (c.moveToNext()) {
                    val callerId = c.getString(1)
                    val calleeId = c.getString(2)
                    val isOutgoing = callerId == currentUserId
                    val answeredAt = c.getString(7)?.takeIf { it.isNotBlank() }
                    val endedAt = c.getString(8)?.takeIf { it.isNotBlank() }
                    val durationSec = if (answeredAt != null && endedAt != null) {
                        runCatching {
                            Duration.between(Instant.parse(answeredAt), Instant.parse(endedAt)).seconds.toInt().coerceAtLeast(0)
                        }.getOrDefault(0)
                    } else 0
                    val rec = CallRecord(
                        id = c.getString(0),
                        callerId = callerId,
                        calleeId = calleeId,
                        peerUserId = if (isOutgoing) calleeId else callerId,
                        peerDisplayName = c.getString(9) ?: "LiveConnect User",
                        peerUsername = c.getString(10).orEmpty(),
                        peerAvatarUrl = c.getString(11),
                        peerIsVerified = c.getInt(12) == 1,
                        callType = CallType.fromWire(c.getString(3)),
                        status = CallStatus.fromWire(c.getString(4)),
                        isOutgoing = isOutgoing,
                        roomName = c.getString(5).orEmpty(),
                        startedAt = c.getString(6).orEmpty(),
                        answeredAt = answeredAt,
                        endedAt = endedAt,
                        durationSec = durationSec
                    )
                    list.add(rec)
                }
            }
            val cleanQ = query.trim().lowercase()
            if (cleanQ.isEmpty()) list
            else list.filter {
                it.peerDisplayName.lowercase().contains(cleanQ) ||
                    it.peerUsername.lowercase().contains(cleanQ) ||
                    it.callType.label.lowercase().contains(cleanQ)
            }
        }

    suspend fun deleteCallForMe(userId: String, callId: String): Unit = withContext(Dispatchers.IO) {
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO deleted_calls (user_id, call_id, deleted_at) VALUES (?, ?, ?)",
            arrayOf(userId, callId, now)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_DELETED_CALLS)
                    .document(callId)
                    .set(mapOf("callId" to callId, "deletedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
        }
        api.deleteCallForMe(callId)
    }

    suspend fun clearAllCallsForMe(userId: String): Unit = withContext(Dispatchers.IO) {
        val history = listCallHistory(userId)
        val now = nowIso()
        val db = dbHelper.writableDatabase
        val fs = FirebaseClient.getFirestore(context)
        val signedIn = fs != null && isFirebaseSignedIn()
        for (rec in history) {
            db.execSQL(
                "INSERT OR REPLACE INTO deleted_calls (user_id, call_id, deleted_at) VALUES (?, ?, ?)",
                arrayOf(userId, rec.id, now)
            )
            if (signedIn && fs != null) {
                runCatching {
                    fs.collection(FirestoreCollections.USERS)
                        .document(userId)
                        .collection(FirestoreCollections.USER_DELETED_CALLS)
                        .document(rec.id)
                        .set(mapOf("callId" to rec.id, "deletedAt" to FieldValue.serverTimestamp()))
                        .await()
                }
            }
        }
        api.clearAllCallsForMe()
    }
}
