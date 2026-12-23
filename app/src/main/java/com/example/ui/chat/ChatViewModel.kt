package com.example.ui.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chat.BannedWordsCheck
import com.example.chat.MediaUploadService
import com.example.chat.MessageTranslationService
import com.example.chat.VoiceRecorderHelper
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.local.AdminModerationRepository
import com.example.data.local.ChatRepository
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.data.local.NotificationsRepository
import com.example.data.local.SocialRepository
import com.example.data.model.ChatMessage
import com.example.data.model.ConversationItem
import com.example.data.model.ConversationMember
import com.example.data.model.DisappearingDuration
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.MuteDuration
import com.example.data.model.SharedMediaItem
import com.example.data.model.SocialUserCard
import com.example.data.model.TypingUser
import com.example.data.model.canChatOrCall
import com.example.i18n.LanguageCatalog
import com.example.i18n.LanguageEntry
import com.example.moderation.ReportContext
import com.example.moderation.ReportSources
import com.example.moderation.ReportSubmissionResult
import com.example.moderation.ReportTargetType
import com.example.security.CryptoUtils
import com.example.ui.components.ToastTone
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ChatUiState(
    val conversations: List<ConversationItem> = emptyList(),
    val isLoadingConversations: Boolean = false,
    val conversationQuery: String = "",
    val multiSelectIds: Set<String> = emptySet(),
    val activeConversation: ConversationItem? = null,
    val activeMembers: List<ConversationMember> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val isLoadingMessages: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val hasMoreOlder: Boolean = false,
    val typingUsers: List<TypingUser> = emptyList(),
    val myBubbleStyle: String = "default",
    val replyToMessage: ChatMessage? = null,
    val searchCandidates: List<SocialUserCard> = emptyList(),
    val isSearchingCandidates: Boolean = false,
    val sharedMedia: List<SharedMediaItem> = emptyList(),
    val isRecordingVoice: Boolean = false,
    val recordingDurationSec: Int = 0,
    val recordingAmplitudes: List<Float> = emptyList(),
    val playingMessageId: String? = null,
    val playbackSpeed: Float = 1f,
    // Modals
    val showUserSearchModal: Boolean = false,
    val showSharedMediaModal: Boolean = false,
    val showThemePickerModal: Boolean = false,
    val showBubblePickerModal: Boolean = false,
    val showGroupInfoDrawer: Boolean = false,
    val forwardTargetMessage: ChatMessage? = null,
    val translateTargetMessage: ChatMessage? = null,
    val autoTranslateEnabled: Boolean = false,
    val chatTranslateLangCode: String? = null,
    val showChatTranslateLangModal: Boolean = false,
    val viewerImageMessage: ChatMessage? = null,
    val reportMessageTarget: ChatMessage? = null,
    val reportMessageResult: ReportSubmissionResult? = null,
    val isReportSubmitting: Boolean = false,
    val unreadBadgeTotal: Int = 0
) {
    val isMultiSelectActive: Boolean get() = multiSelectIds.isNotEmpty()
    val filteredConversations: List<ConversationItem>
        get() {
            val q = conversationQuery.trim().lowercase()
            if (q.isEmpty()) return conversations
            return conversations.filter {
                it.title.lowercase().contains(q) ||
                    it.username.lowercase().contains(q) ||
                    it.lastMessageText.lowercase().contains(q)
            }
        }
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val socialRepo = SocialRepository(application) { tokenProvider() }
    val chatRepo = ChatRepository(application, socialRepo) { tokenProvider() }
    private val mediaService = MediaUploadService(application) { tokenProvider() }
    private val translationService = MessageTranslationService(application) { tokenProvider() }
    private val bannedWordsCheck = BannedWordsCheck(application) { tokenProvider() }
    private val adminRepo = AdminModerationRepository(application, NotificationsRepository(application) { tokenProvider() }) { tokenProvider() }
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(application)
    val voiceRecorder = VoiceRecorderHelper(application)

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var appLanguageCode: String = "en"
    private var onToastCallback: ((String, ToastTone) -> Unit)? = null
    private var typingStopJob: Job? = null
    private var typingListener: ListenerRegistration? = null
    private var convMetaListener: ListenerRegistration? = null
    private var recordingPollJob: Job? = null
    private var lastIsTypingSent = false

    fun attachSession(
        userId: String?,
        tokenGetter: () -> String?,
        toastCallback: (String, ToastTone) -> Unit,
        appLangCode: String = appLanguageCode
    ) {
        tokenProvider = tokenGetter
        onToastCallback = toastCallback
        appLanguageCode = appLangCode.trim().ifEmpty { "en" }
        val changed = activeUserId != userId
        activeUserId = userId
        if (userId == null) {
            stopListeningTyping()
            voiceRecorder.stopPlayback()
            voiceRecorder.stopRecording(discard = true)
            _state.value = ChatUiState()
            return
        }
        if (changed) {
            viewModelScope.launch {
                val style = chatRepo.getMyBubbleStyle(userId)
                _state.update { it.copy(myBubbleStyle = style) }
                refreshConversations(showSkeleton = true)
            }
        }
    }

    fun updateAppLanguage(languageCode: String) {
        appLanguageCode = languageCode.trim().ifEmpty { "en" }
    }

    private fun toast(msg: String, tone: ToastTone = ToastTone.Info) {
        onToastCallback?.invoke(msg, tone)
    }

    // -------------------------------------------------------------------------
    // Conversations list & multi-select
    // -------------------------------------------------------------------------

    fun refreshConversations(showSkeleton: Boolean = false) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            if (showSkeleton) _state.update { it.copy(isLoadingConversations = true) }
            val list = chatRepo.listConversations(uid)
            val activeId = _state.value.activeConversation?.id
            val updatedActive = activeId?.let { id -> list.firstOrNull { it.id == id } }
            _state.update {
                it.copy(
                    conversations = list,
                    isLoadingConversations = false,
                    activeConversation = updatedActive ?: it.activeConversation,
                    unreadBadgeTotal = list.sumOf { c -> if (c.isMuted) 0 else c.unreadCount }
                )
            }
        }
    }

    fun updateConversationQuery(q: String) {
        _state.update { it.copy(conversationQuery = q) }
    }

    fun toggleMultiSelect(convId: String) {
        _state.update { st ->
            val next = st.multiSelectIds.toMutableSet()
            if (convId in next) next.remove(convId) else next.add(convId)
            st.copy(multiSelectIds = next)
        }
    }

    fun selectAllConversations() {
        _state.update { st ->
            st.copy(multiSelectIds = st.filteredConversations.map { it.id }.toSet())
        }
    }

    fun clearMultiSelect() {
        _state.update { it.copy(multiSelectIds = emptySet()) }
    }

    fun togglePinConversation(convId: String) {
        val uid = activeUserId ?: return
        val current = _state.value.conversations.firstOrNull { it.id == convId } ?: return
        viewModelScope.launch {
            chatRepo.setConversationPinned(convId, uid, !current.isPinned)
            toast(if (!current.isPinned) "Chat pinned" else "Chat unpinned")
            refreshConversations()
        }
    }

    fun pinSelectedConversations() {
        val uid = activeUserId ?: return
        val ids = _state.value.multiSelectIds.toList()
        viewModelScope.launch {
            ids.forEach { chatRepo.setConversationPinned(it, uid, true) }
            clearMultiSelect()
            refreshConversations()
            toast("Pinned ${ids.size} chat(s)")
        }
    }

    fun muteConversation(convId: String, duration: MuteDuration) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.setConversationMuted(convId, uid, duration.seconds)
            refreshConversations()
            toast(if (duration == MuteDuration.OFF) "Notifications unmuted" else "Muted for ${duration.label}")
        }
    }

    fun muteSelectedConversations(duration: MuteDuration) {
        val uid = activeUserId ?: return
        val ids = _state.value.multiSelectIds.toList()
        viewModelScope.launch {
            ids.forEach { chatRepo.setConversationMuted(it, uid, duration.seconds) }
            clearMultiSelect()
            refreshConversations()
            toast("Updated mute for ${ids.size} chat(s)")
        }
    }

    fun clearConversation(convId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.clearConversationForMe(convId, uid)
            if (_state.value.activeConversation?.id == convId) {
                _state.update { it.copy(messages = emptyList(), hasMoreOlder = false) }
            }
            refreshConversations()
            toast("Chat cleared for you")
        }
    }

    fun clearSelectedConversations() {
        val uid = activeUserId ?: return
        val ids = _state.value.multiSelectIds.toList()
        viewModelScope.launch {
            ids.forEach { chatRepo.clearConversationForMe(it, uid) }
            clearMultiSelect()
            refreshConversations()
            toast("Cleared ${ids.size} chat(s)")
        }
    }

    fun deleteConversation(convId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.deleteConversationForMe(convId, uid)
            if (_state.value.activeConversation?.id == convId) closeChatWindow()
            refreshConversations()
            toast("Chat removed from your list")
        }
    }

    fun deleteSelectedConversations() {
        val uid = activeUserId ?: return
        val ids = _state.value.multiSelectIds.toList()
        viewModelScope.launch {
            ids.forEach { chatRepo.deleteConversationForMe(it, uid) }
            clearMultiSelect()
            refreshConversations()
            toast("Removed ${ids.size} chat(s)")
        }
    }

    fun blockUserFromChat(targetUserId: String, closeIfActive: Boolean = false) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            socialRepo.blockUser(uid, targetUserId, "Blocked from chat")
                .onSuccess {
                    toast("User blocked", ToastTone.Success)
                    if (closeIfActive) closeChatWindow()
                    refreshConversations()
                }
                .onFailure { toast(it.message ?: "Failed to block user", ToastTone.Error) }
        }
    }

    // -------------------------------------------------------------------------
    // Opening chats & New Chat / Group search
    // -------------------------------------------------------------------------

    fun openUserSearchModal() {
        _state.update { it.copy(showUserSearchModal = true) }
        searchChatCandidates("")
    }

    fun closeUserSearchModal() {
        _state.update { it.copy(showUserSearchModal = false) }
    }

    fun searchChatCandidates(query: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSearchingCandidates = true) }
            val results = socialRepo.searchUsers(uid, query)
            _state.update { it.copy(searchCandidates = results, isSearchingCandidates = false) }
        }
    }

    fun openDirectChat(targetUserId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.getOrCreateDirectConversation(uid, targetUserId)
                .onSuccess { conv ->
                    closeUserSearchModal()
                    openConversation(conv)
                    refreshConversations()
                }
                .onFailure { err ->
                    toast(err.message ?: "Mutual follow required to call & chat", ToastTone.Warning)
                }
        }
    }

    fun openConversationById(conversationId: String?, fallbackPeerId: String? = null) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val list = chatRepo.listConversations(uid)
            val match = conversationId?.let { id -> list.firstOrNull { it.id == id } }
                ?: fallbackPeerId?.let { peer -> list.firstOrNull { it.otherUserId == peer } }
            if (match != null) {
                openConversation(match)
            } else if (!fallbackPeerId.isNullOrBlank()) {
                openDirectChat(fallbackPeerId)
            }
        }
    }

    fun createGroup(name: String, memberIds: List<String>) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.createGroupConversation(uid, name, memberIds)
                .onSuccess { conv ->
                    closeUserSearchModal()
                    openConversation(conv)
                    refreshConversations()
                }
                .onFailure { err ->
                    toast(err.message ?: "Could not create group", ToastTone.Error)
                }
        }
    }

    fun openConversation(conv: ConversationItem) {
        val uid = activeUserId ?: return
        stopListeningTyping()
        val prefs = translationService.getChatPrefs(conv.id)
        _state.update {
            it.copy(
                activeConversation = conv,
                messages = emptyList(),
                isLoadingMessages = true,
                replyToMessage = null,
                typingUsers = emptyList(),
                autoTranslateEnabled = prefs.autoTranslate,
                chatTranslateLangCode = prefs.customLangCode,
                showChatTranslateLangModal = false
            )
        }
        viewModelScope.launch {
            chatRepo.markConversationRead(conv.id, uid)
            val members = chatRepo.getConversationMembers(conv.id)
            val page = chatRepo.loadMessagesPage(uid, conv.id, limit = 35)
            val targetLang = resolveChatTranslateLanguage(prefs.customLangCode)
            val hydrated = if (prefs.autoTranslate) {
                hydrateCachedTranslations(page, uid, targetLang)
            } else page
            _state.update {
                it.copy(
                    activeMembers = members,
                    messages = hydrated,
                    isLoadingMessages = false,
                    hasMoreOlder = page.size >= 35
                )
            }
            if (prefs.autoTranslate) {
                launchAutoTranslateForMissing(conv.id, hydrated, uid, targetLang)
            }
            refreshConversations()
            listenTyping(conv.id, uid)
            listenConversationMeta(conv.id)
        }
    }

    fun closeChatWindow() {
        val convId = _state.value.activeConversation?.id
        val uid = activeUserId
        if (convId != null && uid != null && lastIsTypingSent) {
            lastIsTypingSent = false
            viewModelScope.launch { chatRepo.pushTypingState(convId, uid, false) }
        }
        stopListeningTyping()
        voiceRecorder.stopPlayback()
        _state.update {
            it.copy(
                activeConversation = null,
                activeMembers = emptyList(),
                messages = emptyList(),
                replyToMessage = null,
                typingUsers = emptyList(),
                playingMessageId = null,
                showSharedMediaModal = false,
                showThemePickerModal = false,
                showGroupInfoDrawer = false,
                autoTranslateEnabled = false,
                chatTranslateLangCode = null,
                showChatTranslateLangModal = false
            )
        }
        refreshConversations()
    }

    fun loadOlderMessages() {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        if (_state.value.isLoadingOlder || !_state.value.hasMoreOlder) return
        val oldest = _state.value.messages.firstOrNull()?.createdAt ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingOlder = true) }
            val older = chatRepo.loadMessagesPage(uid, conv.id, beforeIso = oldest, limit = 35)
            val autoEnabled = _state.value.autoTranslateEnabled
            val targetLang = resolveChatTranslateLanguage(_state.value.chatTranslateLangCode)
            val preparedOlder = if (autoEnabled) hydrateCachedTranslations(older, uid, targetLang) else older
            _state.update { st ->
                val existingIds = st.messages.map { it.id }.toSet()
                val uniqueOlder = preparedOlder.filter { it.id !in existingIds }
                st.copy(
                    messages = uniqueOlder + st.messages,
                    isLoadingOlder = false,
                    hasMoreOlder = older.size >= 35
                )
            }
            if (autoEnabled) {
                launchAutoTranslateForMissing(conv.id, preparedOlder, uid, targetLang)
            }
        }
    }

    private suspend fun reloadActiveMessages() {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val currentCount = maxOf(35, _state.value.messages.size)
        val fresh = chatRepo.loadMessagesPage(uid, conv.id, limit = currentCount)
        // Preserve in-memory translation state across refreshes
        val oldTranslations = _state.value.messages.associateBy { it.id }
        val autoEnabled = _state.value.autoTranslateEnabled
        val targetLang = resolveChatTranslateLanguage(_state.value.chatTranslateLangCode)
        val merged = fresh.map { msg ->
            val old = oldTranslations[msg.id]
            if (old != null && (old.translatedText != null || old.isTranslating || old.translationError != null)) {
                msg.copy(
                    translatedText = old.translatedText,
                    translatedLangName = old.translatedLangName,
                    isTranslating = old.isTranslating,
                    translationError = old.translationError,
                    showOriginal = old.showOriginal
                )
            } else msg
        }.let { list ->
            if (autoEnabled) hydrateCachedTranslations(list, uid, targetLang) else list
        }
        _state.update { it.copy(messages = merged) }
        if (autoEnabled) {
            launchAutoTranslateForMissing(conv.id, merged, uid, targetLang)
        }
    }

    // -------------------------------------------------------------------------
    // Typing indicator
    // -------------------------------------------------------------------------

    fun onComposerTextChanged(text: String) {
        val uid = activeUserId ?: return
        val convId = _state.value.activeConversation?.id ?: return
        typingStopJob?.cancel()
        val hasText = text.isNotBlank()
        if (hasText && !lastIsTypingSent) {
            lastIsTypingSent = true
            viewModelScope.launch { chatRepo.pushTypingState(convId, uid, true) }
        }
        typingStopJob = viewModelScope.launch {
            delay(3000L)
            if (lastIsTypingSent) {
                lastIsTypingSent = false
                chatRepo.pushTypingState(convId, uid, false)
            }
        }
    }

    private fun listenTyping(convId: String, currentUserId: String) {
        stopListeningTyping()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        typingListener = fs.collection(FirestoreCollections.CONVERSATIONS)
            .document(convId)
            .collection(FirestoreCollections.CONVERSATION_TYPING)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val now = System.currentTimeMillis()
                val membersById = _state.value.activeMembers.associateBy { it.userId }
                val active = snap.documents.mapNotNull { doc ->
                    val uid = doc.getString("userId") ?: doc.id
                    val exp = doc.getLong("expiresAt") ?: 0L
                    if (uid == currentUserId || exp <= now) return@mapNotNull null
                    val m = membersById[uid]
                    TypingUser(
                        userId = uid,
                        displayName = m?.displayName ?: "Typing",
                        avatarUrl = m?.avatarUrl,
                        expiresAtMillis = exp
                    )
                }
                _state.update { it.copy(typingUsers = active) }
            }
    }

    private fun listenConversationMeta(convId: String) {
        convMetaListener?.remove()
        convMetaListener = null
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        convMetaListener = fs.collection(FirestoreCollections.CONVERSATIONS)
            .document(convId)
            .addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) return@addSnapshotListener
                val remoteTheme = snap.getString("themeId")?.takeIf { ChatThemes.isValidId(it) }
                val remoteDisappearing = (snap.get("disappearingSeconds") as? Number)?.toInt()
                    ?.takeIf { it in setOf(0, 86400, 604800, 7776000) }
                val current = _state.value.activeConversation ?: return@addSnapshotListener
                if (current.id != convId) return@addSnapshotListener
                val nextTheme = remoteTheme ?: current.themeId
                val nextDisappearing = remoteDisappearing ?: current.disappearingSeconds
                if (nextTheme != current.themeId || nextDisappearing != current.disappearingSeconds) {
                    _state.update {
                        it.copy(
                            activeConversation = current.copy(
                                themeId = nextTheme,
                                disappearingSeconds = nextDisappearing
                            )
                        )
                    }
                    viewModelScope.launch {
                        chatRepo.syncConversationMetaLocal(convId, remoteTheme, remoteDisappearing)
                    }
                }
            }
    }

    private fun stopListeningTyping() {
        typingListener?.remove()
        typingListener = null
        convMetaListener?.remove()
        convMetaListener = null
    }

    // -------------------------------------------------------------------------
    // Sending messages (optimistic clock -> tick), media, voice, sticker
    // -------------------------------------------------------------------------

    fun setReplyTarget(msg: ChatMessage?) {
        _state.update { it.copy(replyToMessage = msg) }
    }

    fun sendTextMessage(rawText: String, displayName: String, username: String, avatarUrl: String?) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val text = rawText.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            val status = runCatching {
                dbHelper.readableDatabase.rawQuery("SELECT status FROM users WHERE id = ?", arrayOf(uid))
                    .use { if (it.moveToFirst()) it.getString(0).orEmpty() else "active" }
            }.getOrDefault("active")
            if (status == "restricted" || status == "suspended" || status == "disabled") {
                toast("Your account is restricted and cannot send messages right now.", ToastTone.Error)
                return@launch
            }

            val validation = bannedWordsCheck.validateTextAgainstBannedWords(text)
            if (validation.blocked) {
                toast(validation.errorMessage ?: "Message contains restricted language.", ToastTone.Error)
                return@launch
            }
            if (validation.flagged) {
                adminRepo.recordFlaggedMessageReport(
                    senderId = uid,
                    senderUsername = username,
                    senderName = displayName,
                    content = text,
                    flaggedWord = validation.matchedWords.firstOrNull().orEmpty(),
                    conversationId = conv.id
                )
                toast("Heads up: message flagged by community filter.", ToastTone.Warning)
            }

            val reply = _state.value.replyToMessage
            val mentions = Regex("@([a-zA-Z0-9_]{3,32})").findAll(text).map { it.groupValues[1] }.distinct().toList()
            val msgId = CryptoUtils.generateId("msg")
            val bubble = _state.value.myBubbleStyle

            val optimistic = ChatMessage(
                id = msgId,
                conversationId = conv.id,
                senderId = uid,
                senderDisplayName = displayName,
                senderUsername = username,
                senderAvatarUrl = avatarUrl,
                content = text,
                replyToMessageId = reply?.id,
                replyPreviewText = reply?.content,
                replySenderName = reply?.senderDisplayName,
                mentions = mentions,
                bubbleStyle = bubble,
                status = MessageDeliveryStatus.Sending,
                createdAt = java.time.Instant.now().toString()
            )
            _state.update { it.copy(messages = it.messages + optimistic, replyToMessage = null) }
            lastIsTypingSent = false

            chatRepo.pushTypingState(conv.id, uid, false)
            chatRepo.sendMessage(
                messageId = msgId,
                conversationId = conv.id,
                senderId = uid,
                content = text,
                replyToMessageId = reply?.id,
                mentions = mentions,
                bubbleStyle = bubble
            ).onSuccess {
                _state.update { st ->
                    st.copy(messages = st.messages.map { if (it.id == msgId) it.copy(status = MessageDeliveryStatus.Sent) else it })
                }
                bannedWordsCheck.reportTelemetry("dm_sent", conv.id, uid)
                refreshConversations()
            }.onFailure { err ->
                _state.update { st ->
                    st.copy(messages = st.messages.map { if (it.id == msgId) it.copy(status = MessageDeliveryStatus.Failed) else it })
                }
                toast(err.message ?: "Send failed", ToastTone.Error)
            }
        }
    }

    fun sendSticker(stickerText: String, displayName: String, username: String, avatarUrl: String?) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val msgId = CryptoUtils.generateId("msg")
        val bubble = _state.value.myBubbleStyle
        val optimistic = ChatMessage(
            id = msgId,
            conversationId = conv.id,
            senderId = uid,
            senderDisplayName = displayName,
            senderUsername = username,
            senderAvatarUrl = avatarUrl,
            content = stickerText,
            mediaType = "sticker",
            bubbleStyle = bubble,
            status = MessageDeliveryStatus.Sending,
            createdAt = java.time.Instant.now().toString()
        )
        _state.update { it.copy(messages = it.messages + optimistic, replyToMessage = null) }
        viewModelScope.launch {
            chatRepo.sendMessage(
                messageId = msgId,
                conversationId = conv.id,
                senderId = uid,
                content = stickerText,
                mediaType = "sticker",
                bubbleStyle = bubble
            ).onSuccess {
                reloadActiveMessages()
                refreshConversations()
            }
        }
    }

    fun sendMediaFromUri(uri: Uri, mediaKind: String, displayName: String, username: String, avatarUrl: String?) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val msgId = CryptoUtils.generateId("msg")
        val bubble = _state.value.myBubbleStyle
        val placeholder = ChatMessage(
            id = msgId,
            conversationId = conv.id,
            senderId = uid,
            senderDisplayName = displayName,
            senderUsername = username,
            senderAvatarUrl = avatarUrl,
            content = if (mediaKind == "image") "Photo" else "Document",
            mediaType = mediaKind,
            bubbleStyle = bubble,
            status = MessageDeliveryStatus.Sending,
            uploadProgress = 0.1f,
            createdAt = java.time.Instant.now().toString()
        )
        _state.update { it.copy(messages = it.messages + placeholder, replyToMessage = null) }

        viewModelScope.launch {
            mediaService.prepareAndUpload(uri, mediaKind) { prog ->
                _state.update { st ->
                    st.copy(messages = st.messages.map { if (it.id == msgId) it.copy(uploadProgress = prog) else it })
                }
            }.onSuccess { result ->
                val urlOrPath = result.remoteUrl ?: result.localPath
                chatRepo.sendMessage(
                    messageId = msgId,
                    conversationId = conv.id,
                    senderId = uid,
                    content = if (mediaKind == "image") "Photo" else result.fileName,
                    mediaType = mediaKind,
                    mediaUrlOrPath = urlOrPath,
                    mediaFileName = result.fileName,
                    bubbleStyle = bubble
                ).onSuccess {
                    reloadActiveMessages()
                    refreshConversations()
                }.onFailure { err ->
                    _state.update { st ->
                        st.copy(messages = st.messages.map { if (it.id == msgId) it.copy(status = MessageDeliveryStatus.Failed, uploadProgress = null) else it })
                    }
                    toast(err.message ?: "Could not save media message", ToastTone.Error)
                }
            }.onFailure { err ->
                _state.update { st ->
                    st.copy(messages = st.messages.map { if (it.id == msgId) it.copy(status = MessageDeliveryStatus.Failed, uploadProgress = null) else it })
                }
                toast(err.message ?: "Upload failed", ToastTone.Error)
            }
        }
    }

    fun startVoiceRecording() {
        val file = voiceRecorder.startRecording()
        if (file == null) {
            toast("Microphone unavailable", ToastTone.Error)
            return
        }
        _state.update { it.copy(isRecordingVoice = true, recordingDurationSec = 0, recordingAmplitudes = listOf(0.15f)) }
        val start = System.currentTimeMillis()
        recordingPollJob?.cancel()
        recordingPollJob = viewModelScope.launch {
            while (_state.value.isRecordingVoice) {
                val sec = ((System.currentTimeMillis() - start) / 1000L).toInt()
                val amp = voiceRecorder.currentAmplitude()
                _state.update { st ->
                    st.copy(
                        recordingDurationSec = sec,
                        recordingAmplitudes = (st.recordingAmplitudes + amp).takeLast(24)
                    )
                }
                delay(120L)
            }
        }
    }

    fun finishVoiceRecording(cancel: Boolean, displayName: String, username: String, avatarUrl: String?) {
        recordingPollJob?.cancel()
        recordingPollJob = null
        val result = voiceRecorder.stopRecording(discard = cancel)
        _state.update { it.copy(isRecordingVoice = false, recordingDurationSec = 0, recordingAmplitudes = emptyList()) }
        if (cancel) {
            toast("Voice message cancelled")
            return
        }
        if (result == null) return
        val (file, duration) = result
        sendVoiceFile(file, duration, displayName, username, avatarUrl)
    }

    private fun sendVoiceFile(file: File, durationSec: Int, displayName: String, username: String, avatarUrl: String?) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val msgId = CryptoUtils.generateId("msg")
        val bubble = _state.value.myBubbleStyle
        val optimistic = ChatMessage(
            id = msgId,
            conversationId = conv.id,
            senderId = uid,
            senderDisplayName = displayName,
            senderUsername = username,
            senderAvatarUrl = avatarUrl,
            content = "Voice message (${durationSec}s)",
            mediaType = "audio",
            mediaUrl = file.absolutePath,
            mediaFileName = file.name,
            mediaDurationSec = durationSec,
            bubbleStyle = bubble,
            status = MessageDeliveryStatus.Sending,
            createdAt = java.time.Instant.now().toString()
        )
        _state.update { it.copy(messages = it.messages + optimistic) }

        viewModelScope.launch {
            val upload = mediaService.registerLocalFile(file, "audio/mp4", file.name)
            chatRepo.sendMessage(
                messageId = msgId,
                conversationId = conv.id,
                senderId = uid,
                content = "Voice message (${durationSec}s)",
                mediaType = "audio",
                mediaUrlOrPath = upload.remoteUrl ?: upload.localPath,
                mediaFileName = upload.fileName,
                audioDurationSec = durationSec,
                bubbleStyle = bubble
            ).onSuccess {
                reloadActiveMessages()
                refreshConversations()
            }
        }
    }

    fun toggleVoicePlayback(msg: ChatMessage) {
        val path = msg.mediaUrl ?: return
        val speed = _state.value.playbackSpeed
        _state.update { it.copy(playingMessageId = if (it.playingMessageId == msg.id) null else msg.id) }
        voiceRecorder.playOrToggle(msg.id, path, speed) {
            _state.update { st -> if (st.playingMessageId == msg.id) st.copy(playingMessageId = null) else st }
        }
    }

    fun cyclePlaybackSpeed() {
        val next = when (_state.value.playbackSpeed) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        _state.update { it.copy(playbackSpeed = next) }
    }

    // -------------------------------------------------------------------------
    // Message Actions: React, Pin, Forward, Delete, Translate, Theme, Bubble
    // -------------------------------------------------------------------------

    fun toggleReaction(msgId: String, emoji: String) {
        val uid = activeUserId ?: return
        val convId = _state.value.activeConversation?.id ?: return
        viewModelScope.launch {
            chatRepo.toggleReaction(convId, msgId, uid, emoji)
            reloadActiveMessages()
        }
    }

    fun togglePinMessage(msg: ChatMessage) {
        val conv = _state.value.activeConversation ?: return
        val nextId = if (conv.pinnedMessageId == msg.id) null else msg.id
        viewModelScope.launch {
            chatRepo.togglePinMessage(conv.id, nextId)
            _state.update { it.copy(activeConversation = conv.copy(pinnedMessageId = nextId)) }
            reloadActiveMessages()
            toast(if (nextId != null) "Message pinned" else "Message unpinned")
        }
    }

    fun deleteMessage(msg: ChatMessage, forEveryone: Boolean) {
        val uid = activeUserId ?: return
        val convId = _state.value.activeConversation?.id ?: return
        viewModelScope.launch {
            chatRepo.deleteMessage(convId, msg.id, uid, forEveryone)
            reloadActiveMessages()
            refreshConversations()
            toast(if (forEveryone) "Deleted for everyone" else "Deleted for you")
        }
    }

    fun openForwardModal(msg: ChatMessage) { _state.update { it.copy(forwardTargetMessage = msg) } }
    fun closeForwardModal() { _state.update { it.copy(forwardTargetMessage = null) } }

    fun forwardMessageTo(targetConvIds: List<String>) {
        val uid = activeUserId ?: return
        val msg = _state.value.forwardTargetMessage ?: return
        if (targetConvIds.isEmpty()) return
        val bubble = _state.value.myBubbleStyle
        viewModelScope.launch {
            for (cid in targetConvIds) {
                chatRepo.sendMessage(
                    messageId = CryptoUtils.generateId("msg"),
                    conversationId = cid,
                    senderId = uid,
                    content = msg.content,
                    mediaType = msg.mediaType,
                    mediaUrlOrPath = msg.mediaUrl,
                    mediaFileName = msg.mediaFileName,
                    audioDurationSec = msg.mediaDurationSec,
                    bubbleStyle = bubble
                )
            }
            closeForwardModal()
            if (_state.value.activeConversation?.id in targetConvIds) reloadActiveMessages()
            refreshConversations()
            toast("Forwarded to ${targetConvIds.size} chat(s)", ToastTone.Success)
        }
    }

    fun openTranslateModal(msg: ChatMessage) { _state.update { it.copy(translateTargetMessage = msg) } }
    fun closeTranslateModal() { _state.update { it.copy(translateTargetMessage = null) } }

    fun translateMessage(msg: ChatMessage, language: LanguageEntry) {
        closeTranslateModal()
        _state.update { st ->
            st.copy(messages = st.messages.map {
                if (it.id == msg.id) it.copy(isTranslating = true, translationError = null, showOriginal = false) else it
            })
        }
        viewModelScope.launch {
            translationService.translate(msg.content, language.code, language.name)
                .onSuccess { translated ->
                    _state.update { st ->
                        st.copy(messages = st.messages.map {
                            if (it.id == msg.id) it.copy(
                                translatedText = translated,
                                translatedLangName = language.name,
                                isTranslating = false,
                                translationError = null,
                                showOriginal = false
                            ) else it
                        })
                    }
                }
                .onFailure { err ->
                    _state.update { st ->
                        st.copy(messages = st.messages.map {
                            if (it.id == msg.id) it.copy(
                                isTranslating = false,
                                translationError = err.message ?: "Translation failed"
                            ) else it
                        })
                    }
                }
        }
    }

    fun toggleShowOriginal(msgId: String) {
        _state.update { st ->
            st.copy(messages = st.messages.map {
                if (it.id == msgId) it.copy(showOriginal = !it.showOriginal) else it
            })
        }
    }

    private fun resolveChatTranslateLanguage(customCode: String?): LanguageEntry {
        val code = customCode?.takeIf { it.isNotBlank() } ?: appLanguageCode
        return LanguageCatalog.byCode(code)
    }

    private fun shouldAutoTranslate(msg: ChatMessage, currentUserId: String): Boolean =
        !msg.isSystem &&
            !msg.isDeleted &&
            msg.mediaType == "text" &&
            msg.senderId != currentUserId &&
            msg.content.isNotBlank()

    private fun hydrateCachedTranslations(
        messages: List<ChatMessage>,
        currentUserId: String,
        targetLang: LanguageEntry
    ): List<ChatMessage> = messages.map { msg ->
        if (shouldAutoTranslate(msg, currentUserId) && msg.translatedText == null) {
            val cached = translationService.getCachedTranslation(msg.content, targetLang.code)
            if (cached != null) {
                msg.copy(
                    translatedText = cached,
                    translatedLangName = targetLang.name,
                    isTranslating = false,
                    translationError = null,
                    showOriginal = false
                )
            } else msg
        } else msg
    }

    private fun launchAutoTranslateForMissing(
        convId: String,
        messages: List<ChatMessage>,
        currentUserId: String,
        targetLang: LanguageEntry
    ) {
        val pending = messages.filter { msg ->
            shouldAutoTranslate(msg, currentUserId) &&
                msg.translatedText == null &&
                !msg.isTranslating
        }.takeLast(20)
        if (pending.isEmpty()) return

        val pendingIds = pending.map { it.id }.toSet()
        _state.update { st ->
            if (st.activeConversation?.id != convId) return@update st
            st.copy(messages = st.messages.map {
                if (it.id in pendingIds) it.copy(isTranslating = true, translationError = null) else it
            })
        }

        pending.forEach { msg ->
            viewModelScope.launch {
                val res = translationService.translate(msg.content, targetLang.code, targetLang.name)
                _state.update { st ->
                    if (st.activeConversation?.id != convId) return@update st
                    st.copy(messages = st.messages.map { item ->
                        if (item.id != msg.id) return@map item
                        res.fold(
                            onSuccess = { translated ->
                                item.copy(
                                    translatedText = translated,
                                    translatedLangName = targetLang.name,
                                    isTranslating = false,
                                    translationError = null,
                                    showOriginal = false
                                )
                            },
                            onFailure = {
                                item.copy(isTranslating = false)
                            }
                        )
                    })
                }
            }
        }
    }

    fun toggleChatAutoTranslate() {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        val nextEnabled = !_state.value.autoTranslateEnabled
        val langCode = _state.value.chatTranslateLangCode
        translationService.setChatPrefs(conv.id, nextEnabled, langCode)
        _state.update { it.copy(autoTranslateEnabled = nextEnabled) }
        if (nextEnabled) {
            val targetLang = resolveChatTranslateLanguage(langCode)
            val hydrated = hydrateCachedTranslations(_state.value.messages, uid, targetLang)
            _state.update { it.copy(messages = hydrated) }
            launchAutoTranslateForMissing(conv.id, hydrated, uid, targetLang)
            toast("Auto-translate enabled (${targetLang.name})", ToastTone.Success)
        } else {
            toast("Auto-translate turned off")
        }
    }

    fun openChatTranslateLanguageModal() {
        _state.update { it.copy(showChatTranslateLangModal = true) }
    }

    fun closeChatTranslateLanguageModal() {
        _state.update { it.copy(showChatTranslateLangModal = false) }
    }

    fun setChatTranslateLanguage(lang: LanguageEntry) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        translationService.setChatPrefs(conv.id, true, lang.code)
        val clearedOld = _state.value.messages.map { msg ->
            if (shouldAutoTranslate(msg, uid)) {
                msg.copy(translatedText = null, translatedLangName = null, translationError = null, isTranslating = false)
            } else msg
        }
        val hydrated = hydrateCachedTranslations(clearedOld, uid, lang)
        _state.update {
            it.copy(
                autoTranslateEnabled = true,
                chatTranslateLangCode = lang.code,
                showChatTranslateLangModal = false,
                messages = hydrated
            )
        }
        launchAutoTranslateForMissing(conv.id, hydrated, uid, lang)
        toast("Auto-translate set to ${lang.name}", ToastTone.Success)
    }

    fun setDisappearing(duration: DisappearingDuration) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.setDisappearingSeconds(conv.id, uid, duration.seconds, duration.label)
            _state.update { it.copy(activeConversation = conv.copy(disappearingSeconds = duration.seconds)) }
            reloadActiveMessages()
            toast(if (duration == DisappearingDuration.OFF) "Disappearing messages off" else "Disappearing messages: ${duration.label}")
        }
    }

    fun openThemePicker() { _state.update { it.copy(showThemePickerModal = true) } }
    fun closeThemePicker() { _state.update { it.copy(showThemePickerModal = false) } }

    fun applyConversationTheme(themeId: String) {
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.setConversationTheme(conv.id, themeId)
            _state.update { it.copy(activeConversation = conv.copy(themeId = themeId), showThemePickerModal = false) }
            refreshConversations()
            toast("Chat theme updated")
        }
    }

    fun openBubblePicker() { _state.update { it.copy(showBubblePickerModal = true) } }
    fun closeBubblePicker() { _state.update { it.copy(showBubblePickerModal = false) } }

    fun saveBubbleStyle(bubbleStyleId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            chatRepo.setMyBubbleStyle(uid, bubbleStyleId)
            _state.update { it.copy(myBubbleStyle = bubbleStyleId, showBubblePickerModal = false) }
            toast("Bubble style saved for future messages", ToastTone.Success)
        }
    }

    fun openSharedMedia() {
        val convId = _state.value.activeConversation?.id ?: return
        _state.update { it.copy(showSharedMediaModal = true) }
        viewModelScope.launch {
            val items = chatRepo.getSharedMedia(convId)
            _state.update { it.copy(sharedMedia = items) }
        }
    }
    fun closeSharedMedia() { _state.update { it.copy(showSharedMediaModal = false) } }

    fun openImageViewer(msg: ChatMessage) { _state.update { it.copy(viewerImageMessage = msg) } }
    fun closeImageViewer() { _state.update { it.copy(viewerImageMessage = null) } }

    fun openReportMessage(msg: ChatMessage) {
        _state.update { it.copy(reportMessageTarget = msg, reportMessageResult = null, isReportSubmitting = false) }
    }

    fun closeReportMessage() {
        _state.update { it.copy(reportMessageTarget = null, reportMessageResult = null, isReportSubmitting = false) }
    }

    fun submitMessageReport(categoryKey: String, details: String, alsoBlock: Boolean) {
        val uid = activeUserId ?: return
        val msg = _state.value.reportMessageTarget ?: return
        val convId = _state.value.activeConversation?.id ?: msg.conversationId
        val targetCard = SocialUserCard(
            id = msg.senderId,
            username = msg.senderUsername.ifBlank { "user" },
            displayName = msg.senderDisplayName.ifBlank { "User" },
            avatarUrl = msg.senderAvatarUrl
        )
        val reportCtx = ReportContext(
            targetType = ReportTargetType.MESSAGE,
            source = ReportSources.CHAT,
            conversationId = convId,
            reportedMessageId = msg.id,
            reportedMessagePreview = msg.content.take(240),
            reportedMessageContent = msg.content.take(1000),
            reportedMessageMediaUrl = msg.mediaUrl,
            reportedMessageTimestamp = msg.createdAt
        )
        viewModelScope.launch {
            _state.update { it.copy(isReportSubmitting = true) }
            socialRepo.submitDetailedReport(uid, targetCard, categoryKey, details, reportCtx, alsoBlock)
                .onSuccess { result ->
                    _state.update { it.copy(reportMessageResult = result, isReportSubmitting = false) }
                    toast(
                        if (result.isDuplicate) result.message else "Report submitted (${result.reportId})",
                        if (result.isDuplicate) ToastTone.Info else ToastTone.Success
                    )
                    if (alsoBlock && result.wasBlocked) {
                        closeChatWindow()
                        refreshConversations()
                    }
                }
                .onFailure {
                    _state.update { s -> s.copy(isReportSubmitting = false) }
                    toast(it.message ?: "Failed to submit report", ToastTone.Error)
                }
        }
    }

    // -------------------------------------------------------------------------
    // Group Info Drawer management
    // -------------------------------------------------------------------------

    fun openGroupInfo() {
        val conv = _state.value.activeConversation ?: return
        _state.update { it.copy(showGroupInfoDrawer = true) }
        viewModelScope.launch {
            val members = chatRepo.getConversationMembers(conv.id)
            _state.update { it.copy(activeMembers = members) }
        }
        searchChatCandidates("")
    }

    fun closeGroupInfo() { _state.update { it.copy(showGroupInfoDrawer = false) } }

    fun renameActiveGroup(newName: String) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.renameGroup(conv.id, uid, newName)
            _state.update { it.copy(activeConversation = conv.copy(title = newName.trim())) }
            reloadActiveMessages()
            refreshConversations()
            toast("Group renamed")
        }
    }

    fun addMemberToActiveGroup(user: SocialUserCard) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.addGroupMember(conv.id, uid, user.id, user.displayName)
                .onSuccess {
                    val members = chatRepo.getConversationMembers(conv.id)
                    _state.update { it.copy(activeMembers = members) }
                    reloadActiveMessages()
                    refreshConversations()
                    toast("${user.displayName} added")
                }
                .onFailure { toast(it.message ?: "Cannot add user", ToastTone.Warning) }
        }
    }

    fun removeMemberFromActiveGroup(member: ConversationMember) {
        val uid = activeUserId ?: return
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.removeGroupMember(conv.id, uid, member.userId, member.displayName)
            if (member.userId == uid) {
                closeGroupInfo()
                closeChatWindow()
            } else {
                val members = chatRepo.getConversationMembers(conv.id)
                _state.update { it.copy(activeMembers = members) }
                reloadActiveMessages()
            }
            refreshConversations()
        }
    }

    fun setMemberAdminRole(member: ConversationMember, makeAdmin: Boolean) {
        val conv = _state.value.activeConversation ?: return
        viewModelScope.launch {
            chatRepo.setGroupAdminRole(conv.id, member.userId, makeAdmin)
            val members = chatRepo.getConversationMembers(conv.id)
            _state.update { it.copy(activeMembers = members) }
            toast(if (makeAdmin) "${member.displayName} is now an admin" else "Removed admin role")
        }
    }

    fun canStartDirectWith(target: SocialUserCard): Boolean {
        val uid = activeUserId ?: return false
        return canChatOrCall(uid, target.id, target.relation)
    }

    fun sendFamilyInviteViaDm(
        targetUserId: String,
        familyName: String,
        inviteLink: String,
        inviteCode: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        val uid = activeUserId ?: return onDone(false)
        viewModelScope.launch {
            chatRepo.getOrCreateDirectConversation(uid, targetUserId)
                .onSuccess { conv ->
                    val text = "Join our family \"$familyName\" on LiveConnect!\nCode: $inviteCode\n$inviteLink"
                    val msgId = CryptoUtils.generateId("msg")
                    chatRepo.sendMessage(
                        messageId = msgId,
                        conversationId = conv.id,
                        senderId = uid,
                        content = text,
                        bubbleStyle = _state.value.myBubbleStyle
                    ).onSuccess {
                        refreshConversations()
                        toast("Invite sent via direct message", ToastTone.Success)
                        onDone(true)
                    }.onFailure {
                        toast(it.message ?: "Failed to send invite", ToastTone.Error)
                        onDone(false)
                    }
                }
                .onFailure {
                    toast(it.message ?: "Mutual follow required to share via DM", ToastTone.Warning)
                    onDone(false)
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopListeningTyping()
        voiceRecorder.stopPlayback()
        voiceRecorder.stopRecording(discard = true)
    }
}
