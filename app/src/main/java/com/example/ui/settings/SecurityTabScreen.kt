package com.example.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.data.model.DeviceSessionItem
import com.example.data.model.SavedLoginHint
import com.example.data.model.SecurityAlertItem
import com.example.data.model.TwoStepState
import com.example.data.model.UserAccount
import com.example.ui.components.StepUpConfirmModal
import com.example.ui.theme.StatusSuccess

/**
 * Security tab — strictly 5 items:
 * 1. Security alerts
 * 2. Your devices
 * 3. 2-step verification
 * 4. Save login info
 * 5. Backup codes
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
    onBeginTotpSetup: () -> Unit,
    onEnableTwoStep: (method: String, totpCode: String?) -> Unit,
    onDisableTwoStep: () -> Unit,
    onToggleSaveLogin: (Boolean) -> Unit,
    onRegenerateBackupCodes: () -> Unit,
    onDismissBackupCodes: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    var sub by remember { mutableStateOf<String?>(null) }
    var showDisableStepUp by remember { mutableStateOf(false) }
    var showRegenStepUp by remember { mutableStateOf(false) }
    var selectedMethod by remember { mutableStateOf(twoStep.method) }
    var totpVerifyCode by remember { mutableStateOf("") }

    when (sub) {
        "alerts" -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { sub = null }) { Text("← Back") }
                    TextButton(onClick = onMarkAllAlertsRead) { Text("Mark all read") }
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { sub = null }) { Text("← Back") }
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
                                Text("Last active: ${d.lastActiveAt.take(16).replace('T', ' ')}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!d.isCurrent) {
                                TextButton(onClick = { onLogoutDevice(d.token) }) {
                                    Text("Log out", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        "2step" -> {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { sub = null }) { Text("← Back") }
                Text("2-Step Verification", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (twoStep.enabled) "Active (${twoStep.method.uppercase()}). Only you can turn it off."
                    else "Choose Email OTP, Password, or Authenticator App (TOTP). Turning on/off requires confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("email" to "Email OTP", "password" to "Password", "totp" to "Authenticator").forEach { (id, label) ->
                        OutlinedButton(
                            onClick = {
                                selectedMethod = id
                                if (id == "totp" && pendingTotpSecret == null) onBeginTotpSetup()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (selectedMethod == "totp" && pendingTotpSecret != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Manual Authenticator Key (AES-256-GCM encrypted at rest)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(pendingTotpSecret, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall)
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
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Turn off 2-step verification", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(
                        onClick = { onEnableTwoStep(selectedMethod, totpVerifyCode) },
                        enabled = selectedMethod != "totp" || totpVerifyCode.length == 6,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Turn on 2-step (${selectedMethod.uppercase()})")
                    }
                }
            }
        }
        "backup" -> {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { sub = null }) { Text("← Back") }
                Text("Backup Codes", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Unused codes remaining: ${twoStep.unusedBackupCodesCount} of 10. Each code works once only and has no expiry. Only HMAC-SHA256 hashes are stored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { showRegenStepUp = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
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
                    subtitle = if (unread > 0) "$unread unread events" else "${alerts.size} total events"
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

    if (showDisableStepUp) {
        StepUpConfirmModal(
            title = "Turn off 2-Step Verification",
            description = "Confirm with Google or Email OTP before turning off 2-step protection.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            isDestructive = true,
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
                        OutlinedButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("LiveConnect Backup Codes", joined))
                            onShowToast("Copied backup codes")
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        OutlinedButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "LiveConnect Backup Codes:\n$joined")
                            }
                            context.startActivity(Intent.createChooser(intent, "Export Backup Codes"))
                        }) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismissBackupCodes) { Text("I saved them") }
            }
        )
    }
}
