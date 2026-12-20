package com.example.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.PasskeyItem
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.i18n.CountryCatalog
import com.example.ui.auth.CountryPickerModal
import com.example.ui.components.StepUpConfirmModal

/**
 * Account folder — strictly 3 items:
 * 1. Account information
 * 2. Password
 * 3. Passkey
 */
@Composable
fun AccountFolderContent(
    user: UserAccount,
    profile: UserProfile,
    passkeys: List<PasskeyItem>,
    onUpdatePhone: (String) -> Unit,
    onUpdatePassword: (current: String?, newPassword: String) -> Unit,
    onAddPasskey: (String) -> Unit,
    onRenamePasskey: (id: String, name: String) -> Unit,
    onRemovePasskey: (PasskeyItem) -> Unit
) {
    var selectedSection by remember { mutableStateOf<String?>(null) }

    when (selectedSection) {
        "info" -> AccountInfoDetail(
            user = user,
            profile = profile,
            onUpdatePhone = onUpdatePhone,
            onBack = { selectedSection = null }
        )
        "password" -> PasswordDetail(
            user = user,
            onUpdatePassword = onUpdatePassword,
            onBack = { selectedSection = null }
        )
        "passkey" -> PasskeyDetail(
            passkeys = passkeys,
            onAdd = onAddPasskey,
            onRename = onRenamePasskey,
            onRemove = onRemovePasskey,
            onBack = { selectedSection = null }
        )
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsRowCard(
                    icon = Icons.Outlined.Badge,
                    title = "Account information",
                    subtitle = "Email & phone number"
                ) { selectedSection = "info" }
                SettingsRowCard(
                    icon = Icons.Outlined.Lock,
                    title = "Password",
                    subtitle = if (user.hasPassword) "Change password" else "Set password for email login"
                ) { selectedSection = "password" }
                SettingsRowCard(
                    icon = Icons.Outlined.Fingerprint,
                    title = "Passkey",
                    subtitle = "${passkeys.size} registered on this device"
                ) { selectedSection = "passkey" }
            }
        }
    }
}

@Composable
private fun AccountInfoDetail(
    user: UserAccount,
    profile: UserProfile,
    onUpdatePhone: (String) -> Unit,
    onBack: () -> Unit
) {
    var dial by remember { mutableStateOf(CountryCatalog.byName(profile.country ?: "India")) }
    var newPhoneDigits by remember { mutableStateOf("") }
    var showDialPicker by remember { mutableStateOf(false) }
    var showStepUp by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("← Back to Account") }
        OutlinedTextField(
            value = user.email,
            onValueChange = {},
            readOnly = true,
            label = { Text("Email address (read-only)") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = profile.phoneNumber ?: "Not set",
            onValueChange = {},
            readOnly = true,
            label = { Text("Current phone (never shown publicly)") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .height(56.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .clickable { showDialPicker = true }
                    .padding(horizontal = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${dial.flag} ${dial.dialCode}")
                }
            }
            OutlinedTextField(
                value = newPhoneDigits,
                onValueChange = { newPhoneDigits = it.filter(Char::isDigit).take(15) },
                label = { Text("New phone number") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }
        Button(
            onClick = { showStepUp = true },
            enabled = newPhoneDigits.length >= 6,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text("Update phone number")
        }
    }

    if (showDialPicker) {
        CountryPickerModal("Country dial code", { dial = it; showDialPicker = false }, { showDialPicker = false })
    }
    if (showStepUp) {
        StepUpConfirmModal(
            title = "Confirm phone change",
            description = "Confirm your identity to update your phone number to ${dial.dialCode}$newPhoneDigits.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            onConfirm = {
                onUpdatePhone("${dial.dialCode}$newPhoneDigits")
                newPhoneDigits = ""
                showStepUp = false
            },
            onDismiss = { showStepUp = false }
        )
    }
}

@Composable
private fun PasswordDetail(
    user: UserAccount,
    onUpdatePassword: (current: String?, newPassword: String) -> Unit,
    onBack: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }
    var showStepUp by remember { mutableStateOf(false) }

    val valid = next.length >= 8 && next == confirm && (!user.hasPassword || current.isNotBlank())

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("← Back to Account") }
        Text(
            text = if (user.hasPassword) "Change Password" else "Set Password",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = if (user.hasPassword) "After changing, other devices will be logged out automatically."
            else "Add a password so you can also sign in using email or username.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val visual = if (showPw) VisualTransformation.None else PasswordVisualTransformation()
        if (user.hasPassword) {
            OutlinedTextField(
                value = current,
                onValueChange = { current = it },
                label = { Text("Current password") },
                visualTransformation = visual,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = next,
            onValueChange = { next = it },
            label = { Text("New password (min 8 chars)") },
            visualTransformation = visual,
            trailingIcon = {
                IconButton(onClick = { showPw = !showPw }) {
                    Icon(if (showPw) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = null)
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = { Text("Confirm new password") },
            visualTransformation = visual,
            isError = confirm.isNotEmpty() && confirm != next,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                if (user.hasPassword) {
                    onUpdatePassword(current, next)
                    current = ""; next = ""; confirm = ""
                } else {
                    showStepUp = true
                }
            },
            enabled = valid,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(if (user.hasPassword) "Change password" else "Set password")
        }
    }

    if (showStepUp) {
        StepUpConfirmModal(
            title = "Confirm setting password",
            description = "Verify your identity before adding password login to your account.",
            email = user.email,
            isGoogleAccount = user.provider == "google",
            onConfirm = {
                onUpdatePassword(null, next)
                next = ""; confirm = ""
                showStepUp = false
            },
            onDismiss = { showStepUp = false }
        )
    }
}

@Composable
private fun PasskeyDetail(
    passkeys: List<PasskeyItem>,
    onAdd: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onRemove: (PasskeyItem) -> Unit,
    onBack: () -> Unit
) {
    var newLabel by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<PasskeyItem?>(null) }
    var renameText by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("← Back to Account") }
        OutlinedTextField(
            value = newLabel,
            onValueChange = { newLabel = it },
            label = { Text("Passkey label (e.g. Pixel Fingerprint)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onAdd(newLabel); newLabel = "" },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Register Passkey")
        }
        passkeys.forEach { pk ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pk.name, style = MaterialTheme.typography.titleSmall)
                        Text("Added ${pk.createdAt.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { renameTarget = pk; renameText = pk.name }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Rename")
                    }
                    IconButton(onClick = { onRemove(pk) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename passkey") },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = { onRename(target.id, renameText); renameTarget = null }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}
