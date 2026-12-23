package com.example.ui.admin

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.GoogleSignInHelper
import com.example.data.local.AdminFirestoreSync
import com.example.data.local.AdminModerationRepository
import com.example.data.local.NotificationsRepository
import com.example.data.model.AccountModerationStatus
import com.example.data.model.AccountStatusBundle
import com.example.data.model.AdminAppealItem
import com.example.data.model.AdminConstants
import com.example.data.model.AdminDashboardStats
import com.example.data.model.AdminFamilyItem
import com.example.data.model.AdminFamilyMemberItem
import com.example.data.model.AdminReportItem
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleItem
import com.example.data.model.AdminTab
import com.example.data.model.AdminUserDetail
import com.example.data.model.AdminUserSummary
import com.example.data.model.AdminVerificationItem
import com.example.data.model.AdminWarningOverviewItem
import com.example.data.model.AnnouncementItem
import com.example.data.model.AppRuntimeConfig
import com.example.data.model.AuditLogItem
import com.example.data.model.BannedIdentifierItem
import com.example.data.model.BannedWordItem
import com.example.data.model.ModerationTemplatePreview
import com.example.data.model.OfficialMessageItem
import com.example.data.model.OfficialSocialHandle
import com.example.data.model.SupportTicketItem
import com.example.data.model.UnreadWarningBannerItem
import com.example.data.model.defaultOfficialSocialHandles
import com.example.ui.components.ToastTone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminUiState(
    // User-side moderation, Official Chat, Announcements & Support Tickets
    val myModeration: AccountModerationStatus = AccountModerationStatus(),
    val officialMessages: List<OfficialMessageItem> = emptyList(),
    val officialUnreadCount: Int = 0,
    val showOfficialChat: Boolean = false,
    val announcements: List<AnnouncementItem> = emptyList(),
    val adminAnnouncements: List<AnnouncementItem> = emptyList(),
    val myTickets: List<SupportTicketItem> = emptyList(),
    val showSupportTicketsModal: Boolean = false,
    val selectedTicketId: String? = null,
    val officialSocialHandles: List<OfficialSocialHandle> = defaultOfficialSocialHandles(),
    val officialChatModeratorsEnabled: Boolean = false,
    // Admin access & lock
    val showAdminPanel: Boolean = false,
    val isAdminDarkTheme: Boolean = true,
    val availableRole: AdminRole = AdminRole.NONE,
    val hasPinSet: Boolean = false,
    val adminToken: String? = null,
    val activeRole: AdminRole = AdminRole.NONE,
    val activeTab: AdminTab = AdminTab.DASHBOARD,
    val pinError: String? = null,
    val pinLockRemainingSec: Int = 0,
    val pinExpiredMessage: String? = null,
    val showChangePinDialog: Boolean = false,
    // Tab data
    val isLoading: Boolean = false,
    val stats: AdminDashboardStats = AdminDashboardStats(),
    val users: List<AdminUserSummary> = emptyList(),
    val selectedUserDetail: AdminUserDetail? = null,
    val revealedUserPhone: Pair<String, String>? = null,
    val reports: List<AdminReportItem> = emptyList(),
    val families: List<AdminFamilyItem> = emptyList(),
    val selectedFamilyForMembers: AdminFamilyItem? = null,
    val familyMembers: List<AdminFamilyMemberItem> = emptyList(),
    val appeals: List<AdminAppealItem> = emptyList(),
    val tickets: List<SupportTicketItem> = emptyList(),
    val verifications: List<AdminVerificationItem> = emptyList(),
    val adminOfficialMessages: List<OfficialMessageItem> = emptyList(),
    val bannedWords: List<BannedWordItem> = emptyList(),
    val bannedIdentifiers: List<BannedIdentifierItem> = emptyList(),
    val adminRoles: List<AdminRoleItem> = emptyList(),
    val auditLogs: List<AuditLogItem> = emptyList(),
    val warningsOverview: List<AdminWarningOverviewItem> = emptyList(),
    val settingsMap: Map<String, String> = emptyMap(),
    // Runtime safety config, warnings, restoration & appeal center
    val runtimeConfig: AppRuntimeConfig = AppRuntimeConfig(),
    val unreadWarnings: List<UnreadWarningBannerItem> = emptyList(),
    val showWarningsModal: Boolean = false,
    val showRestoredModal: Boolean = false,
    val showAppealFlowModal: Boolean = false,
    val showTemplatesModal: Boolean = false,
    val accountStatusBundle: AccountStatusBundle = AccountStatusBundle(),
    val templates: List<ModerationTemplatePreview> = emptyList(),
    val appealsHistory: List<AdminAppealItem> = emptyList(),
    val isAppealSubmitting: Boolean = false,
    val isExportingData: Boolean = false,
    val isCheckingMaintenance: Boolean = false
) {
    val isAdminAuthenticated: Boolean get() = !adminToken.isNullOrBlank() && activeRole != AdminRole.NONE
    val visibleTabs: List<AdminTab> get() = AdminTab.tabsFor(activeRole, officialChatModeratorsEnabled)
}

class AdminViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val notificationsRepo = NotificationsRepository(application) { tokenProvider() }
    val repo = AdminModerationRepository(application, notificationsRepo) { tokenProvider() }
    private val fsSync = AdminFirestoreSync(application, repo, viewModelScope)

    private val _state = MutableStateFlow(AdminUiState())
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var activeEmail: String = ""
    private var activeUsername: String = ""
    private var activeDisplayName: String = "User"
    private var onToast: ((String, ToastTone) -> Unit)? = null
    private var onForceLogout: (() -> Unit)? = null
    private var idleWatchJob: Job? = null
    private var pinLockJob: Job? = null
    private var runtimePollJob: Job? = null
    @Volatile private var lastInteractionAtMs: Long = 0L
    @Volatile private var lastHeartbeatAtMs: Long = 0L
    private var forceLogoutDispatched: Boolean = false

    fun attachSession(
        userId: String?,
        email: String,
        username: String,
        displayName: String,
        tokenGetter: () -> String?,
        toastCallback: (String, ToastTone) -> Unit,
        onForceLogoutCallback: (() -> Unit)? = null
    ) {
        tokenProvider = tokenGetter
        onToast = toastCallback
        onForceLogout = onForceLogoutCallback
        activeEmail = email
        activeUsername = username
        activeDisplayName = displayName
        val changed = activeUserId != userId
        activeUserId = userId
        if (userId == null) {
            idleWatchJob?.cancel()
            pinLockJob?.cancel()
            runtimePollJob?.cancel()
            repo.onForceLogout = null
            forceLogoutDispatched = false
            fsSync.stopAll()
            _state.value = AdminUiState()
            return
        }
        repo.onForceLogout = {
            viewModelScope.launch { triggerForceLogout() }
        }
        if (changed) {
            forceLogoutDispatched = false
            val (localHandles, modsEnabled) = repo.loadLocalOfficialConfig()
            val localCfg = repo.loadLocalRuntimeConfig(userId)
            _state.update {
                it.copy(
                    officialSocialHandles = localHandles,
                    officialChatModeratorsEnabled = modsEnabled,
                    runtimeConfig = localCfg,
                    unreadWarnings = localCfg.unreadWarnings,
                    showWarningsModal = localCfg.unreadWarnings.isNotEmpty()
                )
            }
            refreshUserSide()
            refreshRuntimeSafety()
            startRuntimePolling(userId)
            viewModelScope.launch {
                val (hydratedHandles, hydratedMods) = repo.hydrateFromAppConfigAndRest(userId)
                _state.update {
                    it.copy(
                        officialSocialHandles = hydratedHandles,
                        officialChatModeratorsEnabled = hydratedMods
                    )
                }
                refreshUserSide()
                refreshRuntimeSafety()
            }
            fsSync.startUserListeners(
                userId = userId,
                onOfficialUpdated = {
                    viewModelScope.launch {
                        if (_state.value.showOfficialChat) {
                            repo.markOfficialChatRead(userId)
                        }
                        val (offMsgs, unread) = repo.listOfficialMessagesForUser(userId)
                        _state.update {
                            it.copy(
                                officialMessages = offMsgs,
                                officialUnreadCount = if (it.showOfficialChat) 0 else unread
                            )
                        }
                    }
                },
                onAnnouncementsUpdated = {
                    viewModelScope.launch {
                        val active = repo.listActiveAnnouncements(userId)
                        val all = repo.listAllAnnouncements()
                        _state.update { it.copy(announcements = active, adminAnnouncements = all) }
                    }
                },
                onConfigUpdated = { handles, modsEnabled ->
                    _state.update { s ->
                        val fallbackTab = if (!modsEnabled && s.activeRole == AdminRole.MODERATOR && s.activeTab == AdminTab.OFFICIAL_CHAT) {
                            AdminTab.USERS
                        } else s.activeTab
                        s.copy(
                            officialSocialHandles = handles,
                            officialChatModeratorsEnabled = modsEnabled,
                            activeTab = fallbackTab
                        )
                    }
                },
                onMyTicketsUpdated = {
                    viewModelScope.launch {
                        val list = repo.listTickets(userIdFilter = userId)
                        _state.update { it.copy(myTickets = list) }
                    }
                },
                onRuntimeSafetyUpdated = {
                    refreshRuntimeSafety()
                    refreshUserSide()
                },
                onForceLogoutTriggered = {
                    triggerForceLogout()
                }
            )
            val role = repo.resolveAdminRole(userId)
            _state.update {
                it.copy(
                    availableRole = role,
                    hasPinSet = repo.hasPinConfigured(userId)
                )
            }
        }
    }

    private fun triggerForceLogout() {
        if (forceLogoutDispatched) return
        forceLogoutDispatched = true
        toast("Your session was ended by an administrator.", ToastTone.Warning)
        onForceLogout?.invoke()
    }

    private fun startRuntimePolling(userId: String) {
        runtimePollJob?.cancel()
        runtimePollJob = viewModelScope.launch {
            while (activeUserId == userId) {
                delay(45_000L)
                if (activeUserId != userId) break
                runCatching {
                    val cfg = repo.fetchRuntimeConfig(userId)
                    if (cfg.forceLogout) {
                        triggerForceLogout()
                        return@launch
                    }
                    val bundle = repo.getAccountStatusBundle(userId)
                    val warnings = repo.listUnreadWarnings(userId)
                    _state.update {
                        it.copy(
                            runtimeConfig = cfg,
                            officialSocialHandles = cfg.socialMediaHandles,
                            officialChatModeratorsEnabled = cfg.officialChatModeratorsEnabled,
                            unreadWarnings = warnings,
                            showWarningsModal = warnings.isNotEmpty(),
                            myModeration = bundle.moderation,
                            accountStatusBundle = bundle,
                            appealsHistory = bundle.appeals,
                            showRestoredModal = bundle.restoredNoticePending
                        )
                    }
                }
            }
        }
    }

    fun refreshRuntimeSafety() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            runCatching {
                val cfg = repo.loadLocalRuntimeConfig(uid)
                val warnings = repo.listUnreadWarnings(uid)
                val bundle = repo.getAccountStatusBundle(uid)
                _state.update {
                    it.copy(
                        runtimeConfig = cfg,
                        unreadWarnings = warnings,
                        showWarningsModal = warnings.isNotEmpty(),
                        myModeration = bundle.moderation,
                        accountStatusBundle = bundle,
                        appealsHistory = bundle.appeals,
                        showRestoredModal = bundle.restoredNoticePending
                    )
                }
            }
        }
    }

    fun checkMaintenanceStatus() {
        val uid = activeUserId
        viewModelScope.launch {
            _state.update { it.copy(isCheckingMaintenance = true) }
            val cfg = repo.fetchRuntimeConfig(uid)
            _state.update {
                it.copy(
                    runtimeConfig = cfg,
                    isCheckingMaintenance = false
                )
            }
            if (!cfg.maintenanceMode) {
                toast("LiveConnect is back online!", ToastTone.Success)
            } else {
                toast("Still in maintenance mode.", ToastTone.Info)
            }
        }
    }

    fun acknowledgeAllUnreadWarnings() {
        val uid = activeUserId ?: return
        val ids = _state.value.unreadWarnings.map { it.id }
        _state.update { it.copy(showWarningsModal = false, unreadWarnings = emptyList()) }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repo.acknowledgeWarnings(uid, ids)
            refreshUserSide()
            refreshRuntimeSafety()
        }
    }

    fun dismissRestoredNotice() {
        val uid = activeUserId ?: return
        _state.update { it.copy(showRestoredModal = false) }
        viewModelScope.launch {
            repo.dismissRestoredNotice(uid)
            refreshRuntimeSafety()
        }
    }

    fun openAppealFlow() {
        val uid = activeUserId ?: return
        _state.update { it.copy(showAppealFlowModal = true) }
        viewModelScope.launch {
            val appeals = repo.listMyAppeals(uid)
            val bundle = repo.getAccountStatusBundle(uid)
            _state.update {
                it.copy(
                    appealsHistory = appeals,
                    accountStatusBundle = bundle,
                    myModeration = bundle.moderation
                )
            }
        }
    }

    fun closeAppealFlow() {
        _state.update { it.copy(showAppealFlowModal = false) }
    }

    fun submitAppealWithEvidence(
        reason: String,
        fileBytes: ByteArray? = null,
        fileName: String? = null,
        mimeType: String? = null,
        onDone: () -> Unit = {}
    ) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isAppealSubmitting = true) }
            repo.submitAppealWithEvidence(uid, reason, fileBytes, fileName, mimeType)
                .onSuccess {
                    val bundle = repo.getAccountStatusBundle(uid)
                    _state.update {
                        it.copy(
                            isAppealSubmitting = false,
                            myModeration = bundle.moderation,
                            accountStatusBundle = bundle,
                            appealsHistory = bundle.appeals
                        )
                    }
                    toast("Appeal submitted for 48-hour review", ToastTone.Success)
                    onDone()
                }
                .onFailure { err ->
                    _state.update { it.copy(isAppealSubmitting = false) }
                    toast(err.message ?: "Cannot submit appeal", ToastTone.Warning)
                }
        }
    }

    fun openTemplatesModal() {
        _state.update { it.copy(showTemplatesModal = true) }
        viewModelScope.launch {
            val list = repo.getModerationTemplates(activeDisplayName, activeEmail)
            _state.update { it.copy(templates = list) }
        }
    }

    fun closeTemplatesModal() {
        _state.update { it.copy(showTemplatesModal = false) }
    }

    fun exportMyData(onReady: (String) -> Unit) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isExportingData = true) }
            repo.exportAccountDataJson(uid)
                .onSuccess { json ->
                    _state.update { it.copy(isExportingData = false) }
                    onReady(json)
                }
                .onFailure { err ->
                    _state.update { it.copy(isExportingData = false) }
                    toast(err.message ?: "Could not export data", ToastTone.Error)
                }
        }
    }

    fun temporarilyDeactivateAccount(onSignedOut: () -> Unit) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.temporarilyDeactivateAccount(uid)
                .onSuccess {
                    toast("Account deactivated", ToastTone.Info)
                    onSignedOut()
                }
                .onFailure { err ->
                    toast(err.message ?: "Deactivation failed", ToastTone.Error)
                }
        }
    }

    fun checkBanExpirationForPolling(onRestored: () -> Unit = {}) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val wasStatus = _state.value.myModeration.status
            repo.fetchRuntimeConfig(uid)
            val bundle = repo.getAccountStatusBundle(uid)
            _state.update {
                it.copy(
                    myModeration = bundle.moderation,
                    accountStatusBundle = bundle,
                    appealsHistory = bundle.appeals,
                    showRestoredModal = bundle.restoredNoticePending
                )
            }
            if ((wasStatus == "suspended" || wasStatus == "disabled") && bundle.moderation.status == "active") {
                toast("Your account access has been restored.", ToastTone.Success)
                onRestored()
            }
        }
    }

    fun saveSafetySettings(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        warningThreshold: Int,
        warningAutoAction: String,
        warningSuspendDays: Int
    ) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.saveSafetySettings(
                adminToken = token,
                adminId = adminId,
                maintenanceMode = maintenanceMode,
                maintenanceMessage = maintenanceMessage,
                warningThreshold = warningThreshold,
                warningAutoAction = warningAutoAction,
                warningSuspendDays = warningSuspendDays
            ).onSuccess {
                val updated = repo.loadLocalRuntimeConfig(activeUserId)
                _state.update { it.copy(runtimeConfig = updated) }
                toast("Safety & maintenance settings saved", ToastTone.Success)
                loadActiveTabData(AdminTab.SETTINGS_PIN)
            }.onFailure { err ->
                toast(err.message ?: "Failed to save safety settings", ToastTone.Error)
            }
        }
    }

    private fun toast(msg: String, tone: ToastTone = ToastTone.Info) {
        onToast?.invoke(msg, tone)
    }

    fun refreshUserSide() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val mod = repo.getMyModerationStatus(uid)
            val (offMsgs, unread) = repo.listOfficialMessagesForUser(uid)
            val anns = repo.listActiveAnnouncements(uid)
            val allAnns = repo.listAllAnnouncements()
            val tickets = repo.listTickets(userIdFilter = uid)
            val role = repo.resolveAdminRole(uid)
            _state.update {
                it.copy(
                    myModeration = mod,
                    officialMessages = offMsgs,
                    officialUnreadCount = if (it.showOfficialChat) 0 else unread,
                    announcements = anns,
                    adminAnnouncements = allAnns,
                    myTickets = tickets,
                    availableRole = role,
                    hasPinSet = repo.hasPinConfigured(uid)
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // User-side Official Chat, Announcements, Appeals & Support Tickets
    // -------------------------------------------------------------------------

    fun openOfficialChat() {
        val uid = activeUserId ?: return
        _state.update { it.copy(showOfficialChat = true) }
        viewModelScope.launch {
            repo.markOfficialChatRead(uid)
            val (offMsgs, _) = repo.listOfficialMessagesForUser(uid)
            _state.update { it.copy(officialMessages = offMsgs, officialUnreadCount = 0) }
        }
    }

    fun closeOfficialChat() {
        _state.update { it.copy(showOfficialChat = false) }
    }

    fun markOfficialChatRead() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.markOfficialChatRead(uid)
            _state.update { it.copy(officialUnreadCount = 0) }
        }
    }

    fun clearOfficialChatForMe() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.clearOfficialChatForMe(uid)
            _state.update { it.copy(officialMessages = emptyList(), officialUnreadCount = 0) }
            toast("Official chat cleared for you")
        }
    }

    fun deleteOfficialMessageForMe(messageId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteOfficialMessageForMe(uid, messageId)
            val (offMsgs, unread) = repo.listOfficialMessagesForUser(uid)
            _state.update { it.copy(officialMessages = offMsgs, officialUnreadCount = unread) }
            toast("Removed for you")
        }
    }

    fun dismissAnnouncement(annId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.dismissAnnouncement(uid, annId)
            _state.update { it.copy(announcements = it.announcements.filterNot { a -> a.id == annId }) }
        }
    }

    fun openSupportTicketsModal(ticketId: String? = null) {
        _state.update { it.copy(showSupportTicketsModal = true, selectedTicketId = ticketId) }
        if (ticketId != null) {
            selectSupportTicket(ticketId)
        } else {
            refreshUserSide()
        }
    }

    fun closeSupportTicketsModal() {
        fsSync.stopTicketReplies()
        _state.update { it.copy(showSupportTicketsModal = false, selectedTicketId = null) }
    }

    fun selectSupportTicket(ticketId: String?) {
        val uid = activeUserId ?: return
        _state.update { it.copy(selectedTicketId = ticketId) }
        if (ticketId == null) {
            fsSync.stopTicketReplies()
            return
        }
        viewModelScope.launch {
            repo.refreshTicketRepliesFromFirestore(ticketId)
            val updated = repo.listTickets(userIdFilter = uid)
            _state.update { it.copy(myTickets = updated) }
        }
        fsSync.watchTicketReplies(ticketId) {
            viewModelScope.launch {
                val updated = repo.listTickets(userIdFilter = uid)
                _state.update { it.copy(myTickets = updated) }
            }
        }
    }

    fun submitAppeal(reason: String, onDone: () -> Unit = {}) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.submitAppeal(uid, reason)
                .onSuccess {
                    refreshUserSide()
                    toast("Appeal submitted for review", ToastTone.Success)
                    onDone()
                }
                .onFailure { toast(it.message ?: "Cannot submit appeal", ToastTone.Warning) }
        }
    }

    fun createSupportTicket(category: String, subject: String, message: String, onDone: () -> Unit = {}) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.createSupportTicket(uid, activeEmail, activeUsername, activeDisplayName, category, subject, message)
                .onSuccess {
                    refreshUserSide()
                    toast("Support ticket submitted", ToastTone.Success)
                    onDone()
                }
                .onFailure { toast(it.message ?: "Could not create ticket", ToastTone.Error) }
        }
    }

    fun replySupportTicketAsUser(ticketId: String, message: String, onDone: () -> Unit = {}) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.replyTicket(ticketId, uid, "user", activeDisplayName, message)
                .onSuccess {
                    refreshUserSide()
                    toast("Reply sent", ToastTone.Success)
                    onDone()
                }
                .onFailure { toast(it.message ?: "Reply failed", ToastTone.Error) }
        }
    }

    fun closeSupportTicketAsUser(ticketId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.setTicketStatus(ticketId, "closed", uid)
            refreshUserSide()
            toast("Ticket closed")
        }
    }

    // -------------------------------------------------------------------------
    // Admin Panel Access, PIN Lock & 15-Minute Idle Timeout
    // -------------------------------------------------------------------------

    fun openAdminPanel() {
        val uid = activeUserId ?: return
        val role = repo.resolveAdminRole(uid)
        if (role == AdminRole.NONE) {
            toast("Admin access is restricted to authorized roles.", ToastTone.Error)
            return
        }
        val lockSecs = repo.getPinLockRemainingSeconds(uid)
        _state.update {
            it.copy(
                showAdminPanel = true,
                availableRole = role,
                hasPinSet = repo.hasPinConfigured(uid),
                pinError = null,
                pinLockRemainingSec = lockSecs
            )
        }
        if (lockSecs > 0) startPinLockTicker()
    }

    fun closeAdminPanel() {
        _state.update { it.copy(showAdminPanel = false) }
    }

    fun toggleAdminTheme() {
        recordAdminInteraction()
        _state.update { it.copy(isAdminDarkTheme = !it.isAdminDarkTheme) }
    }

    fun openChangePinDialog() {
        recordAdminInteraction()
        _state.update { it.copy(showChangePinDialog = true) }
    }

    fun closeChangePinDialog() {
        _state.update { it.copy(showChangePinDialog = false) }
    }

    fun recordAdminInteraction() {
        lastInteractionAtMs = System.currentTimeMillis()
    }

    private fun startPinLockTicker() {
        pinLockJob?.cancel()
        pinLockJob = viewModelScope.launch {
            while (_state.value.pinLockRemainingSec > 0) {
                delay(1_000L)
                _state.update { s ->
                    val next = (s.pinLockRemainingSec - 1).coerceAtLeast(0)
                    s.copy(
                        pinLockRemainingSec = next,
                        pinError = if (next == 0) null else s.pinError
                    )
                }
            }
        }
    }

    fun setupOrChangePin(pin: String) {
        val uid = activeUserId ?: return
        recordAdminInteraction()
        viewModelScope.launch {
            repo.setAdminPin(uid, pin)
                .onSuccess {
                    pinLockJob?.cancel()
                    _state.update {
                        it.copy(
                            hasPinSet = true,
                            pinError = null,
                            pinLockRemainingSec = 0,
                            showChangePinDialog = false
                        )
                    }
                    toast("Admin PIN saved", ToastTone.Success)
                }
                .onFailure { err ->
                    _state.update { it.copy(pinError = err.message) }
                }
        }
    }

    fun resetForgotPinWithGoogle(context: Context, newPin: String) {
        val uid = activeUserId ?: return
        if (!Regex("^\\d{${AdminConstants.PIN_LENGTH}}$").matches(newPin)) {
            _state.update { it.copy(pinError = "New PIN must be exactly ${AdminConstants.PIN_LENGTH} digits.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, pinError = null) }
            val reauth = GoogleSignInHelper.reverifyGoogleIdentity(context, activeEmail)
            if (reauth.isFailure) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        pinError = reauth.exceptionOrNull()?.message ?: "Google verification required to reset PIN."
                    )
                }
                return@launch
            }
            repo.resetPinWithReauth(uid, newPin)
                .onSuccess {
                    pinLockJob?.cancel()
                    _state.update {
                        it.copy(
                            isLoading = false,
                            hasPinSet = true,
                            pinError = null,
                            pinExpiredMessage = null,
                            pinLockRemainingSec = 0
                        )
                    }
                    toast("Admin PIN reset after Google verification", ToastTone.Success)
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(isLoading = false, pinError = err.message ?: "Failed to reset Admin PIN")
                    }
                }
        }
    }

    fun unlockAdminPanel(pin: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.verifyPinAndCreateAdminSession(uid, pin)
                .onSuccess { (token, role) ->
                    pinLockJob?.cancel()
                    val nowMs = System.currentTimeMillis()
                    lastInteractionAtMs = nowMs
                    lastHeartbeatAtMs = nowMs
                    val modsEnabled = _state.value.officialChatModeratorsEnabled
                    val defaultTab = AdminTab.tabsFor(role, modsEnabled).firstOrNull() ?: AdminTab.USERS
                    _state.update {
                        it.copy(
                            adminToken = token,
                            activeRole = role,
                            activeTab = defaultTab,
                            pinError = null,
                            pinExpiredMessage = null,
                            pinLockRemainingSec = 0
                        )
                    }
                    startIdleWatcher()
                    loadActiveTabData()
                    toast("Admin Panel unlocked (${role.label})", ToastTone.Success)
                }
                .onFailure { err ->
                    val lockSecs = repo.getPinLockRemainingSeconds(uid)
                    _state.update {
                        it.copy(
                            pinError = err.message ?: "PIN verification failed",
                            pinLockRemainingSec = lockSecs
                        )
                    }
                    if (lockSecs > 0) startPinLockTicker()
                }
        }
    }

    fun logoutAdmin(expiredReason: String? = null) {
        val uid = activeUserId
        val token = _state.value.adminToken
        idleWatchJob?.cancel()
        fsSync.stopStaffTickets()
        viewModelScope.launch {
            if (uid != null) repo.logoutAdminSession(token, uid)
            _state.update {
                it.copy(
                    adminToken = null,
                    activeRole = AdminRole.NONE,
                    selectedUserDetail = null,
                    revealedUserPhone = null,
                    selectedFamilyForMembers = null,
                    familyMembers = emptyList(),
                    pinError = expiredReason,
                    pinExpiredMessage = expiredReason
                )
            }
        }
    }

    private fun startIdleWatcher() {
        idleWatchJob?.cancel()
        idleWatchJob = viewModelScope.launch {
            val timeoutMs = AdminConstants.ADMIN_IDLE_TIMEOUT_MINUTES * 60_000L
            val heartbeatMs = 4 * 60_000L
            while (_state.value.isAdminAuthenticated) {
                delay(10_000L)
                val token = _state.value.adminToken ?: break
                val nowMs = System.currentTimeMillis()
                val idleElapsed = nowMs - lastInteractionAtMs
                if (idleElapsed >= timeoutMs || repo.checkAdminSessionValid(token) == null) {
                    logoutAdmin("Signed out after 15 minutes of inactivity. Enter your PIN to continue.")
                    toast("Admin session timed out", ToastTone.Warning)
                    break
                }
                // Heartbeat ping every 4 minutes only when there was real interaction recently
                if ((nowMs - lastHeartbeatAtMs) >= heartbeatMs && idleElapsed < heartbeatMs) {
                    lastHeartbeatAtMs = nowMs
                    if (repo.touchAdminSession(token) == null) {
                        logoutAdmin("Your Admin PIN session expired. Please re-enter your PIN.")
                        break
                    }
                }
            }
        }
    }

    fun selectTab(tab: AdminTab) {
        recordAdminInteraction()
        if (!tab.isVisibleFor(_state.value.activeRole, _state.value.officialChatModeratorsEnabled)) return
        _state.update { it.copy(activeTab = tab, selectedUserDetail = null, revealedUserPhone = null) }
        loadActiveTabData(tab)
    }

    fun loadActiveTabData(tab: AdminTab = _state.value.activeTab) {
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            when (tab) {
                AdminTab.DASHBOARD -> repo.loadDashboardStats(token).onSuccess { s -> _state.update { it.copy(stats = s) } }
                AdminTab.USERS -> repo.listUsers(token).onSuccess { u -> _state.update { it.copy(users = u) } }
                AdminTab.REPORTS -> repo.listReports(token).onSuccess { r -> _state.update { it.copy(reports = r) } }
                AdminTab.FAMILIES -> repo.listAdminFamilies(token).onSuccess { f -> _state.update { it.copy(families = f) } }
                AdminTab.BAN_APPEALS -> repo.listAppeals(token).onSuccess { a -> _state.update { it.copy(appeals = a) } }
                AdminTab.SUPPORT_TICKETS -> {
                    fsSync.startStaffTicketsListener {
                        viewModelScope.launch {
                            runCatching { repo.listTickets(userIdFilter = null, adminToken = token) }
                                .onSuccess { t -> _state.update { it.copy(tickets = t) } }
                        }
                    }
                    runCatching { repo.listTickets(userIdFilter = null, adminToken = token) }
                        .onSuccess { t -> _state.update { it.copy(tickets = t) } }
                }
                AdminTab.VERIFICATION_REQUESTS -> repo.listVerificationRequests(token).onSuccess { v -> _state.update { it.copy(verifications = v) } }
                AdminTab.OFFICIAL_CHAT -> {
                    val uid = activeUserId ?: return@launch
                    val (msgs, _) = repo.listOfficialMessagesForUser(uid)
                    val anns = repo.listAllAnnouncements()
                    _state.update { it.copy(adminOfficialMessages = msgs, adminAnnouncements = anns) }
                }
                AdminTab.BANNED_WORDS -> {
                    repo.listBannedWords(token).onSuccess { bw -> _state.update { it.copy(bannedWords = bw) } }
                    repo.listBannedIdentifiers(token).onSuccess { bi -> _state.update { it.copy(bannedIdentifiers = bi) } }
                }
                AdminTab.ADMIN_ROLES -> repo.listAdminRoles(token).onSuccess { r -> _state.update { it.copy(adminRoles = r) } }
                AdminTab.ACTIVITY_LOGS -> {
                    repo.listAuditLogs(token).onSuccess { l -> _state.update { it.copy(auditLogs = l) } }
                    repo.listAllWarnings(token).onSuccess { w -> _state.update { it.copy(warningsOverview = w) } }
                }
                AdminTab.SETTINGS_PIN -> repo.getAppSettingsMap(token).onSuccess { m -> _state.update { it.copy(settingsMap = m) } }
            }
            _state.update { it.copy(isLoading = false) }
        }
    }

    // Admin actions
    fun searchAdminUsers(query: String, statusFilter: String = "all", roleFilter: String = "all", verifiedOnly: Boolean = false) {
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            repo.listUsers(token, query, statusFilter, roleFilter, verifiedOnly).onSuccess { u -> _state.update { it.copy(users = u) } }
        }
    }

    fun openUserDetail(userId: String) {
        recordAdminInteraction()
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            repo.getUserDetail(token, userId).onSuccess { d ->
                _state.update { it.copy(selectedUserDetail = d, revealedUserPhone = null) }
            }
        }
    }

    fun closeUserDetail() = _state.update { it.copy(selectedUserDetail = null, revealedUserPhone = null) }

    fun revealUserPhone(targetUserId: String) {
        recordAdminInteraction()
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.revealUserPhone(token, adminId, targetUserId)
                .onSuccess { phone -> _state.update { it.copy(revealedUserPhone = targetUserId to phone) } }
                .onFailure { toast(it.message ?: "Unable to reveal phone", ToastTone.Error) }
        }
    }

    fun moderateUser(targetUserId: String, action: String, ruleKey: String, reason: String, days: Int? = null) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.applyModerationAction(token, adminId, targetUserId, action, ruleKey, reason, days)
                .onSuccess { msg ->
                    toast(msg, ToastTone.Success)
                    loadActiveTabData(AdminTab.USERS)
                    openUserDetail(targetUserId)
                    refreshUserSide()
                }
                .onFailure { toast(it.message ?: "Action failed", ToastTone.Error) }
        }
    }

    fun toggleVerify(targetUserId: String, verified: Boolean) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.toggleVerifyUser(token, adminId, targetUserId, verified)
                .onSuccess {
                    toast(if (verified) "Verified badge enabled" else "Verified badge removed", ToastTone.Success)
                    loadActiveTabData(AdminTab.USERS)
                    openUserDetail(targetUserId)
                }
        }
    }

    fun resetStrikes(targetUserId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.resetStrikes(token, adminId, targetUserId)
                .onSuccess {
                    toast("Strikes reset to 0", ToastTone.Success)
                    openUserDetail(targetUserId)
                    loadActiveTabData(AdminTab.USERS)
                }
        }
    }

    fun forceLogout(targetUserId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.forceLogoutUser(token, adminId, targetUserId)
                .onSuccess { toast("User logged out of all devices", ToastTone.Success) }
                .onFailure { toast(it.message ?: "Force logout failed", ToastTone.Error) }
        }
    }

    fun deleteUser(targetUserId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteUserAccount(token, adminId, targetUserId)
                .onSuccess {
                    toast("Account deleted", ToastTone.Info)
                    closeUserDetail()
                    loadActiveTabData(AdminTab.USERS)
                }
                .onFailure { toast(it.message ?: "Delete failed", ToastTone.Error) }
        }
    }

    fun filterReports(status: String, category: String) {
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            repo.listReports(token, status, category).onSuccess { r -> _state.update { it.copy(reports = r) } }
        }
    }

    fun actOnReport(report: AdminReportItem, action: String, note: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.handleReportAction(token, adminId, report, action, note)
                .onSuccess {
                    toast("Report updated ($action)", ToastTone.Success)
                    loadActiveTabData(AdminTab.REPORTS)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Error) }
        }
    }

    fun toggleFamilySuspend(family: AdminFamilyItem, suspend: Boolean, reason: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.setFamilySuspended(token, adminId, family.id, suspend, reason)
                .onSuccess {
                    toast(if (suspend) "Family suspended" else "Family unsuspended", ToastTone.Success)
                    loadActiveTabData(AdminTab.FAMILIES)
                }
        }
    }

    fun openFamilyMembers(family: AdminFamilyItem) {
        recordAdminInteraction()
        val token = _state.value.adminToken ?: return
        _state.update { it.copy(selectedFamilyForMembers = family, familyMembers = emptyList()) }
        viewModelScope.launch {
            repo.listAdminFamilyMembers(token, family.id)
                .onSuccess { members -> _state.update { it.copy(familyMembers = members) } }
                .onFailure { toast(it.message ?: "Could not load family members", ToastTone.Error) }
        }
    }

    fun closeFamilyMembers() {
        _state.update { it.copy(selectedFamilyForMembers = null, familyMembers = emptyList()) }
    }

    fun removeFamilyMember(familyId: String, memberUserId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.removeFamilyMemberAdmin(token, adminId, familyId, memberUserId)
                .onSuccess {
                    toast("Member removed from family", ToastTone.Success)
                    repo.listAdminFamilyMembers(token, familyId).onSuccess { m -> _state.update { it.copy(familyMembers = m) } }
                    loadActiveTabData(AdminTab.FAMILIES)
                }
                .onFailure { toast(it.message ?: "Remove failed", ToastTone.Error) }
        }
    }

    fun transferFamilyOwner(familyId: String, newOwnerId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.transferFamilyOwnershipAdmin(token, adminId, familyId, newOwnerId)
                .onSuccess {
                    toast("Family ownership transferred", ToastTone.Success)
                    repo.listAdminFamilyMembers(token, familyId).onSuccess { m -> _state.update { it.copy(familyMembers = m) } }
                    loadActiveTabData(AdminTab.FAMILIES)
                }
                .onFailure { toast(it.message ?: "Transfer failed", ToastTone.Error) }
        }
    }

    fun deleteFamilyAdmin(familyId: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteFamilyAsAdmin(token, adminId, familyId)
                .onSuccess {
                    toast("Family deleted", ToastTone.Info)
                    closeFamilyMembers()
                    loadActiveTabData(AdminTab.FAMILIES)
                }
        }
    }

    fun decideAppeal(appeal: AdminAppealItem, approve: Boolean, note: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.decideAppeal(token, adminId, appeal, approve, note)
                .onSuccess {
                    toast(if (approve) "Appeal approved · account restored" else "Appeal rejected", ToastTone.Success)
                    loadActiveTabData(AdminTab.BAN_APPEALS)
                    refreshUserSide()
                }
        }
    }

    fun replyTicketAsAdmin(ticketId: String, message: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.replyTicket(ticketId, adminId, _state.value.activeRole.wire, "LiveConnect Support", message, token)
                .onSuccess {
                    toast("Reply sent to user", ToastTone.Success)
                    loadActiveTabData(AdminTab.SUPPORT_TICKETS)
                    refreshUserSide()
                }
        }
    }

    fun setTicketStatusAsAdmin(ticketId: String, status: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.setTicketStatus(ticketId, status, adminId, token)
            loadActiveTabData(AdminTab.SUPPORT_TICKETS)
            refreshUserSide()
        }
    }

    fun decideVerification(req: AdminVerificationItem, approve: Boolean, note: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.decideVerification(token, adminId, req, approve, note)
                .onSuccess {
                    toast(if (approve) "Verification approved" else "Verification rejected", ToastTone.Success)
                    loadActiveTabData(AdminTab.VERIFICATION_REQUESTS)
                }
        }
    }

    fun sendOfficial(text: String, imageUrl: String?) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.sendOfficialMessage(token, adminId, _state.value.activeRole, text, imageUrl, activeEmail)
                .onSuccess {
                    toast("Official message broadcast to all users", ToastTone.Success)
                    loadActiveTabData(AdminTab.OFFICIAL_CHAT)
                    refreshUserSide()
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Error) }
        }
    }

    fun editOfficial(id: String, text: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.editOfficialMessage(token, adminId, id, text)
                .onSuccess {
                    toast("Updated official message", ToastTone.Success)
                    loadActiveTabData(AdminTab.OFFICIAL_CHAT)
                    refreshUserSide()
                }
        }
    }

    fun deleteOfficialAdmin(id: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteOfficialMessageAdmin(token, adminId, id)
                .onSuccess {
                    toast("Deleted official message", ToastTone.Info)
                    loadActiveTabData(AdminTab.OFFICIAL_CHAT)
                    refreshUserSide()
                }
        }
    }

    fun createAnnouncement(title: String, message: String, onDone: () -> Unit = {}) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.createAnnouncement(token, adminId, activeEmail, title, message)
                .onSuccess {
                    toast("Global announcement published", ToastTone.Success)
                    loadActiveTabData(AdminTab.OFFICIAL_CHAT)
                    refreshUserSide()
                    onDone()
                }
                .onFailure { toast(it.message ?: "Announcement failed", ToastTone.Error) }
        }
    }

    fun deleteAnnouncement(id: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteAnnouncement(token, adminId, id)
                .onSuccess {
                    toast("Announcement removed", ToastTone.Info)
                    loadActiveTabData(AdminTab.OFFICIAL_CHAT)
                    refreshUserSide()
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Error) }
        }
    }

    fun saveBannedWord(id: String?, word: String, mode: String, action: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.upsertBannedWord(token, adminId, id, word, mode, action)
                .onSuccess {
                    toast("Saved \"$word\" ($action)", ToastTone.Success)
                    loadActiveTabData(AdminTab.BANNED_WORDS)
                }
        }
    }

    fun deleteBannedWord(id: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteBannedWord(token, adminId, id)
                .onSuccess { loadActiveTabData(AdminTab.BANNED_WORDS) }
        }
    }

    fun assignAdminRole(query: String, role: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.assignAdminRoleByQuery(token, adminId, query, role)
                .onSuccess {
                    toast("Updated role to $role", ToastTone.Success)
                    loadActiveTabData(AdminTab.ADMIN_ROLES)
                }
                .onFailure { toast(it.message ?: "Failed", ToastTone.Error) }
        }
    }

    fun searchAuditLogs(query: String) {
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            repo.listAuditLogs(token, query).onSuccess { l -> _state.update { it.copy(auditLogs = l) } }
        }
    }

    fun filterWarnings(query: String) {
        val token = _state.value.adminToken ?: return
        viewModelScope.launch {
            repo.listAllWarnings(token, query).onSuccess { w -> _state.update { it.copy(warningsOverview = w) } }
        }
    }

    fun updateAppSetting(key: String, value: String) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.setAppSetting(token, adminId, key, value)
                .onSuccess {
                    toast("Saved $key", ToastTone.Success)
                    loadActiveTabData(AdminTab.SETTINGS_PIN)
                }
        }
    }

    fun saveOfficialConfig(moderatorsEnabled: Boolean, handles: List<OfficialSocialHandle>) {
        val token = _state.value.adminToken ?: return
        val adminId = activeUserId ?: return
        viewModelScope.launch {
            repo.updateOfficialConfig(token, adminId, moderatorsEnabled, handles)
                .onSuccess {
                    _state.update { s ->
                        val fallbackTab = if (!moderatorsEnabled && s.activeRole == AdminRole.MODERATOR && s.activeTab == AdminTab.OFFICIAL_CHAT) {
                            AdminTab.USERS
                        } else s.activeTab
                        s.copy(
                            officialChatModeratorsEnabled = moderatorsEnabled,
                            officialSocialHandles = handles,
                            activeTab = fallbackTab
                        )
                    }
                    toast("Official settings & social handles saved", ToastTone.Success)
                    loadActiveTabData(_state.value.activeTab)
                }
                .onFailure { toast(it.message ?: "Save failed", ToastTone.Error) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        idleWatchJob?.cancel()
        pinLockJob?.cancel()
        runtimePollJob?.cancel()
        fsSync.stopAll()
    }
}
