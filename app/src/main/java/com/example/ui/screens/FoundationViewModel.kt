package com.example.ui.screens

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.GoogleSignInHelper
import com.example.chat.MediaUploadService
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.config.PlatformDetails
import com.example.config.PlatformInfo
import com.example.data.CheckState
import com.example.data.FoundationStatusSnapshot
import com.example.data.HealthRepository
import com.example.data.ServiceCheckStatus
import com.example.data.local.AccountRepository
import com.example.data.local.SecurityRepository
import com.example.data.local.SessionStore
import com.example.data.model.DeviceSessionItem
import com.example.data.model.PasskeyItem
import com.example.data.model.PendingSignupVerification
import com.example.data.model.PendingTwoStepChallenge
import com.example.data.model.SavedLoginHint
import com.example.data.model.SecurityAlertItem
import com.example.data.model.SignupFormPayload
import com.example.data.model.SocialHandleItem
import com.example.data.model.StepUpEmailDispatch
import com.example.data.model.TwoStepState
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.data.model.WarningItem
import com.example.data.model.defaultSocialHandles
import com.example.security.CryptoUtils
import com.example.security.PasskeyAuthHelper
import com.example.social.PresenceFormatter
import com.example.ui.components.ToastMessage
import com.example.ui.components.ToastTone
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

data class FoundationUiState(
    val showSplash: Boolean = true,
    val isDarkTheme: Boolean = false,
    val languageCode: String = "en",
    val selectedTab: LiveConnectTab = LiveConnectTab.Messages,
    val showStatusSheet: Boolean = false,
    val showSkeletonPreview: Boolean = false,
    val isCheckingStatus: Boolean = false,
    val status: FoundationStatusSnapshot = FoundationStatusSnapshot(
        sqlite = ServiceCheckStatus("sqlite", "Local SQLite (liveconnect.db)", "Initializing…", CheckState.Checking),
        firestore = ServiceCheckStatus("firestore", "Cloud Firestore (Named DB)", "Initializing…", CheckState.Checking),
        backendApi = ServiceCheckStatus("api", "Backend API (/api/health)", "Initializing…", CheckState.Checking)
    ),
    val platform: PlatformDetails = PlatformDetails(),
    val toast: ToastMessage? = null,

    // Part 2: Auth, Onboarding, Profile, Security & Settings
    val currentUser: UserAccount? = null,
    val currentProfile: UserProfile? = null,
    val currentToken: String? = null,
    val isAuthBusy: Boolean = false,
    val authError: String? = null,
    val pendingVerification: PendingSignupVerification? = null,
    val pendingTwoStep: PendingTwoStepChallenge? = null,
    val savedLoginHint: SavedLoginHint? = null,
    val socialHandles: List<SocialHandleItem> = defaultSocialHandles(),
    val devices: List<DeviceSessionItem> = emptyList(),
    val securityAlerts: List<SecurityAlertItem> = emptyList(),
    val passkeys: List<PasskeyItem> = emptyList(),
    val twoStep: TwoStepState = TwoStepState(),
    val warnings: List<WarningItem> = emptyList(),
    val generatedBackupCodesOnce: List<String>? = null,
    val pendingTotpSecret: String? = null,
    val showLanguagePicker: Boolean = false,
    val showSettings: Boolean = false,
    val settingsInitialPage: String? = null,
    val showEditProfile: Boolean = false,
    val presenceEpoch: Long = 0L
)

class FoundationViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val sessionStore = SessionStore(application)
    val accountRepo = AccountRepository(application)
    val securityRepo = SecurityRepository(application)

    private var currentBearerToken: String? = null
    private val mediaService = MediaUploadService(application) { currentBearerToken }
    private val healthRepository = HealthRepository(
        context = application,
        tokenProvider = { currentBearerToken }
    )

    private val _uiState = MutableStateFlow(
        FoundationUiState(platform = PlatformInfo.details(application))
    )
    val uiState: StateFlow<FoundationUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var presenceListener: ListenerRegistration? = null
    private var presenceHeartbeatJob: Job? = null
    private var presenceTickJob: Job? = null
    private var isAppForeground: Boolean = true

    init {
        viewModelScope.launch {
            val dark = sessionStore.isDarkTheme.first()
            val lang = sessionStore.languageCode.first()
            val token = sessionStore.bearerToken.first()
            val savedHint = sessionStore.savedLoginHint.first()
            currentBearerToken = token

            val restoredUser = accountRepo.getSessionUser(token)
            val restoredProfile = restoredUser?.let { accountRepo.getProfileById(it.id) }

            _uiState.update {
                it.copy(
                    isDarkTheme = dark,
                    languageCode = lang,
                    currentToken = if (restoredUser != null) token else null,
                    currentUser = restoredUser,
                    currentProfile = restoredProfile,
                    savedLoginHint = savedHint
                )
            }
            if (restoredUser != null) {
                refreshUserData(restoredUser.id, token)
                startPresenceEngine(restoredUser.id)
            }
        }

        viewModelScope.launch {
            val start = System.currentTimeMillis()
            refreshFoundationChecks(showToast = false)
            val remaining = (900L - (System.currentTimeMillis() - start)).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            _uiState.update { it.copy(showSplash = false) }
        }
    }

    private suspend fun refreshUserData(userId: String, token: String?) {
        securityRepo.restoreSecurityFromFirestore(userId)
        val profile = accountRepo.getProfileById(userId)
        val user = accountRepo.getUserById(userId)
        val handles = accountRepo.getSocialHandles(userId)
        val devices = accountRepo.listDevices(userId, token)
        val alerts = securityRepo.listAlerts(userId)
        val passkeys = securityRepo.listPasskeys(userId)
        val twoStep = securityRepo.getTwoStepState(userId)
        val warnings = accountRepo.listWarnings(userId)
        _uiState.update {
            it.copy(
                currentUser = user ?: it.currentUser,
                currentProfile = profile ?: it.currentProfile,
                socialHandles = handles,
                devices = devices,
                securityAlerts = alerts,
                passkeys = passkeys,
                twoStep = twoStep,
                warnings = warnings
            )
        }
    }

    fun selectTab(tab: LiveConnectTab) {
        _uiState.update { it.copy(selectedTab = tab, showSkeletonPreview = false) }
    }

    fun toggleTheme() {
        val nextDark = !_uiState.value.isDarkTheme
        _uiState.update { it.copy(isDarkTheme = nextDark) }
        viewModelScope.launch { sessionStore.setDarkTheme(nextDark) }
        showToast(if (nextDark) "Switched to Dark theme" else "Switched to Light theme", ToastTone.Info)
    }

    fun setLanguage(code: String) {
        _uiState.update { it.copy(languageCode = code, showLanguagePicker = false) }
        viewModelScope.launch { sessionStore.setLanguageCode(code) }
        showToast("Language updated", ToastTone.Success)
    }

    fun openLanguagePicker() { _uiState.update { it.copy(showLanguagePicker = true) } }
    fun closeLanguagePicker() { _uiState.update { it.copy(showLanguagePicker = false) } }
    fun openStatusSheet() { _uiState.update { it.copy(showStatusSheet = true) } }
    fun closeStatusSheet() { _uiState.update { it.copy(showStatusSheet = false) } }
    fun openSettings(initialPage: String? = null) {
        _uiState.update { it.copy(showSettings = true, settingsInitialPage = initialPage) }
    }
    fun closeSettings() { _uiState.update { it.copy(showSettings = false, settingsInitialPage = null) } }
    fun openEditProfile() { _uiState.update { it.copy(showEditProfile = true) } }
    fun closeEditProfile() { _uiState.update { it.copy(showEditProfile = false) } }
    fun clearAuthError() { _uiState.update { it.copy(authError = null) } }
    fun cancelVerification() { _uiState.update { it.copy(pendingVerification = null, authError = null) } }
    fun cancelTwoStepChallenge() { _uiState.update { it.copy(pendingTwoStep = null, authError = null) } }
    fun dismissBackupCodesDialog() { _uiState.update { it.copy(generatedBackupCodesOnce = null) } }

    fun toggleSkeletonPreview() {
        _uiState.update { it.copy(showSkeletonPreview = !it.showSkeletonPreview) }
    }

    // --- Auth Actions ---

    fun startSignupFull(payload: SignupFormPayload) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val result = accountRepo.startEmailSignupVerification(
                email = payload.email,
                password = payload.password,
                profilePayload = payload
            )
            result.fold(
                onSuccess = { pending ->
                    _uiState.update { it.copy(isAuthBusy = false, pendingVerification = pending) }
                    val msg = if (pending.mode.name == "Link") {
                        "Verification link mode active for ${pending.email}."
                    } else {
                        "6-digit verification code sent to ${pending.email}"
                    }
                    showToast(msg, ToastTone.Info)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun startSignup(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val result = accountRepo.startEmailSignupVerification(email, password)
            result.fold(
                onSuccess = { pending ->
                    _uiState.update { it.copy(isAuthBusy = false, pendingVerification = pending) }
                    val msg = if (pending.mode.name == "Link") {
                        "Daily OTP limit reached — switched to email link verification."
                    } else {
                        "6-digit verification code requested for ${pending.email}"
                    }
                    showToast(msg, ToastTone.Info)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun resendSignupVerification() {
        val pending = _uiState.value.pendingVerification ?: return
        val payload = pending.profilePayload
        if (payload != null) {
            startSignupFull(payload)
        } else {
            startSignup(pending.email, pending.password)
        }
    }

    fun completeSignupVerification(code: String) {
        val pending = _uiState.value.pendingVerification ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val res = accountRepo.verifySignupCodeAndCreateAccount(pending, code)
            res.fold(
                onSuccess = { (user, token) ->
                    activateSession(user, token, isNewDevice = false)
                    _uiState.update { it.copy(isAuthBusy = false, pendingVerification = null) }
                    val msg = if (pending.profilePayload != null) {
                        "Email verified! Welcome to LiveConnect."
                    } else {
                        "Email verified! Complete your profile to continue."
                    }
                    showToast(msg, ToastTone.Success)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun forgotPassword(identifier: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val res = accountRepo.requestPasswordReset(identifier, _uiState.value.savedLoginHint)
            res.fold(
                onSuccess = { sentTo ->
                    _uiState.update { it.copy(isAuthBusy = false) }
                    showToast("Password reset link requested for $sentTo", ToastTone.Success)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                    showToast(e.message ?: "Could not send reset email", ToastTone.Error)
                }
            )
        }
    }

    fun clearSavedLoginHint() {
        viewModelScope.launch {
            sessionStore.saveLoginHint(null)
            _uiState.update { it.copy(savedLoginHint = null) }
            showToast("Saved login removed", ToastTone.Info)
        }
    }

    fun loginWithPassword(identifier: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val res = accountRepo.loginWithIdentifier(identifier, password)
            res.fold(
                onSuccess = { (user, token) ->
                    accountRepo.restoreAuthoritativeProfileFromFirestore(user.id)
                    val freshUser = accountRepo.getUserById(user.id) ?: user
                    val ts = securityRepo.getTwoStepState(freshUser.id)
                    if (ts.enabled) {
                        val challengeId = if (ts.method == "email") {
                            accountRepo.sendTwoStepEmailCode(freshUser.id, freshUser.email).getOrDefault(CryptoUtils.generateId("2fa"))
                        } else {
                            CryptoUtils.generateId("2fa")
                        }
                        _uiState.update {
                            it.copy(
                                isAuthBusy = false,
                                pendingTwoStep = PendingTwoStepChallenge(
                                    userId = freshUser.id,
                                    email = freshUser.email,
                                    method = ts.method,
                                    provider = freshUser.provider,
                                    challengeId = challengeId
                                )
                            )
                        }
                    } else {
                        activateSession(freshUser, token, isNewDevice = true)
                        _uiState.update { it.copy(isAuthBusy = false) }
                        showToast("Signed in successfully", ToastTone.Success)
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun continueWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val gRes = GoogleSignInHelper.signInWithGoogle(activityContext)
            gRes.fold(
                onSuccess = { profile ->
                    val accRes = accountRepo.upsertGoogleAccount(
                        uid = profile.uid,
                        email = profile.email,
                        displayName = profile.displayName,
                        avatarUrl = profile.photoUrl
                    )
                    accRes.fold(
                        onSuccess = { (user, token) ->
                            securityRepo.restoreSecurityFromFirestore(user.id)
                            val ts = securityRepo.getTwoStepState(user.id)
                            if (ts.enabled) {
                                val challengeId = if (ts.method == "email") {
                                    accountRepo.sendTwoStepEmailCode(user.id, user.email).getOrDefault(CryptoUtils.generateId("2fa"))
                                } else {
                                    CryptoUtils.generateId("2fa")
                                }
                                _uiState.update {
                                    it.copy(
                                        isAuthBusy = false,
                                        pendingTwoStep = PendingTwoStepChallenge(
                                            userId = user.id,
                                            email = user.email,
                                            method = ts.method,
                                            provider = "google",
                                            challengeId = challengeId
                                        )
                                    )
                                }
                            } else {
                                activateSession(user, token, isNewDevice = true)
                                _uiState.update { it.copy(isAuthBusy = false) }
                                showToast("Signed in with Google", ToastTone.Success)
                            }
                        },
                        onFailure = { e ->
                            _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                        }
                    )
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun verifyTwoStepLogin(codeOrPassword: String, useBackupCode: Boolean = false) {
        val challenge = _uiState.value.pendingTwoStep ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val ok = if (useBackupCode) {
                securityRepo.consumeBackupCode(challenge.userId, codeOrPassword)
            } else {
                when (challenge.method) {
                    "password" -> accountRepo.verifyCurrentPassword(challenge.userId, codeOrPassword)
                    "totp" -> securityRepo.verifyTotpForUser(challenge.userId, codeOrPassword)
                    else -> accountRepo.verifyTwoStepEmailCode(challenge.userId, codeOrPassword)
                }
            }
            if (!ok) {
                _uiState.update { it.copy(isAuthBusy = false, authError = "Verification failed. Check your code or try a backup code.") }
                return@launch
            }
            accountRepo.restoreAuthoritativeProfileFromFirestore(challenge.userId)
            val user = accountRepo.getUserById(challenge.userId)
            if (user != null) {
                val token = accountRepo.createSession(user.id)
                activateSession(user, token, isNewDevice = true)
                _uiState.update { it.copy(isAuthBusy = false, pendingTwoStep = null) }
                showToast("2-Step Verification passed", ToastTone.Success)
            } else {
                _uiState.update { it.copy(isAuthBusy = false, authError = "Account not found.") }
            }
        }
    }

    fun resendTwoStepCode() {
        val challenge = _uiState.value.pendingTwoStep ?: return
        viewModelScope.launch {
            val res = accountRepo.sendTwoStepEmailCode(challenge.userId, challenge.email)
            res.fold(
                onSuccess = { newId ->
                    _uiState.update {
                        it.copy(
                            pendingTwoStep = challenge.copy(challengeId = newId),
                            authError = null
                        )
                    }
                    showToast("New verification code sent to ${challenge.email}", ToastTone.Info)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(authError = e.message) }
                }
            )
        }
    }

    fun reverifyGoogleForTwoStep(activityContext: Context) {
        val challenge = _uiState.value.pendingTwoStep ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val gRes = GoogleSignInHelper.signInWithGoogle(activityContext)
            gRes.fold(
                onSuccess = { profile ->
                    if (!profile.email.equals(challenge.email, ignoreCase = true)) {
                        _uiState.update {
                            it.copy(
                                isAuthBusy = false,
                                authError = "Please select ${challenge.email} to complete verification."
                            )
                        }
                        return@launch
                    }
                    accountRepo.restoreAuthoritativeProfileFromFirestore(challenge.userId)
                    val user = accountRepo.getUserById(challenge.userId)
                    if (user != null) {
                        val token = accountRepo.createSession(user.id)
                        activateSession(user, token, isNewDevice = true)
                        _uiState.update { it.copy(isAuthBusy = false, pendingTwoStep = null) }
                        showToast("Google re-verification passed", ToastTone.Success)
                    } else {
                        _uiState.update { it.copy(isAuthBusy = false, authError = "Account not found.") }
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    fun signInWithPasskey(activityContext: Context) {
        val hint = _uiState.value.savedLoginHint
        viewModelScope.launch {
            if (hint == null) {
                showToast("Enable 'Save login info' and register a Passkey in Settings > Account > Passkey first.", ToastTone.Info)
                return@launch
            }
            val res = accountRepo.loginWithPasskeyHintLookup(hint.email)
            val user = res.getOrNull()
            if (user == null) {
                showToast("No saved account found for passkey login on this device.", ToastTone.Info)
                return@launch
            }
            val passkeys = securityRepo.listPasskeys(user.id)
            if (passkeys.isEmpty()) {
                showToast("No Passkey registered for ${hint.email}. Add one in Settings > Account.", ToastTone.Info)
                return@launch
            }
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val (challengeId, challenge) = securityRepo.createPasskeyChallenge(user.id, "login")
            val authRes = PasskeyAuthHelper.authenticateAndSignChallenge(
                context = activityContext,
                title = "Sign in with Passkey",
                subtitle = "Verify your identity for ${hint.email}",
                challenge = challenge
            )
            authRes.fold(
                onSuccess = {
                    securityRepo.markPasskeyUsed(user.id, passkeys.first().id, challengeId)
                    val token = accountRepo.createSession(user.id)
                    activateSession(user, token, isNewDevice = false)
                    _uiState.update { it.copy(isAuthBusy = false) }
                    showToast("Signed in with Passkey", ToastTone.Success)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                }
            )
        }
    }

    private suspend fun activateSession(user: UserAccount, token: String, isNewDevice: Boolean) {
        currentBearerToken = token
        sessionStore.saveBearerToken(token)
        if (isNewDevice) {
            securityRepo.recordAlert(
                userId = user.id,
                type = "new_device_login",
                title = "New device login",
                detail = "Signed in as ${user.email}"
            )
        }
        accountRepo.updatePresence(user.id, true)
        _uiState.update { it.copy(currentUser = user, currentToken = token, authError = null) }
        refreshUserData(user.id, token)
        startPresenceEngine(user.id)
        val existingHint = _uiState.value.savedLoginHint
        val prof = _uiState.value.currentProfile
        if (existingHint != null && existingHint.email.equals(user.email, ignoreCase = true) && prof != null) {
            val updated = existingHint.copy(
                displayName = prof.displayName.ifBlank { existingHint.displayName },
                username = prof.username.ifBlank { existingHint.username }
            )
            if (updated != existingHint) {
                sessionStore.saveLoginHint(updated)
                _uiState.update { it.copy(savedLoginHint = updated) }
            }
        }
    }

    fun saveOnboardingOrProfile(
        displayName: String,
        username: String,
        avatarUrl: String?,
        bio: String,
        country: String,
        gender: String,
        age: Int?,
        phoneE164: String?,
        onDone: (() -> Unit)? = null
    ) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            val previousAvatar = _uiState.value.currentProfile?.avatarUrl
            var resolvedAvatar = avatarUrl
            if (!avatarUrl.isNullOrBlank() && avatarUrl.startsWith("content://")) {
                val uploadRes = mediaService.prepareAndUpload(Uri.parse(avatarUrl), "profile")
                if (uploadRes.isFailure) {
                    val err = uploadRes.exceptionOrNull()?.message ?: "Profile picture upload failed."
                    _uiState.update { it.copy(isAuthBusy = false, authError = err) }
                    showToast(err, ToastTone.Error)
                    return@launch
                }
                val uploaded = uploadRes.getOrThrow()
                resolvedAvatar = uploaded.remoteUrl ?: uploaded.localPath
            }
            val res = accountRepo.saveProfile(
                userId = user.id,
                email = user.email,
                displayName = displayName,
                username = username,
                avatarUrl = resolvedAvatar,
                bio = bio,
                country = country,
                gender = gender,
                age = age,
                phoneE164 = phoneE164
            )
            res.fold(
                onSuccess = { prof ->
                    // Clean up replaced or removed remote avatar asset on a best-effort basis
                    if (!previousAvatar.isNullOrBlank() &&
                        previousAvatar.startsWith("https://") &&
                        previousAvatar != prof.avatarUrl
                    ) {
                        mediaService.deleteCloudAsset(remoteUrl = previousAvatar, resourceType = "image")
                    }
                    _uiState.update { it.copy(isAuthBusy = false, currentProfile = prof, showEditProfile = false) }
                    showToast("Saved!", ToastTone.Success)
                    onDone?.invoke()
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isAuthBusy = false, authError = e.message) }
                    showToast(e.message ?: "Could not save profile", ToastTone.Error)
                }
            )
        }
    }

    fun saveSocialHandles(handles: List<SocialHandleItem>) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            accountRepo.saveSocialHandles(user.id, handles)
            _uiState.update { it.copy(socialHandles = handles) }
            showToast("Social links saved", ToastTone.Success)
        }
    }

    fun updatePrivacy(isPrivate: Boolean, findFriends: Boolean, useMyLocation: Boolean) {
        val user = _uiState.value.currentUser ?: return
        val prof = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            accountRepo.updatePrivacySettings(user.id, isPrivate, findFriends, useMyLocation)
            _uiState.update {
                it.copy(
                    currentProfile = prof.copy(
                        isPrivate = isPrivate,
                        findFriendsEnabled = findFriends,
                        useMyLocation = useMyLocation
                    )
                )
            }
            showToast("Privacy settings updated", ToastTone.Success)
        }
    }

    fun updatePhoneNumber(newPhoneE164: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val res = accountRepo.updatePhoneNumber(user.id, newPhoneE164)
            res.fold(
                onSuccess = { phone ->
                    _uiState.update { it.copy(currentProfile = it.currentProfile?.copy(phoneNumber = phone)) }
                    showToast("Phone number updated", ToastTone.Success)
                },
                onFailure = { e -> showToast(e.message ?: "Failed to update phone", ToastTone.Error) }
            )
        }
    }

    fun updatePassword(currentPassword: String?, newPassword: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val res = accountRepo.setOrChangePassword(user.id, currentPassword, newPassword, _uiState.value.currentToken)
            res.fold(
                onSuccess = { wasSet ->
                    securityRepo.syncCredentialsToFirestore(user.id)
                    securityRepo.recordAlert(
                        userId = user.id,
                        type = if (wasSet) "password_set" else "password_changed",
                        title = if (wasSet) "Password set" else "Password changed",
                        detail = if (wasSet) "Added password login to your account." else "Other devices were logged out."
                    )
                    refreshUserData(user.id, _uiState.value.currentToken)
                    showToast(
                        if (wasSet) "Password set! You can now sign in with email or username."
                        else "Password changed. Other devices were logged out.",
                        ToastTone.Success
                    )
                },
                onFailure = { e -> showToast(e.message ?: "Password update failed", ToastTone.Error) }
            )
        }
    }

    fun addPasskey(activityContext: Context, name: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val (challengeId, challenge) = securityRepo.createPasskeyChallenge(user.id, "register")
            val res = PasskeyAuthHelper.authenticateAndSignChallenge(
                context = activityContext,
                title = "Register Passkey",
                subtitle = "Confirm device biometrics or screen lock",
                challenge = challenge
            )
            res.fold(
                onSuccess = { assertion ->
                    securityRepo.addPasskey(user.id, name, challengeId, assertion)
                    refreshUserData(user.id, _uiState.value.currentToken)
                    showToast("Passkey registered", ToastTone.Success)
                },
                onFailure = { e ->
                    showToast(e.message ?: "Passkey setup cancelled", ToastTone.Warning)
                }
            )
        }
    }

    fun renamePasskey(id: String, name: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            securityRepo.renamePasskey(user.id, id, name)
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("Passkey renamed", ToastTone.Success)
        }
    }

    fun removePasskey(item: PasskeyItem) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            securityRepo.removePasskey(user.id, item.id, item.name)
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("Passkey removed", ToastTone.Info)
        }
    }

    fun markAllAlertsRead() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            securityRepo.markAllAlertsRead(user.id)
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("All alerts marked read", ToastTone.Success)
        }
    }

    fun removeDeviceSession(token: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            accountRepo.revokeSession(user.id, token)
            securityRepo.recordAlert(user.id, "device_removed", "Device removed", "Signed out an active session.")
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("Device logged out", ToastTone.Info)
        }
    }

    fun logoutAllOtherDevices() {
        val user = _uiState.value.currentUser ?: return
        val keep = _uiState.value.currentToken
        viewModelScope.launch {
            accountRepo.revokeOtherSessions(user.id, keep)
            securityRepo.recordAlert(
                userId = user.id,
                type = "devices_revoked_all",
                title = "Logged out other devices",
                detail = "All other active sessions were signed out."
            )
            refreshUserData(user.id, keep)
            showToast("Logged out of all other devices", ToastTone.Success)
        }
    }

    // --- Step-Up Re-Authentication Verification Helpers ---

    suspend fun verifyCurrentPasswordForStepUp(password: String): Boolean {
        val uid = _uiState.value.currentUser?.id ?: return false
        return accountRepo.verifyCurrentPassword(uid, password)
    }

    suspend fun reverifyGoogleForStepUp(activityContext: Context): Result<String> {
        val email = _uiState.value.currentUser?.email.orEmpty()
        return GoogleSignInHelper.reverifyGoogleIdentity(activityContext, email)
    }

    suspend fun sendStepUpEmailChallenge(purpose: String = "security_action"): Result<StepUpEmailDispatch> {
        val user = _uiState.value.currentUser
            ?: return Result.failure(IllegalStateException("Not signed in."))
        return accountRepo.dispatchStepUpEmailChallenge(user.id, user.email, purpose)
    }

    suspend fun verifyStepUpEmailCode(challengeId: String, code: String): Boolean {
        val uid = _uiState.value.currentUser?.id ?: return false
        return accountRepo.verifyStepUpEmailCode(uid, challengeId, code)
    }

    suspend fun verifyStepUpEmailLink(challengeId: String): Boolean {
        val uid = _uiState.value.currentUser?.id ?: return false
        return accountRepo.verifyStepUpEmailLink(uid, challengeId)
    }

    fun beginTotpSetup() {
        _uiState.update { it.copy(pendingTotpSecret = CryptoUtils.generateTotpSecret()) }
    }

    fun enableTwoStep(method: String, totpCode: String? = null) {
        val user = _uiState.value.currentUser ?: return
        val secret = _uiState.value.pendingTotpSecret
        viewModelScope.launch {
            if (method == "totp") {
                if (secret.isNullOrBlank() || !CryptoUtils.verifyTotpCode(secret, totpCode.orEmpty())) {
                    showToast("Invalid 6-digit authenticator code.", ToastTone.Error)
                    return@launch
                }
            }
            securityRepo.enableTwoStep(user.id, method, secret)
            _uiState.update { it.copy(pendingTotpSecret = null) }
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("2-Step Verification enabled ($method)", ToastTone.Success)
        }
    }

    fun disableTwoStep() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            securityRepo.disableTwoStep(user.id)
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("2-Step Verification disabled", ToastTone.Info)
        }
    }

    fun regenerateBackupCodes() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val codes = securityRepo.regenerateBackupCodes(user.id)
            _uiState.update { it.copy(generatedBackupCodesOnce = codes) }
            refreshUserData(user.id, _uiState.value.currentToken)
            showToast("10 new backup codes generated", ToastTone.Success)
        }
    }

    fun toggleSavedLoginInfo(save: Boolean) {
        val user = _uiState.value.currentUser
        val prof = _uiState.value.currentProfile
        viewModelScope.launch {
            val hint = if (save && user != null) {
                SavedLoginHint(
                    email = user.email,
                    displayName = prof?.displayName ?: user.email.substringBefore('@'),
                    provider = user.provider,
                    username = prof?.username
                )
            } else null
            sessionStore.saveLoginHint(hint)
            _uiState.update { it.copy(savedLoginHint = hint) }
            showToast(if (hint != null) "Login info saved on this device" else "Saved login removed", ToastTone.Info)
        }
    }

    fun submitProblemReport(category: String, description: String, onSuccess: () -> Unit) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val res = accountRepo.submitProblemReport(user.id, category, description)
            res.fold(
                onSuccess = {
                    showToast("Report submitted. Thank you!", ToastTone.Success)
                    onSuccess()
                },
                onFailure = { e -> showToast(e.message ?: "Report failed", ToastTone.Error) }
            )
        }
    }

    fun scheduleAccountDeletion() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            val res = accountRepo.scheduleAccountDeletion(user.id)
            res.fold(
                onSuccess = { whenIso ->
                    showToast("Deletion scheduled for ${whenIso.take(10)}", ToastTone.Warning)
                    signOut()
                },
                onFailure = { e -> showToast(e.message ?: "Could not delete account", ToastTone.Error) }
            )
        }
    }

    fun signOut() {
        val uid = _uiState.value.currentUser?.id
        val tok = _uiState.value.currentToken
        stopPresenceEngine()
        viewModelScope.launch {
            if (uid != null) accountRepo.updatePresence(uid, false)
            if (uid != null && !tok.isNullOrBlank()) accountRepo.revokeSession(uid, tok)
            GoogleSignInHelper.signOutFirebase()
            currentBearerToken = null
            sessionStore.saveBearerToken(null)
            _uiState.update {
                it.copy(
                    currentUser = null,
                    currentProfile = null,
                    currentToken = null,
                    showSettings = false,
                    settingsInitialPage = null,
                    showEditProfile = false,
                    pendingTwoStep = null,
                    pendingVerification = null,
                    selectedTab = LiveConnectTab.Messages
                )
            }
            showToast("Signed out", ToastTone.Info)
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppForeground = inForeground
        val uid = _uiState.value.currentUser?.id ?: return
        if (inForeground) {
            startPresenceEngine(uid)
        } else {
            stopPresenceEngine()
            viewModelScope.launch { accountRepo.updatePresence(uid, false) }
        }
    }

    private fun startPresenceEngine(userId: String) {
        if (!isAppForeground) return
        // Real-time public_profiles listener (never writes inside onSnapshot)
        presenceListener?.remove()
        val fs = FirebaseClient.getFirestore(getApplication())
        if (fs != null && FirebaseAuth.getInstance().currentUser != null) {
            presenceListener = fs.collection(FirestoreCollections.PUBLIC_PROFILES)
                .whereEqualTo("isPublic", true)
                .limit(120)
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    val nowIso = Instant.now().toString()
                    viewModelScope.launch {
                        for (doc in snap.documents) {
                            val id = doc.getString("id") ?: doc.id
                            val username = doc.getString("username")?.lowercase()?.trim() ?: continue
                            if (username.length < 3) continue
                            val lastSeenIso = doc.getTimestamp(
                                "lastSeen",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.toDate()?.toInstant()?.toString() ?: nowIso
                            val updatedIso = doc.getTimestamp(
                                "updatedAt",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.toDate()?.toInstant()?.toString() ?: nowIso
                            val createdIso = doc.getTimestamp(
                                "createdAt",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.toDate()?.toInstant()?.toString() ?: nowIso
                            accountRepo.upsertPublicProfilePresence(
                                id = id,
                                username = username,
                                displayName = doc.getString("displayName").orEmpty().ifBlank { username },
                                avatarUrl = doc.getString("avatarUrl"),
                                bio = doc.getString("bio").orEmpty(),
                                gender = doc.getString("gender"),
                                country = doc.getString("country"),
                                isOnline = doc.getBoolean("isOnline") == true,
                                isVerified = doc.getBoolean("isVerified") == true,
                                isPrivate = doc.getBoolean("isPrivate") == true,
                                lastSeenIso = lastSeenIso,
                                createdAtIso = createdIso,
                                updatedAtIso = updatedIso
                            )
                        }
                        _uiState.update { it.copy(presenceEpoch = it.presenceEpoch + 1L) }
                    }
                }
        }

        // Periodic heartbeat while active/foregrounded
        presenceHeartbeatJob?.cancel()
        presenceHeartbeatJob = viewModelScope.launch {
            while (isActive && isAppForeground) {
                accountRepo.updatePresence(userId, true)
                delay(PresenceFormatter.HEARTBEAT_INTERVAL_MS)
            }
        }

        // 10s stale-heartbeat re-evaluation tick
        presenceTickJob?.cancel()
        presenceTickJob = viewModelScope.launch {
            while (isActive && isAppForeground) {
                delay(PresenceFormatter.EVALUATION_TICK_MS)
                _uiState.update { it.copy(presenceEpoch = it.presenceEpoch + 1L) }
            }
        }
    }

    private fun stopPresenceEngine() {
        presenceListener?.remove()
        presenceListener = null
        presenceHeartbeatJob?.cancel()
        presenceHeartbeatJob = null
        presenceTickJob?.cancel()
        presenceTickJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopPresenceEngine()
    }

    fun refreshFoundationChecks(showToast: Boolean = true) {
        if (_uiState.value.isCheckingStatus) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingStatus = true,
                    status = it.status.copy(
                        sqlite = it.status.sqlite.copy(state = CheckState.Checking),
                        firestore = it.status.firestore.copy(state = CheckState.Checking),
                        backendApi = it.status.backendApi.copy(state = CheckState.Checking)
                    )
                )
            }
            val result = healthRepository.runAllChecks()
            _uiState.update { it.copy(isCheckingStatus = false, status = result) }
            if (showToast) showToast("Foundation checks updated", ToastTone.Info)
        }
    }

    fun showToast(text: String, tone: ToastTone = ToastTone.Info) {
        toastJob?.cancel()
        _uiState.update { it.copy(toast = ToastMessage(text = text, tone = tone)) }
        toastJob = viewModelScope.launch {
            delay(3000L)
            _uiState.update { it.copy(toast = null) }
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _uiState.update { it.copy(toast = null) }
    }
}
