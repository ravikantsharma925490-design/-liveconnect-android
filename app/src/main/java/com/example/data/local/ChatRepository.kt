package com.example.data.local

import android.content.Context
import android.database.Cursor
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.ChatMessage
import com.example.data.model.ConversationItem
import com.example.data.model.ConversationMember
import com.example.data.model.DELETED_TOMBSTONE
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.SharedMediaItem
import com.example.data.model.TypingUser
import com.example.data.model.canChatOrCall
import com.example.data.remote.ChatApiClient
import com.example.security.CryptoUtils
import com.example.ui.chat.ChatBubbles
import com.example.ui.chat.ChatThemes
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Full Chat repository backed by the EXACT existing SQLite tables
 * (conversations, conversation_members, deleted_conversations, messages, message_reads,
 * deleted_messages, notifications, profiles, app_settings)
 * and synced with Firestore (conversations/members/typing, users/{id}/inbox/messages).
 */
class ChatRepository(
    private val context: Context,
    private val socialRepo: SocialRepository,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = ChatApiClient(context, tokenProvider)
    private fun nowIso(): String = Instant.now().toString()
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    // -------------------------------------------------------------------------
    // Per-user "Delete for me" & active bubble_style (uses existing app_settings)
    // -------------------------------------------------------------------------

    private fun deletedForMeSet(userId: String): MutableSet<String> {
        val key = "deleted_for_me_$userId"
        val raw = dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ?", arrayOf(key)
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return HashSet()
        return runCatching {
            val arr = JSONArray(raw)
            HashSet<String>().apply { for (i in 0 until arr.length()) add(arr.getString(i)) }
        }.getOrDefault(HashSet())
    }

    private fun saveDeletedForMeSet(userId: String, set: Set<String>) {
        val key = "deleted_for_me_$userId"
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf(key, arr.toString(), userId, nowIso())
        )
    }

    suspend fun getMyBubbleStyle(userId: String): String = withContext(Dispatchers.IO) {
        val fromProfile = dbHelper.readableDatabase.rawQuery(
            "SELECT bubble_style FROM profiles WHERE id = ?", arrayOf(userId)
        ).use {
            if (it.moveToFirst()) it.getString(0)?.takeIf { s -> ChatBubbles.isValidId(s) }
            else null
        }
        if (fromProfile != null) return@withContext fromProfile
        dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ? LIMIT 1", arrayOf("chat_bubble_style_$userId")
        ).use {
            if (it.moveToFirst()) it.getString(0)?.takeIf { s -> ChatBubbles.isValidId(s) } ?: ChatBubbles.DEFAULT_ID
            else ChatBubbles.DEFAULT_ID
        }
    }

    suspend fun setMyBubbleStyle(userId: String, bubbleStyle: String): Unit = withContext(Dispatchers.IO) {
        val validated = if (ChatBubbles.isValidId(bubbleStyle)) bubbleStyle else ChatBubbles.DEFAULT_ID
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            "UPDATE profiles SET bubble_style = ?, updated_at = ? WHERE id = ?",
            arrayOf(validated, now, userId)
        )
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf("chat_bubble_style_$userId", validated, userId, now)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.PUBLIC_PROFILES).document(userId)
                    .set(
                        mapOf("bubbleStyle" to validated, "isPublic" to true, "updatedAt" to FieldValue.serverTimestamp()),
                        SetOptions.merge()
                    )
                    .await()
            }
        }
        api.setBubbleStyle(validated)
    }

    // -------------------------------------------------------------------------
    // Disappearing Messages Cleanup
    // -------------------------------------------------------------------------

    fun purgeExpiredMessages() {
        val now = nowIso()
        runCatching {
            dbHelper.writableDatabase.execSQL(
                "DELETE FROM messages WHERE expires_at IS NOT NULL AND expires_at != '' AND expires_at <= ?",
                arrayOf(now)
            )
        }
    }

    // -------------------------------------------------------------------------
    // Conversations List & Creation
    // -------------------------------------------------------------------------

    suspend fun listConversations(userId: String): List<ConversationItem> = withContext(Dispatchers.IO) {
        purgeExpiredMessages()
        val db = dbHelper.readableDatabase
        val list = ArrayList<ConversationItem>()
        db.rawQuery(
            """SELECT c.id, c.type, c.name, c.description, c.avatar_url, c.owner_id,
                      c.pinned_message_id, c.disappearing_seconds, c.theme_id, c.created_at, c.updated_at,
                      cm.role, cm.is_pinned, cm.pinned_at, cm.muted_until, cm.is_muted_always, cm.cleared_at
               FROM conversation_members cm
               INNER JOIN conversations c ON c.id = cm.conversation_id
               LEFT JOIN deleted_conversations dc ON dc.user_id = cm.user_id AND dc.conversation_id = cm.conversation_id
               WHERE cm.user_id = ? AND dc.conversation_id IS NULL
               ORDER BY cm.is_pinned DESC, COALESCE(cm.pinned_at, '') DESC, c.updated_at DESC""",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                val convId = c.getString(0)
                val type = c.getString(1)
                val rawName = c.getString(2).orEmpty()
                val description = c.getString(3).orEmpty()
                val rawAvatar = c.getString(4)
                val ownerId = c.getString(5).orEmpty()
                val pinnedMsgId = c.getString(6)
                val disappearing = c.getInt(7)
                val themeId = c.getString(8)?.takeIf { it.isNotBlank() } ?: "default"
                val createdAt = c.getString(9).orEmpty()
                val updatedAt = c.getString(10).orEmpty()
                val myRole = c.getString(11) ?: "member"
                val isPinned = c.getInt(12) == 1
                val pinnedAt = c.getString(13)
                val mutedUntil = c.getString(14)
                val isMutedAlways = c.getInt(15) == 1
                val clearedAt = c.getString(16)

                val memberCount = db.rawQuery(
                    "SELECT COUNT(*) FROM conversation_members WHERE conversation_id = ?",
                    arrayOf(convId)
                ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

                var title = rawName.ifBlank { "Group Chat" }
                var username = ""
                var avatarUrl = rawAvatar
                var otherId: String? = null
                var isVerified = false
                var isOnline = false
                var lastSeen = ""

                if (type == "direct") {
                    db.rawQuery(
                        """SELECT p.id, p.display_name, p.username, p.avatar_url, p.is_verified, p.is_online, p.last_seen
                           FROM conversation_members m2
                           INNER JOIN profiles p ON p.id = m2.user_id
                           WHERE m2.conversation_id = ? AND m2.user_id != ? LIMIT 1""",
                        arrayOf(convId, userId)
                    ).use { mc ->
                        if (mc.moveToFirst()) {
                            otherId = mc.getString(0)
                            title = mc.getString(1).orEmpty()
                            username = mc.getString(2).orEmpty()
                            avatarUrl = mc.getString(3)
                            isVerified = mc.getInt(4) == 1
                            lastSeen = mc.getString(6).orEmpty()
                            isOnline = com.example.social.PresenceFormatter.isEffectivelyOnline(
                                isOnline = mc.getInt(5) == 1,
                                lastSeenIso = lastSeen
                            )
                        }
                    }
                }

                // Last message preview (respects cleared_at)
                val lastQuery = if (!clearedAt.isNullOrBlank()) {
                    db.rawQuery(
                        """SELECT content, sender_id, media_type, created_at FROM messages
                           WHERE conversation_id = ? AND created_at > ?
                           ORDER BY created_at DESC LIMIT 1""",
                        arrayOf(convId, clearedAt)
                    )
                } else {
                    db.rawQuery(
                        """SELECT content, sender_id, media_type, created_at FROM messages
                           WHERE conversation_id = ?
                           ORDER BY created_at DESC LIMIT 1""",
                        arrayOf(convId)
                    )
                }
                var lastText = ""
                var lastSender: String? = null
                var lastAt = updatedAt
                lastQuery.use { lc ->
                    if (lc.moveToFirst()) {
                        val content = lc.getString(0).orEmpty()
                        lastSender = lc.getString(1)
                        val mType = lc.getString(2)
                        lastAt = lc.getString(3) ?: updatedAt
                        lastText = when (mType) {
                            "image" -> "📷 Photo"
                            "audio" -> "🎤 Voice message"
                            "document" -> "📄 Document"
                            "sticker" -> "Sticker: $content"
                            else -> content
                        }
                    }
                }

                val unread = if (!clearedAt.isNullOrBlank()) {
                    db.rawQuery(
                        """SELECT COUNT(*) FROM messages m
                           WHERE m.conversation_id = ? AND m.sender_id != ? AND m.is_read = 0 AND m.created_at > ?""",
                        arrayOf(convId, userId, clearedAt)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                } else {
                    db.rawQuery(
                        """SELECT COUNT(*) FROM messages m
                           WHERE m.conversation_id = ? AND m.sender_id != ? AND m.is_read = 0""",
                        arrayOf(convId, userId)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                }

                list.add(
                    ConversationItem(
                        id = convId,
                        type = type,
                        title = title,
                        username = username,
                        description = description,
                        avatarUrl = avatarUrl,
                        ownerId = ownerId,
                        otherUserId = otherId,
                        isVerified = isVerified,
                        isOnline = isOnline,
                        lastSeen = lastSeen,
                        lastMessageText = lastText,
                        lastMessageSenderId = lastSender,
                        lastMessageAt = lastAt,
                        unreadCount = unread,
                        isPinned = isPinned,
                        pinnedAt = pinnedAt,
                        isMutedAlways = isMutedAlways,
                        mutedUntil = mutedUntil,
                        clearedAt = clearedAt,
                        pinnedMessageId = pinnedMsgId,
                        disappearingSeconds = disappearing,
                        themeId = themeId,
                        myRole = myRole,
                        memberCount = memberCount,
                        createdAt = createdAt,
                        updatedAt = updatedAt
                    )
                )
            }
        }
        list.sortedWith(
            compareByDescending<ConversationItem> { it.isPinned }
                .thenByDescending { it.pinnedAt.orEmpty() }
                .thenByDescending { it.lastMessageAt.ifBlank { it.updatedAt } }
        )
    }

    /**
     * Starts or opens a direct chat ONLY when mutual follow is active (canChatOrCall gate).
     */
    suspend fun getOrCreateDirectConversation(currentUserId: String, targetUserId: String): Result<ConversationItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val relation = socialRepo.getFollowRelation(currentUserId, targetUserId)
                require(canChatOrCall(currentUserId, targetUserId, relation)) {
                    "Mutual follow required to call & chat"
                }
                val db = dbHelper.writableDatabase
                val existingId = db.rawQuery(
                    """SELECT c.id FROM conversations c
                       INNER JOIN conversation_members m1 ON m1.conversation_id = c.id AND m1.user_id = ?
                       INNER JOIN conversation_members m2 ON m2.conversation_id = c.id AND m2.user_id = ?
                       WHERE c.type = 'direct' LIMIT 1""",
                    arrayOf(currentUserId, targetUserId)
                ).use { if (it.moveToFirst()) it.getString(0) else null }

                val convId = if (existingId != null) {
                    db.execSQL(
                        "DELETE FROM deleted_conversations WHERE user_id = ? AND conversation_id = ?",
                        arrayOf(currentUserId, existingId)
                    )
                    existingId
                } else {
                    val sorted = listOf(currentUserId, targetUserId).sorted()
                    val newId = "dm_${CryptoUtils.sha256Hex("${sorted[0]}:${sorted[1]}").take(20)}"
                    val now = nowIso()
                    db.execSQL(
                        """INSERT OR IGNORE INTO conversations
                           (id, type, owner_id, disappearing_seconds, theme_id, created_at, updated_at)
                           VALUES (?, 'direct', ?, 0, 'default', ?, ?)""",
                        arrayOf(newId, currentUserId, now, now)
                    )
                    db.execSQL(
                        "INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                        arrayOf(newId, currentUserId, now)
                    )
                    db.execSQL(
                        "INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                        arrayOf(newId, targetUserId, now)
                    )
                    syncConversationToFirestore(newId, "direct", currentUserId, null, null, listOf(currentUserId, targetUserId))
                    api.createDirect(targetUserId)
                    newId
                }
                listConversations(currentUserId).first { it.id == convId }
            }
        }

    suspend fun createGroupConversation(
        ownerId: String,
        groupName: String,
        memberIds: List<String>,
        avatarUrl: String? = null
    ): Result<ConversationItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = groupName.trim()
            require(cleanName.length in 2..80) { "Group name must be 2–80 characters." }
            val validMembers = memberIds.distinct().filter { id ->
                id != ownerId && canChatOrCall(ownerId, id, socialRepo.getFollowRelation(ownerId, id))
            }
            require(validMembers.isNotEmpty()) { "Select at least one mutual follower." }

            val convId = CryptoUtils.generateId("grp")
            val now = nowIso()
            val db = dbHelper.writableDatabase
            db.execSQL(
                """INSERT INTO conversations
                   (id, type, name, description, avatar_url, owner_id, disappearing_seconds, theme_id, created_at, updated_at)
                   VALUES (?, 'group', ?, '', ?, ?, 0, 'default', ?, ?)""",
                arrayOf(convId, cleanName, avatarUrl.orEmpty(), ownerId, now, now)
            )
            db.execSQL(
                "INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'admin', ?)",
                arrayOf(convId, ownerId, now)
            )
            for (mId in validMembers) {
                db.execSQL(
                    "INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                    arrayOf(convId, mId, now)
                )
            }
            insertSystemMessage(convId, ownerId, "Created group \"$cleanName\"")
            syncConversationToFirestore(convId, "group", ownerId, cleanName, avatarUrl, listOf(ownerId) + validMembers)
            api.createGroup(cleanName, validMembers)
            listConversations(ownerId).first { it.id == convId }
        }
    }

    // -------------------------------------------------------------------------
    // Messages (paged / infinite scroll upward)
    // -------------------------------------------------------------------------

    suspend fun loadMessagesPage(
        currentUserId: String,
        conversationId: String,
        beforeIso: String? = null,
        limit: Int = 35
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        purgeExpiredMessages()
        val db = dbHelper.readableDatabase
        val clearedAt = db.rawQuery(
            "SELECT cleared_at FROM conversation_members WHERE conversation_id = ? AND user_id = ?",
            arrayOf(conversationId, currentUserId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val pinnedMsgId = db.rawQuery(
            "SELECT pinned_message_id FROM conversations WHERE id = ?", arrayOf(conversationId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val hiddenForMe = deletedForMeSet(currentUserId)

        val where = StringBuilder("WHERE m.conversation_id = ?")
        val args = ArrayList<String>().apply { add(conversationId) }
        if (!clearedAt.isNullOrBlank()) {
            where.append(" AND m.created_at > ?")
            args.add(clearedAt)
        }
        if (!beforeIso.isNullOrBlank()) {
            where.append(" AND m.created_at < ?")
            args.add(beforeIso)
        }
        args.add(limit.toString())

        val rows = ArrayList<ChatMessage>()
        db.rawQuery(
            """SELECT m.id, m.conversation_id, m.sender_id, m.content, m.reply_to_message_id,
                      m.reactions_json, m.mentions_json, m.media_type, m.cloudinary_public_id,
                      m.b2_file_id, m.b2_file_name, m.is_read, m.bubble_style, m.expires_at,
                      m.created_at, m.updated_at,
                      p.display_name, p.username, p.avatar_url,
                      dm.deleted_at
               FROM messages m
               LEFT JOIN profiles p ON p.id = m.sender_id
               LEFT JOIN deleted_messages dm ON dm.message_id = m.id
               $where
               ORDER BY m.created_at DESC
               LIMIT ?""",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                if (id in hiddenForMe) continue
                val isDeletedAll = !c.isNull(19)
                val replyId = c.getString(4)?.takeIf { it.isNotBlank() }
                var replyPreview: String? = null
                var replySender: String? = null
                if (replyId != null) {
                    db.rawQuery(
                        """SELECT rm.content, rp.display_name FROM messages rm
                           LEFT JOIN profiles rp ON rp.id = rm.sender_id
                           WHERE rm.id = ? LIMIT 1""",
                        arrayOf(replyId)
                    ).use { rc ->
                        if (rc.moveToFirst()) {
                            replyPreview = rc.getString(0)
                            replySender = rc.getString(1) ?: "Message"
                        }
                    }
                }
                val seenBy = db.rawQuery(
                    """SELECT p.display_name FROM message_reads mr
                       INNER JOIN profiles p ON p.id = mr.user_id
                       WHERE mr.message_id = ? AND mr.user_id != ?""",
                    arrayOf(id, c.getString(2))
                ).use { sc ->
                    val names = ArrayList<String>()
                    while (sc.moveToNext()) names.add(sc.getString(0))
                    names
                }
                val isRead = c.getInt(11) == 1 || seenBy.isNotEmpty()
                val rawMediaType = c.getString(7)
                val mediaMeta = c.getString(9)
                val duration = if (rawMediaType == "audio") mediaMeta?.toIntOrNull() ?: 0 else 0

                rows.add(
                    ChatMessage(
                        id = id,
                        conversationId = c.getString(1),
                        senderId = c.getString(2),
                        senderDisplayName = c.getString(16) ?: "User",
                        senderUsername = c.getString(17).orEmpty(),
                        senderAvatarUrl = c.getString(18),
                        content = if (isDeletedAll) DELETED_TOMBSTONE else c.getString(3).orEmpty(),
                        replyToMessageId = replyId,
                        replyPreviewText = replyPreview,
                        replySenderName = replySender,
                        reactions = parseReactions(c.getString(5)),
                        mentions = parseMentions(c.getString(6)),
                        mediaType = if (isDeletedAll) null else rawMediaType,
                        mediaUrl = if (isDeletedAll) null else c.getString(8)?.takeIf { it.isNotBlank() },
                        mediaFileName = c.getString(10)?.takeIf { it.isNotBlank() },
                        mediaDurationSec = duration,
                        bubbleStyle = c.getString(12)?.takeIf { it.isNotBlank() } ?: "default",
                        expiresAt = c.getString(13)?.takeIf { it.isNotBlank() },
                        isDeleted = isDeletedAll,
                        isPinned = id == pinnedMsgId,
                        status = when {
                            c.getString(2) != currentUserId -> MessageDeliveryStatus.Delivered
                            isRead -> MessageDeliveryStatus.Seen
                            else -> MessageDeliveryStatus.Sent
                        },
                        seenByNames = seenBy,
                        createdAt = c.getString(14).orEmpty(),
                        updatedAt = c.getString(15).orEmpty()
                    )
                )
            }
        }
        rows.reversed()
    }

    suspend fun sendMessage(
        messageId: String,
        conversationId: String,
        senderId: String,
        content: String,
        replyToMessageId: String? = null,
        mentions: List<String> = emptyList(),
        mediaType: String? = null,
        mediaUrlOrPath: String? = null,
        mediaFileName: String? = null,
        audioDurationSec: Int = 0,
        bubbleStyle: String
    ): Result<ChatMessage> = withContext(Dispatchers.IO) {
        runCatching {
            val db = dbHelper.writableDatabase
            val now = nowIso()
            val disappearingSec = db.rawQuery(
                "SELECT disappearing_seconds FROM conversations WHERE id = ?", arrayOf(conversationId)
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            val expiresAt = if (disappearingSec > 0) {
                Instant.now().plusSeconds(disappearingSec.toLong()).toString()
            } else null

            val mentionsJson = JSONArray(mentions).toString()
            db.execSQL(
                """INSERT INTO messages
                   (id, conversation_id, sender_id, content, reply_to_message_id, reactions_json, mentions_json,
                    media_type, cloudinary_public_id, b2_file_id, b2_file_name, is_read, bubble_style, expires_at, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, '{}', ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)""",
                arrayOf<Any>(
                    messageId, conversationId, senderId, content.trim().take(8000),
                    replyToMessageId.orEmpty(), mentionsJson,
                    mediaType.orEmpty(), mediaUrlOrPath.orEmpty(),
                    if (mediaType == "audio") audioDurationSec.toString() else "",
                    mediaFileName.orEmpty(), bubbleStyle, expiresAt.orEmpty(), now, now
                )
            )
            db.execSQL(
                "UPDATE conversations SET updated_at = ? WHERE id = ?",
                arrayOf(now, conversationId)
            )
            // Restore conversation for recipients if they had deleted it
            db.execSQL(
                "DELETE FROM deleted_conversations WHERE conversation_id = ?",
                arrayOf(conversationId)
            )

            // Save in-app & Firestore notifications for other members (skipping blocked pairs)
            val senderInfo = db.rawQuery(
                "SELECT display_name, username, avatar_url FROM profiles WHERE id = ?",
                arrayOf(senderId)
            ).use {
                if (it.moveToFirst()) {
                    Triple(
                        it.getString(0)?.takeIf { s -> s.isNotBlank() } ?: "Someone",
                        it.getString(1).orEmpty(),
                        it.getString(2)?.takeIf { s -> s.isNotBlank() }
                    )
                } else Triple("Someone", "", null)
            }
            val senderName = senderInfo.first
            val blocked = socialRepo.getBlockedIdsBothWays(senderId)
            val fs = FirebaseClient.getFirestore(context)
            val members = getConversationMembers(conversationId)
            for (m in members) {
                if (m.userId == senderId || m.userId in blocked) continue
                val isMentioned = m.username.isNotBlank() && mentions.any { it.equals(m.username, ignoreCase = true) }
                val notifId = CryptoUtils.generateId("ntf")
                val notifTitle = if (isMentioned) "$senderName mentioned you" else senderName
                val notifBody = content.trim().ifBlank { "Sent an attachment" }.take(120)
                db.execSQL(
                    """INSERT INTO notifications (id, user_id, actor_id, type, title, message, reference_id, is_read, created_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)""",
                    arrayOf(
                        notifId, m.userId, senderId,
                        "message",
                        notifTitle.take(160),
                        notifBody, conversationId, now
                    )
                )
                if (fs != null && isFirebaseSignedIn()) {
                    val payload = hashMapOf<String, Any>(
                        "id" to notifId,
                        "userId" to m.userId,
                        "actorId" to senderId,
                        "actorDisplayName" to senderName.take(80),
                        "actorUsername" to senderInfo.second.take(32),
                        "type" to "message",
                        "title" to notifTitle.take(160),
                        "message" to notifBody,
                        "referenceId" to conversationId,
                        "isRead" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    val safeAvatar = senderInfo.third?.takeIf { !it.startsWith("data:") && it.length <= 1024 }
                    if (!safeAvatar.isNullOrBlank()) payload["actorAvatarUrl"] = safeAvatar
                    runCatching {
                        fs.collection(FirestoreCollections.USERS)
                            .document(m.userId)
                            .collection(FirestoreCollections.USER_NOTIFICATIONS)
                            .document(notifId)
                            .set(payload)
                    }
                }
            }

            api.sendMessage(
                conversationId,
                JSONObject().apply {
                    put("id", messageId)
                    put("content", content)
                    if (!replyToMessageId.isNullOrBlank()) put("replyToMessageId", replyToMessageId)
                    if (!mediaType.isNullOrBlank()) put("mediaType", mediaType)
                    if (!mediaFileName.isNullOrBlank()) put("fileName", mediaFileName)
                    put("bubbleStyle", bubbleStyle)
                    put("mentions", JSONArray(mentions))
                }
            )

            ChatMessage(
                id = messageId,
                conversationId = conversationId,
                senderId = senderId,
                senderDisplayName = senderName,
                content = content,
                replyToMessageId = replyToMessageId,
                mentions = mentions,
                mediaType = mediaType,
                mediaUrl = mediaUrlOrPath,
                mediaFileName = mediaFileName,
                mediaDurationSec = audioDurationSec,
                bubbleStyle = bubbleStyle,
                expiresAt = expiresAt,
                status = MessageDeliveryStatus.Sent,
                createdAt = now,
                updatedAt = now
            )
        }
    }

    suspend fun markConversationRead(conversationId: String, userId: String): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        val unreadIds = db.rawQuery(
            "SELECT id FROM messages WHERE conversation_id = ? AND sender_id != ? AND is_read = 0",
            arrayOf(conversationId, userId)
        ).use { c ->
            val list = ArrayList<String>()
            while (c.moveToNext()) list.add(c.getString(0))
            list
        }
        for (mid in unreadIds) {
            db.execSQL(
                "INSERT OR REPLACE INTO message_reads (message_id, user_id, read_at) VALUES (?, ?, ?)",
                arrayOf(mid, userId, now)
            )
            db.execSQL("UPDATE messages SET is_read = 1, updated_at = ? WHERE id = ?", arrayOf(now, mid))
        }
        if (unreadIds.isNotEmpty()) api.markRead(conversationId)
    }

    // -------------------------------------------------------------------------
    // Message Actions: React, Pin, Forward, Delete (me / everyone)
    // -------------------------------------------------------------------------

    suspend fun toggleReaction(conversationId: String, messageId: String, userId: String, emoji: String): Unit =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val currentJson = db.rawQuery("SELECT reactions_json FROM messages WHERE id = ?", arrayOf(messageId))
                .use { if (it.moveToFirst()) it.getString(0) else "{}" }
            val map = parseReactions(currentJson).mapValues { it.value.toMutableList() }.toMutableMap()
            val list = map.getOrPut(emoji) { mutableListOf() }
            if (userId in list) {
                list.remove(userId)
                if (list.isEmpty()) map.remove(emoji)
            } else {
                list.add(userId)
            }
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, JSONArray(v)) }
            db.execSQL(
                "UPDATE messages SET reactions_json = ?, updated_at = ? WHERE id = ?",
                arrayOf(obj.toString(), nowIso(), messageId)
            )
            api.reactMessage(conversationId, messageId, emoji)
        }

    suspend fun togglePinMessage(conversationId: String, messageId: String?): Unit = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE conversations SET pinned_message_id = ?, updated_at = ? WHERE id = ?",
            arrayOf(messageId.orEmpty(), nowIso(), conversationId)
        )
        api.pinMessage(conversationId, messageId)
    }

    suspend fun deleteMessage(conversationId: String, messageId: String, userId: String, forEveryone: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val now = nowIso()
            if (forEveryone) {
                dbHelper.writableDatabase.execSQL(
                    "INSERT OR REPLACE INTO deleted_messages (message_id, deleted_at) VALUES (?, ?)",
                    arrayOf(messageId, now)
                )
            } else {
                val set = deletedForMeSet(userId)
                set.add(messageId)
                saveDeletedForMeSet(userId, set)
            }
            api.deleteMessage(conversationId, messageId, forEveryone)
        }

    // -------------------------------------------------------------------------
    // Conversation Actions: Pin, Mute, Clear, Delete, Disappearing, Theme
    // -------------------------------------------------------------------------

    suspend fun setConversationPinned(conversationId: String, userId: String, pinned: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val now = if (pinned) nowIso() else ""
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversation_members SET is_pinned = ?, pinned_at = ? WHERE conversation_id = ? AND user_id = ?",
                arrayOf<Any>(if (pinned) 1 else 0, now, conversationId, userId)
            )
            api.pinConversation(conversationId, pinned)
        }

    suspend fun setConversationMuted(conversationId: String, userId: String, seconds: Long?): Unit =
        withContext(Dispatchers.IO) {
            val isAlways = seconds == -1L
            val until = if (seconds != null && seconds > 0L) {
                Instant.now().plusSeconds(seconds).toString()
            } else ""
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversation_members SET is_muted_always = ?, muted_until = ? WHERE conversation_id = ? AND user_id = ?",
                arrayOf<Any>(if (isAlways) 1 else 0, until, conversationId, userId)
            )
            api.muteConversation(conversationId, seconds)
        }

    suspend fun clearConversationForMe(conversationId: String, userId: String): Unit =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversation_members SET cleared_at = ? WHERE conversation_id = ? AND user_id = ?",
                arrayOf(nowIso(), conversationId, userId)
            )
            api.clearConversation(conversationId)
        }

    suspend fun deleteConversationForMe(conversationId: String, userId: String): Unit =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO deleted_conversations (user_id, conversation_id, deleted_at) VALUES (?, ?, ?)",
                arrayOf(userId, conversationId, nowIso())
            )
            api.deleteConversation(conversationId)
        }

    private val allowedDisappearingSeconds = setOf(0, 86400, 604800, 7776000)

    suspend fun setDisappearingSeconds(conversationId: String, actorId: String, seconds: Int, label: String): Unit =
        withContext(Dispatchers.IO) {
            val safeSeconds = if (seconds in allowedDisappearingSeconds) seconds else 0
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversations SET disappearing_seconds = ?, updated_at = ? WHERE id = ?",
                arrayOf<Any>(safeSeconds, nowIso(), conversationId)
            )
            val text = if (safeSeconds == 0) "Disappearing messages turned off" else "Disappearing messages set to $label"
            insertSystemMessage(conversationId, actorId, text)
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.CONVERSATIONS).document(conversationId)
                        .update(mapOf("disappearingSeconds" to safeSeconds, "updatedAt" to FieldValue.serverTimestamp()))
                        .await()
                }
            }
            api.setDisappearing(conversationId, safeSeconds)
        }

    suspend fun setConversationTheme(conversationId: String, themeId: String): Unit =
        withContext(Dispatchers.IO) {
            val safeThemeId = if (ChatThemes.isValidId(themeId)) themeId else "default"
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversations SET theme_id = ?, updated_at = ? WHERE id = ?",
                arrayOf(safeThemeId, nowIso(), conversationId)
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.CONVERSATIONS).document(conversationId)
                        .update(mapOf("themeId" to safeThemeId, "updatedAt" to FieldValue.serverTimestamp()))
                        .await()
                }
            }
            api.setTheme(conversationId, safeThemeId)
        }

    suspend fun syncConversationMetaLocal(conversationId: String, themeId: String?, disappearingSeconds: Int?) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val now = nowIso()
            if (themeId != null && ChatThemes.isValidId(themeId)) {
                db.execSQL(
                    "UPDATE conversations SET theme_id = ?, updated_at = ? WHERE id = ?",
                    arrayOf(themeId, now, conversationId)
                )
            }
            if (disappearingSeconds != null && disappearingSeconds in allowedDisappearingSeconds) {
                db.execSQL(
                    "UPDATE conversations SET disappearing_seconds = ?, updated_at = ? WHERE id = ?",
                    arrayOf<Any>(disappearingSeconds, now, conversationId)
                )
            }
        }

    // -------------------------------------------------------------------------
    // Typing indicator (Firestore conversations/{id}/typing/{userId})
    // -------------------------------------------------------------------------

    suspend fun pushTypingState(conversationId: String, userId: String, isTyping: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val docRef = fs.collection(FirestoreCollections.CONVERSATIONS)
                    .document(conversationId)
                    .collection(FirestoreCollections.CONVERSATION_TYPING)
                    .document(userId)
                runCatching {
                    if (isTyping) {
                        docRef.set(
                            hashMapOf(
                                "userId" to userId,
                                "conversationId" to conversationId,
                                "expiresAt" to (System.currentTimeMillis() + 5000L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    } else {
                        docRef.delete().await()
                    }
                }
            }
            api.setTyping(conversationId, isTyping)
        }

    // -------------------------------------------------------------------------
    // Shared Media / Links / Docs
    // -------------------------------------------------------------------------

    suspend fun getSharedMedia(conversationId: String): List<SharedMediaItem> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val items = ArrayList<SharedMediaItem>()
        val urlRegex = Regex("https?://\\S+")
        db.rawQuery(
            """SELECT m.id, m.media_type, m.content, m.cloudinary_public_id, m.b2_file_name, m.created_at, p.display_name
               FROM messages m
               LEFT JOIN profiles p ON p.id = m.sender_id
               LEFT JOIN deleted_messages dm ON dm.message_id = m.id
               WHERE m.conversation_id = ? AND dm.message_id IS NULL
               ORDER BY m.created_at DESC""",
            arrayOf(conversationId)
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val mType = c.getString(1).orEmpty()
                val content = c.getString(2).orEmpty()
                val urlOrPath = c.getString(3).orEmpty()
                val fileName = c.getString(4).orEmpty()
                val createdAt = c.getString(5).orEmpty()
                val sender = c.getString(6) ?: "User"
                if (mType == "image" || mType == "document") {
                    items.add(
                        SharedMediaItem(
                            messageId = id,
                            mediaType = mType,
                            title = fileName.ifBlank { content.ifBlank { mType } },
                            url = urlOrPath,
                            senderName = sender,
                            createdAt = createdAt
                        )
                    )
                }
                urlRegex.findAll(content).forEach { match ->
                    items.add(
                        SharedMediaItem(
                            messageId = "${id}_${match.range.first}",
                            mediaType = "link",
                            title = match.value,
                            url = match.value,
                            senderName = sender,
                            createdAt = createdAt
                        )
                    )
                }
            }
        }
        items
    }

    // -------------------------------------------------------------------------
    // Group Management
    // -------------------------------------------------------------------------

    suspend fun getConversationMembers(conversationId: String): List<ConversationMember> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val ownerId = db.rawQuery("SELECT owner_id FROM conversations WHERE id = ?", arrayOf(conversationId))
                .use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }
            db.rawQuery(
                """SELECT cm.user_id, cm.role, cm.joined_at,
                          p.display_name, p.username, p.avatar_url, p.is_verified, p.is_online, p.last_seen
                   FROM conversation_members cm
                   LEFT JOIN profiles p ON p.id = cm.user_id
                   WHERE cm.conversation_id = ?
                   ORDER BY CASE WHEN cm.user_id = ? THEN 0 WHEN cm.role = 'admin' THEN 1 ELSE 2 END, p.display_name ASC""",
                arrayOf(conversationId, ownerId)
            ).use { c ->
                val list = ArrayList<ConversationMember>()
                while (c.moveToNext()) {
                    val uid = c.getString(0)
                    val role = if (uid == ownerId) "owner" else (c.getString(1) ?: "member")
                    list.add(
                        ConversationMember(
                            userId = uid,
                            role = role,
                            joinedAt = c.getString(2).orEmpty(),
                            displayName = c.getString(3) ?: "User",
                            username = c.getString(4).orEmpty(),
                            avatarUrl = c.getString(5),
                            isVerified = c.getInt(6) == 1,
                            isOnline = com.example.social.PresenceFormatter.isEffectivelyOnline(
                                isOnline = c.getInt(7) == 1,
                                lastSeenIso = c.getString(8)
                            ),
                            lastSeen = c.getString(8).orEmpty()
                        )
                    )
                }
                list
            }
        }

    suspend fun renameGroup(conversationId: String, actorId: String, newName: String): Unit =
        withContext(Dispatchers.IO) {
            val clean = newName.trim().take(80)
            if (clean.length < 2) return@withContext
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversations SET name = ?, updated_at = ? WHERE id = ?",
                arrayOf(clean, nowIso(), conversationId)
            )
            insertSystemMessage(conversationId, actorId, "Renamed group to \"$clean\"")
            api.updateGroup(conversationId, JSONObject().put("action", "rename").put("name", clean))
        }

    suspend fun addGroupMember(conversationId: String, actorId: String, targetUserId: String, targetName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rel = socialRepo.getFollowRelation(actorId, targetUserId)
                require(canChatOrCall(actorId, targetUserId, rel)) { "Only mutual followers can be added." }
                dbHelper.writableDatabase.execSQL(
                    "INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                    arrayOf(conversationId, targetUserId, nowIso())
                )
                insertSystemMessage(conversationId, actorId, "Added $targetName")
                api.updateGroup(conversationId, JSONObject().put("action", "add").put("userId", targetUserId))
                Unit
            }
        }

    suspend fun removeGroupMember(conversationId: String, actorId: String, targetUserId: String, targetName: String): Unit =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "DELETE FROM conversation_members WHERE conversation_id = ? AND user_id = ?",
                arrayOf(conversationId, targetUserId)
            )
            insertSystemMessage(conversationId, actorId, if (actorId == targetUserId) "$targetName left the group" else "Removed $targetName")
            api.updateGroup(conversationId, JSONObject().put("action", "remove").put("userId", targetUserId))
        }

    suspend fun setGroupAdminRole(conversationId: String, targetUserId: String, makeAdmin: Boolean): Unit =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "UPDATE conversation_members SET role = ? WHERE conversation_id = ? AND user_id = ?",
                arrayOf(if (makeAdmin) "admin" else "member", conversationId, targetUserId)
            )
            api.updateGroup(
                conversationId,
                JSONObject().put("action", "role").put("userId", targetUserId).put("role", if (makeAdmin) "admin" else "member")
            )
        }

    private fun insertSystemMessage(conversationId: String, actorId: String, text: String) {
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            """INSERT INTO messages
               (id, conversation_id, sender_id, content, reactions_json, mentions_json, media_type, is_read, created_at, updated_at)
               VALUES (?, ?, ?, ?, '{}', '[]', 'system', 1, ?, ?)""",
            arrayOf(CryptoUtils.generateId("sys"), conversationId, actorId, text, now, now)
        )
        dbHelper.writableDatabase.execSQL(
            "UPDATE conversations SET updated_at = ? WHERE id = ?",
            arrayOf(now, conversationId)
        )
    }

    private suspend fun syncConversationToFirestore(
        convId: String,
        type: String,
        ownerId: String,
        name: String?,
        avatarUrl: String?,
        memberIds: List<String>
    ) {
        val fs = FirebaseClient.getFirestore(context) ?: return
        if (!isFirebaseSignedIn()) return
        runCatching {
            val roles = memberIds.associateWith { if (it == ownerId) "admin" else "member" }
            val payload = hashMapOf<String, Any>(
                "id" to convId,
                "type" to type,
                "ownerId" to ownerId,
                "memberRoles" to roles,
                "disappearingSeconds" to 0,
                "themeId" to "default",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!name.isNullOrBlank()) payload["name"] = name
            if (!avatarUrl.isNullOrBlank()) payload["avatarUrl"] = avatarUrl
            fs.collection(FirestoreCollections.CONVERSATIONS).document(convId).set(payload).await()
        }
    }

    private fun parseReactions(raw: String?): Map<String, List<String>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, List<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val arr = obj.optJSONArray(k) ?: continue
                val users = ArrayList<String>()
                for (i in 0 until arr.length()) users.add(arr.getString(i))
                if (users.isNotEmpty()) map[k] = users
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun parseMentions(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        }.getOrDefault(emptyList())
    }
}
