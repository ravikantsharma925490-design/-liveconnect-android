package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.config.FirebaseClient
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.i18n.LanguageProvider
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.OnboardingScreen
import com.example.ui.auth.TwoStepChallengeScreen
import com.example.ui.auth.VerifyEmailScreen
import com.example.ads.AdMobService
import com.example.data.model.AdminRole
import com.example.data.model.CallType
import com.example.data.model.FollowRelationState
import com.example.data.model.NotificationType
import com.example.moderation.ReportContext
import com.example.moderation.ReportSources
import com.example.moderation.ReportTargetType
import com.example.ui.calls.AudioCallScreen
import com.example.ui.calls.CallEndedPanel
import com.example.ui.calls.CallsViewModel
import com.example.ui.calls.IncomingCallModal
import com.example.ui.calls.VideoCallScreen
import com.example.ui.admin.AdminPanelScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.family.CreateFamilyModal
import com.example.ui.family.FamilyChatWindow
import com.example.ui.family.FamilyInfoDrawerModal
import com.example.ui.family.FamilyReportModal
import com.example.ui.family.FamilyViewModel
import com.example.ui.family.JoinFamilyModal
import com.example.ui.family.ShareInviteDmModal
import com.example.ui.moderation.AccountRestoredModal
import com.example.ui.moderation.AppealFlowModal
import com.example.ui.moderation.BannedScreen
import com.example.ui.moderation.ModerationTemplatesModal
import com.example.ui.moderation.OfficialChatWindow
import com.example.ui.moderation.SupportTicketsModal
import com.example.ui.moderation.UnderMaintenanceScreen
import com.example.ui.moderation.WarningsBannerModal
import com.example.ui.notifications.NotificationCenterModal
import com.example.ui.notifications.NotificationsViewModel
import com.example.ui.chat.BubbleStylePickerModal
import com.example.ui.chat.ChatBubbles
import com.example.ui.chat.ChatThemePickerModal
import com.example.ui.chat.ChatThemes
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.ChatWindowScreen
import com.example.ui.chat.ForwardMessageModal
import com.example.ui.chat.GroupInfoDrawer
import com.example.ui.chat.ImageViewerModal
import com.example.ui.chat.SharedMediaModal
import com.example.ui.chat.TranslateLanguageModal
import com.example.ui.chat.UserSearchChatModal
import com.example.ui.components.LanguageSelectorModal
import com.example.ui.components.SplashOverlay
import com.example.ui.components.ToastHost
import com.example.ui.screens.FoundationViewModel
import com.example.ui.screens.LiveConnectShell
import com.example.ui.settings.SettingsScreen
import com.example.ui.social.AddFriendsScreen
import com.example.ui.social.FollowsListModal
import com.example.ui.social.LocationPermissionPromptModal
import com.example.ui.social.QrScannerModal
import com.example.ui.social.ReportUserModal
import com.example.ui.social.RequestVerificationModal
import com.example.ui.social.ShareProfileModal
import com.example.ui.social.SocialViewModel
import com.example.ui.social.UserProfileScreen
import com.example.ui.theme.LiveConnectTheme

class MainActivity : ComponentActivity() {
    private val pendingIntentLink = mutableStateOf<String?>(null)
    private val adMobService = AdMobService()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        LiveConnectDatabaseHelper.getInstance(applicationContext).writableDatabase
        FirebaseClient.ensureInitialized(applicationContext)
        pendingIntentLink.value = extractDeepLink(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val viewModel: FoundationViewModel = viewModel()
            val socialVm: SocialViewModel = viewModel()
            val chatVm: ChatViewModel = viewModel()
            val callsVm: CallsViewModel = viewModel()
            val notificationsVm: NotificationsViewModel = viewModel()
            val familyVm: FamilyViewModel = viewModel()
            val adminVm: AdminViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val socialState by socialVm.state.collectAsStateWithLifecycle()
            val chatState by chatVm.state.collectAsStateWithLifecycle()
            val callsState by callsVm.state.collectAsStateWithLifecycle()
            val notificationsState by notificationsVm.state.collectAsStateWithLifecycle()
            val familyState by familyVm.state.collectAsStateWithLifecycle()
            val adminState by adminVm.state.collectAsStateWithLifecycle()

            val locationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { result ->
                val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                if (granted) {
                    socialVm.refreshDeviceLocation()
                    viewModel.showToast("Location enabled for nearby Find Friends")
                }
            }

            LaunchedEffect(state.isDarkTheme) {
                if (state.isDarkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                }
            }

            LaunchedEffect(state.currentUser?.id, state.currentProfile?.country, state.currentProfile?.useMyLocation) {
                socialVm.attachSession(
                    userId = state.currentUser?.id,
                    country = state.currentProfile?.country,
                    useMyLocation = state.currentProfile?.useMyLocation ?: true,
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) }
                )
                chatVm.attachSession(
                    userId = state.currentUser?.id,
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) },
                    appLangCode = state.languageCode
                )
                callsVm.attachSession(
                    userId = state.currentUser?.id,
                    displayName = state.currentProfile?.displayName ?: "User",
                    username = state.currentProfile?.username.orEmpty(),
                    avatarUrl = state.currentProfile?.avatarUrl,
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) }
                )
                notificationsVm.attachSession(
                    userId = state.currentUser?.id,
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) }
                )
                familyVm.attachSession(
                    userId = state.currentUser?.id,
                    displayName = state.currentProfile?.displayName ?: "User",
                    username = state.currentProfile?.username.orEmpty(),
                    avatarUrl = state.currentProfile?.avatarUrl,
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) }
                )
                adminVm.attachSession(
                    userId = state.currentUser?.id,
                    email = state.currentUser?.email.orEmpty(),
                    username = state.currentProfile?.username.orEmpty(),
                    displayName = state.currentProfile?.displayName ?: "User",
                    tokenGetter = { state.currentToken },
                    toastCallback = { msg, tone -> viewModel.showToast(msg, tone) },
                    onForceLogoutCallback = { viewModel.signOut() }
                )
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            viewModel.onAppForegroundChanged(true)
                            notificationsVm.setAppForeground(true)
                        }
                        Lifecycle.Event.ON_STOP -> {
                            viewModel.onAppForegroundChanged(false)
                            notificationsVm.setAppForeground(false)
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(state.presenceEpoch) {
                if (state.presenceEpoch > 0L && state.currentUser != null) {
                    chatVm.refreshConversations(showSkeleton = false)
                    socialVm.refreshPresenceViews()
                }
            }

            LaunchedEffect(state.languageCode) {
                chatVm.updateAppLanguage(state.languageCode)
            }

            LaunchedEffect(callsState.activeCall != null, callsState.callEnded != null) {
                if (callsState.activeCall != null || callsState.callEnded != null) {
                    adMobService.initialize(applicationContext)
                }
            }

            LaunchedEffect(pendingIntentLink.value, state.currentUser?.id) {
                val link = pendingIntentLink.value
                if (!link.isNullOrBlank()) {
                    pendingIntentLink.value = null
                    val lower = link.lowercase()
                    when {
                        lower.startsWith("liveconnect://admin") || lower.endsWith("/admin") || lower.contains("/admin?") ->
                            adminVm.openAdminPanel()
                        !familyVm.handleIncomingLink(link) ->
                            socialVm.handleIncomingLink(link)
                    }
                }
            }

            LiveConnectTheme(darkTheme = state.isDarkTheme) {
                LanguageProvider(languageCode = state.languageCode) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val user = state.currentUser
                        val profile = state.currentProfile
                        val isAuthedAndComplete = user != null && profile != null && profile.isCompleteForOnboarding
                        val isUnderMaintenance = adminState.runtimeConfig.maintenanceMode && adminState.availableRole == AdminRole.NONE
                        val viewingSocialOverlay = isAuthedAndComplete &&
                            (socialState.activeUserProfile != null || socialState.showAddFriends || chatState.activeConversation != null || familyState.activeFamily != null || adminState.showAdminPanel || adminState.showOfficialChat)

                        when {
                            adminState.showAdminPanel && user != null -> {
                                AdminPanelScreen(
                                    state = adminState,
                                    vm = adminVm,
                                    onClose = adminVm::closeAdminPanel
                                )
                            }
                            isUnderMaintenance -> {
                                UnderMaintenanceScreen(
                                    message = adminState.runtimeConfig.maintenanceMessage,
                                    isChecking = adminState.isCheckingMaintenance,
                                    showSignOut = user != null,
                                    onCheckStatus = adminVm::checkMaintenanceStatus,
                                    onSignOut = viewModel::signOut
                                )
                            }
                            user != null && adminState.myModeration.isBlockedAtLogin -> {
                                BannedScreen(
                                    moderation = adminState.myModeration,
                                    onSubmitAppeal = adminVm::submitAppeal,
                                    onOpenAppealFlow = adminVm::openAppealFlow,
                                    onPollRestoration = {
                                        adminVm.checkBanExpirationForPolling {
                                            viewModel.refreshFoundationChecks(showToast = false)
                                        }
                                    },
                                    onSignOut = viewModel::signOut
                                )
                            }
                            adminState.showOfficialChat && user != null -> {
                                OfficialChatWindow(
                                    messages = adminState.officialMessages,
                                    onBack = adminVm::closeOfficialChat,
                                    onDeleteForMe = adminVm::deleteOfficialMessageForMe,
                                    onClearForMe = adminVm::clearOfficialChatForMe,
                                    onMarkAsRead = adminVm::markOfficialChatRead
                                )
                            }
                            state.pendingVerification != null -> {
                                VerifyEmailScreen(
                                    pending = state.pendingVerification!!,
                                    isBusy = state.isAuthBusy,
                                    errorMessage = state.authError,
                                    onVerify = viewModel::completeSignupVerification,
                                    onResend = viewModel::resendSignupVerification,
                                    onCancel = viewModel::cancelVerification
                                )
                            }
                            state.pendingTwoStep != null -> {
                                TwoStepChallengeScreen(
                                    challenge = state.pendingTwoStep!!,
                                    isBusy = state.isAuthBusy,
                                    errorMessage = state.authError,
                                    onSubmit = viewModel::verifyTwoStepLogin,
                                    onResendCode = viewModel::resendTwoStepCode,
                                    onGoogleReverify = viewModel::reverifyGoogleForTwoStep,
                                    onCancel = viewModel::cancelTwoStepChallenge
                                )
                            }
                            user == null -> {
                                AuthScreen(
                                    isBusy = state.isAuthBusy,
                                    errorMessage = state.authError,
                                    languageCode = state.languageCode,
                                    savedLoginHint = state.savedLoginHint,
                                    onOpenLanguagePicker = viewModel::openLanguagePicker,
                                    onLogin = viewModel::loginWithPassword,
                                    onStartSignupFull = viewModel::startSignupFull,
                                    onCheckUsername = { u -> viewModel.accountRepo.isUsernameAvailable(u) },
                                    onSuggestUsername = { base -> viewModel.accountRepo.suggestAvailableUsername(base) },
                                    onForgotPassword = viewModel::forgotPassword,
                                    onClearSavedHint = viewModel::clearSavedLoginHint,
                                    onContinueGoogle = viewModel::continueWithGoogle,
                                    onContinuePasskey = viewModel::signInWithPasskey,
                                    onClearError = viewModel::clearAuthError
                                )
                            }
                            profile == null || !profile.isCompleteForOnboarding -> {
                                OnboardingScreen(
                                    existingProfile = profile,
                                    isBusy = state.isAuthBusy,
                                    errorMessage = state.authError,
                                    onCheckUsername = { u -> viewModel.accountRepo.isUsernameAvailable(u, user.id) },
                                    onSubmit = { name, uname, avatar, bio, country, gender, age, phone ->
                                        viewModel.saveOnboardingOrProfile(name, uname, avatar, bio, country, gender, age, phone)
                                    },
                                    onSignOut = viewModel::signOut
                                )
                            }
                            callsState.incomingCall != null -> {
                                IncomingCallModal(
                                    session = callsState.incomingCall!!,
                                    onAccept = callsVm::acceptIncomingCall,
                                    onDecline = callsVm::rejectIncomingCall
                                )
                            }
                            callsState.activeCall != null -> {
                                val call = callsState.activeCall!!
                                if (call.callType == CallType.VIDEO) {
                                    VideoCallScreen(
                                        session = call,
                                        onToggleMute = callsVm::toggleMute,
                                        onToggleCamera = callsVm::toggleCamera,
                                        onFlipCamera = callsVm::flipCamera,
                                        onEndCall = callsVm::cancelOrEndActiveCall,
                                        eglContext = callsVm.getEglContext(),
                                        hasRemoteVideo = callsState.hasRemoteVideo,
                                        onAttachLocalSink = callsVm::attachLocalVideoSink,
                                        onAttachRemoteSink = callsVm::attachRemoteVideoSink
                                    )
                                } else {
                                    AudioCallScreen(
                                        session = call,
                                        onToggleMute = callsVm::toggleMute,
                                        onSelectRoute = callsVm::setAudioRoute,
                                        onSwitchToVideo = callsVm::switchToVideo,
                                        onEndCall = callsVm::cancelOrEndActiveCall
                                    )
                                }
                            }
                            callsState.callEnded != null -> {
                                val summary = callsState.callEnded!!
                                CallEndedPanel(
                                    summary = summary,
                                    adMobService = adMobService,
                                    onCallAgain = {
                                        callsVm.dismissCallEnded()
                                        callsVm.startCall(summary.peerUserId, summary.callType)
                                    },
                                    onMessage = {
                                        callsVm.dismissCallEnded()
                                        chatVm.openDirectChat(summary.peerUserId)
                                    },
                                    onReportPeer = {
                                        callsVm.dismissCallEnded()
                                        socialVm.openReportModal(
                                            target = com.example.data.model.SocialUserCard(
                                                id = summary.peerUserId,
                                                username = summary.peerUsername.ifBlank { "user" },
                                                displayName = summary.peerDisplayName,
                                                avatarUrl = summary.peerAvatarUrl
                                            ),
                                            context = ReportContext(
                                                targetType = ReportTargetType.USER,
                                                source = ReportSources.CALL
                                            )
                                        )
                                    },
                                    onClose = callsVm::dismissCallEnded
                                )
                            }
                            familyState.activeFamily != null -> {
                                val activeFam = familyState.activeFamily!!
                                FamilyChatWindow(
                                    family = activeFam,
                                    currentUserId = user.id,
                                    state = familyState,
                                    onBack = familyVm::closeFamilyChat,
                                    onOpenInfo = familyVm::openInfoDrawer,
                                    onLoadOlder = familyVm::loadOlderMessages,
                                    onComposerTextChanged = familyVm::onComposerTextChanged,
                                    onSendText = familyVm::sendTextMessage,
                                    onSendSticker = familyVm::sendSticker,
                                    onSendSafeCheckIn = familyVm::sendSafeCheckIn,
                                    onSendImageUri = familyVm::sendImageFromUri,
                                    onStartRecording = familyVm::startVoiceRecording,
                                    onFinishRecording = familyVm::finishVoiceRecording,
                                    onToggleVoicePlay = familyVm::toggleVoicePlayback,
                                    onReply = familyVm::setReplyTarget,
                                    onToggleReaction = familyVm::toggleReaction,
                                    onTogglePin = familyVm::togglePin,
                                    onDeleteMessage = familyVm::deleteMessage,
                                    onReportMessage = { m -> familyVm.openReportModal(m) },
                                    onOpenImageViewer = familyVm::openImageViewer,
                                    onCloseImageViewer = familyVm::closeImageViewer,
                                    onToast = { msg -> viewModel.showToast(msg) }
                                )
                            }
                            chatState.activeConversation != null -> {
                                val conv = chatState.activeConversation!!
                                ChatWindowScreen(
                                    conversation = conv,
                                    currentUserId = user.id,
                                    state = chatState,
                                    isDarkMode = state.isDarkTheme,
                                    onBack = chatVm::closeChatWindow,
                                    onOpenGroupInfo = chatVm::openGroupInfo,
                                    onPlaceholderCall = { label ->
                                        val otherId = conv.otherUserId
                                        if (otherId != null) {
                                            val type = if (label.contains("Video", ignoreCase = true)) CallType.VIDEO else CallType.AUDIO
                                            callsVm.startCall(otherId, type)
                                        } else {
                                            viewModel.showToast("1-to-1 calls are available in direct chats")
                                        }
                                    },
                                    onOpenSharedMedia = chatVm::openSharedMedia,
                                    onMuteConversation = { d -> chatVm.muteConversation(conv.id, d) },
                                    onSetDisappearing = chatVm::setDisappearing,
                                    onOpenThemePicker = chatVm::openThemePicker,
                                    onOpenBubblePicker = chatVm::openBubblePicker,
                                    onToggleAutoTranslate = chatVm::toggleChatAutoTranslate,
                                    onOpenChatTranslateLanguage = chatVm::openChatTranslateLanguageModal,
                                    onReportChat = {
                                        val otherId = conv.otherUserId ?: conv.ownerId
                                        socialVm.openReportModal(
                                            target = com.example.data.model.SocialUserCard(
                                                id = otherId,
                                                username = conv.username.ifBlank { "chat" },
                                                displayName = conv.title
                                            ),
                                            context = ReportContext(
                                                targetType = ReportTargetType.USER,
                                                source = ReportSources.CHAT,
                                                conversationId = conv.id
                                            )
                                        )
                                    },
                                    onBlockChat = {
                                        conv.otherUserId?.let { chatVm.blockUserFromChat(it, closeIfActive = true) }
                                    },
                                    onClearChat = { chatVm.clearConversation(conv.id) },
                                    onLoadOlder = chatVm::loadOlderMessages,
                                    onReply = chatVm::setReplyTarget,
                                    onCancelReply = { chatVm.setReplyTarget(null) },
                                    onComposerTextChanged = chatVm::onComposerTextChanged,
                                    onSendText = { txt ->
                                        chatVm.sendTextMessage(txt, profile.displayName, profile.username, profile.avatarUrl)
                                    },
                                    onSendSticker = { stk ->
                                        chatVm.sendSticker(stk, profile.displayName, profile.username, profile.avatarUrl)
                                    },
                                    onSendMediaUri = { uri, kind ->
                                        chatVm.sendMediaFromUri(uri, kind, profile.displayName, profile.username, profile.avatarUrl)
                                    },
                                    onStartRecording = chatVm::startVoiceRecording,
                                    onFinishRecording = { cancel ->
                                        chatVm.finishVoiceRecording(cancel, profile.displayName, profile.username, profile.avatarUrl)
                                    },
                                    onToggleVoicePlay = chatVm::toggleVoicePlayback,
                                    onCycleSpeed = chatVm::cyclePlaybackSpeed,
                                    onToggleReaction = chatVm::toggleReaction,
                                    onTogglePin = chatVm::togglePinMessage,
                                    onForward = chatVm::openForwardModal,
                                    onTranslate = chatVm::openTranslateModal,
                                    onToggleShowOriginal = chatVm::toggleShowOriginal,
                                    onDeleteMessage = chatVm::deleteMessage,
                                    onReportMessage = chatVm::openReportMessage,
                                    onOpenImage = chatVm::openImageViewer,
                                    onToast = { msg -> viewModel.showToast(msg) }
                                )
                            }
                            socialState.activeUserProfile != null -> {
                                UserProfileScreen(
                                    currentUserId = user.id,
                                    user = socialState.activeUserProfile!!,
                                    onBack = socialVm::closeUserProfile,
                                    onFollow = socialVm::followUser,
                                    onUnfollow = socialVm::unfollowUser,
                                    onCancelRequest = socialVm::cancelFollowRequest,
                                    onOpenFollowers = { uid -> socialVm.openFollowsModal(uid, 0) },
                                    onOpenFollowing = { uid -> socialVm.openFollowsModal(uid, 1) },
                                    onShareProfile = socialVm::openShareForUser,
                                    onBlock = { uid -> socialVm.blockUser(uid) },
                                    onUnblock = socialVm::unblockUser,
                                    onReport = socialVm::openReportModal,
                                    onMessageClick = { targetId ->
                                        socialVm.closeUserProfile()
                                        chatVm.openDirectChat(targetId)
                                    },
                                    onCallClick = { targetId ->
                                        socialVm.closeUserProfile()
                                        callsVm.startCall(targetId, CallType.AUDIO)
                                    },
                                    onShowToast = { msg -> viewModel.showToast(msg) }
                                )
                            }
                            socialState.showAddFriends -> {
                                AddFriendsScreen(
                                    findFriendsEnabled = profile.findFriendsEnabled,
                                    suggestions = socialState.suggestions,
                                    isLoadingSuggestions = socialState.isLoadingSuggestions,
                                    suggestionsError = socialState.suggestionsError,
                                    contacts = socialState.contacts,
                                    isLoadingContacts = socialState.isLoadingContacts,
                                    onBack = socialVm::closeAddFriends,
                                    onToggleFindFriends = { enabled ->
                                        socialVm.toggleFindFriends(enabled) {
                                            viewModel.updatePrivacy(profile.isPrivate, it, profile.useMyLocation)
                                        }
                                    },
                                    onRefreshSuggestions = socialVm::refreshSuggestions,
                                    onRefreshContacts = { socialVm.refreshContacts(this@MainActivity) },
                                    onOpenQrScanner = socialVm::openQrScanner,
                                    onOpenUser = socialVm::openUserProfile,
                                    onFollow = socialVm::followUser,
                                    onUnfollow = socialVm::unfollowUser,
                                    onCancelRequest = socialVm::cancelFollowRequest,
                                    onDismissSuggestion = socialVm::dismissSuggestion
                                )
                            }
                            state.showSettings -> {
                                SettingsScreen(
                                    state = state,
                                    onBack = viewModel::closeSettings,
                                    onToggleTheme = viewModel::toggleTheme,
                                    onOpenLanguagePicker = viewModel::openLanguagePicker,
                                    onUpdatePrivacy = viewModel::updatePrivacy,
                                    onUpdatePhone = viewModel::updatePhoneNumber,
                                    onUpdatePassword = viewModel::updatePassword,
                                    onAddPasskey = viewModel::addPasskey,
                                    onRenamePasskey = viewModel::renamePasskey,
                                    onRemovePasskey = viewModel::removePasskey,
                                    onMarkAllAlertsRead = viewModel::markAllAlertsRead,
                                    onLogoutDevice = viewModel::removeDeviceSession,
                                    onLogoutAllOtherDevices = viewModel::logoutAllOtherDevices,
                                    onBeginTotpSetup = viewModel::beginTotpSetup,
                                    onEnableTwoStep = viewModel::enableTwoStep,
                                    onDisableTwoStep = viewModel::disableTwoStep,
                                    onToggleSaveLogin = viewModel::toggleSavedLoginInfo,
                                    onRegenerateBackupCodes = viewModel::regenerateBackupCodes,
                                    onDismissBackupCodes = viewModel::dismissBackupCodesDialog,
                                    onSubmitReport = viewModel::submitProblemReport,
                                    onDeleteAccount = viewModel::scheduleAccountDeletion,
                                    onSignOut = viewModel::signOut,
                                    onShowToast = { msg -> viewModel.showToast(msg) },
                                    onVerifyPassword = viewModel::verifyCurrentPasswordForStepUp,
                                    onVerifyGoogle = viewModel::reverifyGoogleForStepUp,
                                    onSendEmailChallenge = { viewModel.sendStepUpEmailChallenge("security_action") },
                                    onVerifyEmailCode = viewModel::verifyStepUpEmailCode,
                                    onVerifyEmailLink = viewModel::verifyStepUpEmailLink,
                                    onOpenEditProfile = {
                                        viewModel.closeSettings()
                                        viewModel.openEditProfile()
                                    },
                                    onOpenVerification = {
                                        viewModel.closeSettings()
                                        socialVm.openVerificationModal()
                                    },
                                    blockedUsers = socialState.blockedUsers,
                                    onUnblockUser = socialVm::unblockUser,
                                    onSwitchedToPublic = socialVm::autoAcceptPendingOnPublicSwitch,
                                    currentBubbleStyleName = ChatBubbles.get(chatState.myBubbleStyle).name,
                                    onOpenBubblePicker = chatVm::openBubblePicker,
                                    notificationSettings = notificationsState.settings,
                                    onUpdateNotificationSettings = notificationsVm::updateSettings,
                                    myModeration = adminState.myModeration,
                                    accountStatusBundle = adminState.accountStatusBundle,
                                    warningThreshold = adminState.runtimeConfig.warningThreshold,
                                    isExportingData = adminState.isExportingData,
                                    myTickets = adminState.myTickets,
                                    onSubmitAppeal = adminVm::submitAppeal,
                                    onOpenAppealFlow = adminVm::openAppealFlow,
                                    onOpenTemplates = adminVm::openTemplatesModal,
                                    onExportData = {
                                        adminVm.exportMyData { json ->
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/json"
                                                putExtra(Intent.EXTRA_SUBJECT, "LiveConnect Account Data Export")
                                                putExtra(Intent.EXTRA_TEXT, json)
                                            }
                                            startActivity(Intent.createChooser(shareIntent, "Save or Share Account Data"))
                                            viewModel.showToast("Account data export ready")
                                        }
                                    },
                                    onDeactivateAccount = {
                                        adminVm.temporarilyDeactivateAccount {
                                            viewModel.signOut()
                                        }
                                    },
                                    onCreateSupportTicket = adminVm::createSupportTicket,
                                    onReplySupportTicket = adminVm::replySupportTicketAsUser,
                                    onCloseSupportTicket = adminVm::closeSupportTicketAsUser,
                                    adminAvailableRole = adminState.availableRole,
                                    onOpenAdminPanel = adminVm::openAdminPanel,
                                    officialSocialHandles = adminState.officialSocialHandles,
                                    onOpenSupportTickets = adminVm::openSupportTicketsModal,
                                    initialPage = state.settingsInitialPage
                                )
                            }
                            else -> {
                                LiveConnectShell(
                                    state = state,
                                    socialState = socialState,
                                    onSelectTab = viewModel::selectTab,
                                    onToggleTheme = viewModel::toggleTheme,
                                    onOpenStatusSheet = viewModel::openStatusSheet,
                                    onCloseStatusSheet = viewModel::closeStatusSheet,
                                    onRefreshStatus = { viewModel.refreshFoundationChecks(showToast = true) },
                                    onToggleSkeletonPreview = viewModel::toggleSkeletonPreview,
                                    onOpenEditProfile = viewModel::openEditProfile,
                                    onCloseEditProfile = viewModel::closeEditProfile,
                                    onOpenSettings = { viewModel.openSettings() },
                                    onOpenSettingsPage = { page -> viewModel.openSettings(page) },
                                    onUpdatePrivacy = viewModel::updatePrivacy,
                                    onSignOut = viewModel::signOut,
                                    onOpenSupportTickets = adminVm::openSupportTicketsModal,
                                    blockedCount = socialState.blockedUsers.size,
                                    strikeCount = adminState.myModeration.strikeCount,
                                    onOpenAddFriends = socialVm::openAddFriends,
                                    onSearchQueryChange = socialVm::updateSearchQuery,
                                    onRefreshSearch = socialVm::refreshSearch,
                                    onOpenQrScanner = socialVm::openQrScanner,
                                    onOpenUserProfile = socialVm::openUserProfile,
                                    onFollowUser = socialVm::followUser,
                                    onUnfollowUser = socialVm::unfollowUser,
                                    onCancelFollowRequest = socialVm::cancelFollowRequest,
                                    onOpenMyFollows = { tabIdx -> socialVm.openFollowsModal(user.id, tabIdx) },
                                    onOpenMyShareQr = socialVm::openMyShareModal,
                                    onOpenVerification = socialVm::openVerificationModal,
                                    onCheckUsername = { u -> viewModel.accountRepo.isUsernameAvailable(u, user.id) },
                                    onSaveProfile = { name, uname, avatar, bio, country, gender ->
                                        viewModel.saveOnboardingOrProfile(
                                            displayName = name,
                                            username = uname,
                                            avatarUrl = avatar,
                                            bio = bio,
                                            country = country,
                                            gender = gender,
                                            age = profile.age,
                                            phoneE164 = profile.phoneNumber
                                        )
                                    },
                                    onSaveSocialHandles = viewModel::saveSocialHandles,
                                    onDismissToast = viewModel::dismissToast,
                                    chatState = chatState,
                                    onChatQueryChange = chatVm::updateConversationQuery,
                                    onOpenConversation = chatVm::openConversation,
                                    onNewChatClick = chatVm::openUserSearchModal,
                                    onToggleChatMultiSelect = chatVm::toggleMultiSelect,
                                    onSelectAllChats = chatVm::selectAllConversations,
                                    onClearChatMultiSelect = chatVm::clearMultiSelect,
                                    onTogglePinChat = chatVm::togglePinConversation,
                                    onDeleteChat = chatVm::deleteConversation,
                                    onMuteChat = chatVm::muteConversation,
                                    onBlockChatUser = { uid -> chatVm.blockUserFromChat(uid, closeIfActive = false) },
                                    onClearChatHistory = chatVm::clearConversation,
                                    onPinSelectedChats = chatVm::pinSelectedConversations,
                                    onMuteSelectedChats = chatVm::muteSelectedConversations,
                                    onClearSelectedChats = chatVm::clearSelectedConversations,
                                    onDeleteSelectedChats = chatVm::deleteSelectedConversations,
                                    callsState = callsState,
                                    canCallUser = callsVm::canCallUser,
                                    onCallsQueryChange = callsVm::updateSearchQuery,
                                    onRefreshCalls = callsVm::refreshHistory,
                                    onNewCallClick = callsVm::openNewCallModal,
                                    onCloseNewCall = callsVm::closeNewCallModal,
                                    onSearchNewCall = callsVm::searchNewCallCandidates,
                                    onStartCall = callsVm::startCall,
                                    onDeleteCall = callsVm::deleteCall,
                                    onClearAllCalls = callsVm::clearAllCalls,
                                    onSelectCallDetail = callsVm::selectCallDetail,
                                    onReportCall = { rec ->
                                        socialVm.openReportModal(
                                            target = com.example.data.model.SocialUserCard(
                                                id = rec.peerUserId,
                                                username = rec.peerUsername.ifBlank { "user" },
                                                displayName = rec.peerDisplayName,
                                                avatarUrl = rec.peerAvatarUrl,
                                                isVerified = rec.peerIsVerified
                                            ),
                                            context = ReportContext(
                                                targetType = ReportTargetType.USER,
                                                source = ReportSources.CALL
                                            )
                                        )
                                    },
                                    onReportSearchUser = { card ->
                                        socialVm.openReportModal(
                                            target = card,
                                            context = ReportContext(
                                                targetType = ReportTargetType.USER,
                                                source = ReportSources.SEARCH,
                                                alreadyBlocked = card.relation == FollowRelationState.BlockedByMe
                                            )
                                        )
                                    },
                                    notificationsState = notificationsState,
                                    onOpenNotifications = notificationsVm::openCenter,
                                    onDismissPushBanner = notificationsVm::dismissPushBanner,
                                    showPushBanner = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                        androidx.core.content.ContextCompat.checkSelfPermission(
                                            this@MainActivity,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) != android.content.pm.PackageManager.PERMISSION_GRANTED,
                                    onPushPermissionResult = { granted ->
                                        notificationsVm.dismissPushBanner()
                                        if (granted) viewModel.showToast("Notifications enabled")
                                    },
                                    familyState = familyState,
                                    onCreateFamilyClick = familyVm::openCreateModal,
                                    onJoinFamilyClick = { familyVm.openJoinModal() },
                                    onOpenFamily = familyVm::openFamily,
                                    onRespondFamilyInvite = familyVm::respondToInvite,
                                    officialLastText = adminState.officialMessages.lastOrNull()?.text.orEmpty(),
                                    officialLastTime = adminState.officialMessages.lastOrNull()?.createdAt.orEmpty(),
                                    officialUnreadCount = adminState.officialUnreadCount,
                                    onOpenOfficialChat = adminVm::openOfficialChat,
                                    topAnnouncement = adminState.announcements.firstOrNull(),
                                    onDismissAnnouncement = adminVm::dismissAnnouncement,
                                    onOpenLanguagePicker = viewModel::openLanguagePicker,
                                    showAdminButton = adminState.availableRole != com.example.data.model.AdminRole.NONE,
                                    onOpenAdminPanel = adminVm::openAdminPanel
                                )
                            }
                        }

                        // Part 3 Modals
                        if (isAuthedAndComplete) {
                            if (socialState.followsModalUserId != null) {
                                FollowsListModal(
                                    initialTab = socialState.followsModalInitialTab,
                                    showRequestsTab = socialState.followsModalUserId == user.id,
                                    followers = socialState.modalFollowers,
                                    following = socialState.modalFollowing,
                                    requests = socialState.incomingRequests,
                                    onOpenUser = { uid ->
                                        socialVm.closeFollowsModal()
                                        socialVm.openUserProfile(uid)
                                    },
                                    onFollow = socialVm::followUser,
                                    onUnfollow = socialVm::unfollowUser,
                                    onCancelRequest = socialVm::cancelFollowRequest,
                                    onAcceptRequest = socialVm::acceptFollowRequest,
                                    onDeclineRequest = socialVm::declineFollowRequest,
                                    onDismiss = socialVm::closeFollowsModal
                                )
                            }

                            if (socialState.showMyShareModal) {
                                ShareProfileModal(
                                    userId = user.id,
                                    displayName = profile.displayName,
                                    username = profile.username,
                                    isVerified = profile.isVerified,
                                    onToast = { viewModel.showToast(it) },
                                    onDismiss = socialVm::closeMyShareModal
                                )
                            }

                            socialState.shareTarget?.let { target ->
                                ShareProfileModal(
                                    userId = target.id,
                                    displayName = target.displayName,
                                    username = target.username,
                                    isVerified = target.isVerified,
                                    onToast = { viewModel.showToast(it) },
                                    onDismiss = socialVm::closeShareForUser
                                )
                            }

                            if (socialState.showQrScanner) {
                                QrScannerModal(
                                    onTargetScanned = socialVm::openTarget,
                                    onDismiss = socialVm::closeQrScanner
                                )
                            }

                            if (socialState.showVerificationModal) {
                                RequestVerificationModal(
                                    defaultFullName = profile.displayName,
                                    isAlreadyVerified = profile.isVerified,
                                    latestRequest = socialState.latestVerification,
                                    isBusy = socialState.isVerificationBusy,
                                    onSubmit = socialVm::submitVerification,
                                    onDismiss = socialVm::closeVerificationModal
                                )
                            }

                            socialState.reportTarget?.let { target ->
                                ReportUserModal(
                                    target = target,
                                    context = socialState.reportContext,
                                    isSubmitting = socialState.isReportSubmitting,
                                    submissionResult = socialState.lastReportResult,
                                    onSubmit = socialVm::submitUserReport,
                                    onDismiss = socialVm::closeReportModal
                                )
                            }

                            if (socialState.showLocationPrompt && !state.showSplash) {
                                LocationPermissionPromptModal(
                                    onAllow = {
                                        socialVm.dismissLocationPrompt()
                                        locationLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    },
                                    onDeny = socialVm::dismissLocationPrompt
                                )
                            }

                            // Part 4 Chat Modals
                            if (chatState.showUserSearchModal) {
                                UserSearchChatModal(
                                    candidates = chatState.searchCandidates,
                                    isLoading = chatState.isSearchingCandidates,
                                    canChat = chatVm::canStartDirectWith,
                                    onSearch = chatVm::searchChatCandidates,
                                    onStartDirect = chatVm::openDirectChat,
                                    onCreateGroup = chatVm::createGroup,
                                    onDismiss = chatVm::closeUserSearchModal
                                )
                            }

                            chatState.forwardTargetMessage?.let {
                                ForwardMessageModal(
                                    conversations = chatState.conversations,
                                    onForward = chatVm::forwardMessageTo,
                                    onDismiss = chatVm::closeForwardModal
                                )
                            }

                            chatState.translateTargetMessage?.let { targetMsg ->
                                TranslateLanguageModal(
                                    onSelect = { lang -> chatVm.translateMessage(targetMsg, lang) },
                                    onDismiss = chatVm::closeTranslateModal
                                )
                            }

                            if (chatState.showChatTranslateLangModal) {
                                TranslateLanguageModal(
                                    onSelect = chatVm::setChatTranslateLanguage,
                                    onDismiss = chatVm::closeChatTranslateLanguageModal
                                )
                            }

                            if (chatState.showSharedMediaModal) {
                                SharedMediaModal(
                                    items = chatState.sharedMedia,
                                    onOpenImage = { url ->
                                        chatVm.closeSharedMedia()
                                        chatVm.openImageViewer(
                                            com.example.data.model.ChatMessage(
                                                id = "media_preview",
                                                conversationId = chatState.activeConversation?.id.orEmpty(),
                                                senderId = "",
                                                content = "Photo",
                                                mediaType = "image",
                                                mediaUrl = url
                                            )
                                        )
                                    },
                                    onDismiss = chatVm::closeSharedMedia
                                )
                            }

                            chatState.viewerImageMessage?.let { imgMsg ->
                                ImageViewerModal(
                                    message = imgMsg,
                                    onSavedToast = { msg -> viewModel.showToast(msg) },
                                    onDismiss = chatVm::closeImageViewer
                                )
                            }

                            if (chatState.showThemePickerModal && chatState.activeConversation != null) {
                                ChatThemePickerModal(
                                    selectedThemeId = chatState.activeConversation!!.themeId,
                                    isDarkMode = state.isDarkTheme,
                                    onSelect = chatVm::applyConversationTheme,
                                    onDismiss = chatVm::closeThemePicker
                                )
                            }

                            if (chatState.showBubblePickerModal) {
                                val activePalette = chatState.activeConversation?.let {
                                    ChatThemes.get(it.themeId).resolve(state.isDarkTheme)
                                }
                                BubbleStylePickerModal(
                                    currentStyleId = chatState.myBubbleStyle,
                                    activeThemePalette = activePalette,
                                    onSave = chatVm::saveBubbleStyle,
                                    onDismiss = chatVm::closeBubblePicker
                                )
                            }

                            if (chatState.showGroupInfoDrawer && chatState.activeConversation != null) {
                                val conv = chatState.activeConversation!!
                                GroupInfoDrawer(
                                    conversation = conv,
                                    currentUserId = user.id,
                                    members = chatState.activeMembers,
                                    candidates = chatState.searchCandidates,
                                    canAddUser = chatVm::canStartDirectWith,
                                    onRename = chatVm::renameActiveGroup,
                                    onAddMember = chatVm::addMemberToActiveGroup,
                                    onRemoveMember = chatVm::removeMemberFromActiveGroup,
                                    onToggleAdmin = chatVm::setMemberAdminRole,
                                    onMute = { d -> chatVm.muteConversation(conv.id, d) },
                                    onLeaveGroup = {
                                        val me = chatState.activeMembers.firstOrNull { it.userId == user.id }
                                            ?: com.example.data.model.ConversationMember(
                                                userId = user.id,
                                                displayName = profile.displayName,
                                                username = profile.username
                                            )
                                        chatVm.removeMemberFromActiveGroup(me)
                                    },
                                    onDismiss = chatVm::closeGroupInfo
                                )
                            }

                            chatState.reportMessageTarget?.let { msg ->
                                ReportUserModal(
                                    target = com.example.data.model.SocialUserCard(
                                        id = msg.senderId,
                                        username = msg.senderUsername.ifBlank { "user" },
                                        displayName = msg.senderDisplayName.ifBlank { "User" }
                                    ),
                                    context = ReportContext(
                                        targetType = ReportTargetType.MESSAGE,
                                        source = ReportSources.CHAT,
                                        conversationId = msg.conversationId,
                                        reportedMessageId = msg.id,
                                        reportedMessagePreview = msg.content.take(240),
                                        reportedMessageContent = msg.content,
                                        reportedMessageTimestamp = msg.createdAt
                                    ),
                                    isSubmitting = chatState.isReportSubmitting,
                                    submissionResult = chatState.reportMessageResult,
                                    onSubmit = chatVm::submitMessageReport,
                                    onDismiss = chatVm::closeReportMessage
                                )
                            }

                            if (notificationsState.showCenterModal) {
                                NotificationCenterModal(
                                    items = notificationsState.items,
                                    onMarkAllRead = notificationsVm::markAllRead,
                                    onTapItem = { n ->
                                        notificationsVm.markRead(n.id)
                                        notificationsVm.closeCenter()
                                        when (n.type) {
                                            NotificationType.CALL_AUDIO,
                                            NotificationType.CALL_VIDEO ->
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Calls)
                                            NotificationType.MESSAGE -> {
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Messages)
                                                chatVm.openConversationById(n.referenceId, n.actorId)
                                            }
                                            NotificationType.FOLLOW_REQUEST ->
                                                socialVm.openFollowsModal(user.id, 2)
                                            NotificationType.FOLLOW,
                                            NotificationType.FOLLOW_BACK,
                                            NotificationType.FOLLOW_REQUEST_ACCEPTED ->
                                                n.actorId?.let { socialVm.openUserProfile(it) }
                                            NotificationType.FAMILY_INVITE,
                                            NotificationType.FAMILY_DELETED ->
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Family)
                                            NotificationType.FAMILY_JOIN_REQUEST -> {
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Family)
                                                familyVm.openFamilyById(n.referenceId, openInfo = true)
                                            }
                                            NotificationType.FAMILY_MESSAGE,
                                            NotificationType.FAMILY_MENTION,
                                            NotificationType.FAMILY_JOIN_APPROVED,
                                            NotificationType.FAMILY_JOIN_REJECTED,
                                            NotificationType.FAMILY_MESSAGE_REPORT -> {
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Family)
                                                familyVm.openFamilyById(n.referenceId)
                                            }
                                            NotificationType.OFFICIAL_CHAT,
                                            NotificationType.ANNOUNCEMENT ->
                                                adminVm.openOfficialChat()
                                            NotificationType.VERIFICATION_APPROVED,
                                            NotificationType.VERIFICATION_REJECTED ->
                                                viewModel.selectTab(com.example.ui.screens.LiveConnectTab.Profile)
                                            NotificationType.SUPPORT_REPLY ->
                                                adminVm.openSupportTicketsModal(n.referenceId)
                                            NotificationType.ACCOUNT_WARNING,
                                            NotificationType.ACCOUNT_RESTRICTED,
                                            NotificationType.ACCOUNT_SUSPENDED,
                                            NotificationType.ACCOUNT_DISABLED,
                                            NotificationType.ACCOUNT_RESTORED,
                                            NotificationType.APPEAL_UPDATE ->
                                                viewModel.openSettings("status")
                                            else -> Unit
                                        }
                                    },
                                    onDeleteItem = notificationsVm::deleteNotification,
                                    onDismiss = notificationsVm::closeCenter
                                )
                            }

                            if (adminState.showSupportTicketsModal) {
                                SupportTicketsModal(
                                    tickets = adminState.myTickets,
                                    selectedTicketId = adminState.selectedTicketId,
                                    onSelectTicket = adminVm::selectSupportTicket,
                                    onCreateTicket = adminVm::createSupportTicket,
                                    onReplyTicket = adminVm::replySupportTicketAsUser,
                                    onCloseTicket = adminVm::closeSupportTicketAsUser,
                                    onDismiss = adminVm::closeSupportTicketsModal
                                )
                            }

                            // Part 6 Family Modals
                            if (familyState.showCreateModal) {
                                CreateFamilyModal(
                                    inviteCandidates = familyState.inviteCandidates,
                                    remainingDailyInvites = familyState.remainingDailyInvites,
                                    isSubmitting = familyState.isSubmitting,
                                    onSearchCandidates = familyVm::loadInviteCandidates,
                                    onCreate = familyVm::createFamily,
                                    onDismiss = familyVm::closeCreateModal
                                )
                            }

                            if (familyState.showJoinModal) {
                                JoinFamilyModal(
                                    prefillCode = familyState.prefillJoinCode,
                                    isSubmitting = familyState.isSubmitting,
                                    onJoin = familyVm::joinByCode,
                                    onDismiss = familyVm::closeJoinModal
                                )
                            }

                            if (familyState.showInfoDrawer && familyState.activeFamily != null) {
                                val activeFam = familyState.activeFamily!!
                                FamilyInfoDrawerModal(
                                    family = activeFam,
                                    currentUserId = user.id,
                                    state = familyState,
                                    onSearchMembers = familyVm::searchMembers,
                                    onLoadMoreMembers = familyVm::loadMoreMembers,
                                    onOpenShareDm = familyVm::openShareDmModal,
                                    onInviteBatch = familyVm::inviteMembersBatch,
                                    onSearchInviteCandidates = familyVm::loadInviteCandidates,
                                    onResetLink = familyVm::resetInviteLink,
                                    onToggleLinkEnabled = familyVm::setInviteLinkEnabled,
                                    onReviewRequest = familyVm::reviewRequest,
                                    onReviewAllRequests = familyVm::reviewAllRequests,
                                    onSetRelationTag = familyVm::setRelationTag,
                                    onSetMemberRole = familyVm::setMemberRole,
                                    onRemoveMember = familyVm::removeMember,
                                    onAllowRejoin = familyVm::allowRejoin,
                                    onTransferOwnership = familyVm::transferOwnership,
                                    onMute = familyVm::setMuted,
                                    onToggleJoinApproval = { v -> familyVm.updateFamilySettings(joinApprovalRequired = v) },
                                    onToggleOnlyAdmins = { v -> familyVm.updateFamilySettings(onlyAdminsCanSend = v) },
                                    onLeaveFamily = familyVm::leaveFamily,
                                    onDeleteFamily = familyVm::deleteFamily,
                                    onReportFamily = { familyVm.openReportModal(null) },
                                    onRenameFamily = { name -> familyVm.updateFamilySettings(newName = name) },
                                    onChangePhoto = familyVm::updateFamilyPhotoFromUri,
                                    onClearChat = familyVm::clearChatForMe,
                                    onToast = { msg -> viewModel.showToast(msg) },
                                    onDismiss = familyVm::closeInfoDrawer
                                )
                            }

                            if (familyState.showShareDmModal && familyState.activeFamily != null) {
                                val activeFam = familyState.activeFamily!!
                                ShareInviteDmModal(
                                    familyName = activeFam.name,
                                    candidates = familyState.inviteCandidates,
                                    onSearch = familyVm::loadInviteCandidates,
                                    onSendToUser = { target ->
                                        chatVm.sendFamilyInviteViaDm(
                                            targetUserId = target.id,
                                            familyName = activeFam.name,
                                            inviteLink = activeFam.inviteLink,
                                            inviteCode = activeFam.inviteCode
                                        )
                                    },
                                    onDismiss = familyVm::closeShareDmModal
                                )
                            }

                            if (familyState.showReportModal && familyState.activeFamily != null) {
                                FamilyReportModal(
                                    familyName = familyState.activeFamily!!.name,
                                    targetMessage = familyState.reportMessageTarget,
                                    isSubmitting = familyState.isReportSubmitting,
                                    submissionResult = familyState.reportSubmissionResult,
                                    onSubmit = familyVm::submitReport,
                                    onDismiss = familyVm::closeReportModal
                                )
                            }
                        }

                        // Global Safety, Warning, Restoration & Appeal Modals
                        if (adminState.showWarningsModal && user != null && !isUnderMaintenance && !adminState.myModeration.isBlockedAtLogin) {
                            WarningsBannerModal(
                                warnings = adminState.unreadWarnings,
                                onAcknowledge = adminVm::acknowledgeAllUnreadWarnings
                            )
                        }

                        if (adminState.showRestoredModal && user != null && !isUnderMaintenance && !adminState.myModeration.isBlockedAtLogin) {
                            AccountRestoredModal(
                                strikeCount = adminState.myModeration.strikeCount,
                                threshold = adminState.runtimeConfig.warningThreshold,
                                onContinue = adminVm::dismissRestoredNotice
                            )
                        }

                        if (adminState.showAppealFlowModal && user != null) {
                            AppealFlowModal(
                                moderation = adminState.myModeration,
                                appeals = adminState.appealsHistory,
                                isSubmitting = adminState.isAppealSubmitting,
                                onSubmit = { reasonText, fileBytes, fileName, mimeType ->
                                    adminVm.submitAppealWithEvidence(reasonText, fileBytes, fileName, mimeType)
                                },
                                onDismiss = adminVm::closeAppealFlow
                            )
                        }

                        if (adminState.showTemplatesModal) {
                            ModerationTemplatesModal(
                                templates = adminState.templates,
                                onDismiss = adminVm::closeTemplatesModal
                            )
                        }

                        // Global toast host for auth/onboarding/settings/social overlays
                        if (!isAuthedAndComplete || state.showSettings || viewingSocialOverlay || state.pendingVerification != null || state.pendingTwoStep != null) {
                            ToastHost(
                                toast = state.toast,
                                onDismiss = viewModel::dismissToast,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 18.dp)
                            )
                        }

                        if (state.showLanguagePicker) {
                            LanguageSelectorModal(
                                selectedCode = state.languageCode,
                                onSelect = viewModel::setLanguage,
                                onDismiss = viewModel::closeLanguagePicker
                            )
                        }

                        SplashOverlay(visible = state.showSplash)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntentLink.value = extractDeepLink(intent)
    }

    private fun extractDeepLink(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        return intent.dataString
    }
}
