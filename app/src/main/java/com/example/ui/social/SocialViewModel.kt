package com.example.ui.social

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.SocialRepository
import com.example.data.model.BlockedUserItem
import com.example.data.model.ContactMatchItem
import com.example.data.model.FollowCounts
import com.example.data.model.FollowRelationState
import com.example.data.model.FollowRequestItem
import com.example.data.model.SocialUserCard
import com.example.data.model.VerificationRequestItem
import com.example.i18n.CountryCatalog
import com.example.moderation.ReportContext
import com.example.moderation.ReportSources
import com.example.moderation.ReportSubmissionResult
import com.example.moderation.ReportTargetType
import com.example.social.DeviceContactsHelper
import com.example.social.DeviceLocationHelper
import com.example.social.ProfileShareUtils
import com.example.ui.components.ToastTone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SocialUiState(
    val searchQuery: String = "",
    val searchResults: List<SocialUserCard> = emptyList(),
    val isSearching: Boolean = false,
    val myCounts: FollowCounts = FollowCounts(),
    val incomingRequests: List<FollowRequestItem> = emptyList(),
    val blockedUsers: List<BlockedUserItem> = emptyList(),
    val suggestions: List<SocialUserCard> = emptyList(),
    val isLoadingSuggestions: Boolean = false,
    val suggestionsError: String? = null,
    val contacts: List<ContactMatchItem> = emptyList(),
    val isLoadingContacts: Boolean = false,
    val activeUserProfile: SocialUserCard? = null,
    val showAddFriends: Boolean = false,
    val showQrScanner: Boolean = false,
    val shareTarget: SocialUserCard? = null,
    val showMyShareModal: Boolean = false,
    val reportTarget: SocialUserCard? = null,
    val reportContext: ReportContext = ReportContext(),
    val lastReportResult: ReportSubmissionResult? = null,
    val isReportSubmitting: Boolean = false,
    val showVerificationModal: Boolean = false,
    val latestVerification: VerificationRequestItem? = null,
    val isVerificationBusy: Boolean = false,
    val followsModalUserId: String? = null,
    val followsModalInitialTab: Int = 0,
    val modalFollowers: List<SocialUserCard> = emptyList(),
    val modalFollowing: List<SocialUserCard> = emptyList(),
    val pendingDeepLinkTarget: ProfileShareUtils.ParsedTarget? = null,
    val showLocationPrompt: Boolean = false
)

class SocialViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val repo = SocialRepository(application) { tokenProvider() }

    private val _state = MutableStateFlow(SocialUiState())
    val state: StateFlow<SocialUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var activeUserCountry: String? = null
    private var searchJob: Job? = null
    private var locationPromptShownForSession = false
    private var onToastCallback: ((String, ToastTone) -> Unit)? = null

    fun attachSession(
        userId: String?,
        country: String?,
        useMyLocation: Boolean,
        tokenGetter: () -> String?,
        toastCallback: (String, ToastTone) -> Unit
    ) {
        tokenProvider = tokenGetter
        onToastCallback = toastCallback
        val userChanged = activeUserId != userId
        activeUserId = userId
        activeUserCountry = country
        if (userId == null) {
            locationPromptShownForSession = false
            _state.update {
                SocialUiState(pendingDeepLinkTarget = it.pendingDeepLinkTarget)
            }
            return
        }
        if (userChanged) {
            viewModelScope.launch {
                repo.syncPublicProfilesFromFirestore()
                repo.hydrateSocialGraphFromFirestore(userId)
                refreshMySocialData()
                runSearch(_state.value.searchQuery)
                // Handle any queued deep link that arrived while logged out
                val pending = _state.value.pendingDeepLinkTarget
                if (pending != null) {
                    _state.update { it.copy(pendingDeepLinkTarget = null) }
                    openTarget(pending)
                }
            }
            if (!locationPromptShownForSession && useMyLocation &&
                !DeviceLocationHelper.hasLocationPermission(getApplication())
            ) {
                locationPromptShownForSession = true
                _state.update { it.copy(showLocationPrompt = true) }
            } else if (useMyLocation && DeviceLocationHelper.hasLocationPermission(getApplication())) {
                refreshDeviceLocation()
            }
        }
    }

    private fun toast(msg: String, tone: ToastTone = ToastTone.Info) {
        onToastCallback?.invoke(msg, tone)
    }

    fun dismissLocationPrompt() {
        _state.update { it.copy(showLocationPrompt = false) }
    }

    fun refreshDeviceLocation() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val loc = DeviceLocationHelper.getBestKnownLocation(getApplication())
            if (loc != null) {
                repo.updateLocation(uid, loc.country, loc.region, loc.city, loc.source)
                refreshSuggestions()
            }
        }
    }

    fun refreshMySocialData() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val counts = repo.getFollowCounts(uid)
            val reqs = repo.getIncomingFollowRequests(uid)
            val blocked = repo.getBlockedUsers(uid)
            val verif = repo.getLatestVerificationRequest(uid)
            _state.update {
                it.copy(
                    myCounts = counts,
                    incomingRequests = reqs,
                    blockedUsers = blocked,
                    latestVerification = verif
                )
            }
        }
    }

    // --- Search ---

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(200L)
            runSearch(query)
        }
    }

    fun refreshSearch() {
        viewModelScope.launch {
            repo.syncPublicProfilesFromFirestore()
            runSearch(_state.value.searchQuery)
        }
    }

    fun refreshPresenceViews() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val activeId = _state.value.activeUserProfile?.id
            if (activeId != null) {
                repo.getPublicProfileCard(uid, activeId)?.let { card ->
                    _state.update { it.copy(activeUserProfile = card) }
                }
            }
            if (_state.value.searchResults.isNotEmpty() || _state.value.searchQuery.isNotBlank()) {
                val results = repo.searchUsers(uid, _state.value.searchQuery)
                _state.update { it.copy(searchResults = results) }
            }
        }
    }

    private suspend fun runSearch(query: String) {
        val uid = activeUserId ?: return
        _state.update { it.copy(isSearching = true) }
        val results = repo.searchUsers(uid, query)
        _state.update { it.copy(searchResults = results, isSearching = false) }
    }

    // --- Profile View & Deep Links ---

    fun handleIncomingLink(raw: String?) {
        val parsed = ProfileShareUtils.parseProfileTarget(raw)
        if (parsed == ProfileShareUtils.ParsedTarget.Invalid) return
        if (activeUserId == null) {
            _state.update { it.copy(pendingDeepLinkTarget = parsed) }
            toast("Sign in to view this LiveConnect profile", ToastTone.Info)
        } else {
            openTarget(parsed)
        }
    }

    fun openTarget(target: ProfileShareUtils.ParsedTarget) {
        _state.update { it.copy(showQrScanner = false) }
        when (target) {
            is ProfileShareUtils.ParsedTarget.UserId -> openUserProfile(target.id)
            is ProfileShareUtils.ParsedTarget.Username -> openUserProfile(target.username)
            ProfileShareUtils.ParsedTarget.Invalid -> toast("Invalid QR code or profile link.", ToastTone.Error)
        }
    }

    fun openUserProfile(userIdOrUsername: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val card = repo.getPublicProfileCard(uid, userIdOrUsername)
            if (card == null) {
                toast("User profile not found or unavailable.", ToastTone.Warning)
            } else {
                _state.update { it.copy(activeUserProfile = card) }
                if (!card.isPrivate && card.id != uid) {
                    repo.hydratePublicFollowsForUser(uid, card.id)
                    repo.getPublicProfileCard(uid, card.id)?.let { refreshed ->
                        _state.update { s ->
                            if (s.activeUserProfile?.id == refreshed.id) s.copy(activeUserProfile = refreshed) else s
                        }
                    }
                }
            }
        }
    }

    fun closeUserProfile() {
        _state.update { it.copy(activeUserProfile = null) }
    }

    // --- Follow / Private Requests ---

    fun followUser(targetId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.followOrRequest(uid, targetId).fold(
                onSuccess = { rel ->
                    toast(
                        when (rel) {
                            FollowRelationState.Requested -> "Follow request sent"
                            FollowRelationState.Mutual -> "You now follow each other! Chat & calls unlocked."
                            else -> "Following"
                        },
                        ToastTone.Success
                    )
                    syncRelationAcrossLists(targetId)
                },
                onFailure = { e -> toast(e.message ?: "Could not follow user", ToastTone.Error) }
            )
        }
    }

    fun unfollowUser(targetId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.unfollow(uid, targetId).fold(
                onSuccess = {
                    toast("Unfollowed", ToastTone.Info)
                    syncRelationAcrossLists(targetId)
                },
                onFailure = { e -> toast(e.message ?: "Could not unfollow", ToastTone.Error) }
            )
        }
    }

    fun cancelFollowRequest(targetId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.cancelFollowRequest(uid, targetId).fold(
                onSuccess = {
                    toast("Follow request cancelled", ToastTone.Info)
                    syncRelationAcrossLists(targetId)
                },
                onFailure = { e -> toast(e.message ?: "Could not cancel request", ToastTone.Error) }
            )
        }
    }

    fun acceptFollowRequest(requesterId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.acceptFollowRequest(uid, requesterId).fold(
                onSuccess = { isMutual ->
                    toast(
                        if (isMutual) "Accepted! You're now mutual friends — chat unlocked."
                        else "Follow request accepted",
                        ToastTone.Success
                    )
                    refreshMySocialData()
                    _state.value.followsModalUserId?.let { reloadFollowsModal(it) }
                },
                onFailure = { e -> toast(e.message ?: "Failed to accept", ToastTone.Error) }
            )
        }
    }

    fun declineFollowRequest(requesterId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.declineFollowRequest(uid, requesterId).fold(
                onSuccess = {
                    toast("Follow request declined", ToastTone.Info)
                    refreshMySocialData()
                },
                onFailure = { e -> toast(e.message ?: "Failed to decline", ToastTone.Error) }
            )
        }
    }

    fun autoAcceptPendingOnPublicSwitch() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val count = repo.acceptAllPendingRequests(uid)
            refreshMySocialData()
            if (count > 0) {
                toast("Accepted $count pending follow request(s)", ToastTone.Success)
            }
        }
    }

    private suspend fun syncRelationAcrossLists(targetId: String) {
        val uid = activeUserId ?: return
        val updatedCard = repo.getPublicProfileCard(uid, targetId)
        val newRel = repo.getFollowRelation(uid, targetId)
        val counts = repo.getFollowCounts(uid)
        _state.update { s ->
            s.copy(
                myCounts = counts,
                searchResults = s.searchResults.map { if (it.id == targetId) it.copy(relation = newRel) else it },
                suggestions = s.suggestions.map { if (it.id == targetId) it.copy(relation = newRel) else it },
                contacts = s.contacts.map { c ->
                    if (c.matchedUser?.id == targetId) c.copy(matchedUser = c.matchedUser.copy(relation = newRel)) else c
                },
                modalFollowers = s.modalFollowers.map { if (it.id == targetId) it.copy(relation = newRel) else it },
                modalFollowing = s.modalFollowing.map { if (it.id == targetId) it.copy(relation = newRel) else it },
                activeUserProfile = if (s.activeUserProfile?.id == targetId) updatedCard ?: s.activeUserProfile else s.activeUserProfile
            )
        }
    }

    // --- Follows List Modal ---

    fun openFollowsModal(profileUserId: String, initialTab: Int) {
        _state.update { it.copy(followsModalUserId = profileUserId, followsModalInitialTab = initialTab) }
        viewModelScope.launch { reloadFollowsModal(profileUserId) }
    }

    fun closeFollowsModal() {
        _state.update { it.copy(followsModalUserId = null) }
    }

    private suspend fun reloadFollowsModal(profileUserId: String) {
        val uid = activeUserId ?: return
        if (profileUserId != uid) {
            repo.hydratePublicFollowsForUser(uid, profileUserId)
        }
        val followers = repo.getFollowers(uid, profileUserId)
        val following = repo.getFollowing(uid, profileUserId)
        val reqs = if (profileUserId == uid) repo.getIncomingFollowRequests(uid) else emptyList()
        _state.update {
            it.copy(
                modalFollowers = followers,
                modalFollowing = following,
                incomingRequests = if (profileUserId == uid) reqs else it.incomingRequests
            )
        }
    }

    // --- Block & Report ---

    fun blockUser(targetId: String, reason: String? = null) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.blockUser(uid, targetId, reason).fold(
                onSuccess = {
                    toast("User blocked", ToastTone.Warning)
                    refreshMySocialData()
                    runSearch(_state.value.searchQuery)
                    refreshSuggestions()
                    _state.update { s ->
                        if (s.activeUserProfile?.id == targetId) {
                            s.copy(activeUserProfile = s.activeUserProfile.copy(relation = FollowRelationState.BlockedByMe))
                        } else s
                    }
                },
                onFailure = { e -> toast(e.message ?: "Could not block user", ToastTone.Error) }
            )
        }
    }

    fun unblockUser(targetId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.unblockUser(uid, targetId).fold(
                onSuccess = {
                    toast("User unblocked", ToastTone.Success)
                    refreshMySocialData()
                    syncRelationAcrossLists(targetId)
                },
                onFailure = { e -> toast(e.message ?: "Could not unblock user", ToastTone.Error) }
            )
        }
    }

    fun openReportModal(
        target: SocialUserCard,
        context: ReportContext = ReportContext(
            targetType = ReportTargetType.USER,
            source = ReportSources.PROFILE,
            alreadyBlocked = target.relation == FollowRelationState.BlockedByMe
        )
    ) {
        val normalizedCtx = context.copy(
            alreadyBlocked = context.alreadyBlocked || target.relation == FollowRelationState.BlockedByMe
        )
        _state.update {
            it.copy(
                reportTarget = target,
                reportContext = normalizedCtx,
                lastReportResult = null,
                isReportSubmitting = false
            )
        }
    }

    fun closeReportModal() {
        _state.update {
            it.copy(
                reportTarget = null,
                lastReportResult = null,
                isReportSubmitting = false
            )
        }
    }

    fun submitUserReport(categoryKey: String, details: String, alsoBlock: Boolean) {
        val uid = activeUserId ?: return
        val target = _state.value.reportTarget ?: return
        val ctx = _state.value.reportContext
        viewModelScope.launch {
            _state.update { it.copy(isReportSubmitting = true) }
            repo.submitDetailedReport(uid, target, categoryKey, details, ctx, alsoBlock).fold(
                onSuccess = { result ->
                    _state.update { it.copy(lastReportResult = result, isReportSubmitting = false) }
                    toast(
                        if (result.isDuplicate) result.message
                        else if (result.wasBlocked) "Report sent (${result.reportId}) & user blocked"
                        else "Report submitted (${result.reportId})",
                        if (result.isDuplicate) ToastTone.Info else ToastTone.Success
                    )
                    if (result.wasBlocked) {
                        refreshMySocialData()
                        runSearch(_state.value.searchQuery)
                        _state.update { s ->
                            if (s.activeUserProfile?.id == target.id) {
                                s.copy(activeUserProfile = s.activeUserProfile.copy(relation = FollowRelationState.BlockedByMe))
                            } else s
                        }
                    }
                },
                onFailure = { e ->
                    _state.update { it.copy(isReportSubmitting = false) }
                    toast(e.message ?: "Could not submit report", ToastTone.Error)
                }
            )
        }
    }

    // --- Add Friends: Suggestions & Contacts ---

    fun openAddFriends() { _state.update { it.copy(showAddFriends = true) } }
    fun closeAddFriends() { _state.update { it.copy(showAddFriends = false) } }

    fun refreshSuggestions() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingSuggestions = true, suggestionsError = null) }
            repo.syncPublicProfilesFromFirestore()
            repo.getSuggestions(uid).fold(
                onSuccess = { list ->
                    _state.update { it.copy(suggestions = list, isLoadingSuggestions = false, suggestionsError = null) }
                },
                onFailure = { e ->
                    _state.update { it.copy(isLoadingSuggestions = false, suggestionsError = e.message ?: "Failed to load suggestions") }
                }
            )
        }
    }

    fun dismissSuggestion(targetId: String) {
        val uid = activeUserId ?: return
        _state.update { s -> s.copy(suggestions = s.suggestions.filterNot { it.id == targetId }) }
        viewModelScope.launch {
            repo.dismissSuggestion(uid, targetId)
        }
    }

    fun toggleFindFriends(enabled: Boolean, onUpdated: (Boolean) -> Unit) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.setFindFriendsEnabled(uid, enabled)
            onUpdated(enabled)
            if (enabled) refreshSuggestions() else _state.update { it.copy(suggestions = emptyList()) }
            toast(if (enabled) "Find Friends enabled" else "Find Friends turned off", ToastTone.Info)
        }
    }

    fun refreshContacts(context: Context = getApplication()) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingContacts = true) }
            val dial = activeUserCountry?.let { CountryCatalog.byName(it).dialCode } ?: "+91"
            val hashed = DeviceContactsHelper.readHashedContacts(context, defaultCountryDial = dial)
            val matched = repo.matchDeviceContacts(uid, hashed)
            _state.update { it.copy(contacts = matched, isLoadingContacts = false) }
        }
    }

    // --- QR Share / Scan ---

    fun openMyShareModal() { _state.update { it.copy(showMyShareModal = true) } }
    fun closeMyShareModal() { _state.update { it.copy(showMyShareModal = false) } }
    fun openShareForUser(card: SocialUserCard) { _state.update { it.copy(shareTarget = card) } }
    fun closeShareForUser() { _state.update { it.copy(shareTarget = null) } }
    fun openQrScanner() { _state.update { it.copy(showQrScanner = true) } }
    fun closeQrScanner() { _state.update { it.copy(showQrScanner = false) } }

    // --- Verification ---

    fun openVerificationModal() {
        _state.update { it.copy(showVerificationModal = true) }
        refreshMySocialData()
    }

    fun closeVerificationModal() { _state.update { it.copy(showVerificationModal = false) } }

    fun submitVerification(fullName: String, category: String, reason: String, link: String?) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isVerificationBusy = true) }
            repo.submitVerificationRequest(uid, fullName, category, reason, link).fold(
                onSuccess = { item ->
                    _state.update { it.copy(isVerificationBusy = false, latestVerification = item) }
                    toast("Verification request submitted!", ToastTone.Success)
                },
                onFailure = { e ->
                    _state.update { it.copy(isVerificationBusy = false) }
                    toast(e.message ?: "Could not submit request", ToastTone.Error)
                }
            )
        }
    }
}
