package com.example.ui.auth

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.SignupFormPayload
import com.example.i18n.CountryCatalog
import com.example.ui.components.LegalDocType
import com.example.ui.components.LegalModal
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single inline Sign Up form collecting all required account & profile fields,
 * live username availability check + suggestion button, zero-permission photo picker,
 * 18+ confirmation checkbox, and Terms & Privacy Policy review modal before submitting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignupInlineForm(
    isBusy: Boolean,
    errorMessage: String?,
    onCheckUsername: suspend (String) -> Boolean,
    onSuggestUsername: suspend (String) -> String,
    onSubmit: (SignupFormPayload) -> Unit,
    onClearError: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("India") }
    var dialCountry by remember { mutableStateOf(CountryCatalog.byName(country)) }
    var phoneDigits by remember { mutableStateOf("") }
    var ageText by remember { mutableStateOf("") }
    var ageConfirmed by remember { mutableStateOf(false) }
    var gender by remember { mutableStateOf("Prefer not to say") }
    var bio by remember { mutableStateOf("Hey there! I am using LiveConnect.") }
    var avatarUri by remember { mutableStateOf<String?>(null) }

    var usernameAvailable by remember { mutableStateOf<Boolean?>(null) }
    var isSuggesting by remember { mutableStateOf(false) }
    var showCountrySheet by remember { mutableStateOf(false) }
    var showDialSheet by remember { mutableStateOf(false) }
    var genderExpanded by remember { mutableStateOf(false) }
    var showAgreementModal by remember { mutableStateOf(false) }
    var legalDoc by remember { mutableStateOf<LegalDocType?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) avatarUri = uri.toString() }

    LaunchedEffect(username) {
        val clean = username.trim().lowercase()
        if (!clean.matches(Regex("^[a-z0-9_]{3,32}$"))) {
            usernameAvailable = null
        } else {
            delay(250L)
            usernameAvailable = onCheckUsername(clean)
        }
    }

    val ageValue = ageText.toIntOrNull()
    val fullPhone = "${dialCountry.dialCode}$phoneDigits"
    val isFormValid = email.trim().contains("@") && email.trim().contains(".") &&
        password.length >= 8 &&
        displayName.isNotBlank() &&
        username.trim().lowercase().matches(Regex("^[a-z0-9_]{3,32}$")) &&
        usernameAvailable != false &&
        country.isNotBlank() &&
        phoneDigits.length >= 6 &&
        (ageValue ?: 0) >= 18 &&
        ageConfirmed &&
        gender.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Optional profile photo (Android Photo Picker — no storage permission needed)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                    .clickable {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    .testTag("signup_avatar_picker"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (avatarUri != null) Icons.Outlined.CheckCircle else Icons.Outlined.AddAPhoto,
                    contentDescription = "Choose profile photo",
                    tint = if (avatarUri != null) StatusSuccess else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (avatarUri != null) "Photo selected" else "Profile photo (optional)",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Tap to choose from gallery",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (avatarUri != null) {
                TextButton(onClick = { avatarUri = null }) { Text("Clear") }
            }
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it; onClearError() },
            label = { Text("Email address *") },
            leadingIcon = { Icon(Icons.Outlined.AlternateEmail, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("signup_email_input")
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it; onClearError() },
            label = { Text("Password (min 8 chars) *") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.testTag("signup_password_toggle")
                ) {
                    Icon(
                        if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("signup_password_input")
        )

        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it.take(60); onClearError() },
            label = { Text("Display name *") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("signup_display_name_input")
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' }.take(32)
                        onClearError()
                    },
                    label = { Text("Username *") },
                    prefix = { Text("@") },
                    trailingIcon = {
                        when (usernameAvailable) {
                            true -> Icon(Icons.Outlined.CheckCircle, contentDescription = "Available", tint = StatusSuccess)
                            false -> Icon(Icons.Outlined.ErrorOutline, contentDescription = "Taken", tint = StatusError)
                            null -> Unit
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("signup_username_input")
                )
                OutlinedButton(
                    onClick = {
                        if (isSuggesting) return@OutlinedButton
                        isSuggesting = true
                        scope.launch {
                            val base = username.ifBlank { displayName }.ifBlank { email.substringBefore('@') }
                            username = onSuggestUsername(base)
                            isSuggesting = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(54.dp).testTag("signup_username_suggest_button")
                ) {
                    if (isSuggesting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "Suggest username", modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text(
                text = when (usernameAvailable) {
                    true -> "@$username is available"
                    false -> "@$username is taken — tap the sparkle button for a suggestion"
                    null -> "3–32 lowercase letters, numbers, or underscores"
                },
                style = MaterialTheme.typography.labelSmall,
                color = when (usernameAvailable) {
                    true -> StatusSuccess
                    false -> StatusError
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Country selector
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clickable { showCountrySheet = true }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("signup_country_selector")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Country *", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val entry = CountryCatalog.byName(country)
                    Text("${entry.flag}  $country", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Phone number with dial code
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .height(56.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .clickable { showDialSheet = true }
                    .padding(horizontal = 10.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("${dialCountry.flag} ${dialCountry.dialCode}", style = MaterialTheme.typography.labelLarge)
                }
            }
            OutlinedTextField(
                value = phoneDigits,
                onValueChange = { phoneDigits = it.filter(Char::isDigit).take(15); onClearError() },
                label = { Text("Phone number (private) *") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).testTag("signup_phone_input")
            )
        }

        // Age & Gender row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = ageText,
                onValueChange = { ageText = it.filter(Char::isDigit).take(3); onClearError() },
                label = { Text("Age (18+) *") },
                isError = ageText.isNotEmpty() && (ageValue ?: 0) < 18,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(0.42f).testTag("signup_age_input")
            )
            ExposedDropdownMenuBox(
                expanded = genderExpanded,
                onExpandedChange = { genderExpanded = it },
                modifier = Modifier.weight(0.58f)
            ) {
                OutlinedTextField(
                    value = gender,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Gender *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = genderExpanded) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = genderExpanded,
                    onDismissRequest = { genderExpanded = false }
                ) {
                    listOf("Male", "Female", "Non-binary", "Prefer not to say").forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = { gender = option; genderExpanded = false }
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = bio,
            onValueChange = { bio = it.take(300) },
            label = { Text("Bio (optional)") },
            maxLines = 2,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("signup_bio_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { ageConfirmed = !ageConfirmed },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = ageConfirmed,
                onCheckedChange = { ageConfirmed = it },
                modifier = Modifier.testTag("signup_age_checkbox")
            )
            Text(
                "I confirm I am 18 years or older (age & phone stay strictly private).",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Button(
            onClick = { showAgreementModal = true },
            enabled = !isBusy && isFormValid,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("signup_review_submit_button")
        ) {
            if (isBusy) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            } else {
                Text("Create Account", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (showAgreementModal) {
        AlertDialog(
            onDismissRequest = { showAgreementModal = false },
            title = { Text("Terms & Privacy Agreement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Before creating your LiveConnect account, please confirm you agree to our Terms of Service and Privacy Policy. Your phone number is hashed for uniqueness and never displayed publicly.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { legalDoc = LegalDocType.Terms }) {
                            Text("Read Terms", fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { legalDoc = LegalDocType.PrivacyPolicy }) {
                            Text("Read Privacy", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAgreementModal = false
                        onSubmit(
                            SignupFormPayload(
                                email = email.trim().lowercase(),
                                password = password,
                                displayName = displayName.trim(),
                                username = username.trim().lowercase(),
                                country = country,
                                phoneE164 = fullPhone,
                                age = ageValue ?: 18,
                                gender = gender,
                                bio = bio.trim().ifBlank { "Hey there! I am using LiveConnect." },
                                avatarUrl = avatarUri
                            )
                        )
                    },
                    modifier = Modifier.testTag("signup_agree_confirm_button")
                ) {
                    Text("Agree & Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAgreementModal = false }) { Text("Cancel") }
            }
        )
    }

    if (showCountrySheet) {
        CountryPickerModal(
            title = "Select Country",
            onSelect = {
                country = it.name
                dialCountry = it
                showCountrySheet = false
            },
            onDismiss = { showCountrySheet = false }
        )
    }
    if (showDialSheet) {
        CountryPickerModal(
            title = "Country Dial Code",
            onSelect = {
                dialCountry = it
                showDialSheet = false
            },
            onDismiss = { showDialSheet = false }
        )
    }
    legalDoc?.let { LegalModal(docType = it, onDismiss = { legalDoc = null }) }
}
