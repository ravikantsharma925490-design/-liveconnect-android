package com.example.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.data.model.DeviceSessionItem
import com.example.data.model.SavedLoginHint
import com.example.data.model.SecurityAlertItem
import com.example.data.model.StepUpEmailDispatch
import com.example.data.model.TwoStepState
import com.example.data.model.UserAccount
import com.example.ui.components.StepUpConfirmModal
import com.example.ui.theme.StatusSuccess

/**
 * Security tab:
 * 1. Security alerts (with unread badge & mark all read)
 * 2. Your devices (platform, location, single logout & log out all other devices)
 * 3. 2-step verification (Google / Email OTP / Password / TOTP, gated by StepUpConfirmModal)
 * 4. Save login info
 * 5. Backup codes (10 single-use HMAC-SHA256 hashed codes, gated by StepUpConfirmModal)
 */
@Composable
fun SecurityTabContent(
    user: UserAccount,
    alerts: List<SecurityAlertItem>,
    devices: List<DeviceSessionItem>,
    twoStep: TwoStepState,
    savedLoginHint: SavedLoginHint?,
    pendingTotpSecret: String?,
    generatedBackupCodesOnce: List<String>?,
    onMarkAllAlertsRead: () -> Unit,
    onLogoutDevice: (String) -> Unit,
    onLogoutAllOtherDevices: () -> Unit = {},
    onBeginTotpSetup: () -> Unit,
    onEnableTwoStep: (method: String, totpCode: String?) -> Unit,
    onDisableTwoStep: () -> Unit,
    onToggleSaveLogin: (Boolean) -> Unit,
    onRegenerateBackupCodes: () -> Unit,
    onDismissBackupCodes: () -> Unit,
    onVerifyPassword: (suspend (String) -> Boolean)? = null,
    onVerifyGoogle: (suspend (Context) -> Result<String>)? = null,
    onSendEmailChallenge: (suspend () -> Result<StepUpEmailDispatch>)? = null,
    onVerifyEmailCode: (suspend (String, String) -> Boolean)? = null,
    onVerifyEmailLink: (suspend (String) -> Boolean)? = null,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    var sub by remember { mutableStateOf<String?>(null) }
    var showEnableStepUp by remember { mutableStateOf(false) }
    var showDisableStepUp by remember { mutableStateOf(false) }
    var showRegenStepUp by remember { mutableStateOf(false) }
    var selectedMethod by remember(twoStep.method) { mutableStateOf(twoStep.method) }
    var totpVerifyCode by remember { mutableStateOf("") }

    when (sub) {
        "alerts" -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { sub = null }, modifier = Modifier.height(48.dp)) { Text("← Back") }
                    TextButton(
                        onClick = onMarkAllAlertsRead,
                        enabled = alerts.any { !it.isRead },
                        modifier = Modifier.height(48.dp).testTag("mark_all_alerts_read_button")
                    ) {
                        Text("Mark all read")
                    }
                }
                if (alerts.isEmpty()) {
                    Text("No security alerts yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    alerts.forEach { a ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (a.isRead) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!a.isRead) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(a.title, style = MaterialTheme.typography.titleSmall)
                                    Text(a.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${a.deviceLabel} · ${a.createdAt.take(16).replace('T', ' ')}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        "devices" -> {
            val hasOtherDevices = devices.any { !it.isCurrent }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { sub = null }, modifier = Modifier.height(48.dp)) { Text("← Back") }
                if (hasOtherDevices) {
                    OutlinedButton(
                        onClick = onLogoutAllOtherDevices,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("logout_all_other_devices_button")
                    ) {
                        Text("Log out of all other devices")
                    }
                }
                devices.forEach { d ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(d.deviceName, style = MaterialTheme.typography.titleSmall)
                                    if (d.isCurrent) {
                                        Spacer(Modifier.width(8.dp))
                                        Text("This device", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                                    }
                                }
                                val locationSuffix = if (d.locationLabel.isNotBlank()) " · ${d.locationLabel}" else ""
                                Text(
                                    text = "${d.platform}$locationSuffix · Last active ${d.lastActiveAt.take(16).replace('T', ' ')}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!d.isCurrent) {
                                TextButton(
                                    onClick = { onLogoutDevice(d.token) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Log out", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        "2step" -> {
            val availableMethods = buildList {
                if (user.provider == "google") add("google" to "Google")
                add("email" to "Email OTP")
                if (user.hasPassword) add("password" to "Password")
                add("totp" to "Authenticator")
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { sub = null }, modifier = Modifier.height(48.dp)) { Text("← Back") }
                Text("2-Step Verification", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (twoStep.enabled) "Active (${twoStep.method.uppercase()}). Only you can change or disable it."
                    else "Choose Google, Email OTP, Password, or Authenticator App (TOTP). Fresh identity confirmation is required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableMethods.forEach { (id, label) ->
                        FilterChip(
                            selected = selectedMethod == id,
                            onClick = {
                                selectedMethod = id
                                if (id == "totp" && pendingTotpSecret == null) onBeginTotpSetup()
                            },
                            label = { Text(label) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }

                if (selectedMethod == "totp" && pendingTotpSecret != null) {
                    val otpAuthUri = "otpauth://totp/LiveConnect:${user.email}?secret=$pendingTotpSecret&issuer=LiveConnect"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Manual Authenticator Key (AES-256-GCM encrypted at rest)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(pendingTotpSecret, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("LiveConnect TOTP Secret", pendingTotpSecret))
                                        onShowToast("Authenticator key copied")
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy Key")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("LiveConnect Authenticator URI", otpAuthUri))
                                        onShowToast("otpauth URI copied")
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Copy URI")
                                }
                            }
                            OutlinedTextField(
                                value = totpVerifyCode,
                                onValueChange = { totpVerifyCode = it.filter(Char::isDigit).take(6) },
                                label = { Text("Enter 6-digit code from app") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (twoStep.enabled) {
                    OutlinedButton(
                        onClick = { showDisableStepUp = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("disable_two_step_button")
                    ) {
                        Text("Turn off 2-step verification", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(
                        onClick = { showEnableStepUp = true },
                        enabled = selectedMethod != "totp" || totpVerifyCode.length == 6,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("enable_two_step_button")
                    ) {
                        Text("Turn on 2-step (${selectedMethod.uppercase()})")
                    }
                }
            }
        }
        "backup" -> {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { sub = null }, modifier = Modifier.height(48.dp)) { Text("← Back") }
                Text("Backup Codes", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Unused codes remaining: ${twoStep.unusedBackupCodesCount} of 10. Each code works once only and has no expiry. Only HMAC-SHA256 hashes are stored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { showRegenStepUp = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("regen_backup_codes_button")
                ) {
                    Text("Regenerate 10 backup codes")
                }
            }
        }
        else -> {
            val unread = alerts.count { !it.isRead }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Security alerts",
                    subtitle = if (unread > 0) "$unread unread security event(s)" else "${alerts.size} total events",
                    badgeCount = unread
                ) { sub = "alerts" }
                SettingsRowCard(
                    icon = Icons.Outlined.Devices,
                    title = "Your devices",
                    subtitle = "${devices.size} active signed-in session(s)"
                ) { sub = "devices" }
                SettingsRowCard(
                    icon = Icons.Outlined.Security,
                    title = "2-step verification",
                    subtitle = if (twoStep.enabled) "On · ${twoStep.method.uppercase()}" else "Off"
                ) { sub = "2step" }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save login info", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (savedLoginHint != null) "Saved: ${savedLoginHint.email}" else "Remember this Gmail for quick login",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = savedLoginHint != null,
                            onCheckedChange = onToggleSaveLogin
                        )
                    }
                }
                SettingsRowCard(
                    icon = Icons.Outlined.Key,
                    title = "Backup codes",
                    subtitle = "${twoStep.unusedBackupCodesCount} unused single-use codes"
                ) { sub = "backup" }
            }
        }
    }

    if (showEnableStepUp) {
        StepUpConfirmModal(
            title = "Enable 2-Step Verification",
            description = "Confirm your identity to protect logins with ${selectedMethod.uppercase()} 2-step verification.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            hasPassword = user.hasPassword,
            confirmLabel = "Enable 2-Step",
            onVerifyPassword = onVerifyPassword,
            onVerifyGoogle = onVerifyGoogle,
            onSendEmailChallenge = onSendEmailChallenge,
            onVerifyEmailCode = onVerifyEmailCode,
            onVerifyEmailLink = onVerifyEmailLink,
            onConfirm = {
                onEnableTwoStep(selectedMethod, totpVerifyCode)
                totpVerifyCode = ""
                showEnableStepUp = false
            },
            onDismiss = { showEnableStepUp = false }
        )
    }

    if (showDisableStepUp) {
        StepUpConfirmModal(
            title = "Turn off 2-Step Verification",
            description = "Confirm your identity before turning off 2-step protection.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            hasPassword = user.hasPassword,
            isDestructive = true,
            confirmLabel = "Turn Off",
            onVerifyPassword = onVerifyPassword,
            onVerifyGoogle = onVerifyGoogle,
            onSendEmailChallenge = onSendEmailChallenge,
            onVerifyEmailCode = onVerifyEmailCode,
            onVerifyEmailLink = onVerifyEmailLink,
            onConfirm = { onDisableTwoStep(); showDisableStepUp = false },
            onDismiss = { showDisableStepUp = false }
        )
    }

    if (showRegenStepUp) {
        StepUpConfirmModal(
            title = "Regenerate backup codes",
            description = "Previous backup codes will immediately stop working.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            hasPassword = user.hasPassword,
            confirmLabel = "Regenerate",
            onVerifyPassword = onVerifyPassword,
            onVerifyGoogle = onVerifyGoogle,
            onSendEmailChallenge = onSendEmailChallenge,
            onVerifyEmailCode = onVerifyEmailCode,
            onVerifyEmailLink = onVerifyEmailLink,
            onConfirm = { onRegenerateBackupCodes(); showRegenStepUp = false },
            onDismiss = { showRegenStepUp = false }
        )
    }

    generatedBackupCodesOnce?.let { codes ->
        val joined = codes.joinToString("\n")
        AlertDialog(
            onDismissRequest = onDismissBackupCodes,
            title = { Text("Save these 10 backup codes") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Shown once only. Store them somewhere safe.", style = MaterialTheme.typography.bodySmall)
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text(joined, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(12.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("LiveConnect Backup Codes", joined))
                                onShowToast("Copied backup codes")
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "LiveConnect Backup Codes:\n$joined")
                                }
                                context.startActivity(Intent.createChooser(intent, "Export Backup Codes"))
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismissBackupCodes, modifier = Modifier.height(48.dp)) { Text("I saved them") }
            }
        )
    }
}
