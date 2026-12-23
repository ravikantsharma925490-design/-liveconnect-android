package com.example.ui.auth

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.PendingSignupVerification
import com.example.data.model.PendingTwoStepChallenge
import com.example.data.model.PendingVerificationMode
import com.example.data.model.SavedLoginHint
import com.example.data.model.SignupFormPayload
import com.example.i18n.LanguageCatalog
import com.example.i18n.t
import com.example.ui.components.BrandLogo
import com.example.ui.components.LegalDocType
import com.example.ui.components.LegalModal
import com.example.ui.legal.TermsAgreementModal
import kotlinx.coroutines.delay

@Composable
fun AuthScreen(
    isBusy: Boolean,
    errorMessage: String?,
    languageCode: String,
    savedLoginHint: SavedLoginHint?,
    onOpenLanguagePicker: () -> Unit,
    onLogin: (identifier: String, password: String) -> Unit,
    onStartSignupFull: (SignupFormPayload) -> Unit,
    onCheckUsername: suspend (String) -> Boolean,
    onSuggestUsername: suspend (String) -> String,
    onForgotPassword: (String) -> Unit,
    onClearSavedHint: () -> Unit,
    onContinueGoogle: (android.content.Context) -> Unit,
    onContinuePasskey: (android.content.Context) -> Unit,
    onClearError: () -> Unit
) {
    val context = LocalContext.current
    var isSignup by remember { mutableStateOf(false) }
    var identifier by remember { mutableStateOf(savedLoginHint?.email ?: "") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var showGoogleAgreement by remember { mutableStateOf(false) }
    var openLegalModal by remember { mutableStateOf<LegalDocType?>(null) }
    val langEntry = LanguageCatalog.byCode(languageCode)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onOpenLanguagePicker() }
                        .testTag("auth_language_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Language,
                            contentDescription = "Select language",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(langEntry.nativeName, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            BrandLogo(size = 76.dp, cornerRadius = 22.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = t("auth.welcome", "Welcome to LiveConnect"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = t("auth.subtitle", "Private real-time chat, video and audio calls."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(22.dp))

            // Saved Login Hint card (when enabled via Security > Save login info)
            if (savedLoginHint != null && !isSignup) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .clickable { onContinueGoogle(context) }
                        .testTag("saved_login_hint_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(savedLoginHint.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                savedLoginHint.username?.let { "@$it · ${savedLoginHint.email}" } ?: savedLoginHint.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("Quick login", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        IconButton(onClick = onClearSavedHint) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove saved account", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Login / Sign up mode toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(4.dp)
                    ) {
                        ModeChip(
                            label = t("auth.login", "Log In"),
                            selected = !isSignup,
                            modifier = Modifier.weight(1f).testTag("auth_mode_login")
                        ) { isSignup = false; onClearError() }
                        ModeChip(
                            label = t("auth.signup", "Create Account"),
                            selected = isSignup,
                            modifier = Modifier.weight(1f).testTag("auth_mode_signup")
                        ) { isSignup = true; onClearError() }
                    }

                    if (isSignup) {
                        SignupInlineForm(
                            isBusy = isBusy,
                            errorMessage = errorMessage,
                            onCheckUsername = onCheckUsername,
                            onSuggestUsername = onSuggestUsername,
                            onSubmit = onStartSignupFull,
                            onClearError = onClearError
                        )
                    } else {
                        OutlinedTextField(
                            value = identifier,
                            onValueChange = { identifier = it; onClearError() },
                            label = { Text(t("auth.identifier", "Email, username or phone")) },
                            leadingIcon = { Icon(Icons.Outlined.AlternateEmail, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("auth_identifier_input")
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; onClearError() },
                            label = { Text(t("auth.password", "Password")) },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.testTag("auth_password_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                onClick = { showForgotDialog = true },
                                modifier = Modifier.testTag("auth_forgot_password_button")
                            ) {
                                Text("Forgot password?", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Button(
                            onClick = { onLogin(identifier, password) },
                            enabled = !isBusy && identifier.isNotBlank() && password.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_submit_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(text = t("auth.login", "Log In"), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "  OR  ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    OutlinedButton(
                        onClick = { showGoogleAgreement = true },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_google_button")
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(t("auth.continue_google", "Continue with Google"))
                    }

                    if (!isSignup) {
                        TextButton(
                            onClick = { onContinuePasskey(context) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_passkey_button")
                        ) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(t("auth.continue_passkey", "Sign in with Passkey"))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { openLegalModal = LegalDocType.Terms },
                    modifier = Modifier.height(48.dp).testTag("auth_terms_link")
                ) {
                    Text("Terms of Use", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { openLegalModal = LegalDocType.PrivacyPolicy },
                    modifier = Modifier.height(48.dp).testTag("auth_privacy_link")
                ) {
                    Text("Privacy Policy", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showGoogleAgreement) {
        TermsAgreementModal(
            onAgreeAndContinue = {
                showGoogleAgreement = false
                onContinueGoogle(context)
            },
            onDismiss = { showGoogleAgreement = false }
        )
    }

    openLegalModal?.let { doc ->
        LegalModal(
            docType = doc,
            onDismiss = { openLegalModal = null }
        )
    }

    if (showForgotDialog) {
        var resetInput by remember { mutableStateOf(identifier.ifBlank { savedLoginHint?.email.orEmpty() }) }
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Reset password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter your email address or saved username to receive a password reset link.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = resetInput,
                        onValueChange = { resetInput = it },
                        label = { Text("Email or username") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("forgot_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showForgotDialog = false
                        onForgotPassword(resetInput)
                    },
                    enabled = resetInput.isNotBlank(),
                    modifier = Modifier.testTag("forgot_password_send_button")
                ) {
                    Text("Send reset link")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun VerifyEmailScreen(
    pending: PendingSignupVerification,
    isBusy: Boolean,
    errorMessage: String?,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onCancel: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    var cooldown by remember { mutableIntStateOf(60) }

    LaunchedEffect(pending.otpId) {
        cooldown = 60
        while (cooldown > 0) {
            delay(1000L)
            cooldown--
        }
    }

    val isLinkMode = pending.mode == PendingVerificationMode.Link

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    Icons.Outlined.MarkEmailRead,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = if (isLinkMode) "Check your email link" else t("auth.verify_title", "Verify your email"),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = if (isLinkMode) {
                        "Daily OTP limit (${pending.dailyLimit}) reached. We switched to email verification link mode for ${pending.email}."
                    } else {
                        "Enter the 6-digit code sent to ${pending.email}. Expires in 10 minutes. (Daily quota: ${pending.dailyCountUsed}/${pending.dailyLimit})"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (!isLinkMode) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6) },
                        label = { Text("6-digit OTP code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("otp_code_input")
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = { onVerify(if (isLinkMode) "link_confirmed" else code) },
                    enabled = !isBusy && (isLinkMode || code.length == 6),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("verify_submit_button")
                ) {
                    Text(if (isLinkMode) "I verified the email link" else "Verify & Continue")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) {
                        Text("Back")
                    }
                    TextButton(
                        onClick = onResend,
                        enabled = cooldown == 0 && !isBusy,
                        modifier = Modifier.height(48.dp).testTag("resend_otp_button")
                    ) {
                        Text(if (cooldown > 0) "Resend in ${cooldown}s" else t("auth.resend", "Resend code"))
                    }
                }
            }
        }
    }
}

@Composable
fun TwoStepChallengeScreen(
    challenge: PendingTwoStepChallenge,
    isBusy: Boolean,
    errorMessage: String?,
    onSubmit: (codeOrPassword: String, useBackupCode: Boolean) -> Unit,
    onResendCode: () -> Unit = {},
    onGoogleReverify: (android.content.Context) -> Unit = {},
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var useBackup by remember { mutableStateOf(false) }
    var cooldown by remember { mutableIntStateOf(60) }

    LaunchedEffect(challenge.challengeId) {
        cooldown = 60
        while (cooldown > 0) {
            delay(1000L)
            cooldown--
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                Text("2-Step Verification", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = if (useBackup) {
                        "Enter one of your single-use backup codes (XXXX-XXXX)."
                    } else when (challenge.method) {
                        "totp" -> "Enter the 6-digit code from your Authenticator app."
                        "password" -> "Enter your account password to finish signing in."
                        else -> "Enter the 6-digit verification code sent to ${challenge.email}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = {
                        Text(
                            if (useBackup) "Backup code"
                            else if (challenge.method == "password") "Password"
                            else "6-digit code"
                        )
                    },
                    visualTransformation = if (!useBackup && challenge.method == "password") PasswordVisualTransformation() else VisualTransformation.None,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("two_step_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { onSubmit(input, useBackup) },
                    enabled = !isBusy && input.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("two_step_verify_button")
                ) {
                    Text("Verify")
                }
                if (challenge.provider == "google") {
                    OutlinedButton(
                        onClick = { onGoogleReverify(context) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("two_step_google_reverify")
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Re-verify with Google")
                    }
                }
                if (!useBackup && challenge.method == "email") {
                    TextButton(
                        onClick = {
                            cooldown = 60
                            onResendCode()
                        },
                        enabled = cooldown == 0 && !isBusy,
                        modifier = Modifier.height(48.dp).testTag("two_step_resend_button")
                    ) {
                        Text(if (cooldown > 0) "Resend code in ${cooldown}s" else "Resend verification code")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) { Text("Cancel") }
                    TextButton(
                        onClick = { useBackup = !useBackup; input = "" },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(if (useBackup) "Use primary method" else "Use backup code")
                    }
                }
            }
        }
    }
}
