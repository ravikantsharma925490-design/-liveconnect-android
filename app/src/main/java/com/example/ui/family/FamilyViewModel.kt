package com.example.ui.family

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chat.BannedWordsCheck
import com.example.chat.MediaUploadService
import com.example.chat.VoiceRecorderHelper
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.local.AdminModerationRepository
import com.example.data.local.FamilyRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.example.data.local.NotificationsRepository
import com.example.data.local.SocialRepository
import com.example.data.model.FamilyConstants
import com.example.data.model.FamilyInviteItem
import com.example.data.model.FamilyJoinRequest
import com.example.data.model.FamilyMember
import com.example.data.model.FamilyMessage
import com.example.data.model.FamilySummary
import com.example.data.model.MuteDuration
import com.example.data.model.SocialUserCard
import com.example.data.model.canChatOrCall
import com.example.data.model.extractFamilyInviteCode
import com.example.moderation.ReportSubmissionResult
import com.example.ui.components.ToastTone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FamilyUiState(
    val families: List<FamilySummary> = emptyList(),
    val isLoadingFamilies: Boolean = false,
    val pendingInvites: List<FamilyInviteItem> = emptyList(),
    val remainingDailyInvites: Int = FamilyConstants.FAMILY_MAX_DAILY_INVITES,
    val activeFamily: FamilySummary? = null,
    val messages: List<FamilyMessage> = emptyList(),
    val isLoadingMessages: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val hasMoreOlder: Boolean = false,
    val replyToMessage: FamilyMessage? = null,
    val typingUsers: List<String> = emptyList(),
    val members: List<FamilyMember> = emptyList(),
    val membersQuery: String = "",
    val membersOffset: Int = 0,
    val membersHasMore: Boolean = false,
    val removedMembers: List<FamilyMember> = emptyList(),
    val pendingRequests: List<FamilyJoinRequest> = emptyList(),
    val inviteCandidates: List<SocialUserCard> = emptyList(),
    val isLoadingCandidates: Boolean = false,
    // Voice recording/playback
    val isRecordingVoice: Boolean = false,
    val recordingDurationSec: Int = 0,
    val playingMessageId: String? = null,
    val playbackSpeed: Float = 1f,
    // Modals & deep link
    val showCreateModal: Boolean = false,
    val showJoinModal: Boolean = false,
    val prefillJoinCode: String = "",
    val showInfoDrawer: Boolean = false,
    val showReportModal: Boolean = false,
    val reportMessageTarget: FamilyMessage? = null,
    val reportSubmissionResult: ReportSubmissionResult? = null,
    val isReportSubmitting: Boolean = false,
    val showShareDmModal: Boolean = false,
    val viewerImageUrl: String? = null,
    val isSubmitting: Boolean = false,
    val pendingDeepLinkCode: String? = null
) {
    val unreadBadgeTotal: Int
        get() = families.sumOf { if (!it.isPending && !it.isMuted) it.unreadCount else 0 }
}

class FamilyViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val socialRepo = SocialRepository(application) { tokenProvider() }
    private val notificationsRepo = NotificationsRepository(application) { tokenProvider() }
    val familyRepo = FamilyRepository(application, socialRepo, notificationsRepo) { tokenProvider() }
    private val mediaService = MediaUploadService(application) { tokenProvider() }
    private val voiceRecorder = VoiceRecorderHelper(application)
    private val bannedWordsCheck = BannedWordsCheck(application) { tokenProvider() }
    private val adminRepo = AdminModerationRepository(application, notificationsRepo) { tokenProvider() }

    private val _state = MutableStateFlow(FamilyUiState())
    val state: StateFlow<FamilyUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var activeDisplayName: String = "User"
    private var activeUsername: String = ""
    private var activeAvatarUrl: String? = null
    private var onToastCallback: ((String, ToastTone) -> Unit)? = null
    private var typingStopJob: Job? = null
    private var typingPollJob: Job? = null
    private var recordingPollJob: Job? = null
    private var invitesListener: ListenerRegistration? = null
    private var familyMetaListener: ListenerRegistration? = null
    private var familyMessagesListener: ListenerRegistration? = null
    private var familyTypingListener: ListenerRegistration? = null
    private var familyReadsListener: ListenerRegistration? = null
    private var familyRequestsListener: ListenerRegistration? = null

    fun attachSession(
        userId: String?,
        displayName: String,
        username: String,
        avatarUrl: String?,
        tokenGetter: () -> String?,
        toastCallback: (String, ToastTone) -> Unit
    ) {
        tokenProvider = tokenGetter
        onToastCallback = toastCallback
        activeDisplayName = displayName
        activeUsername = username
        activeAvatarUrl = avatarUrl
        val changed = activeUserId != userId
        activeUserId = userId
        if (userId == null) {
            stopTypingJobs()
            detachActiveFamilyListeners()
            invitesListener?.remove()
            invitesListener = null
            voiceRecorder.stopPlayback()
            voiceRecorder.stopRecording(discard = true)
            _state.update { FamilyUiState(pendingDeepLinkCode = it.pendingDeepLinkCode) }
            return
        }
        if (changed) {
            refreshAll(showSkeleton = true)
            startInvitesListener(userId)
            val queued = _state.value.pendingDeepLinkCode
            if (!queued.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        pendingDeepLinkCode = null,
                        prefillJoinCode = queued,
                        showJoinModal = true
                    )
                }
            }
        }
    }

    private fun startInvitesListener(userId: String) {
        invitesListener?.remove()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        invitesListener = fs.collection(FirestoreCollections.USERS)
            .document(userId)
            .collection("family_invites")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        val famId = doc.getString("familyId") ?: continue
                        val inviterId = doc.getString("inviterId") ?: continue
                        familyRepo.upsertInviteFromRemote(
                            inviteId = doc.getString("id") ?: doc.id,
                            familyId = famId,
                            familyName = doc.getString("familyName") ?: "Family",
                            familyPhotoUrl = doc.getString("familyPhotoUrl"),
                            inviterId = inviterId,
                            inviterName = doc.getString("inviterName") ?: "Member",
                            inviteeId = userId,
                            status = doc.getString("status") ?: "pending"
                        )
                    }
                    refreshAll()
                }
            }
    }

    private fun detachActiveFamilyListeners() {
        familyMetaListener?.remove()
        familyMetaListener = null
        familyMessagesListener?.remove()
        familyMessagesListener = null
        familyTypingListener?.remove()
        familyTypingListener = null
        familyReadsListener?.remove()
        familyReadsListener = null
        familyRequestsListener?.remove()
        familyRequestsListener = null
    }

    private fun startActiveFamilyListeners(family: FamilySummary, uid: String) {
        detachActiveFamilyListeners()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        val famRef = fs.collection(FirestoreCollections.FAMILIES).document(family.id)

        // Live metadata sync (name, photo, settings, invite link, last message)
        familyMetaListener = famRef.addSnapshotListener { doc, _ ->
            if (doc == null || !doc.exists()) return@addSnapshotListener
            viewModelScope.launch {
                familyRepo.upsertFamilyMetaFromRemote(
                    familyId = family.id,
                    name = doc.getString("name"),
                    photoUrl = doc.getString("photoUrl"),
                    memberCount = doc.getLong("memberCount")?.toInt(),
                    joinApprovalRequired = doc.getBoolean("joinApprovalRequired"),
                    onlyAdminsCanSend = doc.getBoolean("onlyAdminsCanSend"),
                    inviteCode = doc.getString("inviteCode"),
                    inviteLinkEnabled = doc.getBoolean("inviteLinkEnabled"),
                    lastMessageText = doc.getString("lastMessageText"),
                    lastMessageSenderName = doc.getString("lastMessageSenderName")
                )
                refreshAll()
            }
        }

        // Live shared messages sync
        familyMessagesListener = famRef.collection("messages")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        val msgId = doc.getString("id") ?: doc.id
                        val senderId = doc.getString("senderId") ?: continue
                        val createdIso = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString()
                            ?: java.time.Instant.now().toString()
                        val rawReactions = doc.get("reactions") as? Map<*, *>
                        val parsedReactions = rawReactions?.entries?.associate { (k, v) ->
                            val list = (v as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                            k.toString() to list
                        }.orEmpty()
                        val rawMentions = (doc.get("mentions") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                        familyRepo.upsertMessageFromRemote(
                            familyId = family.id,
                            msgId = msgId,
                            senderId = senderId,
                            senderName = doc.getString("senderName") ?: "Member",
                            senderUsername = doc.getString("senderUsername").orEmpty(),
                            senderAvatar = doc.getString("senderAvatar"),
                            senderRole = doc.getString("senderRole") ?: "member",
                            senderRelationTag = doc.getString("senderRelationTag"),
                            type = doc.getString("type") ?: "text",
                            content = doc.getString("content").orEmpty(),
                            mediaUrl = doc.getString("mediaUrl"),
                            mediaType = doc.getString("mediaType"),
                            replyToMessageId = doc.getString("replyToMessageId"),
                            mentions = rawMentions,
                            reactions = parsedReactions,
                            isPinned = doc.getBoolean("isPinned") == true,
                            isDeleted = doc.getBoolean("isDeleted") == true,
                            createdAtIso = createdIso
                        )
                    }
                    reloadLatestMessages()
                }
            }

        // Live typing indicators (families <= 50)
        if (family.memberCount <= FamilyConstants.FAMILY_LARGE_THRESHOLD) {
            familyTypingListener = famRef.collection("typing")
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    val now = System.currentTimeMillis()
                    val names = snap.documents.mapNotNull { doc ->
                        val tUid = doc.getString("userId") ?: doc.id
                        val exp = doc.getLong("expiresAt") ?: 0L
                        if (tUid != uid && exp > now) doc.getString("displayName") else null
                    }.distinct().take(5)
                    _state.update { it.copy(typingUsers = names) }
                }
        }

        // Live read receipts
        familyReadsListener = famRef.collection("reads")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        val rUid = doc.getString("userId") ?: doc.id
                        val mId = doc.getString("messageId") ?: continue
                        val dName = doc.getString("displayName") ?: "Member"
                        familyRepo.upsertReadFromRemote(family.id, rUid, dName, mId)
                    }
                    if (_state.value.activeFamily?.id == family.id) {
                        val refreshed = familyRepo.loadMessagesPage(
                            familyId = family.id,
                            limit = maxOf(FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE, _state.value.messages.size),
                            viewerUserId = uid
                        )
                        _state.update { it.copy(messages = refreshed) }
                    }
                }
            }

        // Live join requests for owners & admins
        if (family.isAdminOrOwner) {
            familyRequestsListener = famRef.collection("requests")
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    viewModelScope.launch {
                        for (doc in snap.documents) {
                            val rUid = doc.getString("userId") ?: doc.id
                            familyRepo.upsertRequestFromRemote(
                                familyId = family.id,
                                userId = rUid,
                                displayName = doc.getString("displayName") ?: "User",
                                username = doc.getString("username").orEmpty(),
                                avatarUrl = doc.getString("avatarUrl"),
                                status = doc.getString("status") ?: "pending"
                            )
                        }
                        val reqs = familyRepo.listPendingRequests(family.id)
                        _state.update { it.copy(pendingRequests = reqs) }
                        refreshAll()
                    }
                }
        }
    }

    private fun toast(msg: String, tone: ToastTone = ToastTone.Info) {
        onToastCallback?.invoke(msg, tone)
    }

    fun handleIncomingLink(rawLink: String): Boolean {
        val code = extractFamilyInviteCode(rawLink) ?: return false
        if (!rawLink.contains("joinFamily", ignoreCase = true) && !rawLink.contains("liveconnect://joinFamily", ignoreCase = true)) {
            return false
        }
        if (activeUserId == null) {
            _state.update { it.copy(pendingDeepLinkCode = code) }
        } else {
            _state.update { it.copy(prefillJoinCode = code, showJoinModal = true) }
        }
        return true
    }

    fun refreshAll(showSkeleton: Boolean = false) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            if (showSkeleton) _state.update { it.copy(isLoadingFamilies = true) }
            val list = familyRepo.listMyFamilies(uid)
            val invites = familyRepo.listMyInvites(uid)
            val remaining = familyRepo.getRemainingDailyInvites(uid)
            val activeId = _state.value.activeFamily?.id
            val refreshedActive = activeId?.let { id -> list.firstOrNull { it.id == id } }
            _state.update {
                it.copy(
                    families = list,
                    isLoadingFamilies = false,
                    pendingInvites = invites,
                    remainingDailyInvites = remaining,
                    activeFamily = refreshedActive ?: it.activeFamily
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Create & Join Modals
    // -------------------------------------------------------------------------

    fun openCreateModal() {
        _state.update { it.copy(showCreateModal = true) }
        loadInviteCandidates("")
    }

    fun closeCreateModal() {
        _state.update { it.copy(showCreateModal = false) }
    }

    fun openJoinModal(prefill: String = "") {
        _state.update { it.copy(showJoinModal = true, prefillJoinCode = prefill) }
    }

    fun closeJoinModal() {
        _state.update { it.copy(showJoinModal = false, prefillJoinCode = "") }
    }

    fun openShareDmModal() {
        _state.update { it.copy(showShareDmModal = true) }
        loadInviteCandidates("")
    }

    fun closeShareDmModal() {
        _state.update { it.copy(showShareDmModal = false) }
    }

    fun loadInviteCandidates(query: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingCandidates = true) }
            val all = socialRepo.searchUsers(uid, query)
            val mutual = all.filter { canChatOrCall(uid, it.id, it.relation) }
            _state.update { it.copy(inviteCandidates = mutual, isLoadingCandidates = false) }
        }
    }

    fun createFamily(
        name: String,
        photoUrl: String?,
        creatorRelationTag: String,
        joinApprovalRequired: Boolean,
        onlyAdminsCanSend: Boolean,
        initialInviteIds: List<String>
    ) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true) }
            familyRepo.createFamily(
                creatorId = uid,
                creatorName = activeDisplayName,
                creatorUsername = activeUsername,
                creatorAvatar = activeAvatarUrl,
                name = name,
                photoUrl = photoUrl,
                creatorRelationTag = creatorRelationTag,
                joinApprovalRequired = joinApprovalRequired,
                onlyAdminsCanSend = onlyAdminsCanSend,
                initialInviteIds = initialInviteIds
            ).onSuccess { created ->
                _state.update { it.copy(showCreateModal = false, isSubmitting = false) }
                refreshAll()
                openFamily(created)
                toast("Created \"${created.name}\"", ToastTone.Success)
            }.onFailure { err ->
                _state.update { it.copy(isSubmitting = false) }
                toast(err.message ?: "Could not create family", ToastTone.Error)
            }
        }
    }

    fun joinByCode(rawInput: String) {
        val uid = activeUserId ?: return
        val code = extractFamilyInviteCode(rawInput)
        if (code == null) {
            toast("Enter a valid invite link or code.", ToastTone.Warning)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true) }
            familyRepo.joinByInviteCode(
                rawInput = rawInput,
                userId = uid,
                displayName = activeDisplayName,
                username = activeUsername,
                avatarUrl = activeAvatarUrl,
                extractedCode = code
            ).onSuccess { (famName, joinedDirectly) ->
                _state.update { it.copy(showJoinModal = false, prefillJoinCode = "", isSubmitting = false) }
                refreshAll()
                toast(
                    if (joinedDirectly) "Joined $famName!" else "Join request sent to $famName admins",
                    ToastTone.Success
                )
            }.onFailure { err ->
                _state.update { it.copy(isSubmitting = false) }
                toast(err.message ?: "Unable to join family", ToastTone.Warning)
            }
        }
    }

    fun respondToInvite(invite: FamilyInviteItem, accept: Boolean) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            familyRepo.respondToInvite(
                inviteId = invite.id,
                userId = uid,
                displayName = activeDisplayName,
                username = activeUsername,
                avatarUrl = activeAvatarUrl,
                accept = accept
            ).onSuccess { msg ->
                refreshAll()
                toast(msg, if (accept) ToastTone.Success else ToastTone.Info)
            }.onFailure { err ->
                toast(err.message ?: "Action failed", ToastTone.Warning)
            }
        }
    }

    fun inviteMembersBatch(inviteeIds: List<String>, onDone: () -> Unit = {}) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.inviteMembersBatch(fam.id, uid, activeDisplayName, inviteeIds)
                .onSuccess { count ->
                    val rem = familyRepo.getRemainingDailyInvites(uid)
                    _state.update { it.copy(remainingDailyInvites = rem) }
                    toast("Sent $count invite(s) ($rem left today)", ToastTone.Success)
                    onDone()
                }
                .onFailure { err ->
                    toast(err.message ?: "Invite failed", ToastTone.Warning)
                }
        }
    }

    // -------------------------------------------------------------------------
    // Active Family Chat
    // -------------------------------------------------------------------------

    fun openFamilyById(familyId: String?, openInfo: Boolean = false) {
        val uid = activeUserId ?: return
        if (familyId.isNullOrBlank()) return
        viewModelScope.launch {
            val fam = _state.value.families.firstOrNull { it.id == familyId }
                ?: familyRepo.listMyFamilies(uid).firstOrNull { it.id == familyId }
            if (fam != null && !fam.isPending) {
                openFamily(fam)
                if (openInfo) {
                    openInfoDrawer()
                }
            }
        }
    }

    fun openFamily(family: FamilySummary) {
        if (family.isPending) {
            toast("Waiting for admin approval to join ${family.name}", ToastTone.Info)
            return
        }
        val uid = activeUserId ?: return
        stopTypingJobs()
        _state.update {
            it.copy(
                activeFamily = family,
                messages = emptyList(),
                isLoadingMessages = true,
                replyToMessage = null,
                typingUsers = emptyList()
            )
        }
        viewModelScope.launch {
            val page = familyRepo.loadMessagesPage(
                familyId = family.id,
                limit = FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE,
                viewerUserId = uid
            )
            val members = familyRepo.listMembers(family.id, includeRemoved = false, limit = FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE)
            val pendingReqs = if (family.isAdminOrOwner) familyRepo.listPendingRequests(family.id) else emptyList()
            page.lastOrNull()?.let { latest ->
                familyRepo.markLatestRead(family.id, uid, activeDisplayName, latest.id)
            }
            _state.update {
                it.copy(
                    messages = page,
                    isLoadingMessages = false,
                    hasMoreOlder = page.size >= FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE,
                    members = members,
                    membersOffset = members.size,
                    membersHasMore = members.size >= FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE,
                    pendingRequests = pendingReqs
                )
            }
            refreshAll()
            startTypingPolling(family)
            startActiveFamilyListeners(family, uid)
        }
    }

    fun closeFamilyChat() {
        val uid = activeUserId
        val famId = _state.value.activeFamily?.id
        if (uid != null && famId != null) {
            viewModelScope.launch { familyRepo.setTypingStatus(famId, uid, activeDisplayName, false) }
        }
        stopTypingJobs()
        detachActiveFamilyListeners()
        voiceRecorder.stopPlayback()
        voiceRecorder.stopRecording(discard = true)
        _state.update {
            it.copy(
                activeFamily = null,
                messages = emptyList(),
                replyToMessage = null,
                showInfoDrawer = false,
                typingUsers = emptyList(),
                isRecordingVoice = false,
                playingMessageId = null
            )
        }
        refreshAll()
    }

    fun loadOlderMessages() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        val current = _state.value.messages
        if (_state.value.isLoadingOlder || !_state.value.hasMoreOlder || current.isEmpty()) return
        val oldestIso = current.first().createdAt
        viewModelScope.launch {
            _state.update { it.copy(isLoadingOlder = true) }
            val older = familyRepo.loadMessagesPage(
                familyId = fam.id,
                beforeIso = oldestIso,
                limit = FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE,
                viewerUserId = uid
            )
            _state.update {
                it.copy(
                    messages = (older + it.messages).distinctBy { m -> m.id },
                    isLoadingOlder = false,
                    hasMoreOlder = older.size >= FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE
                )
            }
        }
    }

    private fun reloadLatestMessages() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            val page = familyRepo.loadMessagesPage(
                familyId = fam.id,
                limit = maxOf(FamilyConstants.FAMILY_MESSAGES_PAGE_SIZE, _state.value.messages.size),
                viewerUserId = uid
            )
            page.lastOrNull()?.let { latest ->
                familyRepo.markLatestRead(fam.id, uid, activeDisplayName, latest.id)
            }
            _state.update { it.copy(messages = page) }
            refreshAll()
        }
    }

    fun setReplyTarget(msg: FamilyMessage?) {
        _state.update { it.copy(replyToMessage = msg) }
    }

    fun onComposerTextChanged(text: String) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        if (fam.memberCount > FamilyConstants.FAMILY_LARGE_THRESHOLD) return
        typingStopJob?.cancel()
        viewModelScope.launch {
            familyRepo.setTypingStatus(fam.id, uid, activeDisplayName, text.isNotBlank())
        }
        if (text.isNotBlank()) {
            typingStopJob = viewModelScope.launch {
                delay(4000)
                familyRepo.setTypingStatus(fam.id, uid, activeDisplayName, false)
            }
        }
    }

    private fun startTypingPolling(family: FamilySummary) {
        if (family.memberCount > FamilyConstants.FAMILY_LARGE_THRESHOLD) return
        val uid = activeUserId ?: return
        typingPollJob?.cancel()
        typingPollJob = viewModelScope.launch {
            while (true) {
                val users = familyRepo.listTypingUsers(family.id, uid)
                _state.update { it.copy(typingUsers = users) }
                delay(3000)
            }
        }
    }

    private fun stopTypingJobs() {
        typingStopJob?.cancel()
        typingStopJob = null
        typingPollJob?.cancel()
        typingPollJob = null
    }

    fun sendTextMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        sendMessageInternal(type = "text", content = clean)
    }

    fun sendSticker(sticker: String) {
        sendMessageInternal(type = "sticker", content = sticker)
    }

    fun sendSafeCheckIn() {
        sendMessageInternal(type = "safe_checkin", content = "I'm safe ✅")
    }

    fun sendImageFromUri(uri: Uri) {
        viewModelScope.launch {
            mediaService.prepareAndUpload(uri, "image")
                .onSuccess { res ->
                    sendMessageInternal(
                        type = "image",
                        content = res.fileName,
                        mediaUrl = res.remoteUrl ?: res.localPath,
                        mediaType = res.mimeType
                    )
                }
                .onFailure { toast("Could not attach image", ToastTone.Error) }
        }
    }

    fun startVoiceRecording() {
        val file = voiceRecorder.startRecording()
        if (file == null) {
            toast("Microphone unavailable", ToastTone.Error)
            return
        }
        _state.update { it.copy(isRecordingVoice = true, recordingDurationSec = 0) }
        recordingPollJob?.cancel()
        recordingPollJob = viewModelScope.launch {
            var secs = 0
            while (true) {
                delay(1000)
                secs++
                _state.update { it.copy(recordingDurationSec = secs) }
            }
        }
    }

    fun finishVoiceRecording(cancel: Boolean) {
        recordingPollJob?.cancel()
        recordingPollJob = null
        val result = voiceRecorder.stopRecording(discard = cancel)
        _state.update { it.copy(isRecordingVoice = false, recordingDurationSec = 0) }
        if (!cancel && result != null) {
            val (file, durationSec) = result
            sendMessageInternal(
                type = "voice",
                content = "Voice message (${durationSec}s)",
                mediaUrl = file.absolutePath,
                mediaType = "audio/mp4"
            )
        }
    }

    fun toggleVoicePlayback(messageId: String, path: String) {
        if (_state.value.playingMessageId == messageId) {
            voiceRecorder.stopPlayback()
            _state.update { it.copy(playingMessageId = null) }
            return
        }
        _state.update { it.copy(playingMessageId = messageId) }
        voiceRecorder.playOrToggle(messageId, path, _state.value.playbackSpeed) {
            _state.update { it.copy(playingMessageId = null) }
        }
    }

    private fun sendMessageInternal(
        type: String,
        content: String,
        mediaUrl: String? = null,
        mediaType: String? = null
    ) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        val replyTo = _state.value.replyToMessage
        viewModelScope.launch {
            if (type == "text") {
                val validation = bannedWordsCheck.validateTextAgainstBannedWords(content)
                if (validation.blocked) {
                    toast(validation.errorMessage ?: "Message contains restricted language.", ToastTone.Error)
                    return@launch
                }
                if (validation.flagged) {
                    adminRepo.recordFlaggedMessageReport(
                        senderId = uid,
                        senderUsername = activeUsername,
                        senderName = activeDisplayName,
                        content = content,
                        flaggedWord = validation.matchedWords.firstOrNull().orEmpty(),
                        conversationId = fam.id
                    )
                    toast("Heads up: message flagged by community filter.", ToastTone.Warning)
                }
            }
            familyRepo.sendMessage(
                familyId = fam.id,
                senderId = uid,
                senderName = activeDisplayName,
                senderUsername = activeUsername,
                senderAvatar = activeAvatarUrl,
                type = type,
                content = content,
                mediaUrl = mediaUrl,
                mediaType = mediaType,
                replyTo = replyTo
            ).onSuccess {
                _state.update { it.copy(replyToMessage = null) }
                bannedWordsCheck.reportTelemetry("family_msg_sent", fam.id, uid)
                familyRepo.setTypingStatus(fam.id, uid, activeDisplayName, false)
                reloadLatestMessages()
            }.onFailure { err ->
                toast(err.message ?: "Failed to send message", ToastTone.Warning)
            }
        }
    }

    fun toggleReaction(messageId: String, emoji: String) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.toggleReaction(fam.id, messageId, uid, emoji)
            reloadLatestMessages()
        }
    }

    fun togglePin(message: FamilyMessage) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.togglePinMessage(fam.id, uid, message.id, !message.isPinned)
                .onSuccess {
                    toast(if (!message.isPinned) "Pinned message" else "Unpinned message", ToastTone.Success)
                    reloadLatestMessages()
                }
                .onFailure { err ->
                    toast(err.message ?: "Could not update pin", ToastTone.Warning)
                }
        }
    }

    fun deleteMessage(message: FamilyMessage) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.deleteMessage(fam.id, uid, message.id)
                .onSuccess { reloadLatestMessages() }
                .onFailure { err -> toast(err.message ?: "Cannot delete message", ToastTone.Warning) }
        }
    }

    fun openImageViewer(url: String) {
        _state.update { it.copy(viewerImageUrl = url) }
    }

    fun closeImageViewer() {
        _state.update { it.copy(viewerImageUrl = null) }
    }

    // -------------------------------------------------------------------------
    // Info Drawer, Members, Requests, Settings, Ownership, Reports
    // -------------------------------------------------------------------------

    fun openInfoDrawer() {
        val fam = _state.value.activeFamily ?: return
        _state.update { it.copy(showInfoDrawer = true, membersQuery = "") }
        reloadDrawerData(fam)
        loadInviteCandidates("")
    }

    fun closeInfoDrawer() {
        _state.update { it.copy(showInfoDrawer = false) }
    }

    private fun reloadDrawerData(fam: FamilySummary) {
        viewModelScope.launch {
            val members = familyRepo.listMembers(
                familyId = fam.id,
                includeRemoved = false,
                query = _state.value.membersQuery,
                offset = 0,
                limit = FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
            )
            val removed = if (fam.isAdminOrOwner) {
                familyRepo.listMembers(fam.id, includeRemoved = true, limit = 100)
            } else emptyList()
            val reqs = if (fam.isAdminOrOwner) familyRepo.listPendingRequests(fam.id) else emptyList()
            _state.update {
                it.copy(
                    members = members,
                    membersOffset = members.size,
                    membersHasMore = members.size >= FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE,
                    removedMembers = removed,
                    pendingRequests = reqs
                )
            }
        }
    }

    fun searchMembers(query: String) {
        val fam = _state.value.activeFamily ?: return
        _state.update { it.copy(membersQuery = query) }
        viewModelScope.launch {
            val list = familyRepo.listMembers(
                familyId = fam.id,
                includeRemoved = false,
                query = query,
                offset = 0,
                limit = FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
            )
            _state.update {
                it.copy(
                    members = list,
                    membersOffset = list.size,
                    membersHasMore = list.size >= FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
                )
            }
        }
    }

    fun loadMoreMembers() {
        val fam = _state.value.activeFamily ?: return
        if (!_state.value.membersHasMore) return
        val offset = _state.value.membersOffset
        viewModelScope.launch {
            val more = familyRepo.listMembers(
                familyId = fam.id,
                includeRemoved = false,
                query = _state.value.membersQuery,
                offset = offset,
                limit = FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
            )
            _state.update {
                it.copy(
                    members = (it.members + more).distinctBy { m -> m.userId },
                    membersOffset = offset + more.size,
                    membersHasMore = more.size >= FamilyConstants.FAMILY_MEMBERS_PAGE_SIZE
                )
            }
        }
    }

    fun reviewRequest(req: FamilyJoinRequest, approve: Boolean) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.reviewJoinRequest(fam.id, uid, req.userId, approve)
                .onSuccess {
                    toast(if (approve) "Approved ${req.displayName}" else "Rejected ${req.displayName}", ToastTone.Success)
                    refreshAll()
                    reloadDrawerData(fam)
                    reloadLatestMessages()
                }
                .onFailure { toast(it.message ?: "Action failed", ToastTone.Warning) }
        }
    }

    fun reviewAllRequests(approve: Boolean) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.reviewAllRequests(fam.id, uid, approve)
                .onSuccess { count ->
                    toast(if (approve) "Approved $count request(s)" else "Rejected $count request(s)", ToastTone.Success)
                    refreshAll()
                    reloadDrawerData(fam)
                    reloadLatestMessages()
                }
                .onFailure { toast(it.message ?: "Action failed", ToastTone.Warning) }
        }
    }

    fun setRelationTag(targetUserId: String, tag: String) {
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.setRelationTag(fam.id, targetUserId, tag)
            reloadDrawerData(fam)
            reloadLatestMessages()
            refreshAll()
            toast("Relation tag updated to $tag", ToastTone.Success)
        }
    }

    fun setMemberRole(member: FamilyMember, makeAdmin: Boolean) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.setMemberRole(fam.id, uid, member.userId, if (makeAdmin) "admin" else "member")
                .onSuccess {
                    reloadDrawerData(fam)
                    toast(if (makeAdmin) "${member.displayName} is now Admin" else "Removed Admin role", ToastTone.Success)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun removeMember(member: FamilyMember) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.removeMember(fam.id, uid, member.userId, member.displayName)
                .onSuccess {
                    refreshAll()
                    reloadDrawerData(fam)
                    reloadLatestMessages()
                    toast("Removed ${member.displayName}", ToastTone.Info)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun allowRejoin(member: FamilyMember) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.allowRejoin(fam.id, uid, member.userId)
                .onSuccess {
                    reloadDrawerData(fam)
                    toast("${member.displayName} can now rejoin", ToastTone.Success)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun transferOwnership(newOwner: FamilyMember) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.transferOwnership(fam.id, uid, newOwner.userId, newOwner.displayName)
                .onSuccess {
                    refreshAll()
                    reloadDrawerData(fam)
                    reloadLatestMessages()
                    toast("Ownership transferred to ${newOwner.displayName}", ToastTone.Success)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun updateFamilySettings(
        joinApprovalRequired: Boolean? = null,
        onlyAdminsCanSend: Boolean? = null,
        newName: String? = null,
        newPhotoUrl: String? = null
    ) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.updateFamilySettings(fam.id, uid, newName, joinApprovalRequired, onlyAdminsCanSend, newPhotoUrl)
                .onSuccess {
                    refreshAll()
                    if (newName != null) toast("Family name updated", ToastTone.Success)
                }
                .onFailure { toast(it.message ?: "Could not update settings", ToastTone.Warning) }
        }
    }

    fun updateFamilyPhotoFromUri(uri: Uri) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            mediaService.prepareAndUpload(uri, "profile")
                .onSuccess { res ->
                    val newUrl = res.remoteUrl ?: res.localPath
                    val oldUrl = fam.photoUrl
                    familyRepo.updateFamilySettings(fam.id, uid, newPhotoUrl = newUrl)
                        .onSuccess {
                            if (!oldUrl.isNullOrBlank() && oldUrl.startsWith("https://") && oldUrl != newUrl) {
                                viewModelScope.launch {
                                    mediaService.deleteCloudAsset(remoteUrl = oldUrl, resourceType = "image")
                                }
                            }
                            refreshAll()
                            toast("Family photo updated", ToastTone.Success)
                        }
                        .onFailure { toast(it.message ?: "Could not update photo", ToastTone.Warning) }
                }
                .onFailure { err ->
                    toast(err.message ?: "Could not upload photo", ToastTone.Error)
                }
        }
    }

    fun clearChatForMe() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.clearChatForMe(fam.id, uid)
            _state.update { it.copy(messages = emptyList(), hasMoreOlder = false) }
            refreshAll()
            toast("Chat cleared for you")
        }
    }

    fun setMuted(duration: MuteDuration) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.setMuted(fam.id, uid, duration.seconds)
            refreshAll()
            toast(if (duration == MuteDuration.OFF) "Family alerts unmuted" else "Muted for ${duration.label}", ToastTone.Info)
        }
    }

    fun resetInviteLink() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.resetInviteLink(fam.id, uid)
                .onSuccess {
                    refreshAll()
                    toast("Invite link reset", ToastTone.Success)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun setInviteLinkEnabled(enabled: Boolean) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.setInviteLinkEnabled(fam.id, uid, enabled)
                .onSuccess {
                    refreshAll()
                    toast(if (enabled) "Invite link enabled" else "Invite link disabled", ToastTone.Info)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Warning) }
        }
    }

    fun leaveFamily() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.leaveFamily(fam.id, uid, activeDisplayName)
                .onSuccess {
                    toast("Left ${fam.name}", ToastTone.Info)
                    closeFamilyChat()
                }
                .onFailure { err ->
                    toast(err.message ?: "Cannot leave family", ToastTone.Warning)
                }
        }
    }

    fun deleteFamily() {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        viewModelScope.launch {
            familyRepo.deleteFamily(fam.id, uid)
                .onSuccess {
                    toast("Deleted ${fam.name}", ToastTone.Info)
                    closeFamilyChat()
                }
                .onFailure { err ->
                    toast(err.message ?: "Cannot delete family", ToastTone.Warning)
                }
        }
    }

    fun openReportModal(message: FamilyMessage? = null) {
        _state.update {
            it.copy(
                showReportModal = true,
                reportMessageTarget = message,
                reportSubmissionResult = null,
                isReportSubmitting = false
            )
        }
    }

    fun closeReportModal() {
        _state.update {
            it.copy(
                showReportModal = false,
                reportMessageTarget = null,
                reportSubmissionResult = null,
                isReportSubmitting = false
            )
        }
    }

    fun submitReport(categoryKey: String, details: String) {
        val uid = activeUserId ?: return
        val fam = _state.value.activeFamily ?: return
        val msg = _state.value.reportMessageTarget
        viewModelScope.launch {
            _state.update { it.copy(isReportSubmitting = true) }
            familyRepo.reportFamilyOrMessage(uid, fam.id, categoryKey, details, msg)
                .onSuccess { result ->
                    _state.update { it.copy(reportSubmissionResult = result, isReportSubmitting = false) }
                    toast(
                        if (result.isDuplicate) result.message else "Report submitted (${result.reportId})",
                        if (result.isDuplicate) ToastTone.Info else ToastTone.Success
                    )
                }
                .onFailure { err ->
                    _state.update { it.copy(isReportSubmitting = false) }
                    toast(err.message ?: "Failed to submit report", ToastTone.Error)
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopTypingJobs()
        detachActiveFamilyListeners()
        invitesListener?.remove()
        invitesListener = null
        recordingPollJob?.cancel()
        voiceRecorder.stopPlayback()
        voiceRecorder.stopRecording(discard = true)
    }
}
