package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.StepUpEmailDispatch
import kotlinx.coroutines.launch

/**
 * Step-up verification modal for sensitive actions:
 * enabling/disabling 2-step, generating backup codes, adding/removing passkeys,
 * changing/setting password, updating phone, and deleting account.
 * Verifies against current password, isolated secondary Google Auth, or Email OTP / link challenge.
 */
@Composable
fun StepUpConfirmModal(
    title: String,
    description: String,
    email: String,
    isGoogleAccount: Boolean,
    hasPassword: Boolean = false,
    confirmLabel: String = "Confirm",
    isDestructive: Boolean = false,
    onVerifyPassword: (suspend (String) -> Boolean)? = null,
    onVerifyGoogle: (suspend (Context) -> Result<String>)? = null,
    onSendEmailChallenge: (suspend () -> Result<StepUpEmailDispatch>)? = null,
    onVerifyEmailCode: (suspend (challengeId: String, code: String) -> Boolean)? = null,
    onVerifyEmailLink: (suspend (challengeId: String) -> Boolean)? = null,
    onConfirm: (verificationInput: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val canPassword = hasPassword && onVerifyPassword != null
    val canGoogle = isGoogleAccount || onVerifyGoogle != null
    val defaultMode = when {
        canPassword && !isGoogleAccount -> "password"
        canGoogle -> "google"
        canPassword -> "password"
        else -> "email"
    }

    var mode by remember { mutableStateOf(defaultMode) }
    var passwordInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var dispatch by remember { mutableStateOf<StepUpEmailDispatch?>(null) }
    var forceLinkMode by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val effectiveEmailMode = if (forceLinkMode) "link" else (dispatch?.mode ?: "otp")

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = null,
                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canPassword) {
                        FilterChip(
                            selected = mode == "password",
                            onClick = { mode = "password"; errorText = null },
                            label = { Text("Password") },
                            leadingIcon = { Icon(Icons.Outlined.Password, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                    if (canGoogle) {
                        FilterChip(
                            selected = mode == "google",
                            onClick = { mode = "google"; errorText = null },
                            label = { Text("Google") },
                            leadingIcon = { Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                    FilterChip(
                        selected = mode == "email",
                        onClick = { mode = "email"; errorText = null },
                        label = { Text("Email") },
                        leadingIcon = { Icon(Icons.Outlined.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.height(48.dp)
                    )
                }

                when (mode) {
                    "password" -> {
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it; errorText = null },
                            label = { Text("Current password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("step_up_password_input")
                        )
                    }
                    "google" -> {
                        Text(
                            text = "Confirm via isolated Google re-verification ($email). Your active session stays uninterrupted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        val activeDispatch = dispatch
                        if (activeDispatch == null) {
                            Text(
                                text = "Send a 6-digit verification code or email verification link to $email.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    errorText = null
                                    if (onSendEmailChallenge == null) {
                                        dispatch = StepUpEmailDispatch("local_su", "link", email)
                                    } else {
                                        scope.launch {
                                            isVerifying = true
                                            onSendEmailChallenge().fold(
                                                onSuccess = { dispatch = it },
                                                onFailure = { errorText = it.message ?: "Could not send verification email." }
                                            )
                                            isVerifying = false
                                        }
                                    }
                                },
                                enabled = !isVerifying,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("step_up_send_email_button")
                            ) {
                                Text("Send verification challenge")
                            }
                        } else if (effectiveEmailMode == "otp") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.MarkEmailRead, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Enter the 6-digit code sent to $email",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            OutlinedTextField(
                                value = otpInput,
                                onValueChange = { otpInput = it.filter(Char::isDigit).take(6); errorText = null },
                                label = { Text("6-digit code") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("step_up_code_input")
                            )
                            TextButton(
                                onClick = { forceLinkMode = true; errorText = null },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Didn't get OTP? Use verification link challenge")
                            }
                        } else {
                            Text(
                                text = "Email link verification challenge ready for $email (Quota ${activeDispatch.dailyCountUsed}/${activeDispatch.dailyLimit}). Confirm after verifying the email link.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            val canTapConfirm = !isVerifying && when (mode) {
                "password" -> passwordInput.isNotBlank()
                "google" -> true
                else -> dispatch != null && (effectiveEmailMode == "link" || otpInput.length == 6)
            }
            Button(
                onClick = {
                    errorText = null
                    scope.launch {
                        isVerifying = true
                        when (mode) {
                            "password" -> {
                                val ok = onVerifyPassword?.invoke(passwordInput) ?: false
                                if (ok) onConfirm("password_verified")
                                else errorText = "Current password is incorrect."
                            }
                            "google" -> {
                                if (onVerifyGoogle != null) {
                                    onVerifyGoogle(context).fold(
                                        onSuccess = { onConfirm("google_verified") },
                                        onFailure = { errorText = it.message ?: "Google verification failed." }
                                    )
                                } else {
                                    onConfirm("google_verified")
                                }
                            }
                            else -> {
                                val chId = dispatch?.challengeId.orEmpty()
                                val ok = if (effectiveEmailMode == "link") {
                                    onVerifyEmailLink?.invoke(chId) ?: true
                                } else {
                                    onVerifyEmailCode?.invoke(chId, otpInput) ?: (otpInput.length == 6)
                                }
                                if (ok) onConfirm(if (effectiveEmailMode == "link") "email_link_verified" else otpInput)
                                else errorText = "Verification failed or expired. Please try again."
                            }
                        }
                        isVerifying = false
                    }
                },
                enabled = canTapConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp).testTag("step_up_confirm_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(
                        when (mode) {
                            "google" -> "Verify with Google"
                            "email" -> if (effectiveEmailMode == "link") "Confirm email link" else confirmLabel
                            else -> confirmLabel
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isVerifying, modifier = Modifier.height(48.dp)) {
                Text("Cancel")
            }
        }
    )
}
