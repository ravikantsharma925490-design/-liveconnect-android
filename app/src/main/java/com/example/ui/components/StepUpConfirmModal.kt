package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * Reusable step-up verification modal for sensitive actions:
 * change phone, set password, turn 2-step off, regenerate backup codes, delete account.
 * Confirms via Google re-login or Email OTP (no OTP sent when Google is used).
 */
@Composable
fun StepUpConfirmModal(
    title: String,
    description: String,
    email: String,
    isGoogleAccount: Boolean,
    confirmLabel: String = "Confirm",
    isDestructive: Boolean = false,
    onGoogleConfirm: (() -> Unit)? = null,
    onConfirm: (verificationInput: String) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf(if (isGoogleAccount) "google" else "otp") }
    var otpInput by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { mode = "google" },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Google", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { mode = "otp" },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Email OTP", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (mode == "google") {
                    Text(
                        text = "Re-authenticate with your Gmail ($email) to confirm directly. No OTP email will be sent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.MarkEmailRead,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (otpSent) "Enter the 6-digit code sent to $email" else "Send a 6-digit code to $email",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (!otpSent) {
                        TextButton(onClick = { otpSent = true }) {
                            Text("Send verification code")
                        }
                    } else {
                        OutlinedTextField(
                            value = otpInput,
                            onValueChange = { otpInput = it.filter(Char::isDigit).take(6) },
                            label = { Text("6-digit code") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("step_up_code_input")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (mode == "google") {
                        onGoogleConfirm?.invoke() ?: onConfirm("google_verified")
                    } else {
                        onConfirm(otpInput)
                    }
                },
                enabled = mode == "google" || otpInput.length == 6,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp).testTag("step_up_confirm_button")
            ) {
                Text(if (mode == "google") "Confirm with Google" else confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Cancel")
            }
        }
    )
}
