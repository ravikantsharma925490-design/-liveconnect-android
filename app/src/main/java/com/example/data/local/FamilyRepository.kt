package com.example.data.local

import android.content.Context
import com.example.chat.BannedWordsCheck
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.FamilyConstants
import com.example.data.model.FamilyInviteItem
import com.example.data.model.FamilyJoinRequest
import com.example.data.model.FamilyMember
import com.example.data.model.FamilyMessage
import com.example.data.model.FamilySummary
import com.example.data.model.NotificationType
import com.example.data.model.canChatOrCall
import com.example.data.remote.FamilyApiClient
import com.example.security.CryptoUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Full Family repository backed by ALL 8 EXACT existing SQLite tables:
 * families, family_members, family_requests, family_invites, family_invite_daily_limits,
 * family_messages, family_message_reads, family_typing_status
 * + Firestore sync & user-side suspension/report hooks.
 */
class FamilyRepository(
    private val context: Context,
    private val socialRepo: SocialRepository,
    private val notificationsRepo: NotificationsRepository,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = FamilyApiClient(context, tokenProvider)
    private val bannedWords = BannedWordsCheck(context)
    private fun nowIso(): String = Instant.now().toString()
    private fun dayKey(): String = LocalDate.now(ZoneOffset.UTC).toString()
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    private fun generateInviteCode(): String =
        CryptoUtils.sha256Hex("${System.nanoTime()}:${Math.random()}").take(10).uppercase()

    // Suspension state: check families columns first (Part 7 admin panel), fallback to app_settings hook
    private fun suspendedState(familyId: String): Pair<Boolean, String> {
        runCatching {
            dbHelper.readableDatabase.rawQuery(
                "SELECT is_suspended, suspended_reason FROM families WHERE id = ?",
                arrayOf(familyId)
            ).use { c ->
                if (c.moveToFirst() && c.getInt(0) == 1) {
                    return true to c.getString(1).orEmpty()
                }
            }
        }
        val raw = dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ?",
            arrayOf("family_suspended_$familyId")
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return false to ""
        return runCatching {
            val j = JSONObject(raw)
            j.optBoolean("isSuspended", false) to j.optString("reason", "")
        }.getOrDefault(false to "")
    }

    // -------------------------------------------------------------------------
    // List / Create / Update / Delete / Leave / Transfer Ownership
    // -------------------------------------------------------------------------

    suspend fun listMyFamilies(userId: String): List<FamilySummary> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val result = ArrayList<FamilySummary>()
        db.rawQuery(
            """SELECT f.id, f.name, f.photo_url, f.owner_id, f.member_count, f.max_members,
                      f.join_approval_required, f.only_admins_can_send, f.invite_code, f.invite_link_enabled,
                      f.pinned_messages_json, f.last_message_text, f.last_message_sender_name, f.last_message_at,
                      f.created_at, f.updated_at,
                      fm.role, fm.status, fm.relation_tag, fm.is_muted_always, fm.muted_until, fm.last_read_at
               FROM family_members fm
               INNER JOIN families f ON f.id = fm.family_id
               WHERE fm.user_id = ? AND fm.status IN ('active', 'pending')
               ORDER BY COALESCE(f.last_message_at, f.updated_at) DESC""",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                val famId = c.getString(0)
                val lastReadAt = c.getString(21).orEmpty()
                val unread = if (lastReadAt.isNotBlank()) {
                    db.rawQuery(
                        """SELECT COUNT(*) FROM family_messages
                           WHERE family_id = ? AND sender_id != ? AND is_deleted = 0 AND created_at > ?""",
                        arrayOf(famId, userId, lastReadAt)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                } else {
                    db.rawQuery(
                        "SELECT COUNT(*) FROM family_messages WHERE family_id = ? AND sender_id != ? AND is_deleted = 0",
                        arrayOf(famId, userId)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                }
                val myRole = c.getString(16) ?: "member"
                val pendingReqCount = if (myRole == "owner" || myRole == "admin") {
                    db.rawQuery(
                        "SELECT COUNT(*) FROM family_requests WHERE family_id = ? AND status = 'pending'",
                        arrayOf(famId)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                } else 0
                val (isSusp, suspReason) = suspendedState(famId)
                result.add(
                    FamilySummary(
                        id = famId,
                        name = c.getString(1).orEmpty(),
                        photoUrl = c.getString(2)?.takeIf { it.isNotBlank() },
                        ownerId = c.getString(3).orEmpty(),
                        memberCount = c.getInt(4),
                        maxMembers = c.getInt(5),
                        joinApprovalRequired = c.getInt(6) == 1,
                        onlyAdminsCanSend = c.getInt(7) == 1,
                        inviteCode = c.getString(8).orEmpty(),
                        inviteLinkEnabled = c.getInt(9) == 1,
                        pinnedMessageIds = parseStringList(c.getString(10)),
                        lastMessageText = c.getString(11).orEmpty(),
                        lastMessageSenderName = c.getString(12).orEmpty(),
                        lastMessageAt = c.getString(13).orEmpty(),
                        createdAt = c.getString(14).orEmpty(),
                        updatedAt = c.getString(15).orEmpty(),
                        myRole = myRole,
                        myStatus = c.getString(17) ?: "active",
                        myRelationTag = c.getString(18)?.takeIf { it.isNotBlank() },
                        isMutedAlways = c.getInt(19) == 1,
                        mutedUntil = c.getString(20)?.takeIf { it.isNotBlank() },
                        unreadCount = unread,
                        pendingRequestCount = pendingReqCount,
                        isSuspended = isSusp,
                        suspendedReason = suspReason
                    )
                )
            }
        }
        result
    }

    suspend fun createFamily(
        creatorId: String,
        creatorName: String,
        creatorUsername: String,
        creatorAvatar: String?,
        name: String,
        photoUrl: String?,
        creatorRelationTag: String,
        joinApprovalRequired: Boolean,
        onlyAdminsCanSend: Boolean,
        initialInviteIds: List<String>
    ): Result<FamilySummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = name.trim()
            require(cleanName.length in 2..80) { "Family name must be 2–80 characters." }
            require(bannedWords.inspect(cleanName) !is BannedWordsCheck.CheckResult.Blocked) {
                "Family name contains a restricted word."
            }
            require(initialInviteIds.size <= FamilyConstants.FAMILY_MAX_INVITE_BATCH) {
                "You can invite at most ${FamilyConstants.FAMILY_MAX_INVITE_BATCH} members at a time."
            }

            val famId = CryptoUtils.generateId("fam")
            val inviteCode = generateInviteCode()
            val now = nowIso()
            val db = dbHelper.writableDatabase

            db.execSQL(
                """INSERT INTO families
                   (id, name, photo_url, owner_id, member_count, max_members, join_approval_required,
                    only_admins_can_send, invite_code, invite_link_enabled, pinned_messages_json,
                    last_message_text, last_message_sender_name, last_message_at, created_at, updated_at)
                   VALUES (?, ?, ?, ?, 1, ?, ?, ?, ?, 1, '[]', ?, ?, ?, ?, ?)""",
                arrayOf<Any>(
                    famId, cleanName, photoUrl.orEmpty(), creatorId,
                    FamilyConstants.FAMILY_MAX_MEMBERS,
                    if (joinApprovalRequired) 1 else 0,
                    if (onlyAdminsCanSend) 1 else 0,
                    inviteCode,
                    "Created family \"$cleanName\"", creatorName, now, now, now
                )
            )
            db.execSQL(
                """INSERT INTO family_members
                   (family_id, user_id, role, status, relation_tag, display_name, username, avatar_url,
                    is_muted_always, joined_at, updated_at)
                   VALUES (?, ?, 'owner', 'active', ?, ?, ?, ?, 0, ?, ?)""",
                arrayOf<Any>(famId, creatorId, creatorRelationTag, creatorName, creatorUsername, creatorAvatar.orEmpty(), now, now)
            )
            insertSystemMessage(famId, creatorId, creatorName, "$creatorName created $cleanName")

            // Sync to Firestore matching firestore.rules
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    val famDoc = hashMapOf<String, Any>(
                        "id" to famId,
                        "name" to cleanName,
                        "ownerId" to creatorId,
                        "memberCount" to 1,
                        "maxMembers" to FamilyConstants.FAMILY_MAX_MEMBERS,
                        "joinApprovalRequired" to joinApprovalRequired,
                        "onlyAdminsCanSend" to onlyAdminsCanSend,
                        "inviteCode" to inviteCode,
                        "inviteLinkEnabled" to true,
                        "pinnedMessages" to emptyList<String>(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!photoUrl.isNullOrBlank() && !photoUrl.startsWith("data:")) {
                        famDoc["photoUrl"] = photoUrl.take(1024)
                    }
                    fs.collection(FirestoreCollections.FAMILIES).document(famId).set(famDoc).await()
                    // Required by firestore.rules: isFamilyMember / isFamilyAdminOrOwner / isFamilyOwner read members/{uid}
                    val ownerMemberDoc = hashMapOf<String, Any>(
                        "userId" to creatorId,
                        "familyId" to famId,
                        "role" to "owner",
                        "status" to "active",
                        "relationTag" to creatorRelationTag.take(40),
                        "displayName" to creatorName.take(80),
                        "displayNameLower" to creatorName.trim().lowercase().take(80),
                        "username" to creatorUsername.take(32),
                        "joinedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!creatorAvatar.isNullOrBlank() && !creatorAvatar.startsWith("data:")) {
                        ownerMemberDoc["avatarUrl"] = creatorAvatar.take(1024)
                    }
                    fs.collection(FirestoreCollections.FAMILIES).document(famId)
                        .collection("members").document(creatorId).set(ownerMemberDoc).await()
                    fs.collection(FirestoreCollections.FAMILY_INVITE_LINKS).document(inviteCode).set(
                        mapOf(
                            "code" to inviteCode,
                            "familyId" to famId,
                            "familyName" to cleanName,
                            "enabled" to true,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    fs.collection(FirestoreCollections.USERS).document(creatorId)
                        .collection(FirestoreCollections.USER_FAMILY_MEMBERSHIPS).document(famId).set(
                            mapOf(
                                "userId" to creatorId,
                                "familyId" to famId,
                                "role" to "owner",
                                "status" to "active",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }

            api.createFamily(
                JSONObject()
                    .put("id", famId)
                    .put("name", cleanName)
                    .put("relationTag", creatorRelationTag)
                    .put("joinApprovalRequired", joinApprovalRequired)
                    .put("onlyAdminsCanSend", onlyAdminsCanSend)
                    .put("inviteCode", inviteCode)
            )

            if (initialInviteIds.isNotEmpty()) {
                inviteMembersBatch(famId, creatorId, creatorName, initialInviteIds)
            }

            listMyFamilies(creatorId).first { it.id == famId }
        }
    }

    suspend fun updateFamilySettings(
        familyId: String,
        actorId: String,
        newName: String? = null,
        joinApprovalRequired: Boolean? = null,
        onlyAdminsCanSend: Boolean? = null,
        newPhotoUrl: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdminOrOwner(familyId, actorId)
            val db = dbHelper.writableDatabase
            val now = nowIso()
            val fsUpdates = hashMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            newName?.trim()?.let { clean ->
                require(clean.length in 2..80) { "Family name must be 2–80 characters." }
                require(bannedWords.inspect(clean) !is BannedWordsCheck.CheckResult.Blocked) {
                    "Family name contains a restricted word."
                }
                db.execSQL("UPDATE families SET name = ?, updated_at = ? WHERE id = ?", arrayOf(clean, now, familyId))
                fsUpdates["name"] = clean
            }
            newPhotoUrl?.let { url ->
                db.execSQL("UPDATE families SET photo_url = ?, updated_at = ? WHERE id = ?", arrayOf(url, now, familyId))
                if (!url.startsWith("data:")) fsUpdates["photoUrl"] = url.take(1024)
            }
            joinApprovalRequired?.let { v ->
                db.execSQL("UPDATE families SET join_approval_required = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (v) 1 else 0, now, familyId))
                fsUpdates["joinApprovalRequired"] = v
            }
            onlyAdminsCanSend?.let { v ->
                db.execSQL("UPDATE families SET only_admins_can_send = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (v) 1 else 0, now, familyId))
                fsUpdates["onlyAdminsCanSend"] = v
            }
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn() && fsUpdates.size > 1) {
                runCatching {
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId).update(fsUpdates).await()
                }
            }
            api.updateFamily(familyId, JSONObject().apply {
                newName?.let { put("name", it.trim()) }
                newPhotoUrl?.let { put("photoUrl", it) }
                joinApprovalRequired?.let { put("joinApprovalRequired", it) }
                onlyAdminsCanSend?.let { put("onlyAdminsCanSend", it) }
            })
            Unit
        }
    }

    // -------------------------------------------------------------------------
    // Invites (batch max 10, daily max 50) & Joining by Link/Code
    // -------------------------------------------------------------------------

    suspend fun getRemainingDailyInvites(userId: String): Int = withContext(Dispatchers.IO) {
        val used = dbHelper.readableDatabase.rawQuery(
            "SELECT invite_count FROM family_invite_daily_limits WHERE user_id = ? AND day_key = ?",
            arrayOf(userId, dayKey())
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        (FamilyConstants.FAMILY_MAX_DAILY_INVITES - used).coerceAtLeast(0)
    }

    suspend fun inviteMembersBatch(
        familyId: String,
        inviterId: String,
        inviterName: String,
        inviteeIds: List<String>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIds = inviteeIds.distinct().filter { it != inviterId }
            require(cleanIds.isNotEmpty()) { "Select at least one person." }
            require(cleanIds.size <= FamilyConstants.FAMILY_MAX_INVITE_BATCH) {
                "Maximum ${FamilyConstants.FAMILY_MAX_INVITE_BATCH} invites per batch."
            }
            val remaining = getRemainingDailyInvites(inviterId)
            require(cleanIds.size <= remaining) {
                "Daily invite limit reached ($remaining remaining today, max ${FamilyConstants.FAMILY_MAX_DAILY_INVITES}/day)."
            }
            val db = dbHelper.writableDatabase
            val famRow = db.rawQuery("SELECT name, photo_url, join_approval_required, member_count FROM families WHERE id = ?", arrayOf(familyId))
                .use { if (it.moveToFirst()) listOf(it.getString(0), it.getString(1).orEmpty(), it.getInt(2).toString(), it.getInt(3).toString()) else null }
                ?: error("Family not found")
            val famName = famRow[0]
            val famPhoto = famRow[1]
            val memberCount = famRow[3].toInt()
            require(memberCount < FamilyConstants.FAMILY_MAX_MEMBERS) { "Family has reached its 5,000 member limit." }

            val now = nowIso()
            var sent = 0
            for (targetId in cleanIds) {
                val rel = socialRepo.getFollowRelation(inviterId, targetId)
                if (!canChatOrCall(inviterId, targetId, rel)) continue
                val existingStatus = memberStatus(familyId, targetId)
                if (existingStatus == "active" || existingStatus == "removed") continue
                val inviteId = CryptoUtils.generateId("finv")
                db.execSQL(
                    """INSERT OR REPLACE INTO family_invites
                       (id, family_id, family_name, family_photo_url, inviter_id, inviter_name, invitee_id, status, created_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', ?)""",
                    arrayOf<Any>(inviteId, familyId, famName, famPhoto, inviterId, inviterName, targetId, now)
                )
                notificationsRepo.createNotification(
                    userId = targetId,
                    actorId = inviterId,
                    type = NotificationType.FAMILY_INVITE,
                    title = "Family Invite",
                    message = "$inviterName invited you to join $famName",
                    referenceId = familyId,
                    actorDisplayName = inviterName
                )
                sent++
            }
            if (sent > 0) {
                db.execSQL(
                    """INSERT INTO family_invite_daily_limits (user_id, day_key, invite_count)
                       VALUES (?, ?, ?)
                       ON CONFLICT(user_id, day_key) DO UPDATE SET invite_count = invite_count + ?""",
                    arrayOf<Any>(inviterId, dayKey(), sent, sent)
                )
                val newTotal = db.rawQuery(
                    "SELECT invite_count FROM family_invite_daily_limits WHERE user_id = ? AND day_key = ?",
                    arrayOf(inviterId, dayKey())
                ).use { if (it.moveToFirst()) it.getInt(0) else sent }
                    .coerceAtMost(FamilyConstants.FAMILY_MAX_DAILY_INVITES)
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.USERS).document(inviterId)
                            .collection("family_daily_invites").document(dayKey())
                            .set(mapOf("count" to newTotal, "updatedAt" to FieldValue.serverTimestamp()))
                            .await()
                    }
                }
                api.inviteMembers(familyId, cleanIds)
            }
            sent
        }
    }

    suspend fun listMyInvites(userId: String): List<FamilyInviteItem> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            """SELECT id, family_id, family_name, family_photo_url, inviter_id, inviter_name, invitee_id, status, created_at
               FROM family_invites
               WHERE invitee_id = ? AND status = 'pending'
               ORDER BY created_at DESC""",
            arrayOf(userId)
        ).use { c ->
            val list = ArrayList<FamilyInviteItem>()
            while (c.moveToNext()) {
                list.add(
                    FamilyInviteItem(
                        id = c.getString(0),
                        familyId = c.getString(1),
                        familyName = c.getString(2),
                        familyPhotoUrl = c.getString(3)?.takeIf { it.isNotBlank() },
                        inviterId = c.getString(4),
                        inviterName = c.getString(5),
                        inviteeId = c.getString(6),
                        status = c.getString(7),
                        createdAt = c.getString(8)
                    )
                )
            }
            list
        }
    }

    suspend fun respondToInvite(
        inviteId: String,
        userId: String,
        displayName: String,
        username: String,
        avatarUrl: String?,
        accept: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val db = dbHelper.writableDatabase
            val famId = db.rawQuery("SELECT family_id FROM family_invites WHERE id = ? AND invitee_id = ?", arrayOf(inviteId, userId))
                .use { if (it.moveToFirst()) it.getString(0) else null } ?: error("Invite not found")
            val now = nowIso()
            db.execSQL(
                "UPDATE family_invites SET status = ?, responded_at = ? WHERE id = ?",
                arrayOf(if (accept) "accepted" else "declined", now, inviteId)
            )
            api.respondInvite(inviteId, accept)
            if (!accept) return@runCatching "Invite declined"

            val joinedDirectly = handleJoinInternal(famId, userId, displayName, username, avatarUrl, null)
            if (joinedDirectly) "Joined family!" else "Join request sent — waiting for admin approval"
        }
    }

    suspend fun joinByInviteCode(
        rawInput: String,
        userId: String,
        displayName: String,
        username: String,
        avatarUrl: String?,
        extractedCode: String
    ): Result<Pair<String, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val db = dbHelper.readableDatabase
            val row = db.rawQuery(
                "SELECT id, invite_link_enabled, name FROM families WHERE UPPER(invite_code) = UPPER(?) LIMIT 1",
                arrayOf(extractedCode)
            ).use { if (it.moveToFirst()) Triple(it.getString(0), it.getInt(1) == 1, it.getString(2)) else null }
                ?: error("Invite code not found or expired.")
            val (famId, enabled, famName) = row
            require(enabled) { "Invite link is currently disabled for $famName." }
            val joinedDirectly = handleJoinInternal(famId, userId, displayName, username, avatarUrl, extractedCode)
            api.joinByCode(extractedCode)
            famName to joinedDirectly
        }
    }

    private suspend fun handleJoinInternal(
        familyId: String,
        userId: String,
        displayName: String,
        username: String,
        avatarUrl: String?,
        code: String?
    ): Boolean {
        val db = dbHelper.writableDatabase
        val existingStatus = memberStatus(familyId, userId)
        require(existingStatus != "removed") { "You were removed from this family. An admin must click Allow Rejoin first." }
        if (existingStatus == "active") return true

        val famMeta = db.rawQuery("SELECT name, join_approval_required, member_count FROM families WHERE id = ?", arrayOf(familyId))
            .use { if (it.moveToFirst()) Triple(it.getString(0), it.getInt(1) == 1, it.getInt(2)) else null }
            ?: error("Family not found")
        val (famName, approvalRequired, count) = famMeta
        require(count < FamilyConstants.FAMILY_MAX_MEMBERS) { "Family is full (max ${FamilyConstants.FAMILY_MAX_MEMBERS})." }

        val now = nowIso()
        return if (approvalRequired) {
            db.execSQL(
                """INSERT OR REPLACE INTO family_members
                   (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
                   VALUES (?, ?, 'member', 'pending', ?, ?, ?, ?, ?)""",
                arrayOf<Any>(familyId, userId, displayName, username, avatarUrl.orEmpty(), now, now)
            )
            db.execSQL(
                """INSERT OR REPLACE INTO family_requests
                   (family_id, user_id, display_name, username, avatar_url, status, invite_code, created_at)
                   VALUES (?, ?, ?, ?, ?, 'pending', ?, ?)""",
                arrayOf<Any>(familyId, userId, displayName, username, avatarUrl.orEmpty(), code.orEmpty(), now)
            )
            // Notify owner & admins
            val admins = db.rawQuery(
                "SELECT user_id FROM family_members WHERE family_id = ? AND role IN ('owner','admin') AND status = 'active'",
                arrayOf(familyId)
            ).use { c ->
                val ids = ArrayList<String>()
                while (c.moveToNext()) ids.add(c.getString(0))
                ids
            }
            for (adminId in admins) {
                notificationsRepo.createNotification(
                    userId = adminId,
                    actorId = userId,
                    type = NotificationType.FAMILY_JOIN_REQUEST,
                    title = "Join Request · $famName",
                    message = "$displayName wants to join $famName",
                    referenceId = familyId,
                    actorDisplayName = displayName,
                    actorUsername = username
                )
            }
            false
        } else {
            db.execSQL(
                """INSERT OR REPLACE INTO family_members
                   (family_id, user_id, role, status, display_name, username, avatar_url, joined_at, updated_at)
                   VALUES (?, ?, 'member', 'active', ?, ?, ?, ?, ?)""",
                arrayOf<Any>(familyId, userId, displayName, username, avatarUrl.orEmpty(), now, now)
            )
            recalcMemberCount(familyId)
            insertSystemMessage(familyId, userId, displayName, "$displayName joined the family")
            true
        }
    }

    // -------------------------------------------------------------------------
    // Requests, Members, Roles, Relation Tags, Rejoin, Ownership, Link Controls
    // -------------------------------------------------------------------------

    suspend fun listPendingRequests(familyId: String): List<FamilyJoinRequest> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            """SELECT family_id, user_id, display_name, username, avatar_url, status, invite_code, created_at
               FROM family_requests WHERE family_id = ? AND status = 'pending' ORDER BY created_at ASC""",
            arrayOf(familyId)
        ).use { c ->
            val list = ArrayList<FamilyJoinRequest>()
            while (c.moveToNext()) {
                list.add(
                    FamilyJoinRequest(
                        familyId = c.getString(0),
                        userId = c.getString(1),
                        displayName = c.getString(2),
                        username = c.getString(3),
                        avatarUrl = c.getString(4)?.takeIf { it.isNotBlank() },
                        status = c.getString(5),
                        inviteCode = c.getString(6)?.takeIf { it.isNotBlank() },
                        createdAt = c.getString(7)
                    )
                )
            }
            list
        }
    }

    suspend fun reviewJoinRequest(familyId: String, reviewerId: String, targetUserId: String, approve: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireAdminOrOwner(familyId, reviewerId)
                val db = dbHelper.writableDatabase
                val famName = familyName(familyId)
                val reqName = db.rawQuery("SELECT display_name FROM family_requests WHERE family_id = ? AND user_id = ?", arrayOf(familyId, targetUserId))
                    .use { if (it.moveToFirst()) it.getString(0) else "Member" }
                val now = nowIso()
                db.execSQL(
                    "UPDATE family_requests SET status = ?, reviewed_at = ?, reviewed_by = ? WHERE family_id = ? AND user_id = ?",
                    arrayOf(if (approve) "approved" else "rejected", now, reviewerId, familyId, targetUserId)
                )
                if (approve) {
                    db.execSQL(
                        "UPDATE family_members SET status = 'active', updated_at = ? WHERE family_id = ? AND user_id = ?",
                        arrayOf(now, familyId, targetUserId)
                    )
                    recalcMemberCount(familyId)
                    insertSystemMessage(familyId, reviewerId, "System", "$reqName joined the family")
                    notificationsRepo.createNotification(
                        userId = targetUserId,
                        actorId = reviewerId,
                        type = NotificationType.FAMILY_JOIN_APPROVED,
                        title = "Joined $famName",
                        message = "Your request to join $famName was approved!",
                        referenceId = familyId
                    )
                } else {
                    db.execSQL(
                        "UPDATE family_members SET status = 'left', updated_at = ? WHERE family_id = ? AND user_id = ?",
                        arrayOf(now, familyId, targetUserId)
                    )
                    notificationsRepo.createNotification(
                        userId = targetUserId,
                        actorId = reviewerId,
                        type = NotificationType.FAMILY_JOIN_REJECTED,
                        title = "Request Declined",
                        message = "Your request to join $famName was declined.",
                        referenceId = familyId
                    )
                }
                api.reviewRequest(familyId, targetUserId, approve)
                Unit
            }
        }

    suspend fun reviewAllRequests(familyId: String, reviewerId: String, approve: Boolean): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pending = listPendingRequests(familyId)
                pending.forEach { reviewJoinRequest(familyId, reviewerId, it.userId, approve) }
                api.reviewAllRequests(familyId, approve)
                pending.size
            }
        }

    suspend fun listMembers(
        familyId: String,
        includeRemoved: Boolean = false,
        query: String = "",
        offset: Int = 0,
        limit: Int = FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
    ): List<FamilyMember> = withContext(Dispatchers.IO) {
        val statusFilter = if (includeRemoved) "fm.status = 'removed'" else "fm.status = 'active'"
        dbHelper.readableDatabase.rawQuery(
            """SELECT fm.family_id, fm.user_id, fm.role, fm.status, fm.relation_tag,
                      fm.display_name, fm.username, fm.avatar_url, fm.joined_at, fm.removed_at,
                      COALESCE(p.is_verified, 0), COALESCE(p.is_online, 0)
               FROM family_members fm
               LEFT JOIN profiles p ON p.id = fm.user_id
               WHERE fm.family_id = ? AND $statusFilter
               ORDER BY CASE fm.role WHEN 'owner' THEN 0 WHEN 'admin' THEN 1 ELSE 2 END, fm.display_name ASC
               LIMIT ? OFFSET ?""",
            arrayOf(familyId, limit.toString(), offset.toString())
        ).use { c ->
            val list = ArrayList<FamilyMember>()
            while (c.moveToNext()) {
                val m = FamilyMember(
                    familyId = c.getString(0),
                    userId = c.getString(1),
                    role = c.getString(2),
                    status = c.getString(3),
                    relationTag = c.getString(4)?.takeIf { it.isNotBlank() },
                    displayName = c.getString(5),
                    username = c.getString(6),
                    avatarUrl = c.getString(7)?.takeIf { it.isNotBlank() },
                    joinedAt = c.getString(8),
                    removedAt = c.getString(9)?.takeIf { it.isNotBlank() },
                    isVerified = c.getInt(10) == 1,
                    isOnline = c.getInt(11) == 1
                )
                list.add(m)
            }
            val q = query.trim().lowercase()
            if (q.isEmpty()) list
            else list.filter {
                it.displayName.lowercase().contains(q) ||
                    it.username.lowercase().contains(q) ||
                    it.relationTag.orEmpty().lowercase().contains(q)
            }
        }
    }

    suspend fun setRelationTag(familyId: String, targetUserId: String, tag: String): Unit =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "UPDATE family_members SET relation_tag = ?, updated_at = ? WHERE family_id = ? AND user_id = ?",
                arrayOf(tag, nowIso(), familyId, targetUserId)
            )
            api.updateRelationTag(familyId, targetUserId, tag)
        }

    suspend fun setMemberRole(familyId: String, actorId: String, targetUserId: String, newRole: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireOwner(familyId, actorId)
                require(newRole == "admin" || newRole == "member") { "Invalid role" }
                dbHelper.writableDatabase.execSQL(
                    "UPDATE family_members SET role = ?, updated_at = ? WHERE family_id = ? AND user_id = ?",
                    arrayOf(newRole, nowIso(), familyId, targetUserId)
                )
                api.updateRole(familyId, targetUserId, newRole)
                Unit
            }
        }

    suspend fun removeMember(familyId: String, actorId: String, targetUserId: String, targetName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireAdminOrOwner(familyId, actorId)
                require(targetUserId != actorId) { "Use Leave Family to leave." }
                val targetRole = memberRole(familyId, targetUserId)
                require(targetRole != "owner") { "Cannot remove the Family Owner." }
                val now = nowIso()
                dbHelper.writableDatabase.execSQL(
                    "UPDATE family_members SET status = 'removed', role = 'member', removed_at = ?, removed_by = ?, updated_at = ? WHERE family_id = ? AND user_id = ?",
                    arrayOf(now, actorId, now, familyId, targetUserId)
                )
                recalcMemberCount(familyId)
                insertSystemMessage(familyId, actorId, "System", "Removed $targetName")
                api.removeMember(familyId, targetUserId)
                Unit
            }
        }

    suspend fun allowRejoin(familyId: String, actorId: String, targetUserId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireAdminOrOwner(familyId, actorId)
                dbHelper.writableDatabase.execSQL(
                    "UPDATE family_members SET status = 'left', updated_at = ? WHERE family_id = ? AND user_id = ? AND status = 'removed'",
                    arrayOf(nowIso(), familyId, targetUserId)
                )
                api.allowRejoin(familyId, targetUserId)
                Unit
            }
        }

    suspend fun transferOwnership(familyId: String, ownerId: String, newOwnerId: String, newOwnerName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireOwner(familyId, ownerId)
                require(newOwnerId != ownerId) { "Select another active member." }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL("UPDATE families SET owner_id = ?, updated_at = ? WHERE id = ?", arrayOf(newOwnerId, now, familyId))
                db.execSQL("UPDATE family_members SET role = 'admin', updated_at = ? WHERE family_id = ? AND user_id = ?", arrayOf(now, familyId, ownerId))
                db.execSQL("UPDATE family_members SET role = 'owner', updated_at = ? WHERE family_id = ? AND user_id = ?", arrayOf(now, familyId, newOwnerId))
                insertSystemMessage(familyId, ownerId, "System", "Ownership transferred to $newOwnerName")
                api.transferOwnership(familyId, newOwnerId)
                Unit
            }
        }

    suspend fun leaveFamily(familyId: String, userId: String, userName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val role = memberRole(familyId, userId)
                require(role != "owner") { "Transfer ownership to another member before leaving." }
                dbHelper.writableDatabase.execSQL(
                    "UPDATE family_members SET status = 'left', role = 'member', updated_at = ? WHERE family_id = ? AND user_id = ?",
                    arrayOf(nowIso(), familyId, userId)
                )
                recalcMemberCount(familyId)
                insertSystemMessage(familyId, userId, userName, "$userName left the family")
                api.leaveFamily(familyId)
                Unit
            }
        }

    suspend fun deleteFamily(familyId: String, ownerId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireOwner(familyId, ownerId)
            val famName = familyName(familyId)
            val members = listMembers(familyId, limit = FamilyConstants.FAMILY_MAX_MEMBERS)
            val db = dbHelper.writableDatabase
            for (m in members) {
                if (m.userId != ownerId) {
                    notificationsRepo.createNotification(
                        userId = m.userId,
                        actorId = ownerId,
                        type = NotificationType.FAMILY_DELETED,
                        title = "Family Deleted",
                        message = "$famName was deleted by the owner.",
                        referenceId = familyId
                    )
                }
            }
            val oldCode = db.rawQuery("SELECT invite_code FROM families WHERE id = ?", arrayOf(familyId))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            db.execSQL("DELETE FROM family_message_reads WHERE family_id = ?", arrayOf(familyId))
            db.execSQL("DELETE FROM family_messages WHERE family_id = ?", arrayOf(familyId))
            db.execSQL("DELETE FROM family_requests WHERE family_id = ?", arrayOf(familyId))
            db.execSQL("DELETE FROM family_invites WHERE family_id = ?", arrayOf(familyId))
            db.execSQL("DELETE FROM family_members WHERE family_id = ?", arrayOf(familyId))
            db.execSQL("DELETE FROM families WHERE id = ?", arrayOf(familyId))
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    if (!oldCode.isNullOrBlank()) {
                        fs.collection(FirestoreCollections.FAMILY_INVITE_LINKS).document(oldCode).delete().await()
                    }
                    fs.collection(FirestoreCollections.USERS).document(ownerId)
                        .collection(FirestoreCollections.USER_FAMILY_MEMBERSHIPS).document(familyId).delete().await()
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId).delete().await()
                }
            }
            api.deleteFamily(familyId)
            Unit
        }
    }

    suspend fun setMuted(familyId: String, userId: String, seconds: Long?): Unit = withContext(Dispatchers.IO) {
        val isAlways = seconds == -1L
        val until = if (seconds != null && seconds > 0L) Instant.now().plusSeconds(seconds).toString() else ""
        dbHelper.writableDatabase.execSQL(
            "UPDATE family_members SET is_muted_always = ?, muted_until = ?, updated_at = ? WHERE family_id = ? AND user_id = ?",
            arrayOf<Any>(if (isAlways) 1 else 0, until, nowIso(), familyId, userId)
        )
        api.muteFamily(familyId, seconds)
    }

    suspend fun clearChatForMe(familyId: String, userId: String): Unit = withContext(Dispatchers.IO) {
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            "UPDATE family_members SET cleared_at = ?, last_read_at = ?, updated_at = ? WHERE family_id = ? AND user_id = ?",
            arrayOf(now, now, now, familyId, userId)
        )
    }

    suspend fun resetInviteLink(familyId: String, actorId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            requireAdminOrOwner(familyId, actorId)
            val db = dbHelper.writableDatabase
            val oldCode = db.rawQuery("SELECT invite_code FROM families WHERE id = ?", arrayOf(familyId))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            val famName = familyName(familyId)
            val newCode = generateInviteCode()
            db.execSQL(
                "UPDATE families SET invite_code = ?, invite_link_enabled = 1, updated_at = ? WHERE id = ?",
                arrayOf(newCode, nowIso(), familyId)
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId).update(
                        mapOf(
                            "inviteCode" to newCode,
                            "inviteLinkEnabled" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    fs.collection(FirestoreCollections.FAMILY_INVITE_LINKS).document(newCode).set(
                        mapOf(
                            "code" to newCode,
                            "familyId" to familyId,
                            "familyName" to famName.take(80),
                            "enabled" to true,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    if (!oldCode.isNullOrBlank() && oldCode != newCode) {
                        fs.collection(FirestoreCollections.FAMILY_INVITE_LINKS).document(oldCode).delete().await()
                    }
                }
            }
            api.resetInviteLink(familyId)
            newCode
        }
    }

    suspend fun setInviteLinkEnabled(familyId: String, actorId: String, enabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireAdminOrOwner(familyId, actorId)
                dbHelper.writableDatabase.execSQL(
                    "UPDATE families SET invite_link_enabled = ?, updated_at = ? WHERE id = ?",
                    arrayOf<Any>(if (enabled) 1 else 0, nowIso(), familyId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.FAMILIES).document(familyId).update(
                            mapOf(
                                "inviteLinkEnabled" to enabled,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
                api.setInviteLinkEnabled(familyId, enabled)
                Unit
            }
        }

    // -------------------------------------------------------------------------
    // Family Chat Messages (shared store, single write per message, page size 50)
    // -------------------------------------------------------------------------

    suspend fun loadMessagesPage(
        familyId: String,
        beforeIso: String? = null,
        limit: Int = FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE,
        viewerUserId: String? = null
    ): List<FamilyMessage> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val where = StringBuilder("WHERE fm.family_id = ?")
        val args = ArrayList<String>().apply { add(familyId) }
        if (!viewerUserId.isNullOrBlank()) {
            val clearedAt = db.rawQuery(
                "SELECT cleared_at FROM family_members WHERE family_id = ? AND user_id = ?",
                arrayOf(familyId, viewerUserId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }
            if (!clearedAt.isNullOrBlank()) {
                where.append(" AND fm.created_at > ?")
                args.add(clearedAt)
            }
        }
        if (!beforeIso.isNullOrBlank()) {
            where.append(" AND fm.created_at < ?")
            args.add(beforeIso)
        }
        args.add(limit.toString())

        val list = ArrayList<FamilyMessage>()
        db.rawQuery(
            """SELECT fm.id, fm.family_id, fm.sender_id, fm.sender_name, fm.sender_username,
                      fm.sender_avatar, fm.sender_role, fm.sender_relation_tag, fm.type, fm.content,
                      fm.media_url, fm.media_type, fm.reply_to_message_id, fm.reply_to_json,
                      fm.mentions_json, fm.reactions_json, fm.is_pinned, fm.is_deleted,
                      fm.deleted_by_role, fm.safe_checkin_at, fm.created_at, fm.updated_at,
                      COALESCE(p.is_verified, 0), COALESCE(p.bubble_style, 'default')
               FROM family_messages fm
               LEFT JOIN profiles p ON p.id = fm.sender_id
               $where
               ORDER BY fm.created_at DESC
               LIMIT ?""",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val isDeleted = c.getInt(17) == 1
                val replyMeta = c.getString(13)?.let { raw ->
                    runCatching { JSONObject(raw) }.getOrNull()
                }
                val seenCount = db.rawQuery(
                    "SELECT COUNT(*) FROM family_message_reads WHERE message_id = ?",
                    arrayOf(id)
                ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

                list.add(
                    FamilyMessage(
                        id = id,
                        familyId = c.getString(1),
                        senderId = c.getString(2),
                        senderName = c.getString(3),
                        senderUsername = c.getString(4).orEmpty(),
                        senderAvatar = c.getString(5)?.takeIf { it.isNotBlank() },
                        senderRole = c.getString(6) ?: "member",
                        senderRelationTag = c.getString(7)?.takeIf { it.isNotBlank() },
                        type = c.getString(8) ?: "text",
                        content = if (isDeleted) "This message was deleted" else c.getString(9).orEmpty(),
                        mediaUrl = if (isDeleted) null else c.getString(10)?.takeIf { it.isNotBlank() },
                        mediaType = if (isDeleted) null else c.getString(11)?.takeIf { it.isNotBlank() },
                        replyToMessageId = c.getString(12)?.takeIf { it.isNotBlank() },
                        replyPreviewText = replyMeta?.optString("content")?.takeIf { it.isNotBlank() },
                        replySenderName = replyMeta?.optString("senderName")?.takeIf { it.isNotBlank() },
                        mentions = parseStringList(c.getString(14)),
                        reactions = parseReactions(c.getString(15)),
                        isPinned = c.getInt(16) == 1,
                        isDeleted = isDeleted,
                        deletedByRole = c.getString(18)?.takeIf { it.isNotBlank() },
                        safeCheckInAt = c.getString(19)?.takeIf { it.isNotBlank() },
                        createdAt = c.getString(20).orEmpty(),
                        updatedAt = c.getString(21).orEmpty(),
                        senderIsVerified = c.getInt(22) == 1,
                        bubbleStyle = c.getString(23).orEmpty().ifBlank { "default" },
                        seenCount = seenCount
                    )
                )
            }
        }
        list.reversed()
    }

    suspend fun sendMessage(
        familyId: String,
        senderId: String,
        senderName: String,
        senderUsername: String,
        senderAvatar: String?,
        type: String, // text | image | voice | sticker | safe_checkin
        content: String,
        mediaUrl: String? = null,
        mediaType: String? = null,
        replyTo: FamilyMessage? = null
    ): Result<FamilyMessage> = withContext(Dispatchers.IO) {
        runCatching {
            val (isSusp, suspReason) = suspendedState(familyId)
            require(!isSusp) { "This family is suspended${if (suspReason.isNotBlank()) ": $suspReason" else "."}" }
            val myStatus = memberStatus(familyId, senderId)
            require(myStatus == "active") { "Only active family members can send messages." }
            val myRole = memberRole(familyId, senderId)
            val onlyAdmins = dbHelper.readableDatabase.rawQuery(
                "SELECT only_admins_can_send FROM families WHERE id = ?", arrayOf(familyId)
            ).use { if (it.moveToFirst()) it.getInt(0) == 1 else false }
            require(!onlyAdmins || myRole == "owner" || myRole == "admin") {
                "Only admins can send messages right now."
            }
            if (type == "text") {
                require(bannedWords.inspect(content) !is BannedWordsCheck.CheckResult.Blocked) {
                    "Message contains a restricted word."
                }
            }

            val relationTag = dbHelper.readableDatabase.rawQuery(
                "SELECT relation_tag FROM family_members WHERE family_id = ? AND user_id = ?",
                arrayOf(familyId, senderId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }

            val mentions = Regex("@([a-zA-Z0-9_]{3,32})").findAll(content).map { it.groupValues[1] }.distinct().toList()
            val msgId = CryptoUtils.generateId("fmsg")
            val now = nowIso()
            val safeAt = if (type == "safe_checkin") now else null
            val replyJson = replyTo?.let {
                JSONObject().put("senderName", it.senderName).put("content", it.content.take(120)).toString()
            }

            val db = dbHelper.writableDatabase
            // Single shared write into family_messages
            db.execSQL(
                """INSERT INTO family_messages
                   (id, family_id, sender_id, sender_name, sender_username, sender_avatar, sender_role,
                    sender_relation_tag, type, content, media_url, media_type, reply_to_message_id, reply_to_json,
                    mentions_json, reactions_json, is_pinned, is_deleted, safe_checkin_at, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, '{}', 0, 0, ?, ?, ?)""",
                arrayOf<Any>(
                    msgId, familyId, senderId, senderName, senderUsername, senderAvatar.orEmpty(),
                    myRole, relationTag.orEmpty(), type, content.trim().take(8000),
                    mediaUrl.orEmpty(), mediaType.orEmpty(), replyTo?.id.orEmpty(), replyJson.orEmpty(),
                    JSONArray(mentions).toString(), safeAt.orEmpty(), now, now
                )
            )
            val preview = when (type) {
                "safe_checkin" -> "✅ I'm safe"
                "image" -> "📷 Photo"
                "voice" -> "🎤 Voice message"
                "sticker" -> "Sticker: $content"
                else -> content.take(120)
            }
            db.execSQL(
                """UPDATE families SET last_message_id = ?, last_message_text = ?, last_message_sender_id = ?,
                   last_message_sender_name = ?, last_message_at = ?, updated_at = ? WHERE id = ?""",
                arrayOf(msgId, preview, senderId, senderName, now, now, familyId)
            )
            db.execSQL(
                "UPDATE family_members SET last_read_at = ? WHERE family_id = ? AND user_id = ?",
                arrayOf(now, familyId, senderId)
            )

            // Mentions notifications (family_mention)
            val famName = familyName(familyId)
            val mentionedIds = HashSet<String>()
            for (uname in mentions) {
                val targetId = db.rawQuery(
                    "SELECT user_id FROM family_members WHERE family_id = ? AND LOWER(username) = LOWER(?) AND status = 'active' LIMIT 1",
                    arrayOf(familyId, uname)
                ).use { if (it.moveToFirst()) it.getString(0) else null }
                if (targetId != null && targetId != senderId) {
                    mentionedIds.add(targetId)
                    notificationsRepo.createNotification(
                        userId = targetId,
                        actorId = senderId,
                        type = NotificationType.FAMILY_MENTION,
                        title = "$senderName mentioned you in $famName",
                        message = content.take(120),
                        referenceId = familyId,
                        actorDisplayName = senderName,
                        actorUsername = senderUsername
                    )
                }
            }

            // General family_message notifications for active unmuted members (skip sender & already mentioned)
            val nowInstant = Instant.now()
            val recipients = db.rawQuery(
                "SELECT user_id, is_muted_always, muted_until FROM family_members WHERE family_id = ? AND status = 'active' AND user_id != ?",
                arrayOf(familyId, senderId)
            ).use { c ->
                val list = ArrayList<String>()
                while (c.moveToNext()) {
                    val uid = c.getString(0)
                    val mutedAlways = c.getInt(1) == 1
                    val mutedUntil = c.getString(2).orEmpty()
                    val mutedByTime = mutedUntil.isNotBlank() && runCatching {
                        Instant.parse(mutedUntil).isAfter(nowInstant)
                    }.getOrDefault(false)
                    if (!mutedAlways && !mutedByTime && uid !in mentionedIds) {
                        list.add(uid)
                    }
                }
                list
            }
            for (targetId in recipients.take(200)) {
                notificationsRepo.createNotification(
                    userId = targetId,
                    actorId = senderId,
                    type = NotificationType.FAMILY_MESSAGE,
                    title = famName,
                    message = "$senderName: $preview",
                    referenceId = familyId,
                    actorDisplayName = senderName,
                    actorUsername = senderUsername
                )
            }

            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    val msgDoc = hashMapOf<String, Any>(
                        "id" to msgId,
                        "familyId" to familyId,
                        "senderId" to senderId,
                        "senderName" to senderName.take(80),
                        "senderUsername" to senderUsername.take(32),
                        "senderRole" to myRole,
                        "type" to type,
                        "content" to content.trim().take(8000),
                        "mentions" to mentions,
                        "reactions" to emptyMap<String, List<String>>(),
                        "isPinned" to false,
                        "isDeleted" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!senderAvatar.isNullOrBlank() && !senderAvatar.startsWith("data:")) {
                        msgDoc["senderAvatar"] = senderAvatar.take(1024)
                    }
                    if (!relationTag.isNullOrBlank()) msgDoc["senderRelationTag"] = relationTag.take(40)
                    if (!mediaUrl.isNullOrBlank() && !mediaUrl.startsWith("data:")) msgDoc["mediaUrl"] = mediaUrl.take(1024)
                    if (!mediaType.isNullOrBlank()) msgDoc["mediaType"] = mediaType.take(64)
                    replyTo?.id?.let { msgDoc["replyToMessageId"] = it }
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId)
                        .collection("messages").document(msgId).set(msgDoc).await()
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId).update(
                        mapOf(
                            "lastMessageId" to msgId,
                            "lastMessageText" to preview,
                            "lastMessageSenderId" to senderId,
                            "lastMessageSenderName" to senderName.take(80),
                            "lastMessageAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            api.sendMessage(
                familyId,
                JSONObject()
                    .put("id", msgId)
                    .put("type", type)
                    .put("content", content)
                    .put("mentions", JSONArray(mentions))
            )

            FamilyMessage(
                id = msgId,
                familyId = familyId,
                senderId = senderId,
                senderName = senderName,
                senderUsername = senderUsername,
                senderAvatar = senderAvatar,
                senderRole = myRole,
                senderRelationTag = relationTag,
                type = type,
                content = content,
                mediaUrl = mediaUrl,
                mediaType = mediaType,
                replyToMessageId = replyTo?.id,
                replyPreviewText = replyTo?.content,
                replySenderName = replyTo?.senderName,
                mentions = mentions,
                safeCheckInAt = safeAt,
                createdAt = now,
                updatedAt = now
            )
        }
    }

    suspend fun toggleReaction(familyId: String, messageId: String, userId: String, emoji: String): Unit =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val raw = db.rawQuery("SELECT reactions_json FROM family_messages WHERE id = ?", arrayOf(messageId))
                .use { if (it.moveToFirst()) it.getString(0) else "{}" }
            val map = parseReactions(raw).mapValues { it.value.toMutableList() }.toMutableMap()
            val list = map.getOrPut(emoji) { mutableListOf() }
            if (userId in list) {
                list.remove(userId)
                if (list.isEmpty()) map.remove(emoji)
            } else list.add(userId)
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, JSONArray(v)) }
            db.execSQL("UPDATE family_messages SET reactions_json = ?, updated_at = ? WHERE id = ?", arrayOf(obj.toString(), nowIso(), messageId))
            api.reactMessage(familyId, messageId, emoji)
        }

    suspend fun togglePinMessage(familyId: String, actorId: String, messageId: String, pin: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireAdminOrOwner(familyId, actorId)
                val db = dbHelper.writableDatabase
                val rawPins = db.rawQuery("SELECT pinned_messages_json FROM families WHERE id = ?", arrayOf(familyId))
                    .use { if (it.moveToFirst()) it.getString(0) else "[]" }
                val pins = parseStringList(rawPins).toMutableList()
                if (pin) {
                    if (messageId !in pins) {
                        require(pins.size < FamilyConstants.FAMILY_MAX_PINNED_MESSAGES) {
                            "Maximum ${FamilyConstants.FAMILY_MAX_PINNED_MESSAGES} pinned messages per family."
                        }
                        pins.add(messageId)
                    }
                } else {
                    pins.remove(messageId)
                }
                db.execSQL("UPDATE family_messages SET is_pinned = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (pin) 1 else 0, nowIso(), messageId))
                db.execSQL("UPDATE families SET pinned_messages_json = ?, updated_at = ? WHERE id = ?", arrayOf(JSONArray(pins).toString(), nowIso(), familyId))
                api.pinMessage(familyId, messageId, pin)
                Unit
            }
        }

    suspend fun deleteMessage(familyId: String, actorId: String, messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                val senderId = db.rawQuery("SELECT sender_id FROM family_messages WHERE id = ?", arrayOf(messageId))
                    .use { if (it.moveToFirst()) it.getString(0) else null } ?: error("Message not found")
                val role = memberRole(familyId, actorId)
                require(senderId == actorId || role == "owner" || role == "admin") {
                    "You can only delete your own messages."
                }
                db.execSQL(
                    "UPDATE family_messages SET is_deleted = 1, deleted_by = ?, deleted_by_role = ?, updated_at = ? WHERE id = ?",
                    arrayOf(actorId, role, nowIso(), messageId)
                )
                api.deleteMessage(familyId, messageId)
                Unit
            }
        }

    suspend fun markLatestRead(familyId: String, userId: String, displayName: String, messageId: String): Unit =
        withContext(Dispatchers.IO) {
            val now = nowIso()
            dbHelper.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO family_message_reads (message_id, family_id, user_id, display_name, read_at) VALUES (?, ?, ?, ?, ?)",
                arrayOf(messageId, familyId, userId, displayName, now)
            )
            dbHelper.writableDatabase.execSQL(
                "UPDATE family_members SET last_read_at = ? WHERE family_id = ? AND user_id = ?",
                arrayOf(now, familyId, userId)
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId)
                        .collection("reads").document(userId).set(
                            mapOf(
                                "userId" to userId,
                                "displayName" to displayName.take(80),
                                "messageId" to messageId,
                                "readAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            api.markRead(familyId, messageId)
        }

    suspend fun reportFamilyOrMessage(
        reporterId: String,
        familyId: String,
        categoryKey: String,
        details: String,
        message: FamilyMessage? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val famName = familyName(familyId)
            val id = CryptoUtils.generateId("rpt")
            val now = nowIso()
            val source = if (message != null) "family_chat" else "family_profile"
            val contextDetails = if (message != null) {
                "Family: $famName ($familyId) | Message (${message.id}) by ${message.senderName}: \"${message.content.take(240)}\"\n$details"
            } else {
                "Family: $famName ($familyId)\n$details"
            }
            dbHelper.writableDatabase.execSQL(
                """INSERT INTO user_reports
                   (id, reporter_id, reported_user_id, reported_username, reported_display_name,
                    category, details, source, target_type, also_blocked, status, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 'pending', ?, ?)""",
                arrayOf<Any>(
                    id,
                    reporterId,
                    message?.senderId ?: familyId,
                    message?.senderUsername.orEmpty(),
                    message?.senderName ?: famName,
                    categoryKey,
                    contextDetails.trim().take(1500),
                    source,
                    if (message != null) "family_message" else "family",
                    now,
                    now
                )
            )
            // Hook notification for moderators (Part 7 admin panel)
            notificationsRepo.createNotification(
                userId = "system_moderators",
                actorId = "system",
                type = NotificationType.FAMILY_MESSAGE_REPORT,
                title = "Family report: $famName",
                message = "Category: $categoryKey",
                referenceId = id
            )
            api.reportFamily(
                familyId,
                JSONObject()
                    .put("category", categoryKey)
                    .put("details", contextDetails)
                    .put("source", source)
                    .apply { if (message != null) put("messageId", message.id) }
            )
            Unit
        }
    }

    suspend fun setTypingStatus(
        familyId: String,
        userId: String,
        displayName: String,
        isTyping: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val fs = FirebaseClient.getFirestore(context)
        if (!isTyping) {
            db.execSQL(
                "DELETE FROM family_typing_status WHERE family_id = ? AND user_id = ?",
                arrayOf(familyId, userId)
            )
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.FAMILIES).document(familyId)
                        .collection("typing").document(userId).delete().await()
                }
            }
            return@withContext
        }
        val count = db.rawQuery(
            "SELECT member_count FROM families WHERE id = ?",
            arrayOf(familyId)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        if (count > FamilyConstants.FAMILY_LARGE_THRESHOLD) return@withContext
        db.execSQL(
            """INSERT OR REPLACE INTO family_typing_status (family_id, user_id, display_name, updated_at)
               VALUES (?, ?, ?, ?)""",
            arrayOf(familyId, userId, displayName, nowIso())
        )
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.FAMILIES).document(familyId)
                    .collection("typing").document(userId).set(
                        mapOf(
                            "userId" to userId,
                            "displayName" to displayName.take(80),
                            "expiresAt" to (System.currentTimeMillis() + 8_000L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
        }
    }

    suspend fun upsertMessageFromRemote(
        familyId: String,
        msgId: String,
        senderId: String,
        senderName: String,
        senderUsername: String,
        senderAvatar: String?,
        senderRole: String,
        senderRelationTag: String?,
        type: String,
        content: String,
        mediaUrl: String?,
        mediaType: String?,
        replyToMessageId: String?,
        mentions: List<String>,
        reactions: Map<String, List<String>>,
        isPinned: Boolean,
        isDeleted: Boolean,
        createdAtIso: String
    ) = withContext(Dispatchers.IO) {
        val reactionsObj = JSONObject()
        reactions.forEach { (k, v) -> reactionsObj.put(k, JSONArray(v)) }
        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO family_messages
               (id, family_id, sender_id, sender_name, sender_username, sender_avatar, sender_role,
                sender_relation_tag, type, content, media_url, media_type, reply_to_message_id, reply_to_json,
                mentions_json, reactions_json, is_pinned, is_deleted, safe_checkin_at, created_at, updated_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, '', ?, ?, ?, ?, '', ?, ?)""",
            arrayOf<Any>(
                msgId, familyId, senderId, senderName, senderUsername, senderAvatar.orEmpty(),
                senderRole, senderRelationTag.orEmpty(), type, content,
                mediaUrl.orEmpty(), mediaType.orEmpty(), replyToMessageId.orEmpty(),
                JSONArray(mentions).toString(), reactionsObj.toString(),
                if (isPinned) 1 else 0, if (isDeleted) 1 else 0, createdAtIso, nowIso()
            )
        )
    }

    suspend fun upsertFamilyMetaFromRemote(
        familyId: String,
        name: String?,
        photoUrl: String?,
        memberCount: Int?,
        joinApprovalRequired: Boolean?,
        onlyAdminsCanSend: Boolean?,
        inviteCode: String?,
        inviteLinkEnabled: Boolean?,
        lastMessageText: String?,
        lastMessageSenderName: String?
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        name?.let { db.execSQL("UPDATE families SET name = ?, updated_at = ? WHERE id = ?", arrayOf(it, now, familyId)) }
        photoUrl?.let { db.execSQL("UPDATE families SET photo_url = ?, updated_at = ? WHERE id = ?", arrayOf(it, now, familyId)) }
        memberCount?.let { db.execSQL("UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(it, now, familyId)) }
        joinApprovalRequired?.let { db.execSQL("UPDATE families SET join_approval_required = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (it) 1 else 0, now, familyId)) }
        onlyAdminsCanSend?.let { db.execSQL("UPDATE families SET only_admins_can_send = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (it) 1 else 0, now, familyId)) }
        inviteCode?.let { db.execSQL("UPDATE families SET invite_code = ?, updated_at = ? WHERE id = ?", arrayOf(it, now, familyId)) }
        inviteLinkEnabled?.let { db.execSQL("UPDATE families SET invite_link_enabled = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (it) 1 else 0, now, familyId)) }
        lastMessageText?.let { db.execSQL("UPDATE families SET last_message_text = ?, updated_at = ? WHERE id = ?", arrayOf(it, now, familyId)) }
        lastMessageSenderName?.let { db.execSQL("UPDATE families SET last_message_sender_name = ?, updated_at = ? WHERE id = ?", arrayOf(it, now, familyId)) }
    }

    suspend fun upsertReadFromRemote(familyId: String, userId: String, displayName: String, messageId: String) =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO family_message_reads (message_id, family_id, user_id, display_name, read_at) VALUES (?, ?, ?, ?, ?)",
                arrayOf(messageId, familyId, userId, displayName, nowIso())
            )
        }

    suspend fun upsertRequestFromRemote(
        familyId: String,
        userId: String,
        displayName: String,
        username: String,
        avatarUrl: String?,
        status: String
    ) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO family_requests
               (family_id, user_id, display_name, username, avatar_url, status, invite_code, created_at)
               VALUES (?, ?, ?, ?, ?, ?, '', ?)""",
            arrayOf<Any>(familyId, userId, displayName, username, avatarUrl.orEmpty(), status, nowIso())
        )
    }

    suspend fun upsertInviteFromRemote(
        inviteId: String,
        familyId: String,
        familyName: String,
        familyPhotoUrl: String?,
        inviterId: String,
        inviterName: String,
        inviteeId: String,
        status: String
    ) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO family_invites
               (id, family_id, family_name, family_photo_url, inviter_id, inviter_name, invitee_id, status, created_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any>(inviteId, familyId, familyName, familyPhotoUrl.orEmpty(), inviterId, inviterName, inviteeId, status, nowIso())
        )
    }

    suspend fun listTypingUsers(familyId: String, currentUserId: String): List<String> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val count = db.rawQuery(
                "SELECT member_count FROM families WHERE id = ?",
                arrayOf(familyId)
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (count > FamilyConstants.FAMILY_LARGE_THRESHOLD) return@withContext emptyList()
            val cutoff = Instant.now().minusSeconds(8).toString()
            db.rawQuery(
                """SELECT display_name FROM family_typing_status
                   WHERE family_id = ? AND user_id != ? AND updated_at >= ?
                   ORDER BY updated_at DESC LIMIT 5""",
                arrayOf(familyId, currentUserId, cutoff)
            ).use { c ->
                val list = ArrayList<String>()
                while (c.moveToNext()) list.add(c.getString(0))
                list
            }
        }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun memberRole(familyId: String, userId: String): String =
        dbHelper.readableDatabase.rawQuery(
            "SELECT role FROM family_members WHERE family_id = ? AND user_id = ?",
            arrayOf(familyId, userId)
        ).use { if (it.moveToFirst()) it.getString(0) ?: "member" else "member" }

    private fun memberStatus(familyId: String, userId: String): String? =
        dbHelper.readableDatabase.rawQuery(
            "SELECT status FROM family_members WHERE family_id = ? AND user_id = ?",
            arrayOf(familyId, userId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun familyName(familyId: String): String =
        dbHelper.readableDatabase.rawQuery("SELECT name FROM families WHERE id = ?", arrayOf(familyId))
            .use { if (it.moveToFirst()) it.getString(0) else "Family" }

    private fun requireOwner(familyId: String, userId: String) {
        require(memberRole(familyId, userId) == "owner") { "Only the Family Owner can perform this action." }
    }

    private fun requireAdminOrOwner(familyId: String, userId: String) {
        val role = memberRole(familyId, userId)
        require(role == "owner" || role == "admin") { "Only Family Admins or the Owner can perform this action." }
    }

    private fun recalcMemberCount(familyId: String) {
        val count = dbHelper.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM family_members WHERE family_id = ? AND status = 'active'",
            arrayOf(familyId)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        dbHelper.writableDatabase.execSQL(
            "UPDATE families SET member_count = ?, updated_at = ? WHERE id = ?",
            arrayOf<Any>(count, nowIso(), familyId)
        )
    }

    private fun insertSystemMessage(familyId: String, actorId: String, actorName: String, text: String) {
        val now = nowIso()
        val id = CryptoUtils.generateId("fsys")
        dbHelper.writableDatabase.execSQL(
            """INSERT INTO family_messages
               (id, family_id, sender_id, sender_name, type, content, mentions_json, reactions_json,
                is_pinned, is_deleted, created_at, updated_at)
               VALUES (?, ?, ?, ?, 'system', ?, '[]', '{}', 0, 0, ?, ?)""",
            arrayOf(id, familyId, actorId, actorName, text, now, now)
        )
        dbHelper.writableDatabase.execSQL(
            "UPDATE families SET last_message_id = ?, last_message_text = ?, last_message_sender_name = ?, last_message_at = ?, updated_at = ? WHERE id = ?",
            arrayOf(id, text, actorName, now, now, familyId)
        )
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        }.getOrDefault(emptyList())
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
                val users = List(arr.length()) { arr.getString(it) }
                if (users.isNotEmpty()) map[k] = users
            }
            map
        }.getOrDefault(emptyMap())
    }
}
