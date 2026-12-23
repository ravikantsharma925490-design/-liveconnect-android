package com.example.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PermDeviceInformation
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.AccountModerationStatus
import com.example.data.model.AccountStatusBundle
import com.example.data.model.AdminRole
import com.example.data.model.BlockedUserItem
import com.example.data.model.NotificationSettings
import com.example.data.model.OfficialSocialHandle
import com.example.data.model.PasskeyItem
import com.example.data.model.StepUpEmailDispatch
import com.example.data.model.SupportTicketItem
import com.example.i18n.LanguageCatalog
import com.example.i18n.t
import com.example.ui.components.LegalDocType
import com.example.ui.components.LegalModal
import com.example.ui.components.StepUpConfirmModal
import com.example.ui.legal.PrivacyPolicyScreen
import com.example.ui.legal.TermsConditionsScreen
import com.example.ui.moderation.AccountStatusAndStrikesPane
import com.example.ui.moderation.HelpCenterPane
import com.example.ui.notifications.NotificationSettingsPane
import com.example.ui.screens.FoundationUiState
import com.example.ui.social.BlockedUsersPane
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

/**
 * Settings & Account Security Center.
 */
@Composable
fun SettingsScreen(
    state: FoundationUiState,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onUpdatePrivacy: (Boolean, Boolean, Boolean) -> Unit,
    onUpdatePhone: (String) -> Unit,
    onUpdatePassword: (String?, String) -> Unit,
    onAddPasskey: (Context, String) -> Unit,
    onRenamePasskey: (String, String) -> Unit,
    onRemovePasskey: (PasskeyItem) -> Unit,
    onMarkAllAlertsRead: () -> Unit,
    onLogoutDevice: (String) -> Unit,
    onLogoutAllOtherDevices: () -> Unit = {},
    onBeginTotpSetup: () -> Unit,
    onEnableTwoStep: (String, String?) -> Unit,
    onDisableTwoStep: () -> Unit,
    onToggleSaveLogin: (Boolean) -> Unit,
    onRegenerateBackupCodes: () -> Unit,
    onDismissBackupCodes: () -> Unit,
    onSubmitReport: (category: String, description: String, onSuccess: () -> Unit) -> Unit,
    onDeleteAccount: () -> Unit,
    onSignOut: () -> Unit,
    onShowToast: (String) -> Unit,
    onVerifyPassword: (suspend (String) -> Boolean)? = null,
    onVerifyGoogle: (suspend (Context) -> Result<String>)? = null,
    onSendEmailChallenge: (suspend () -> Result<StepUpEmailDispatch>)? = null,
    onVerifyEmailCode: (suspend (String, String) -> Boolean)? = null,
    onVerifyEmailLink: (suspend (String) -> Boolean)? = null,
    onOpenEditProfile: () -> Unit = {},
    onOpenVerification: () -> Unit = {},
    blockedUsers: List<BlockedUserItem> = emptyList(),
    onUnblockUser: (String) -> Unit = {},
    onSwitchedToPublic: () -> Unit = {},
    currentBubbleStyleName: String = "Default",
    onOpenBubblePicker: () -> Unit = {},
    notificationSettings: NotificationSettings = NotificationSettings(),
    onUpdateNotificationSettings: (NotificationSettings) -> Unit = {},
    myModeration: AccountModerationStatus = AccountModerationStatus(),
    accountStatusBundle: AccountStatusBundle = AccountStatusBundle(moderation = myModeration),
    warningThreshold: Int = 3,
    isExportingData: Boolean = false,
    myTickets: List<SupportTicketItem> = emptyList(),
    onSubmitAppeal: (String, () -> Unit) -> Unit = { _, _ -> },
    onOpenAppealFlow: () -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    onExportData: () -> Unit = {},
    onDeactivateAccount: () -> Unit = {},
    onCreateSupportTicket: (String, String, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    onReplySupportTicket: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onCloseSupportTicket: (String) -> Unit = {},
    adminAvailableRole: AdminRole = AdminRole.NONE,
    onOpenAdminPanel: () -> Unit = {},
    officialSocialHandles: List<OfficialSocialHandle> = emptyList(),
    onOpenSupportTickets: (String?) -> Unit = {},
    initialPage: String? = null
) {
    val user = state.currentUser ?: return
    val profile = state.currentProfile ?: return
    var activePage by remember(initialPage) { mutableStateOf(initialPage) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showDeleteStepUp by remember { mutableStateOf(false) }
    var legalDoc by remember { mutableStateOf<LegalDocType?>(null) }
    var fullLegalDoc by remember { mutableStateOf<LegalDocType?>(null) }
    val unreadSecurityAlerts = state.securityAlerts.count { !it.isRead }

    BackHandler {
        when {
            fullLegalDoc != null -> fullLegalDoc = null
            activePage != null -> activePage = null
            else -> onBack()
        }
    }

    when (fullLegalDoc) {
        LegalDocType.Terms -> {
            TermsConditionsScreen(
                onBack = { fullLegalDoc = null },
                onContactSupport = {
                    fullLegalDoc = null
                    onOpenSupportTickets("support")
                }
            )
            return
        }
        LegalDocType.PrivacyPolicy -> {
            PrivacyPolicyScreen(
                onBack = { fullLegalDoc = null },
                onContactSupport = {
                    fullLegalDoc = null
                    onOpenSupportTickets("support")
                }
            )
            return
        }
        null -> Unit
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (activePage != null) activePage = null else onBack() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = when (activePage) {
                    "account" -> t("settings.account", "Account")
                    "security" -> t("settings.security", "Security")
                    "notifications" -> t("settings.notifications", "Notifications")
                    "privacy" -> t("settings.privacy", "Privacy")
                    "blocked" -> t("settings.blocked", "Blocked Accounts")
                    "permissions" -> t("settings.permissions", "Device Permissions")
                    "status" -> t("settings.status", "Account Status & Strikes")
                    "help" -> t("settings.help", "Help Center & Legal")
                    "delete" -> t("settings.delete", "Delete Account")
                    else -> t("settings.title", "Settings")
                },
                style = MaterialTheme.typography.titleLarge
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (activePage) {
                    "account" -> AccountFolderContent(
                        user = user,
                        profile = profile,
                        passkeys = state.passkeys,
                        onUpdatePhone = onUpdatePhone,
                        onUpdatePassword = onUpdatePassword,
                        onAddPasskey = onAddPasskey,
                        onRenamePasskey = onRenamePasskey,
                        onRemovePasskey = onRemovePasskey,
                        onOpenEditProfile = onOpenEditProfile,
                        onOpenVerification = onOpenVerification,
                        onVerifyPassword = onVerifyPassword,
                        onVerifyGoogle = onVerifyGoogle,
                        onSendEmailChallenge = onSendEmailChallenge,
                        onVerifyEmailCode = onVerifyEmailCode,
                        onVerifyEmailLink = onVerifyEmailLink
                    )
                    "security" -> SecurityTabContent(
                        user = user,
                        alerts = state.securityAlerts,
                        devices = state.devices,
                        twoStep = state.twoStep,
                        savedLoginHint = state.savedLoginHint,
                        pendingTotpSecret = state.pendingTotpSecret,
                        generatedBackupCodesOnce = state.generatedBackupCodesOnce,
                        onMarkAllAlertsRead = onMarkAllAlertsRead,
                        onLogoutDevice = onLogoutDevice,
                        onLogoutAllOtherDevices = onLogoutAllOtherDevices,
                        onBeginTotpSetup = onBeginTotpSetup,
                        onEnableTwoStep = onEnableTwoStep,
                        onDisableTwoStep = onDisableTwoStep,
                        onToggleSaveLogin = onToggleSaveLogin,
                        onRegenerateBackupCodes = onRegenerateBackupCodes,
                        onDismissBackupCodes = onDismissBackupCodes,
                        onVerifyPassword = onVerifyPassword,
                        onVerifyGoogle = onVerifyGoogle,
                        onSendEmailChallenge = onSendEmailChallenge,
                        onVerifyEmailCode = onVerifyEmailCode,
                        onVerifyEmailLink = onVerifyEmailLink,
                        onShowToast = onShowToast
                    )
                    "notifications" -> NotificationSettingsPane(
                        settings = notificationSettings,
                        onChange = onUpdateNotificationSettings
                    )
                    "blocked" -> BlockedUsersPane(
                        blockedUsers = blockedUsers,
                        onUnblock = onUnblockUser
                    )
                    "privacy" -> {
                        var isPrivate by remember(profile.isPrivate) { mutableStateOf(profile.isPrivate) }
                        var findFriends by remember(profile.findFriendsEnabled) { mutableStateOf(profile.findFriendsEnabled) }
                        var useLocation by remember(profile.useMyLocation) { mutableStateOf(profile.useMyLocation) }
                        ToggleRow("Private account", "Approve follow requests manually", isPrivate) { nextPrivate ->
                            val wasPrivate = isPrivate
                            isPrivate = nextPrivate
                            onUpdatePrivacy(isPrivate, findFriends, useLocation)
                            if (wasPrivate && !nextPrivate) onSwitchedToPublic()
                        }
                        ToggleRow("Find Friends", "Appear in suggestions and discovery", findFriends) {
                            findFriends = it; onUpdatePrivacy(isPrivate, findFriends, useLocation)
                        }
                        ToggleRow("Use my location", "Optional location sharing for nearby features", useLocation) {
                            useLocation = it; onUpdatePrivacy(isPrivate, findFriends, useLocation)
                        }
                    }
                    "permissions" -> DevicePermissionsPane(onShowToast = onShowToast)
                    "status" -> AccountStatusAndStrikesPane(
                        moderation = myModeration,
                        bundle = accountStatusBundle,
                        warningThreshold = warningThreshold,
                        isExportingData = isExportingData,
                        onSubmitAppeal = onSubmitAppeal,
                        onOpenAppealFlow = onOpenAppealFlow,
                        onOpenTemplates = onOpenTemplates,
                        onExportData = onExportData,
                        onDeactivateAccount = onDeactivateAccount
                    )
                    "help" -> HelpCenterPane(
                        tickets = myTickets,
                        officialSocialHandles = officialSocialHandles,
                        onOpenPrivacy = { fullLegalDoc = LegalDocType.PrivacyPolicy },
                        onOpenTerms = { fullLegalDoc = LegalDocType.Terms },
                        onOpenSupportTickets = onOpenSupportTickets,
                        onSubmitProblemReport = onSubmitReport,
                        onShowToast = onShowToast
                    )
                    "delete" -> {
                        var deleteConfirmText by remember(activePage) { mutableStateOf("") }
                        val canProceedDelete = deleteConfirmText.trim() == "DELETE"
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Delete LiveConnect Account", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                Text(
                                    "How account deletion works:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "1. Type DELETE below to unlock verification.\n" +
                                        "2. Confirm your identity using password, Google, or email.\n" +
                                        "3. Your account is deactivated immediately, active sessions are revoked, and permanent data removal is scheduled after 30 days.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = deleteConfirmText,
                                    onValueChange = { deleteConfirmText = it },
                                    label = { Text("Type DELETE to confirm") },
                                    placeholder = { Text("DELETE") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("delete_account_confirm_input")
                                )
                                Button(
                                    onClick = { showDeleteStepUp = true },
                                    enabled = canProceedDelete,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("confirm_delete_account_button")
                                ) {
                                    Text("Confirm & schedule deletion")
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Manual / Web Deletion Request", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "If you cannot complete automatic deletion or are requesting on behalf of an inaccessible session, submit an account deletion ticket. Requests are manually processed within 24–48 hours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { onOpenSupportTickets("account_deletion") },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_delete_support_button")
                                ) {
                                    Text("Submit deletion support request")
                                }
                            }
                        }
                    }
                    else -> {
                        SettingsRowCard(Icons.Outlined.ManageAccounts, t("settings.account", "Account"), "Edit profile, Verification, Info, Password, Passkey") { activePage = "account" }
                        SettingsRowCard(
                            icon = Icons.Outlined.Security,
                            title = t("settings.security", "Security"),
                            subtitle = "Alerts, Devices, 2-Step, Save login, Backup codes",
                            badgeCount = unreadSecurityAlerts
                        ) { activePage = "security" }
                        SettingsRowCard(Icons.Outlined.Notifications, t("settings.notifications", "Notifications"), "Alerts, sounds, mute & DND") { activePage = "notifications" }
                        SettingsRowCard(Icons.Outlined.Lock, t("settings.privacy", "Privacy"), if (profile.isPrivate) "Private account" else "Public account") { activePage = "privacy" }
                        ToggleRow(t("settings.appearance", "Appearance & Theme"), if (state.isDarkTheme) "Dark mode (#03050c)" else "Light mode", state.isDarkTheme) { onToggleTheme() }
                        SettingsRowCard(Icons.Outlined.Language, t("settings.language", "App Language"), LanguageCatalog.byCode(state.languageCode).nativeName) { onOpenLanguagePicker() }
                        SettingsRowCard(Icons.Outlined.BubbleChart, t("settings.bubble", "Chat Bubble"), "Current: $currentBubbleStyleName") { onOpenBubblePicker() }
                        SettingsRowCard(Icons.Outlined.Block, t("settings.blocked", "Blocked Accounts"), "Manage and unblock restricted users (${blockedUsers.size})") { activePage = "blocked" }
                        SettingsRowCard(Icons.Outlined.PermDeviceInformation, t("settings.permissions", "Device Permissions"), "Camera, Microphone, Location, Contacts") { activePage = "permissions" }
                        SettingsRowCard(Icons.Outlined.Shield, t("settings.status", "Account Status & Strikes"), "Status: ${myModeration.status} · Strikes: ${myModeration.strikeCount}") { activePage = "status" }
                        SettingsRowCard(Icons.Outlined.HelpOutline, t("settings.help", "Help Center & Legal"), "Support tickets, Privacy & Terms") { activePage = "help" }
                        if (adminAvailableRole != AdminRole.NONE) {
                            SettingsRowCard(
                                Icons.Outlined.AdminPanelSettings,
                                "Admin Panel",
                                "Role: ${adminAvailableRole.label} · 6-digit PIN required"
                            ) { onOpenAdminPanel() }
                        }
                        SettingsRowCard(Icons.Outlined.DeleteForever, t("settings.delete", "Delete Account"), "30-day recovery window", isDestructive = true) { activePage = "delete" }
                        SettingsRowCard(Icons.Outlined.Logout, t("settings.logout", "Log Out"), "Sign out of this device", isDestructive = true) { showLogoutConfirm = true }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("Log out?") },
            text = { Text("Are you sure you want to sign out?") },
            confirmButton = {
                Button(
                    onClick = { showLogoutConfirm = false; onSignOut() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp)
                ) { Text("Log Out") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }, modifier = Modifier.height(48.dp)) { Text("Cancel") }
            }
        )
    }

    if (showDeleteStepUp) {
        StepUpConfirmModal(
            title = "Schedule account deletion",
            description = "Confirm your identity to deactivate your account and schedule permanent deletion in 30 days.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            hasPassword = user.hasPassword,
            isDestructive = true,
            confirmLabel = "Delete Account",
            onVerifyPassword = onVerifyPassword,
            onVerifyGoogle = onVerifyGoogle,
            onSendEmailChallenge = onSendEmailChallenge,
            onVerifyEmailCode = onVerifyEmailCode,
            onVerifyEmailLink = onVerifyEmailLink,
            onConfirm = { showDeleteStepUp = false; onDeleteAccount() },
            onDismiss = { showDeleteStepUp = false }
        )
    }

    legalDoc?.let {
        LegalModal(
            docType = it,
            onDismiss = { legalDoc = null },
            onOpenFullTerms = { legalDoc = null; fullLegalDoc = LegalDocType.Terms },
            onOpenFullPrivacy = { legalDoc = null; fullLegalDoc = LegalDocType.PrivacyPolicy },
            onContactSupport = { legalDoc = null; onOpenSupportTickets("support") }
        )
    }
}

@Composable
fun SettingsRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructive: Boolean = false,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = if (isDestructive) tint else MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badgeCount > 0) {
                Badge(containerColor = MaterialTheme.colorScheme.error) {
                    Text(badgeCount.coerceAtMost(99).toString())
                }
                Spacer(Modifier.width(8.dp))
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun DevicePermissionsPane(onShowToast: (String) -> Unit) {
    val context = LocalContext.current
    var micGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var camGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var locGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) }
    var contactsGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it; onShowToast(if (it) "Microphone granted" else "Microphone denied") }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camGranted = it; onShowToast(if (it) "Camera granted" else "Camera denied") }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { locGranted = it }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contactsGranted = it }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PermissionRow("Microphone", if (micGranted) "Ready for audio test" else "Permission needed", micGranted) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        PermissionRow("Camera", if (camGranted) "Ready for video test" else "Permission needed", camGranted) { camLauncher.launch(Manifest.permission.CAMERA) }
        PermissionRow("Location", if (locGranted) "Granted" else "Not granted", locGranted) { locLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
        PermissionRow("Contacts", if (contactsGranted) "Granted" else "Not granted", contactsGranted) { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
    }
}

@Composable
private fun PermissionRow(label: String, detail: String, granted: Boolean, onRequest: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = if (granted) StatusSuccess else StatusWarning)
            }
            OutlinedButton(onClick = onRequest, modifier = Modifier.height(48.dp)) {
                Text(if (granted) "Test" else "Allow")
            }
        }
    }
}
