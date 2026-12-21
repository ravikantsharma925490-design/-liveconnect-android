package com.example.data.local

import android.content.Context
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.AnnouncementItem
import com.example.data.model.OfficialMessageItem
import com.example.data.model.OfficialSocialHandle
import com.example.data.model.SupportTicketItem
import com.example.data.model.SupportTicketReply
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Real-time Firestore snapshot listener manager for Official Chat, Announcements,
 * app_config/settings, and Support Tickets.
 * Strictly follows firestore.rules: never writes inside onSnapshot, bounds list queries with limit(),
 * uses single-doc get listener on app_config/settings, and filters support_tickets by userId for users.
 */
class AdminFirestoreSync(
    private val context: Context,
    private val repo: AdminModerationRepository,
    private val scope: CoroutineScope
) {
    private val registrations = mutableListOf<ListenerRegistration>()
    private var staffTicketsReg: ListenerRegistration? = null
    private var activeTicketRepliesReg: ListenerRegistration? = null

    fun stopAll() {
        registrations.forEach { runCatching { it.remove() } }
        registrations.clear()
        stopStaffTickets()
        stopTicketReplies()
    }

    fun stopStaffTickets() {
        runCatching { staffTicketsReg?.remove() }
        staffTicketsReg = null
    }

    fun stopTicketReplies() {
        runCatching { activeTicketRepliesReg?.remove() }
        activeTicketRepliesReg = null
    }

    fun startUserListeners(
        userId: String,
        onOfficialUpdated: () -> Unit,
        onAnnouncementsUpdated: () -> Unit,
        onConfigUpdated: (List<OfficialSocialHandle>, Boolean) -> Unit,
        onMyTicketsUpdated: () -> Unit
    ) {
        stopAll()
        val fs = FirebaseClient.getFirestore(context) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return

        // 1. official_messages (bounded, ordered DESC)
        registrations += fs.collection(FirestoreCollections.OFFICIAL_MESSAGES)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val items = snap.documents.map { d ->
                    val createdIso = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.toInstant()?.toString() ?: d.getString("createdAt").orEmpty()
                    val updatedIso = d.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.toInstant()?.toString() ?: d.getString("updatedAt") ?: createdIso
                    OfficialMessageItem(
                        id = d.getString("id") ?: d.id,
                        text = d.getString("text").orEmpty(),
                        imageUrl = d.getString("imageUrl")?.takeIf { it.isNotBlank() },
                        senderId = d.getString("senderId").orEmpty(),
                        senderRole = d.getString("senderRole") ?: "super_admin",
                        isDeleted = d.getBoolean("isDeleted") == true,
                        createdAt = createdIso,
                        updatedAt = updatedIso,
                        senderEmail = d.getString("senderEmail").orEmpty(),
                        deliveredCount = (d.getLong("deliveredCount") ?: 0L).toInt()
                    )
                }
                scope.launch {
                    repo.reconcileRemoteOfficialMessages(items)
                    onOfficialUpdated()
                }
            }

        // 2. Per-user official chat state (lastReadAt & clearedAt)
        registrations += fs.collection(FirestoreCollections.USERS)
            .document(userId)
            .collection(FirestoreCollections.USER_OFFICIAL_CHAT_STATE)
            .document("state")
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val clearedIso = doc.getTimestamp("clearedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.toInstant()?.toString()
                val readIso = doc.getTimestamp("lastReadAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.toInstant()?.toString()
                scope.launch {
                    repo.reconcileRemoteOfficialUserState(userId, clearedIso, readIso)
                    onOfficialUpdated()
                }
            }

        // 3. Per-user deleted-for-me official message markers
        registrations += fs.collection(FirestoreCollections.USERS)
            .document(userId)
            .collection(FirestoreCollections.USER_OFFICIAL_DELETED_MESSAGES)
            .limit(300)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val ids = snap.documents.mapNotNull { it.getString("messageId") ?: it.id }.toSet()
                scope.launch {
                    repo.reconcileRemoteOfficialDeletedIds(userId, ids)
                    onOfficialUpdated()
                }
            }

        // 4. Global announcements (bounded)
        registrations += fs.collection(FirestoreCollections.ANNOUNCEMENTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val anns = snap.documents.map { d ->
                    val createdIso = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.toInstant()?.toString() ?: d.getString("createdAt").orEmpty()
                    AnnouncementItem(
                        id = d.getString("id") ?: d.id,
                        title = d.getString("title") ?: "LiveConnect Announcement",
                        message = d.getString("message").orEmpty(),
                        createdAt = createdIso,
                        createdBy = d.getString("createdBy").orEmpty(),
                        createdByEmail = d.getString("createdByEmail").orEmpty()
                    )
                }
                scope.launch {
                    repo.reconcileRemoteAnnouncements(anns)
                    onAnnouncementsUpdated()
                }
            }

        // 5. app_config/settings (single-document get listener since allow list is false)
        registrations += fs.collection(FirestoreCollections.APP_CONFIG)
            .document("settings")
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val modsEnabled = doc.getBoolean("officialChatModeratorsEnabled") == true
                val handles = repo.parseOfficialSocialHandles(doc.get("socialMediaHandles"))
                scope.launch {
                    repo.saveLocalAppSetting("official_chat_moderators_enabled", modsEnabled.toString(), "firestore")
                    repo.saveLocalAppSetting("official_social_handles", repo.serializeOfficialSocialHandles(handles), "firestore")
                    onConfigUpdated(handles, modsEnabled)
                }
            }

        // 6. User's own support tickets (matches allow list rule resource.data.userId == request.auth.uid)
        registrations += fs.collection(FirestoreCollections.SUPPORT_TICKETS)
            .whereEqualTo("userId", userId)
            .limit(50)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val tickets = snap.documents.map { d -> parseTicketDoc(d) }
                scope.launch {
                    repo.reconcileRemoteTickets(tickets)
                    onMyTicketsUpdated()
                }
            }
    }

    fun startStaffTicketsListener(onAllTicketsUpdated: () -> Unit) {
        stopStaffTickets()
        val fs = FirebaseClient.getFirestore(context) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        staffTicketsReg = fs.collection(FirestoreCollections.SUPPORT_TICKETS)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val tickets = snap.documents.map { d -> parseTicketDoc(d) }
                scope.launch {
                    repo.reconcileRemoteTickets(tickets)
                    onAllTicketsUpdated()
                }
            }
    }

    fun watchTicketReplies(ticketId: String, onRepliesUpdated: () -> Unit) {
        stopTicketReplies()
        val fs = FirebaseClient.getFirestore(context) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        activeTicketRepliesReg = fs.collection(FirestoreCollections.SUPPORT_TICKETS)
            .document(ticketId)
            .collection(FirestoreCollections.SUPPORT_TICKET_REPLIES)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val replies = snap.documents.map { d ->
                    val createdIso = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.toInstant()?.toString() ?: d.getString("createdAt").orEmpty()
                    SupportTicketReply(
                        id = d.getString("id") ?: d.id,
                        ticketId = ticketId,
                        senderId = d.getString("senderId").orEmpty(),
                        senderRole = d.getString("senderRole") ?: "user",
                        senderName = d.getString("senderName") ?: "Support",
                        message = d.getString("message").orEmpty(),
                        createdAt = createdIso
                    )
                }
                scope.launch {
                    repo.reconcileRemoteTicketReplies(ticketId, replies)
                    onRepliesUpdated()
                }
            }
    }

    private fun parseTicketDoc(d: DocumentSnapshot): SupportTicketItem {
        val createdIso = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.toInstant()?.toString() ?: d.getString("createdAt").orEmpty()
        val updatedIso = d.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.toInstant()?.toString() ?: d.getString("updatedAt") ?: createdIso
        return SupportTicketItem(
            id = d.getString("id") ?: d.id,
            userId = d.getString("userId").orEmpty(),
            userEmail = "",
            username = "",
            displayName = "",
            category = d.getString("category") ?: "general",
            subject = d.getString("subject") ?: "Support Request",
            message = d.getString("message").orEmpty(),
            status = d.getString("status") ?: "open",
            createdAt = createdIso,
            updatedAt = updatedIso,
            replies = emptyList()
        )
    }
}
