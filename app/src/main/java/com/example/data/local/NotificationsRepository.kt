package com.example.data.local

import android.content.Context
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.NotificationItem
import com.example.data.model.NotificationSettings
import com.example.data.model.NotificationType
import com.example.data.remote.CallsAndNotificationsApiClient
import com.example.security.CryptoUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

/**
 * Notification repository backed by the EXACT existing SQLite `notifications` table
 * and Firestore `users/{id}/notifications`, plus per-user preferences saved in `app_settings`.
 */
class NotificationsRepository(
    private val context: Context,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = CallsAndNotificationsApiClient(context, tokenProvider)
    private fun nowIso(): String = Instant.now().toString()
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    suspend fun listNotifications(userId: String): List<NotificationItem> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val list = ArrayList<NotificationItem>()
        db.rawQuery(
            """SELECT n.id, n.user_id, n.actor_id, n.type, n.title, n.message, n.reference_id,
                      n.is_read, n.created_at, p.display_name, p.username, p.avatar_url
               FROM notifications n
               LEFT JOIN profiles p ON p.id = n.actor_id
               WHERE n.user_id = ?
               ORDER BY n.created_at DESC
               LIMIT 150""",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    NotificationItem(
                        id = c.getString(0),
                        userId = c.getString(1),
                        actorId = c.getString(2),
                        type = NotificationType.fromWire(c.getString(3)),
                        title = c.getString(4).orEmpty(),
                        message = c.getString(5).orEmpty(),
                        referenceId = c.getString(6),
                        isRead = c.getInt(7) == 1,
                        createdAt = c.getString(8).orEmpty(),
                        actorDisplayName = c.getString(9) ?: "LiveConnect",
                        actorUsername = c.getString(10).orEmpty(),
                        actorAvatarUrl = c.getString(11)
                    )
                )
            }
        }
        list
    }

    private suspend fun isBlockedPair(userA: String, userB: String): Boolean {
        if (userA.isBlank() || userB.isBlank() || userA == "system" || userB == "system" || userA == userB) return false
        val localBlocked = dbHelper.readableDatabase.rawQuery(
            """SELECT 1 FROM blocked_users
               WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)
               LIMIT 1""",
            arrayOf(userA, userB, userB, userA)
        ).use { it.moveToFirst() }
        if (localBlocked) return true

        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            val d1 = runCatching {
                fs.collection(FirestoreCollections.BLOCKS).document("${userA}_$userB").get().await().exists()
            }.getOrDefault(false)
            if (d1) return true
            val d2 = runCatching {
                fs.collection(FirestoreCollections.BLOCKS).document("${userB}_$userA").get().await().exists()
            }.getOrDefault(false)
            if (d2) return true
        }
        return false
    }

    suspend fun createNotification(
        userId: String,
        actorId: String,
        type: NotificationType,
        title: String,
        message: String,
        referenceId: String? = null,
        actorDisplayName: String? = null,
        actorUsername: String? = null,
        actorAvatarUrl: String? = null
    ): String = withContext(Dispatchers.IO) {
        if (userId.isBlank() || isBlockedPair(userId, actorId)) return@withContext ""
        val id = CryptoUtils.generateId("ntf")
        val now = nowIso()

        var resolvedDisplayName = actorDisplayName?.takeIf { it.isNotBlank() }
        var resolvedUsername = actorUsername?.takeIf { it.isNotBlank() }
        var resolvedAvatar = actorAvatarUrl?.takeIf { it.isNotBlank() }
        if (actorId != "system" && (resolvedDisplayName == null || resolvedUsername == null || resolvedAvatar == null)) {
            dbHelper.readableDatabase.rawQuery(
                "SELECT display_name, username, avatar_url FROM profiles WHERE id = ? LIMIT 1",
                arrayOf(actorId)
            ).use { c ->
                if (c.moveToFirst()) {
                    if (resolvedDisplayName == null) resolvedDisplayName = c.getString(0)?.takeIf { it.isNotBlank() }
                    if (resolvedUsername == null) resolvedUsername = c.getString(1)?.takeIf { it.isNotBlank() }
                    if (resolvedAvatar == null) resolvedAvatar = c.getString(2)?.takeIf { it.isNotBlank() }
                }
            }
        }

        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO notifications
               (id, user_id, actor_id, type, title, message, reference_id, is_read, created_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)""",
            arrayOf<Any>(id, userId, actorId, type.wire, title.take(160), message.take(1000), referenceId.orEmpty(), now)
        )
        if (type.allowedInFirestore) {
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val payload = hashMapOf<String, Any>(
                    "id" to id,
                    "userId" to userId,
                    "actorId" to actorId,
                    "type" to type.wire,
                    "title" to title.take(160),
                    "message" to message.take(1000),
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (!referenceId.isNullOrBlank()) payload["referenceId"] = referenceId.take(128)
                val safeName = resolvedDisplayName?.take(80)
                val safeUsername = resolvedUsername?.take(32)
                val safeAvatar = resolvedAvatar?.takeIf { !it.startsWith("data:") && it.length <= 1024 }
                // Match firestore.rules line 1056 for family_message_report with actorId == 'system'
                if (!(type == NotificationType.FAMILY_MESSAGE_REPORT && actorId == "system")) {
                    if (!safeName.isNullOrBlank()) payload["actorDisplayName"] = safeName
                    if (!safeUsername.isNullOrBlank()) payload["actorUsername"] = safeUsername
                    if (!safeAvatar.isNullOrBlank()) payload["actorAvatarUrl"] = safeAvatar
                }
                runCatching {
                    fs.collection(FirestoreCollections.USERS)
                        .document(userId)
                        .collection(FirestoreCollections.USER_NOTIFICATIONS)
                        .document(id)
                        .set(payload)
                        .await()
                }
            }
        }
        id
    }

    suspend fun reconcileRemoteNotifications(userId: String, remoteItems: List<NotificationItem>): Unit =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val remoteIds = remoteItems.map { it.id }.toSet()
            // Remove remote-synced Firestore notifications that were deleted remotely while keeping local-only security alerts
            val existingRemoteIds = ArrayList<String>()
            db.rawQuery(
                "SELECT id, type FROM notifications WHERE user_id = ?",
                arrayOf(userId)
            ).use { c ->
                while (c.moveToNext()) {
                    val nid = c.getString(0)
                    val type = NotificationType.fromWire(c.getString(1))
                    if (type.allowedInFirestore && nid !in remoteIds) {
                        existingRemoteIds.add(nid)
                    }
                }
            }
            for (staleId in existingRemoteIds) {
                db.execSQL("DELETE FROM notifications WHERE id = ? AND user_id = ?", arrayOf(staleId, userId))
            }
            for (item in remoteItems) {
                val ts = item.createdAt.ifBlank { nowIso() }
                db.execSQL(
                    """INSERT OR REPLACE INTO notifications
                       (id, user_id, actor_id, type, title, message, reference_id, is_read, created_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    arrayOf<Any>(
                        item.id,
                        userId,
                        item.actorId ?: "system",
                        item.type.wire,
                        item.title.take(160),
                        item.message.take(1000),
                        item.referenceId.orEmpty(),
                        if (item.isRead) 1 else 0,
                        ts
                    )
                )
            }
        }

    suspend fun markRead(userId: String, notificationId: String): Unit = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?",
            arrayOf(notificationId, userId)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_NOTIFICATIONS)
                    .document(notificationId)
                    .update("isRead", true)
                    .await()
            }
        }
        api.markNotificationRead(notificationId)
    }

    suspend fun markAllRead(userId: String): Unit = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE notifications SET is_read = 1 WHERE user_id = ?",
            arrayOf(userId)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                val col = fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_NOTIFICATIONS)
                val unreadDocs = col.whereEqualTo("isRead", false).limit(200).get().await()
                if (!unreadDocs.isEmpty) {
                    val batch = fs.batch()
                    for (doc in unreadDocs.documents) {
                        batch.update(doc.reference, "isRead", true)
                    }
                    batch.commit().await()
                }
            }
        }
        api.markAllNotificationsRead()
    }

    suspend fun deleteNotification(userId: String, notificationId: String): Unit = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "DELETE FROM notifications WHERE id = ? AND user_id = ?",
            arrayOf(notificationId, userId)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_NOTIFICATIONS)
                    .document(notificationId)
                    .delete()
                    .await()
            }
        }
        api.deleteNotification(notificationId)
    }

    suspend fun getSettings(userId: String): NotificationSettings = withContext(Dispatchers.IO) {
        val raw = dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ?",
            arrayOf("notif_settings_$userId")
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return@withContext NotificationSettings()
        runCatching {
            val j = JSONObject(raw)
            NotificationSettings(
                messageSounds = j.optBoolean("messageSounds", true),
                callRingtones = j.optBoolean("callRingtones", true),
                vibration = j.optBoolean("vibration", true),
                pushAlerts = j.optBoolean("pushAlerts", true)
            )
        }.getOrDefault(NotificationSettings())
    }

    suspend fun saveSettings(userId: String, settings: NotificationSettings): Unit = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put("messageSounds", settings.messageSounds)
            .put("callRingtones", settings.callRingtones)
            .put("vibration", settings.vibration)
            .put("pushAlerts", settings.pushAlerts)
            .toString()
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf("notif_settings_$userId", json, userId, nowIso())
        )
        api.saveNotificationSettings(
            settings.messageSounds,
            settings.callRingtones,
            settings.vibration,
            settings.pushAlerts
        )
    }
}
