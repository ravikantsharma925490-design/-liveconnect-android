package com.example.ui.calls

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.calls.AudioRouteManager
import com.example.calls.CallChatLogHelper
import com.example.calls.CallTonesPlayer
import com.example.calls.WebRtcIceConfig
import com.example.calls.WebRtcP2pSession
import com.example.chat.BannedWordsCheck
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.local.CallsRepository
import com.example.data.local.ChatRepository
import com.example.data.local.NotificationsRepository
import com.example.data.local.SocialRepository
import com.example.data.model.ActiveCallSession
import com.example.data.model.AudioRoute
import com.example.data.model.CallEndedSummary
import com.example.data.model.CallRecord
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.NetworkQuality
import com.example.data.model.NotificationType
import com.example.data.model.SocialUserCard
import com.example.data.model.canChatOrCall
import com.example.ui.components.ToastTone
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoSink

data class CallsUiState(
    val history: List<CallRecord> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val searchQuery: String = "",
    val missedBadgeCount: Int = 0,
    val incomingCall: ActiveCallSession? = null,
    val activeCall: ActiveCallSession? = null,
    val hasRemoteVideo: Boolean = false,
    val callEnded: CallEndedSummary? = null,
    val showNewCallModal: Boolean = false,
    val newCallCandidates: List<SocialUserCard> = emptyList(),
    val isSearchingCandidates: Boolean = false,
    val selectedCallDetail: CallRecord? = null
)

/**
 * Full 1-to-1 calling lifecycle manager (start, ring, accept, reject, cancel, end,
 * 45s missed timeout, busy handling, tones, audio routes, call log in chat, history).
 */
class CallsViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val socialRepo = SocialRepository(application) { tokenProvider() }
    private val chatRepo = ChatRepository(application, socialRepo) { tokenProvider() }
    private val callsRepo = CallsRepository(application, socialRepo) { tokenProvider() }
    private val notificationsRepo = NotificationsRepository(application) { tokenProvider() }
    private val callLogHelper = CallChatLogHelper(application, chatRepo)
    private val tones = CallTonesPlayer(application)
    private val audioRouter = AudioRouteManager(application)
    private val bannedWordsCheck = BannedWordsCheck(application) { tokenProvider() }

    private val _state = MutableStateFlow(CallsUiState())
    val state: StateFlow<CallsUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var myDisplayName: String = "User"
    private var myUsername: String = ""
    private var myAvatarUrl: String? = null
    private var onToastCallback: ((String, ToastTone) -> Unit)? = null
    private var incomingListener: ListenerRegistration? = null
    private var outgoingHistoryListener: ListenerRegistration? = null
    private var deletedCallsListener: ListenerRegistration? = null
    private var activeCallDocListener: ListenerRegistration? = null
    private var p2pSession: WebRtcP2pSession? = null
    private var ringTimeoutJob: Job? = null
    private var timerJob: Job? = null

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
        myDisplayName = displayName
        myUsername = username
        myAvatarUrl = avatarUrl
        val changed = activeUserId != userId
        activeUserId = userId
        if (userId == null) {
            cleanupSession()
            removeHistoryListeners()
            _state.value = CallsUiState()
            return
        }
        if (changed) {
            refreshHistory()
            listenForIncomingAndHistoryCalls(userId)
        }
    }

    private fun removeHistoryListeners() {
        incomingListener?.remove()
        incomingListener = null
        outgoingHistoryListener?.remove()
        outgoingHistoryListener = null
        deletedCallsListener?.remove()
        deletedCallsListener = null
    }

    private fun toast(msg: String, tone: ToastTone = ToastTone.Info) {
        onToastCallback?.invoke(msg, tone)
    }

    // -------------------------------------------------------------------------
    // Call History & New Call search
    // -------------------------------------------------------------------------

    fun refreshHistory() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingHistory = true) }
            val list = callsRepo.listCallHistory(uid, _state.value.searchQuery)
            val missed = list.count { it.isMissed }
            _state.update { it.copy(history = list, isLoadingHistory = false, missedBadgeCount = missed) }
        }
    }

    fun updateSearchQuery(q: String) {
        _state.update { it.copy(searchQuery = q) }
        refreshHistory()
    }

    fun deleteCall(callId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            callsRepo.deleteCallForMe(uid, callId)
            if (_state.value.selectedCallDetail?.id == callId) {
                _state.update { it.copy(selectedCallDetail = null) }
            }
            refreshHistory()
            toast("Call removed from history")
        }
    }

    fun clearAllCalls() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            callsRepo.clearAllCallsForMe(uid)
            refreshHistory()
            toast("Call history cleared")
        }
    }

    fun selectCallDetail(record: CallRecord?) {
        _state.update { it.copy(selectedCallDetail = record) }
    }

    fun openNewCallModal() {
        _state.update { it.copy(showNewCallModal = true) }
        searchNewCallCandidates("")
    }

    fun closeNewCallModal() {
        _state.update { it.copy(showNewCallModal = false) }
    }

    fun searchNewCallCandidates(query: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSearchingCandidates = true) }
            val users = socialRepo.searchUsers(uid, query)
            _state.update { it.copy(newCallCandidates = users, isSearchingCandidates = false) }
        }
    }

    fun canCallUser(target: SocialUserCard): Boolean {
        val uid = activeUserId ?: return false
        return canChatOrCall(uid, target.id, target.relation)
    }

    // -------------------------------------------------------------------------
    // Call Lifecycle: Start, Ring, Accept, Reject, Cancel, End, Missed (45s)
    // -------------------------------------------------------------------------

    fun startCall(targetUserId: String, callType: CallType) {
        val uid = activeUserId ?: return
        if (_state.value.activeCall != null || _state.value.incomingCall != null) {
            toast("Finish your current call first.", ToastTone.Warning)
            return
        }
        viewModelScope.launch {
            callsRepo.startCall(uid, targetUserId, callType, myDisplayName, myUsername, myAvatarUrl)
                .onSuccess { record ->
                    closeNewCallModal()
                    val defaultRoute = if (callType == CallType.VIDEO) AudioRoute.SPEAKER else AudioRoute.EARPIECE
                    val session = ActiveCallSession(
                        callId = record.id,
                        roomName = record.roomName,
                        callerId = uid,
                        calleeId = targetUserId,
                        peerUserId = targetUserId,
                        peerDisplayName = record.peerDisplayName,
                        peerUsername = record.peerUsername,
                        peerAvatarUrl = record.peerAvatarUrl,
                        callType = callType,
                        status = CallStatus.CALLING,
                        isOutgoing = true,
                        isCameraEnabled = callType == CallType.VIDEO,
                        audioRoute = defaultRoute
                    )
                    _state.update { it.copy(activeCall = session, callEnded = null) }
                    bannedWordsCheck.reportTelemetry("call_created", callType.wire, uid)
                    audioRouter.applyRoute(defaultRoute)
                    val prefs = notificationsRepo.getSettings(uid)
                    tones.startOutgoingRingback(enabled = prefs.callRingtones)
                    WebRtcIceConfig.fetchTurnServersFromBackend(getApplication(), tokenProvider())
                    startP2p(session)
                    listenActiveCallDoc(record.id)
                    // Send notification record for callee
                    notificationsRepo.createNotification(
                        userId = targetUserId,
                        actorId = uid,
                        type = if (callType == CallType.VIDEO) NotificationType.CALL_VIDEO else NotificationType.CALL_AUDIO,
                        title = "Incoming ${callType.label}",
                        message = "$myDisplayName is calling you",
                        referenceId = record.id,
                        actorDisplayName = myDisplayName,
                        actorUsername = myUsername
                    )
                    // 45-second unanswered timeout -> Missed
                    ringTimeoutJob?.cancel()
                    ringTimeoutJob = viewModelScope.launch {
                        delay(45_000L)
                        val cur = _state.value.activeCall
                        if (cur != null && cur.callId == record.id &&
                            (cur.status == CallStatus.CALLING || cur.status == CallStatus.RINGING)
                        ) {
                            finishCall(CallStatus.MISSED)
                        }
                    }
                }
                .onFailure { err ->
                    toast(err.message ?: "Could not start call", ToastTone.Warning)
                }
        }
    }

    fun acceptIncomingCall() {
        val incoming = _state.value.incomingCall ?: return
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val relation = socialRepo.getFollowRelation(uid, incoming.callerId)
            if (!canChatOrCall(uid, incoming.callerId, relation)) {
                tones.stop()
                _state.update { it.copy(incomingCall = null) }
                callsRepo.updateCallStatus(incoming.callId, CallStatus.REJECTED, uid)
                toast("Call blocked by privacy settings.", ToastTone.Warning)
                return@launch
            }
            tones.stop()
            val defaultRoute = if (incoming.callType == CallType.VIDEO) AudioRoute.SPEAKER else AudioRoute.EARPIECE
            val connected = incoming.copy(
                status = CallStatus.CONNECTED,
                isCameraEnabled = incoming.callType == CallType.VIDEO,
                audioRoute = defaultRoute,
                connectedAtMs = System.currentTimeMillis()
            )
            _state.update { it.copy(incomingCall = null, activeCall = connected, callEnded = null) }
            audioRouter.applyRoute(defaultRoute)
            callsRepo.updateCallStatus(incoming.callId, CallStatus.ACCEPTED, uid)
            callsRepo.updateCallStatus(incoming.callId, CallStatus.CONNECTED, uid)
            WebRtcIceConfig.fetchTurnServersFromBackend(getApplication(), tokenProvider())
            val prefs = notificationsRepo.getSettings(uid)
            tones.playConnectedTone(enabled = prefs.callRingtones)
            startP2p(connected)
            listenActiveCallDoc(connected.callId)
            startCallTimer()
        }
    }

    fun rejectIncomingCall() {
        val incoming = _state.value.incomingCall ?: return
        val uid = activeUserId ?: return
        tones.stop()
        _state.update { it.copy(incomingCall = null) }
        viewModelScope.launch {
            callsRepo.updateCallStatus(incoming.callId, CallStatus.REJECTED, uid)
            callLogHelper.appendCallLogOnce(incoming.callId, incoming.callerId, incoming.calleeId, incoming.callType, CallStatus.REJECTED, 0)
            refreshHistory()
        }
    }

    fun cancelOrEndActiveCall() {
        val cur = _state.value.activeCall ?: return
        val nextStatus = when {
            cur.status == CallStatus.CONNECTED || cur.status == CallStatus.ACCEPTED -> CallStatus.ENDED
            cur.isOutgoing -> CallStatus.CANCELLED
            else -> CallStatus.ENDED
        }
        finishCall(nextStatus)
    }

    private fun finishCall(finalStatus: CallStatus) {
        val cur = _state.value.activeCall ?: _state.value.incomingCall ?: return
        val uid = activeUserId ?: return
        val duration = cur.elapsedSec
        cleanupSession()
        _state.update {
            it.copy(
                activeCall = null,
                incomingCall = null,
                callEnded = CallEndedSummary(
                    callId = cur.callId,
                    peerUserId = cur.peerUserId,
                    peerDisplayName = cur.peerDisplayName,
                    peerUsername = cur.peerUsername,
                    peerAvatarUrl = cur.peerAvatarUrl,
                    callType = cur.callType,
                    endStatus = finalStatus,
                    durationSec = duration
                )
            )
        }
        viewModelScope.launch {
            val prefs = notificationsRepo.getSettings(uid)
            tones.playCallEndedTone(enabled = prefs.callRingtones)
            callsRepo.updateCallStatus(cur.callId, finalStatus, uid)
            callLogHelper.appendCallLogOnce(
                callId = cur.callId,
                callerId = cur.callerId,
                calleeId = cur.calleeId,
                callType = cur.callType,
                finalStatus = finalStatus,
                durationSec = duration
            )
            refreshHistory()
        }
    }

    fun dismissCallEnded() {
        _state.update { it.copy(callEnded = null) }
    }

    fun getEglContext(): EglBase.Context = WebRtcP2pSession.getEglContext()

    fun attachLocalVideoSink(sink: VideoSink?) {
        p2pSession?.attachLocalSink(sink)
    }

    fun attachRemoteVideoSink(sink: VideoSink?) {
        p2pSession?.attachRemoteSink(sink)
    }

    fun toggleMute() {
        val nextMuted = !(_state.value.activeCall?.isMuted ?: false)
        p2pSession?.setMuted(nextMuted)
        _state.update { st -> st.copy(activeCall = st.activeCall?.copy(isMuted = nextMuted)) }
    }

    fun toggleCamera() {
        val nextEnabled = !(_state.value.activeCall?.isCameraEnabled ?: true)
        p2pSession?.setCameraEnabled(nextEnabled)
        _state.update { st -> st.copy(activeCall = st.activeCall?.copy(isCameraEnabled = nextEnabled)) }
    }

    fun flipCamera() {
        p2pSession?.switchCamera()
        _state.update { st -> st.copy(activeCall = st.activeCall?.copy(isFrontCamera = !st.activeCall.isFrontCamera)) }
    }

    fun setAudioRoute(route: AudioRoute) {
        audioRouter.applyRoute(route)
        _state.update { st -> st.copy(activeCall = st.activeCall?.copy(audioRoute = route)) }
    }

    fun switchToVideo() {
        val cur = _state.value.activeCall ?: return
        if (cur.callType == CallType.VIDEO) return
        audioRouter.applyRoute(AudioRoute.SPEAKER)
        p2pSession?.upgradeToVideo()
        _state.update { st ->
            st.copy(
                activeCall = st.activeCall?.copy(
                    callType = CallType.VIDEO,
                    isCameraEnabled = true,
                    audioRoute = AudioRoute.SPEAKER
                )
            )
        }
    }

    private fun startCallTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_state.value.activeCall != null) {
                delay(1000L)
                _state.update { st ->
                    val c = st.activeCall ?: return@update st
                    st.copy(activeCall = c.copy(elapsedSec = c.elapsedSec + 1))
                }
            }
        }
    }

    private fun startP2p(session: ActiveCallSession) {
        p2pSession?.close()
        val uid = activeUserId ?: return
        _state.update { it.copy(hasRemoteVideo = false) }
        p2pSession = WebRtcP2pSession(
            context = getApplication(),
            callId = session.callId,
            callerId = session.callerId,
            calleeId = session.calleeId,
            localUserId = uid,
            onNetworkQuality = { q ->
                _state.update { st -> st.copy(activeCall = st.activeCall?.copy(networkQuality = q)) }
            },
            isVideo = session.callType == CallType.VIDEO,
            isCaller = session.isOutgoing,
            deviceId = callsRepo.deviceId,
            onRemoteVideoTrackReady = { active ->
                _state.update { it.copy(hasRemoteVideo = active) }
            }
        ).also { it.startSignalingListeners() }
    }

    private suspend fun syncCallDocToLocal(currentUserId: String, doc: DocumentSnapshot) {
        val callId = doc.getString("id") ?: doc.id
        val callerId = doc.getString("callerId") ?: return
        val calleeId = doc.getString("calleeId") ?: return
        val isOutgoing = callerId == currentUserId
        val peerId = if (isOutgoing) calleeId else callerId
        val startedAtIso = doc.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString()
            ?: java.time.Instant.now().toString()
        val answeredAtIso = doc.getTimestamp("answeredAt")?.toDate()?.toInstant()?.toString()
        val endedAtIso = doc.getTimestamp("endedAt")?.toDate()?.toInstant()?.toString()
        callsRepo.upsertCallFromRemote(
            callId = callId,
            callerId = callerId,
            calleeId = calleeId,
            callType = CallType.fromWire(doc.getString("callType")),
            status = CallStatus.fromWire(doc.getString("status")),
            roomName = doc.getString("roomName").orEmpty(),
            callerDeviceId = doc.getString("callerDeviceId"),
            calleeDeviceId = doc.getString("calleeDeviceId"),
            startedAtIso = startedAtIso,
            answeredAtIso = answeredAtIso,
            endedAtIso = endedAtIso,
            peerUserId = peerId,
            peerDisplayName = if (isOutgoing) doc.getString("calleeDisplayName") else doc.getString("callerDisplayName"),
            peerUsername = if (isOutgoing) doc.getString("calleeUsername") else doc.getString("callerUsername"),
            peerAvatarUrl = if (isOutgoing) doc.getString("calleeAvatarUrl") else doc.getString("callerAvatarUrl")
        )
    }

    private fun listenForIncomingAndHistoryCalls(currentUserId: String) {
        removeHistoryListeners()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return

        // Incoming calls + real-time incoming history
        incomingListener = fs.collection(FirestoreCollections.CALLS)
            .whereEqualTo("calleeId", currentUserId)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        syncCallDocToLocal(currentUserId, doc)
                    }
                    refreshHistory()
                }
                for (doc in snap.documents) {
                    val status = CallStatus.fromWire(doc.getString("status"))
                    if (status != CallStatus.CALLING && status != CallStatus.RINGING) continue
                    val callId = doc.getString("id") ?: doc.id
                    // Skip if already answered on another device
                    val acceptedDevice = doc.getString("calleeDeviceId")
                    if (!acceptedDevice.isNullOrBlank() && acceptedDevice != callsRepo.deviceId) continue

                    if (_state.value.activeCall != null || _state.value.incomingCall != null) {
                        if (_state.value.incomingCall?.callId != callId && _state.value.activeCall?.callId != callId) {
                            viewModelScope.launch {
                                callsRepo.updateCallStatus(callId, CallStatus.REJECTED, currentUserId)
                            }
                        }
                        continue
                    }
                    val callerId = doc.getString("callerId") ?: continue
                    val callType = CallType.fromWire(doc.getString("callType"))
                    val session = ActiveCallSession(
                        callId = callId,
                        roomName = doc.getString("roomName").orEmpty(),
                        callerId = callerId,
                        calleeId = currentUserId,
                        peerUserId = callerId,
                        peerDisplayName = doc.getString("callerDisplayName") ?: "LiveConnect User",
                        peerUsername = doc.getString("callerUsername").orEmpty(),
                        peerAvatarUrl = doc.getString("callerAvatarUrl"),
                        callType = callType,
                        status = CallStatus.RINGING,
                        isOutgoing = false
                    )
                    _state.update { it.copy(incomingCall = session) }
                    viewModelScope.launch {
                        callsRepo.updateCallStatus(callId, CallStatus.RINGING, currentUserId)
                        val prefs = notificationsRepo.getSettings(currentUserId)
                        tones.startIncomingRingtone(enabled = prefs.callRingtones, vibrate = prefs.vibration)
                    }
                    listenActiveCallDoc(callId)
                    break
                }
            }

        // Outgoing calls real-time history sync
        outgoingHistoryListener = fs.collection(FirestoreCollections.CALLS)
            .whereEqualTo("callerId", currentUserId)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        syncCallDocToLocal(currentUserId, doc)
                    }
                    refreshHistory()
                }
            }

        // Per-user deleted call markers real-time sync
        deletedCallsListener = fs.collection(FirestoreCollections.USERS)
            .document(currentUserId)
            .collection(FirestoreCollections.USER_DELETED_CALLS)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                viewModelScope.launch {
                    for (doc in snap.documents) {
                        val cid = doc.getString("callId") ?: doc.id
                        if (cid.isNotBlank()) callsRepo.markDeletedLocally(currentUserId, cid)
                    }
                    refreshHistory()
                }
            }
    }

    private fun listenActiveCallDoc(callId: String) {
        activeCallDocListener?.remove()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        activeCallDocListener = fs.collection(FirestoreCollections.CALLS)
            .document(callId)
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val status = CallStatus.fromWire(doc.getString("status"))
                val calleeDevice = doc.getString("calleeDeviceId")
                doc.getString("offerSdp")?.takeIf { it.isNotBlank() }?.let { sdp ->
                    if (_state.value.activeCall?.isOutgoing == false) p2pSession?.notifyRemoteOffer(sdp)
                }
                doc.getString("answerSdp")?.takeIf { it.isNotBlank() }?.let { sdp ->
                    if (_state.value.activeCall?.isOutgoing == true) p2pSession?.notifyRemoteAnswer(sdp)
                }
                val cur = _state.value.activeCall
                if (cur != null && cur.callId == callId) {
                    if (status.isTerminal) {
                        finishCall(status)
                    } else if ((status == CallStatus.ACCEPTED || status == CallStatus.CONNECTED) && cur.connectedAtMs == null) {
                        ringTimeoutJob?.cancel()
                        tones.stop()
                        _state.update {
                            it.copy(activeCall = cur.copy(status = CallStatus.CONNECTED, connectedAtMs = System.currentTimeMillis()))
                        }
                        startCallTimer()
                    } else if (status == CallStatus.RINGING && cur.status == CallStatus.CALLING) {
                        _state.update { it.copy(activeCall = cur.copy(status = CallStatus.RINGING)) }
                    }
                } else if (_state.value.incomingCall?.callId == callId) {
                    if (status.isTerminal) {
                        finishCall(status)
                    } else if ((status == CallStatus.ACCEPTED || status == CallStatus.CONNECTED) &&
                        !calleeDevice.isNullOrBlank() && calleeDevice != callsRepo.deviceId
                    ) {
                        // Device-scoped acceptance: answered on another device — dismiss ringing silently
                        cleanupSession()
                        _state.update { it.copy(incomingCall = null) }
                        toast("Answered on another device")
                    }
                }
            }
    }

    private fun cleanupSession() {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        timerJob?.cancel()
        timerJob = null
        activeCallDocListener?.remove()
        activeCallDocListener = null
        p2pSession?.close()
        p2pSession = null
        _state.update { it.copy(hasRemoteVideo = false) }
        tones.stop()
        audioRouter.reset()
    }

    override fun onCleared() {
        super.onCleared()
        cleanupSession()
        removeHistoryListeners()
    }
}
