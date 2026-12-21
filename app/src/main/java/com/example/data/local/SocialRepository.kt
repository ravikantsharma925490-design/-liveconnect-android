package com.example.data.local

import android.content.Context
import android.database.Cursor
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.BlockedUserItem
import com.example.data.model.ContactMatchItem
import com.example.data.model.FollowCounts
import com.example.data.model.FollowRelationState
import com.example.data.model.FollowRequestItem
import com.example.data.model.SocialUserCard
import com.example.data.model.VerificationRequestItem
import com.example.data.remote.SocialApiClient
import com.example.security.CryptoUtils
import com.example.social.DeviceContactsHelper
import com.example.social.FriendsHelpers
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Social repository backed by the EXACT existing SQLite tables
 * (follows, follow_requests, blocked_users, dismissed_suggestions, verification_requests, user_reports, profiles)
 * and synced with the EXACT existing Firestore collections
 * (follows, follow_requests, blocks, public_profiles, verification_requests, user_reports).
 *
 * Never exposes raw age or phone numbers on any returned card.
 */
class SocialRepository(
    private val context: Context,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = SocialApiClient(context, tokenProvider)
    @Volatile private var lastHydratedUid: String? = null
    @Volatile private var lastHydratedAtMs: Long = 0L

    private fun nowIso(): String = Instant.now().toString()
    private fun compositeId(first: String, second: String): String = "${first}_$second"
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    // -------------------------------------------------------------------------
    // Public Profile & Search
    // -------------------------------------------------------------------------

    /**
     * Pulls latest real profiles from Firestore `public_profiles` into local SQLite
     * cache so existing LiveConnect accounts are immediately searchable & suggestible.
     */
    suspend fun syncPublicProfilesFromFirestore(limit: Long = 100): Unit = withContext(Dispatchers.IO) {
        val fs = FirebaseClient.getFirestore(context) ?: return@withContext
        runCatching {
            val snap = fs.collection(FirestoreCollections.PUBLIC_PROFILES)
                .limit(limit)
                .get()
                .await()
            val db = dbHelper.writableDatabase
            val now = nowIso()
            for (doc in snap.documents) {
                val id = doc.getString("id") ?: doc.id
                val username = doc.getString("username")?.lowercase()?.trim() ?: continue
                if (username.length < 3) continue
                val displayName = doc.getString("displayName").orEmpty().ifBlank { username }
                val avatarUrl = doc.getString("avatarUrl")
                val bio = doc.getString("bio").orEmpty()
                val gender = doc.getString("gender")
                val country = doc.getString("country")
                val isOnline = doc.getBoolean("isOnline") == true
                val isVerified = doc.getBoolean("isVerified") == true
                val isPrivate = doc.getBoolean("isPrivate") == true
                val createdAt = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: now
                val lastSeen = doc.getTimestamp("lastSeen")?.toDate()?.toInstant()?.toString() ?: now
                val updatedAt = doc.getTimestamp("updatedAt")?.toDate()?.toInstant()?.toString() ?: now

                val existing = db.rawQuery("SELECT id FROM profiles WHERE id = ?", arrayOf(id))
                    .use { it.moveToFirst() }
                if (!existing) {
                    db.execSQL(
                        """INSERT OR IGNORE INTO profiles
                           (id, username, display_name, avatar_url, bio, gender, country, is_online, is_verified, is_private, find_friends_enabled, last_seen, created_at, updated_at)
                           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)""",
                        arrayOf<Any>(
                            id, username, displayName, avatarUrl.orEmpty(), bio,
                            gender.orEmpty(), country.orEmpty(),
                            if (isOnline) 1 else 0, if (isVerified) 1 else 0, if (isPrivate) 1 else 0,
                            lastSeen, createdAt, updatedAt
                        )
                    )
                } else {
                    db.execSQL(
                        """UPDATE profiles SET display_name = ?, username = ?, avatar_url = COALESCE(NULLIF(?, ''), avatar_url),
                           bio = ?, gender = COALESCE(NULLIF(?, ''), gender), country = COALESCE(NULLIF(?, ''), country),
                           is_online = ?, is_verified = ?, is_private = ?, last_seen = ?, updated_at = ?
                           WHERE id = ?""",
                        arrayOf<Any>(
                            displayName, username, avatarUrl.orEmpty(), bio,
                            gender.orEmpty(), country.orEmpty(),
                            if (isOnline) 1 else 0, if (isVerified) 1 else 0, if (isPrivate) 1 else 0,
                            lastSeen, updatedAt, id
                        )
                    )
                }
            }
        }
    }

    suspend fun searchUsers(currentUserId: String, query: String): List<SocialUserCard> =
        withContext(Dispatchers.IO) {
            val clean = query.trim().removePrefix("@").lowercase()
            val db = dbHelper.readableDatabase
            val blocked = getBlockedIdsBothWays(currentUserId)

            val cursor = if (clean.isEmpty()) {
                db.rawQuery(
                    """SELECT * FROM profiles WHERE id != ? ORDER BY is_online DESC, is_verified DESC, updated_at DESC LIMIT 40""",
                    arrayOf(currentUserId)
                )
            } else {
                val pattern = "%$clean%"
                db.rawQuery(
                    """SELECT * FROM profiles
                       WHERE id != ? AND (LOWER(username) LIKE ? OR LOWER(display_name) LIKE ?)
                       ORDER BY CASE WHEN LOWER(username) = ? THEN 0 WHEN LOWER(username) LIKE ? THEN 1 ELSE 2 END,
                                is_verified DESC, is_online DESC
                       LIMIT 40""",
                    arrayOf(currentUserId, pattern, pattern, clean, "$clean%")
                )
            }
            cursor.use { c ->
                val list = ArrayList<SocialUserCard>()
                while (c.moveToNext()) {
                    val card = readCard(c)
                    if (card.id in blocked) continue
                    val counts = getFollowCounts(card.id, currentUserId)
                    list.add(
                        card.copy(
                            followersCount = counts.followers,
                            followingCount = counts.following,
                            relation = getFollowRelation(currentUserId, card.id),
                            isRecentlyJoined = FriendsHelpers.isRecentlyJoined(card.createdAt)
                        )
                    )
                }
                list
            }
        }

    suspend fun getPublicProfileCard(currentUserId: String, targetIdOrUsername: String): SocialUserCard? =
        withContext(Dispatchers.IO) {
            val clean = targetIdOrUsername.trim().removePrefix("@")
            val db = dbHelper.readableDatabase
            var card = db.rawQuery(
                "SELECT * FROM profiles WHERE id = ? OR LOWER(username) = LOWER(?) LIMIT 1",
                arrayOf(clean, clean)
            ).use { if (it.moveToFirst()) readCard(it) else null }

            if (card == null) {
                // Attempt single Firestore lookup for deep links / scanned QR codes
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null) {
                    val doc = runCatching {
                        val direct = fs.collection(FirestoreCollections.PUBLIC_PROFILES).document(clean).get().await()
                        if (direct.exists()) direct else {
                            fs.collection(FirestoreCollections.PUBLIC_PROFILES)
                                .whereEqualTo("username", clean.lowercase())
                                .limit(1)
                                .get()
                                .await()
                                .documents
                                .firstOrNull()
                        }
                    }.getOrNull()
                    if (doc != null && doc.exists()) {
                        val now = nowIso()
                        card = SocialUserCard(
                            id = doc.getString("id") ?: doc.id,
                            username = doc.getString("username").orEmpty(),
                            displayName = doc.getString("displayName").orEmpty(),
                            avatarUrl = doc.getString("avatarUrl"),
                            bio = doc.getString("bio").orEmpty(),
                            country = doc.getString("country"),
                            gender = doc.getString("gender"),
                            isVerified = doc.getBoolean("isVerified") == true,
                            isPrivate = doc.getBoolean("isPrivate") == true,
                            isOnline = doc.getBoolean("isOnline") == true,
                            lastSeen = doc.getTimestamp("lastSeen")?.toDate()?.toInstant()?.toString() ?: now,
                            createdAt = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: now
                        )
                    }
                }
            }
            val found = card ?: return@withContext null
            val relation = getFollowRelation(currentUserId, found.id)
            // Hide completely if the other user blocked the viewer
            if (relation == FollowRelationState.BlockedByOther) return@withContext null
            val counts = getFollowCounts(found.id, currentUserId)
            found.copy(
                followersCount = counts.followers,
                followingCount = counts.following,
                relation = relation,
                isRecentlyJoined = FriendsHelpers.isRecentlyJoined(found.createdAt)
            )
        }

    // -------------------------------------------------------------------------
    // Follow Graph & Private Account Requests
    // -------------------------------------------------------------------------

    fun getFollowCounts(userId: String, viewerId: String = userId): FollowCounts {
        val db = dbHelper.readableDatabase
        val blocked = getBlockedIdsBothWays(viewerId)
        val followers = db.rawQuery("SELECT follower_id FROM follows WHERE following_id = ?", arrayOf(userId))
            .use { c ->
                var n = 0
                while (c.moveToNext()) if (c.getString(0) !in blocked) n++
                n
            }
        val following = db.rawQuery("SELECT following_id FROM follows WHERE follower_id = ?", arrayOf(userId))
            .use { c ->
                var n = 0
                while (c.moveToNext()) if (c.getString(0) !in blocked) n++
                n
            }
        val pending = db.rawQuery(
            "SELECT requester_id FROM follow_requests WHERE target_id = ? AND status = 'pending'",
            arrayOf(userId)
        ).use { c ->
            var n = 0
            while (c.moveToNext()) if (c.getString(0) !in blocked) n++
            n
        }
        return FollowCounts(followers, following, pending)
    }

    fun getFollowRelation(currentUserId: String, targetId: String): FollowRelationState {
        if (currentUserId == targetId) return FollowRelationState.None
        val db = dbHelper.readableDatabase

        val iBlocked = db.rawQuery(
            "SELECT 1 FROM blocked_users WHERE blocker_id = ? AND blocked_id = ?",
            arrayOf(currentUserId, targetId)
        ).use { it.moveToFirst() }
        if (iBlocked) return FollowRelationState.BlockedByMe

        val otherBlocked = db.rawQuery(
            "SELECT 1 FROM blocked_users WHERE blocker_id = ? AND blocked_id = ?",
            arrayOf(targetId, currentUserId)
        ).use { it.moveToFirst() }
        if (otherBlocked) return FollowRelationState.BlockedByOther

        val iFollow = db.rawQuery(
            "SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?",
            arrayOf(currentUserId, targetId)
        ).use { it.moveToFirst() }
        val theyFollow = db.rawQuery(
            "SELECT 1 FROM follows WHERE follower_id = ? AND following_id = ?",
            arrayOf(targetId, currentUserId)
        ).use { it.moveToFirst() }

        if (iFollow && theyFollow) return FollowRelationState.Mutual
        if (iFollow) return FollowRelationState.Following

        val requested = db.rawQuery(
            "SELECT 1 FROM follow_requests WHERE requester_id = ? AND target_id = ? AND status = 'pending'",
            arrayOf(currentUserId, targetId)
        ).use { it.moveToFirst() }
        if (requested) return FollowRelationState.Requested

        if (theyFollow) return FollowRelationState.FollowBack
        return FollowRelationState.None
    }

    suspend fun followOrRequest(currentUserId: String, targetId: String): Result<FollowRelationState> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(currentUserId != targetId) { "You cannot follow yourself." }
                val db = dbHelper.writableDatabase
                val currentRel = getFollowRelation(currentUserId, targetId)
                require(!currentRel.isBlocked) { "Cannot follow a blocked account." }

                val fs = FirebaseClient.getFirestore(context)
                val docId = compositeId(currentUserId, targetId)

                // Always read live target privacy from Firestore before acting; fall back to SQLite if offline.
                val livePrivate = if (fs != null) {
                    runCatching {
                        val doc = fs.collection(FirestoreCollections.PUBLIC_PROFILES).document(targetId).get().await()
                        if (doc.exists()) {
                            val isPriv = doc.getBoolean("isPrivate") == true
                            db.execSQL(
                                "UPDATE profiles SET is_private = ? WHERE id = ?",
                                arrayOf<Any>(if (isPriv) 1 else 0, targetId)
                            )
                            isPriv
                        } else null
                    }.getOrNull()
                } else null

                val targetPrivate = livePrivate ?: db.rawQuery(
                    "SELECT is_private FROM profiles WHERE id = ?",
                    arrayOf(targetId)
                ).use { if (it.moveToFirst()) it.getInt(0) == 1 else false }

                val now = nowIso()

                // Already following -> self-heal any stale pending request and return current relation
                if (currentRel == FollowRelationState.Following || currentRel == FollowRelationState.Mutual) {
                    db.execSQL(
                        "DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?",
                        arrayOf(currentUserId, targetId)
                    )
                    if (fs != null && isFirebaseSignedIn()) {
                        runCatching {
                            fs.collection(FirestoreCollections.FOLLOW_REQUESTS).document(docId).delete().await()
                        }
                    }
                    return@runCatching currentRel
                }

                if (targetPrivate) {
                    db.execSQL(
                        """INSERT OR REPLACE INTO follow_requests (requester_id, target_id, status, created_at)
                           VALUES (?, ?, 'pending', ?)""",
                        arrayOf(currentUserId, targetId, now)
                    )
                    if (fs != null && isFirebaseSignedIn()) {
                        val me = db.rawQuery(
                            "SELECT display_name, username, avatar_url FROM profiles WHERE id = ?",
                            arrayOf(currentUserId)
                        ).use {
                            if (it.moveToFirst()) Triple(it.getString(0), it.getString(1), it.getString(2)) else null
                        }
                        runCatching {
                            fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                                .document(docId)
                                .set(
                                    hashMapOf(
                                        "id" to docId,
                                        "requesterId" to currentUserId,
                                        "targetId" to targetId,
                                        "status" to "pending",
                                        "requesterDisplayName" to (me?.first ?: "User"),
                                        "requesterUsername" to (me?.second ?: ""),
                                        "requesterAvatarUrl" to me?.third,
                                        "createdAt" to FieldValue.serverTimestamp(),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                ).await()
                        }
                    }
                    insertSocialNotification(targetId, currentUserId, "follow_request", "Follow Request", "requested to follow you.")
                    api.followUser(targetId)
                    FollowRelationState.Requested
                } else {
                    val wasFollowBack = currentRel == FollowRelationState.FollowBack
                    db.execSQL(
                        "INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)",
                        arrayOf(currentUserId, targetId, now)
                    )
                    // Self-healing cleanup of any stray pending follow request
                    db.execSQL(
                        "DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?",
                        arrayOf(currentUserId, targetId)
                    )
                    if (fs != null && isFirebaseSignedIn()) {
                        runCatching {
                            // Keep exact fields matching firestore.rules isValidFollow
                            fs.collection(FirestoreCollections.FOLLOWS)
                                .document(docId)
                                .set(
                                    hashMapOf(
                                        "id" to docId,
                                        "followerId" to currentUserId,
                                        "followingId" to targetId,
                                        "createdAt" to FieldValue.serverTimestamp()
                                    )
                                ).await()
                            fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                                .document(docId)
                                .delete()
                                .await()
                        }
                    }
                    val nextRel = getFollowRelation(currentUserId, targetId)
                    if (nextRel == FollowRelationState.Mutual) {
                        ensureMutualDirectConversation(currentUserId, targetId)
                        insertSocialNotification(targetId, currentUserId, "follow_back", "New Mutual Friend", "followed you back — chat & calls unlocked!")
                        insertSocialNotification(currentUserId, targetId, "follow_back", "New Mutual Friend", "You and this user now follow each other.")
                    } else {
                        insertSocialNotification(
                            targetId,
                            currentUserId,
                            if (wasFollowBack) "follow_back" else "follow",
                            "New Follower",
                            "started following you."
                        )
                    }
                    api.followUser(targetId)
                    nextRel
                }
            }
        }

    suspend fun unfollow(currentUserId: String, targetId: String): Result<FollowRelationState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                db.execSQL(
                    "DELETE FROM follows WHERE follower_id = ? AND following_id = ?",
                    arrayOf(currentUserId, targetId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.FOLLOWS)
                            .document(compositeId(currentUserId, targetId))
                            .delete()
                            .await()
                    }
                }
                api.unfollowUser(targetId)
                getFollowRelation(currentUserId, targetId)
            }
        }

    suspend fun cancelFollowRequest(currentUserId: String, targetId: String): Result<FollowRelationState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                db.execSQL(
                    "DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?",
                    arrayOf(currentUserId, targetId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                            .document(compositeId(currentUserId, targetId))
                            .delete()
                            .await()
                    }
                }
                api.cancelFollowRequest(targetId)
                getFollowRelation(currentUserId, targetId)
            }
        }

    suspend fun getIncomingFollowRequests(currentUserId: String): List<FollowRequestItem> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val blocked = getBlockedIdsBothWays(currentUserId)
            db.rawQuery(
                """SELECT r.requester_id, r.target_id, r.created_at,
                          p.display_name, p.username, p.avatar_url, p.is_verified, p.is_online
                   FROM follow_requests r
                   LEFT JOIN profiles p ON p.id = r.requester_id
                   WHERE r.target_id = ? AND r.status = 'pending'
                   ORDER BY r.created_at DESC""",
                arrayOf(currentUserId)
            ).use { c ->
                val list = ArrayList<FollowRequestItem>()
                while (c.moveToNext()) {
                    val reqId = c.getString(0)
                    if (reqId in blocked) continue
                    list.add(
                        FollowRequestItem(
                            requesterId = reqId,
                            targetId = c.getString(1),
                            createdAt = c.getString(2).orEmpty(),
                            displayName = c.getString(3) ?: "LiveConnect User",
                            username = c.getString(4) ?: reqId.take(10),
                            avatarUrl = c.getString(5),
                            isVerified = c.getInt(6) == 1,
                            isOnline = c.getInt(7) == 1
                        )
                    )
                }
                list
            }
        }

    /**
     * Accepting a private follow request makes requesterId follow currentUserId.
     * If mutual follow is now complete, auto-creates their deterministic direct chat.
     */
    suspend fun acceptFollowRequest(currentUserId: String, requesterId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL(
                    "INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)",
                    arrayOf(requesterId, currentUserId, now)
                )
                db.execSQL(
                    "DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?",
                    arrayOf(requesterId, currentUserId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    val docId = compositeId(requesterId, currentUserId)
                    runCatching {
                        fs.collection(FirestoreCollections.FOLLOWS)
                            .document(docId)
                            .set(
                                hashMapOf(
                                    "id" to docId,
                                    "followerId" to requesterId,
                                    "followingId" to currentUserId,
                                    "createdAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                            .document(docId)
                            .delete()
                            .await()
                    }
                }
                insertSocialNotification(
                    requesterId,
                    currentUserId,
                    "follow_request_accepted",
                    "Follow Request Accepted",
                    "accepted your follow request."
                )
                val isMutual = getFollowRelation(currentUserId, requesterId) == FollowRelationState.Mutual
                if (isMutual) {
                    ensureMutualDirectConversation(currentUserId, requesterId)
                }
                api.acceptFollowRequest(requesterId)
                isMutual
            }
        }

    suspend fun declineFollowRequest(currentUserId: String, requesterId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                db.execSQL(
                    "DELETE FROM follow_requests WHERE requester_id = ? AND target_id = ?",
                    arrayOf(requesterId, currentUserId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                            .document(compositeId(requesterId, currentUserId))
                            .delete()
                            .await()
                    }
                }
                api.declineFollowRequest(requesterId)
                Unit
            }
        }

    /**
     * When a user switches their account from Private -> Public, automatically accept
     * all pending follow requests targeting them.
     */
    suspend fun acceptAllPendingRequests(currentUserId: String): Int = withContext(Dispatchers.IO) {
        val pending = getIncomingFollowRequests(currentUserId)
        for (req in pending) {
            acceptFollowRequest(currentUserId, req.requesterId)
        }
        api.togglePrivateAccount(false)
        pending.size
    }

    /**
     * TTL-throttled, non-destructive hydration of own follows, follow requests, and blocks
     * from Firestore into SQLite (never wipes local cache on empty/offline results).
     */
    suspend fun hydrateSocialGraphFromFirestore(userId: String, force: Boolean = false): Unit =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            if (!force && lastHydratedUid == userId && (nowMs - lastHydratedAtMs) < 60_000L) return@withContext
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            if (!isFirebaseSignedIn()) return@withContext
            lastHydratedUid = userId
            lastHydratedAtMs = nowMs
            val db = dbHelper.writableDatabase
            val now = nowIso()
            runCatching {
                val followingDocs = fs.collection(FirestoreCollections.FOLLOWS)
                    .whereEqualTo("followerId", userId).get().await().documents
                val followerDocs = fs.collection(FirestoreCollections.FOLLOWS)
                    .whereEqualTo("followingId", userId).get().await().documents
                (followingDocs + followerDocs).forEach { doc ->
                    val fId = doc.getString("followerId") ?: return@forEach
                    val tId = doc.getString("followingId") ?: return@forEach
                    val ts = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: now
                    db.execSQL(
                        "INSERT OR IGNORE INTO follows (follower_id, following_id, created_at) VALUES (?, ?, ?)",
                        arrayOf(fId, tId, ts)
                    )
                }

                val incomingReqs = fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                    .whereEqualTo("targetId", userId).get().await().documents
                val outgoingReqs = fs.collection(FirestoreCollections.FOLLOW_REQUESTS)
                    .whereEqualTo("requesterId", userId).get().await().documents
                (incomingReqs + outgoingReqs).forEach { doc ->
                    val rId = doc.getString("requesterId") ?: return@forEach
                    val tId = doc.getString("targetId") ?: return@forEach
                    val ts = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: now
                    db.execSQL(
                        "INSERT OR IGNORE INTO follow_requests (requester_id, target_id, status, created_at) VALUES (?, ?, 'pending', ?)",
                        arrayOf(rId, tId, ts)
                    )
                }

                val myBlocks = fs.collection(FirestoreCollections.BLOCKS)
                    .whereEqualTo("blockerId", userId).get().await().documents
                val blockedBy = fs.collection(FirestoreCollections.BLOCKS)
                    .whereEqualTo("blockedId", userId).get().await().documents
                (myBlocks + blockedBy).forEach { doc ->
                    val blocker = doc.getString("blockerId") ?: return@forEach
                    val blocked = doc.getString("blockedId") ?: return@forEach
                    val ts = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: now
                    db.execSQL(
                        "INSERT OR IGNORE INTO blocked_users (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
                        arrayOf(blocker, blocked, ts)
                    )
                }
            }
        }

    private fun ensureMutualDirectConversation(userA: String, userB: String) {
        val sorted = listOf(userA, userB).sorted()
        val convId = "direct_${sorted[0]}_${sorted[1]}"
        val now = nowIso()
        val db = dbHelper.writableDatabase
        runCatching {
            db.execSQL(
                "INSERT OR IGNORE INTO conversations (id, type, owner_id, created_at, updated_at) VALUES (?, 'direct', ?, ?, ?)",
                arrayOf(convId, sorted[0], now, now)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                arrayOf(convId, sorted[0], now)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
                arrayOf(convId, sorted[1], now)
            )
        }
    }

    private fun insertSocialNotification(
        recipientId: String,
        actorId: String,
        type: String,
        title: String,
        messageSuffix: String
    ) {
        if (recipientId == actorId || recipientId.isBlank() || actorId.isBlank()) return
        val db = dbHelper.writableDatabase
        val blocked = getBlockedIdsBothWays(recipientId)
        if (actorId in blocked) return
        val id = CryptoUtils.generateId("ntf")
        val now = nowIso()
        var actorName = "Someone"
        var actorUsername = ""
        var actorAvatar: String? = null
        runCatching {
            db.rawQuery(
                "SELECT display_name, username, avatar_url FROM profiles WHERE id = ? LIMIT 1",
                arrayOf(actorId)
            ).use {
                if (it.moveToFirst()) {
                    actorName = it.getString(0)?.takeIf { s -> s.isNotBlank() } ?: "Someone"
                    actorUsername = it.getString(1).orEmpty()
                    actorAvatar = it.getString(2)?.takeIf { s -> s.isNotBlank() }
                }
            }
            val body = "$actorName $messageSuffix".take(1000)
            db.execSQL(
                """INSERT INTO notifications (id, user_id, actor_id, type, title, message, reference_id, is_read, created_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)""",
                arrayOf(id, recipientId, actorId, type, title.take(160), body, actorId, now)
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val payload = hashMapOf<String, Any>(
                    "id" to id,
                    "userId" to recipientId,
                    "actorId" to actorId,
                    "actorDisplayName" to actorName.take(80),
                    "actorUsername" to actorUsername.take(32),
                    "type" to type,
                    "title" to title.take(160),
                    "message" to body,
                    "referenceId" to actorId,
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val safeAvatar = actorAvatar?.takeIf { !it.startsWith("data:") && it.length <= 1024 }
                if (!safeAvatar.isNullOrBlank()) payload["actorAvatarUrl"] = safeAvatar
                fs.collection(FirestoreCollections.USERS)
                    .document(recipientId)
                    .collection(FirestoreCollections.USER_NOTIFICATIONS)
                    .document(id)
                    .set(payload)
            }
        }
    }

    suspend fun getFollowers(currentUserId: String, profileUserId: String, query: String = ""): List<SocialUserCard> =
        withContext(Dispatchers.IO) {
            val clean = query.trim().lowercase()
            val blocked = getBlockedIdsBothWays(currentUserId)
            val db = dbHelper.readableDatabase
            db.rawQuery(
                """SELECT p.* FROM follows f
                   INNER JOIN profiles p ON p.id = f.follower_id
                   WHERE f.following_id = ?
                   ORDER BY f.created_at DESC""",
                arrayOf(profileUserId)
            ).use { c ->
                val list = ArrayList<SocialUserCard>()
                while (c.moveToNext()) {
                    val card = readCard(c)
                    if (card.id in blocked) continue
                    if (clean.isNotEmpty() &&
                        !card.username.lowercase().contains(clean) &&
                        !card.displayName.lowercase().contains(clean)
                    ) continue
                    list.add(card.copy(relation = getFollowRelation(currentUserId, card.id)))
                }
                list
            }
        }

    suspend fun getFollowing(currentUserId: String, profileUserId: String, query: String = ""): List<SocialUserCard> =
        withContext(Dispatchers.IO) {
            val clean = query.trim().lowercase()
            val blocked = getBlockedIdsBothWays(currentUserId)
            val db = dbHelper.readableDatabase
            db.rawQuery(
                """SELECT p.* FROM follows f
                   INNER JOIN profiles p ON p.id = f.following_id
                   WHERE f.follower_id = ?
                   ORDER BY f.created_at DESC""",
                arrayOf(profileUserId)
            ).use { c ->
                val list = ArrayList<SocialUserCard>()
                while (c.moveToNext()) {
                    val card = readCard(c)
                    if (card.id in blocked) continue
                    if (clean.isNotEmpty() &&
                        !card.username.lowercase().contains(clean) &&
                        !card.displayName.lowercase().contains(clean)
                    ) continue
                    list.add(card.copy(relation = getFollowRelation(currentUserId, card.id)))
                }
                list
            }
        }

    // -------------------------------------------------------------------------
    // Block & Report System
    // -------------------------------------------------------------------------

    fun getBlockedIdsBothWays(userId: String): Set<String> {
        val db = dbHelper.readableDatabase
        val set = HashSet<String>()
        db.rawQuery(
            "SELECT blocker_id, blocked_id FROM blocked_users WHERE blocker_id = ? OR blocked_id = ?",
            arrayOf(userId, userId)
        ).use { c ->
            while (c.moveToNext()) {
                val a = c.getString(0)
                val b = c.getString(1)
                if (a != userId) set.add(a)
                if (b != userId) set.add(b)
            }
        }
        return set
    }

    suspend fun blockUser(currentUserId: String, targetId: String, reason: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(currentUserId != targetId) { "You cannot block yourself." }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL(
                    "INSERT OR REPLACE INTO blocked_users (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
                    arrayOf(currentUserId, targetId, now)
                )
                // Remove follows and follow requests in BOTH directions
                db.execSQL(
                    "DELETE FROM follows WHERE (follower_id = ? AND following_id = ?) OR (follower_id = ? AND following_id = ?)",
                    arrayOf(currentUserId, targetId, targetId, currentUserId)
                )
                db.execSQL(
                    "DELETE FROM follow_requests WHERE (requester_id = ? AND target_id = ?) OR (requester_id = ? AND target_id = ?)",
                    arrayOf(currentUserId, targetId, targetId, currentUserId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    val blockId = compositeId(currentUserId, targetId)
                    runCatching {
                        fs.collection(FirestoreCollections.BLOCKS).document(blockId).set(
                            hashMapOf(
                                "id" to blockId,
                                "blockerId" to currentUserId,
                                "blockedId" to targetId,
                                "reason" to reason,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        fs.collection(FirestoreCollections.FOLLOWS).document(compositeId(currentUserId, targetId)).delete().await()
                        fs.collection(FirestoreCollections.FOLLOWS).document(compositeId(targetId, currentUserId)).delete().await()
                        fs.collection(FirestoreCollections.FOLLOW_REQUESTS).document(compositeId(currentUserId, targetId)).delete().await()
                        fs.collection(FirestoreCollections.FOLLOW_REQUESTS).document(compositeId(targetId, currentUserId)).delete().await()
                    }
                }
                api.blockUser(targetId, reason)
                Unit
            }
        }

    suspend fun unblockUser(currentUserId: String, targetId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                db.execSQL(
                    "DELETE FROM blocked_users WHERE blocker_id = ? AND blocked_id = ?",
                    arrayOf(currentUserId, targetId)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.BLOCKS)
                            .document(compositeId(currentUserId, targetId))
                            .delete()
                            .await()
                    }
                }
                api.unblockUser(targetId)
                Unit
            }
        }

    suspend fun getBlockedUsers(currentUserId: String): List<BlockedUserItem> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            db.rawQuery(
                """SELECT b.blocked_id, b.created_at, p.display_name, p.username, p.avatar_url, p.is_verified
                   FROM blocked_users b
                   LEFT JOIN profiles p ON p.id = b.blocked_id
                   WHERE b.blocker_id = ?
                   ORDER BY b.created_at DESC""",
                arrayOf(currentUserId)
            ).use { c ->
                val list = ArrayList<BlockedUserItem>()
                while (c.moveToNext()) {
                    val uid = c.getString(0)
                    list.add(
                        BlockedUserItem(
                            userId = uid,
                            blockedAt = c.getString(1).orEmpty(),
                            displayName = c.getString(2) ?: "Restricted User",
                            username = c.getString(3) ?: uid.take(10),
                            avatarUrl = c.getString(4),
                            isVerified = c.getInt(5) == 1
                        )
                    )
                }
                list
            }
        }

    suspend fun submitUserReport(
        reporterId: String,
        target: SocialUserCard,
        categoryKey: String,
        details: String,
        source: String = "profile",
        alsoBlock: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(reporterId != target.id) { "You cannot report yourself." }
            val id = CryptoUtils.generateId("rpt")
            val now = nowIso()
            val db = dbHelper.writableDatabase
            db.execSQL(
                """INSERT INTO user_reports
                   (id, reporter_id, reported_user_id, reported_username, reported_display_name,
                    category, details, source, target_type, also_blocked, status, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'user', ?, 'pending', ?, ?)""",
                arrayOf<Any>(
                    id, reporterId, target.id, target.username, target.displayName,
                    categoryKey, details.trim().take(1000), source,
                    if (alsoBlock) 1 else 0, now, now
                )
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.USER_REPORTS).document(id).set(
                        hashMapOf(
                            "id" to id,
                            "reporterId" to reporterId,
                            "reportedUserId" to target.id,
                            "reportedUsername" to target.username.take(32),
                            "reportedDisplayName" to target.displayName.take(80),
                            "category" to categoryKey,
                            "details" to details.trim().take(1000),
                            "source" to source,
                            "targetType" to "user",
                            "alsoBlocked" to alsoBlock,
                            "status" to "pending",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            if (alsoBlock) {
                blockUser(reporterId, target.id, reason = "Blocked while reporting: $categoryKey")
            }
            id
        }
    }

    // -------------------------------------------------------------------------
    // Add Friends: Find Friends Suggestions & All Contacts
    // -------------------------------------------------------------------------

    suspend fun getSuggestions(currentUserId: String): Result<List<SocialUserCard>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.readableDatabase
                val viewer = db.rawQuery(
                    """SELECT gender, country, region, city, use_my_location, find_friends_enabled
                       FROM profiles WHERE id = ?""",
                    arrayOf(currentUserId)
                ).use { c ->
                    if (c.moveToFirst()) {
                        FriendsHelpers.ViewerContext(
                            userId = currentUserId,
                            gender = c.getString(0),
                            country = c.getString(1),
                            region = c.getString(2),
                            city = c.getString(3),
                            useMyLocation = c.getInt(4) == 1,
                            findFriendsEnabled = c.getInt(5) == 1
                        )
                    } else null
                } ?: return@runCatching emptyList()

                if (!viewer.findFriendsEnabled) return@runCatching emptyList()

                val followingIds = HashSet<String>()
                db.rawQuery("SELECT following_id FROM follows WHERE follower_id = ?", arrayOf(currentUserId))
                    .use { c -> while (c.moveToNext()) followingIds.add(c.getString(0)) }

                val requestedIds = HashSet<String>()
                db.rawQuery(
                    "SELECT target_id FROM follow_requests WHERE requester_id = ? AND status = 'pending'",
                    arrayOf(currentUserId)
                ).use { c -> while (c.moveToNext()) requestedIds.add(c.getString(0)) }

                val dismissedIds = HashSet<String>()
                db.rawQuery("SELECT target_id FROM dismissed_suggestions WHERE user_id = ?", arrayOf(currentUserId))
                    .use { c -> while (c.moveToNext()) dismissedIds.add(c.getString(0)) }

                val blockedIds = getBlockedIdsBothWays(currentUserId)

                // Mutual / friends-of-friends counts
                val mutualCounts = HashMap<String, Int>()
                if (followingIds.isNotEmpty()) {
                    val placeholders = followingIds.joinToString(",") { "?" }
                    db.rawQuery(
                        """SELECT following_id, COUNT(*) FROM follows
                           WHERE follower_id IN ($placeholders) AND following_id != ?
                           GROUP BY following_id""",
                        (followingIds.toList() + currentUserId).toTypedArray()
                    ).use { c ->
                        while (c.moveToNext()) {
                            mutualCounts[c.getString(0)] = c.getInt(1)
                        }
                    }
                }

                val candidates = db.rawQuery(
                    "SELECT * FROM profiles WHERE id != ?",
                    arrayOf(currentUserId)
                ).use { c ->
                    val list = ArrayList<SocialUserCard>()
                    while (c.moveToNext()) {
                        val card = readCard(c)
                        val rel = if (card.id in requestedIds) FollowRelationState.Requested else FollowRelationState.None
                        list.add(card.copy(relation = rel))
                    }
                    list
                }

                FriendsHelpers.rankSuggestions(
                    viewer = viewer,
                    candidates = candidates,
                    followingIds = followingIds,
                    blockedIdsEitherWay = blockedIds,
                    dismissedIds = dismissedIds,
                    mutualConnectionCounts = mutualCounts
                )
            }
        }

    suspend fun dismissSuggestion(currentUserId: String, targetId: String): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.execSQL(
            "INSERT OR REPLACE INTO dismissed_suggestions (user_id, target_id, created_at) VALUES (?, ?, ?)",
            arrayOf(currentUserId, targetId, nowIso())
        )
        api.dismissSuggestion(targetId)
    }

    suspend fun matchDeviceContacts(
        currentUserId: String,
        contacts: List<DeviceContactsHelper.HashedContactEntry>
    ): List<ContactMatchItem> = withContext(Dispatchers.IO) {
        if (contacts.isEmpty()) return@withContext emptyList()
        val db = dbHelper.readableDatabase
        val blocked = getBlockedIdsBothWays(currentUserId)

        // Build map of phone_hash -> SocialUserCard (NEVER selects raw phone_number!)
        val byHash = HashMap<String, SocialUserCard>()
        db.rawQuery(
            """SELECT * FROM profiles WHERE id != ? AND phone_hash IS NOT NULL AND phone_hash != ''""",
            arrayOf(currentUserId)
        ).use { c ->
            val hashIdx = c.getColumnIndex("phone_hash")
            while (c.moveToNext()) {
                val hash = if (hashIdx >= 0) c.getString(hashIdx).orEmpty() else ""
                if (hash.isNotEmpty()) {
                    val card = readCard(c)
                    if (card.id !in blocked) {
                        byHash[hash] = card.copy(relation = getFollowRelation(currentUserId, card.id))
                    }
                }
            }
        }

        // Also notify backend /api/friends/contacts-match (only hashes sent, never raw numbers)
        api.matchContacts(contacts.map { it.phoneHash })

        contacts.map { entry ->
            ContactMatchItem(
                id = entry.phoneHash,
                contactName = entry.displayName,
                phoneHash = entry.phoneHash,
                matchedUser = byHash[entry.phoneHash]
            )
        }.sortedByDescending { it.isOnApp }
    }

    suspend fun updateLocation(
        userId: String,
        country: String?,
        region: String?,
        city: String?,
        source: String
    ): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.execSQL(
            """UPDATE profiles SET country = COALESCE(NULLIF(?, ''), country),
               region = COALESCE(NULLIF(?, ''), region),
               city = COALESCE(NULLIF(?, ''), city),
               location_source = ?, updated_at = ?
               WHERE id = ?""",
            arrayOf(country.orEmpty(), region.orEmpty(), city.orEmpty(), source, nowIso(), userId)
        )
        api.updateLocation(country, region, city, source)
    }

    suspend fun setFindFriendsEnabled(userId: String, enabled: Boolean): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.execSQL(
            "UPDATE profiles SET find_friends_enabled = ?, updated_at = ? WHERE id = ?",
            arrayOf<Any>(if (enabled) 1 else 0, nowIso(), userId)
        )
        api.toggleFindFriends(enabled)
    }

    // -------------------------------------------------------------------------
    // Verified Badge Requests (user side — admin actions come in Part 7)
    // -------------------------------------------------------------------------

    suspend fun getLatestVerificationRequest(userId: String): VerificationRequestItem? =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val local = db.rawQuery(
                """SELECT id, user_id, full_name, reason, link, status, rejection_reason, reviewed_at, created_at, updated_at
                   FROM verification_requests WHERE user_id = ?
                   ORDER BY created_at DESC LIMIT 1""",
                arrayOf(userId)
            ).use { c ->
                if (!c.moveToFirst()) null else parseVerificationRow(
                    id = c.getString(0),
                    userId = c.getString(1),
                    fullName = c.getString(2),
                    rawReason = c.getString(3),
                    link = c.getString(4),
                    status = c.getString(5),
                    rejectionReason = c.getString(6),
                    reviewedAt = c.getString(7),
                    createdAt = c.getString(8),
                    updatedAt = c.getString(9)
                )
            }

            // Refresh status from Firestore if signed in
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val remote = runCatching {
                    fs.collection(FirestoreCollections.VERIFICATION_REQUESTS)
                        .whereEqualTo("userId", userId)
                        .orderBy("createdAt", Query.Direction.DESCENDING)
                        .limit(1)
                        .get()
                        .await()
                        .documents
                        .firstOrNull()
                }.getOrNull()
                if (remote != null && remote.exists()) {
                    val status = remote.getString("status") ?: "pending"
                    val rej = remote.getString("rejectionReason")
                    val revAt = remote.getTimestamp("reviewedAt")?.toDate()?.toInstant()?.toString()
                    val created = remote.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString() ?: nowIso()
                    val updated = remote.getTimestamp("updatedAt")?.toDate()?.toInstant()?.toString() ?: nowIso()
                    val item = parseVerificationRow(
                        id = remote.getString("id") ?: remote.id,
                        userId = userId,
                        fullName = remote.getString("fullName").orEmpty(),
                        rawReason = remote.getString("reason").orEmpty(),
                        link = remote.getString("link"),
                        status = status,
                        rejectionReason = rej,
                        reviewedAt = revAt,
                        createdAt = created,
                        updatedAt = updated
                    )
                    if (status == "approved") {
                        dbHelper.writableDatabase.execSQL(
                            "UPDATE profiles SET is_verified = 1 WHERE id = ?",
                            arrayOf(userId)
                        )
                    }
                    return@withContext item
                }
            }
            local
        }

    suspend fun submitVerificationRequest(
        userId: String,
        fullName: String,
        category: String,
        reason: String,
        link: String?
    ): Result<VerificationRequestItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = fullName.trim()
            val cleanReason = reason.trim()
            val cleanLink = link?.trim().orEmpty().ifBlank { null }
            require(cleanName.length in 2..100) { "Full name must be 2–100 characters." }
            require(cleanReason.length in 10..520) { "Reason must be at least 10 characters." }
            if (cleanLink != null) {
                require(cleanLink.matches(Regex("^https?://\\S+$"))) { "Optional link must start with http:// or https://" }
            }

            val existing = getLatestVerificationRequest(userId)
            require(existing?.status != "pending") { "You already have a pending verification request." }

            val combinedReason = "[$category] $cleanReason".take(600)
            val id = CryptoUtils.generateId("ver")
            val now = nowIso()

            dbHelper.writableDatabase.execSQL(
                """INSERT INTO verification_requests
                   (id, user_id, full_name, reason, link, status, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, 'pending', ?, ?)""",
                arrayOf<Any>(id, userId, cleanName, combinedReason, cleanLink.orEmpty(), now, now)
            )

            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val payload = hashMapOf<String, Any>(
                    "id" to id,
                    "userId" to userId,
                    "fullName" to cleanName,
                    "reason" to combinedReason,
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanLink != null) payload["link"] = cleanLink
                runCatching {
                    fs.collection(FirestoreCollections.VERIFICATION_REQUESTS)
                        .document(id)
                        .set(payload)
                        .await()
                }
            }
            api.createVerificationRequest(cleanName, category, cleanReason, cleanLink)
            VerificationRequestItem(
                id = id,
                userId = userId,
                fullName = cleanName,
                category = category,
                reason = cleanReason,
                link = cleanLink,
                status = "pending",
                createdAt = now,
                updatedAt = now
            )
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun parseVerificationRow(
        id: String,
        userId: String,
        fullName: String,
        rawReason: String,
        link: String?,
        status: String,
        rejectionReason: String?,
        reviewedAt: String?,
        createdAt: String,
        updatedAt: String
    ): VerificationRequestItem {
        val catMatch = Regex("^\\[([^\\]]+)]\\s*(.*)$", RegexOption.DOT_MATCHES_ALL).find(rawReason)
        val cat = catMatch?.groupValues?.getOrNull(1) ?: "Public Figure"
        val cleanReason = catMatch?.groupValues?.getOrNull(2)?.trim() ?: rawReason
        return VerificationRequestItem(
            id = id,
            userId = userId,
            fullName = fullName,
            category = cat,
            reason = cleanReason,
            link = link?.takeIf { it.isNotBlank() },
            status = status,
            rejectionReason = rejectionReason?.takeIf { it.isNotBlank() },
            reviewedAt = reviewedAt,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun readCard(c: Cursor): SocialUserCard {
        fun str(col: String): String? {
            val idx = c.getColumnIndex(col)
            return if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
        }
        fun intVal(col: String, def: Int = 0): Int {
            val idx = c.getColumnIndex(col)
            return if (idx >= 0 && !c.isNull(idx)) c.getInt(idx) else def
        }
        // NOTE: Strictly never reads age or phone_number into public SocialUserCard!
        return SocialUserCard(
            id = str("id").orEmpty(),
            username = str("username").orEmpty(),
            displayName = str("display_name").orEmpty(),
            avatarUrl = str("avatar_url")?.takeIf { it.isNotBlank() },
            bio = str("bio").orEmpty(),
            country = str("country")?.takeIf { it.isNotBlank() },
            region = str("region")?.takeIf { it.isNotBlank() },
            city = str("city")?.takeIf { it.isNotBlank() },
            gender = str("gender")?.takeIf { it.isNotBlank() },
            isVerified = intVal("is_verified") == 1,
            isPrivate = intVal("is_private") == 1,
            findFriendsEnabled = intVal("find_friends_enabled", 1) == 1,
            isOnline = com.example.social.PresenceFormatter.isEffectivelyOnline(
                isOnline = intVal("is_online") == 1,
                lastSeenIso = str("last_seen")
            ),
            lastSeen = str("last_seen").orEmpty(),
            createdAt = str("created_at").orEmpty()
        )
    }
}
