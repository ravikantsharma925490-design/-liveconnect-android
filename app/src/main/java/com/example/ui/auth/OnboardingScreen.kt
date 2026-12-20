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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.UserProfile
import com.example.i18n.CountryCatalog
import com.example.i18n.CountryEntry
import com.example.ui.components.LegalDocType
import com.example.ui.components.LegalModal
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import kotlinx.coroutines.delay

/**
 * Non-skippable Onboarding / CompleteProfileModal screen.
 * Age (18+) and phone number are required and saved internally ONLY — never displayed publicly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    existingProfile: UserProfile?,
    isBusy: Boolean,
    errorMessage: String?,
    onCheckUsername: suspend (String) -> Boolean,
    onSubmit: (
        displayName: String,
        username: String,
        avatarUrl: String?,
        bio: String,
        country: String,
        gender: String,
        age: Int?,
        phoneE164: String?
    ) -> Unit,
    onSignOut: () -> Unit
) {
    var displayName by remember { mutableStateOf(existingProfile?.displayName ?: "") }
    var username by remember { mutableStateOf(existingProfile?.username ?: "") }
    var avatarUri by remember { mutableStateOf(existingProfile?.avatarUrl) }
    var bio by remember { mutableStateOf(existingProfile?.bio ?: "Hey there! I am using LiveConnect.") }
    var country by remember { mutableStateOf(existingProfile?.country ?: "India") }
    var dialCountry by remember { mutableStateOf(CountryCatalog.byName(country)) }
    var gender by remember { mutableStateOf(existingProfile?.gender ?: "Prefer not to say") }
    var ageText by remember { mutableStateOf(existingProfile?.age?.toString() ?: "") }
    var phoneDigits by remember {
        mutableStateOf(
            existingProfile?.phoneNumber?.removePrefix(dialCountry.dialCode)?.filter(Char::isDigit) ?: ""
        )
    }
    var acceptedTerms by remember { mutableStateOf(false) }

    var usernameAvailable by remember { mutableStateOf<Boolean?>(null) }
    var showCountrySheet by remember { mutableStateOf(false) }
    var showDialSheet by remember { mutableStateOf(false) }
    var genderExpanded by remember { mutableStateOf(false) }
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
    val canSubmit = displayName.isNotBlank() &&
        username.trim().lowercase().matches(Regex("^[a-z0-9_]{3,32}$")) &&
        usernameAvailable != false &&
        country.isNotBlank() &&
        gender.isNotBlank() &&
        (ageValue ?: 0) >= 18 &&
        phoneDigits.length >= 6 &&
        acceptedTerms &&
        !isBusy

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (existingProfile == null) "Set up your profile" else "Complete required details",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Age (18+) and phone number are strictly private and never shown to anyone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Optional photo picker (zero broad storage permissions!)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                            .clickable {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("onboarding_avatar_picker"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.AddAPhoto,
                            contentDescription = "Choose avatar photo",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (avatarUri != null) "Photo selected" else "Profile photo (optional)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Tap to pick from your gallery",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display name *") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_display_name")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' }.take(32) },
                    label = { Text("Username (3–32, a-z 0-9 _) *") },
                    prefix = { Text("@") },
                    trailingIcon = {
                        when (usernameAvailable) {
                            true -> Icon(Icons.Outlined.CheckCircle, contentDescription = "Available", tint = StatusSuccess)
                            false -> Icon(Icons.Outlined.ErrorOutline, contentDescription = "Taken", tint = StatusError)
                            null -> Unit
                        }
                    },
                    supportingText = {
                        when (usernameAvailable) {
                            true -> Text("@$username is available", color = StatusSuccess)
                            false -> Text("@$username is already taken", color = StatusError)
                            null -> Text("Use lowercase letters, numbers, and underscores only.")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_username")
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(300) },
                    label = { Text("Bio / Status") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Country searchable selector
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .clickable { showCountrySheet = true }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Country *", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val entry = CountryCatalog.byName(country)
                            Text("${entry.flag}  $country", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                // Gender dropdown
                ExposedDropdownMenuBox(
                    expanded = genderExpanded,
                    onExpandedChange = { genderExpanded = it }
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

                // Age (18+ strictly private)
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { ageText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Age (18+, never shown) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = ageText.isNotEmpty() && (ageValue ?: 0) < 18,
                    supportingText = {
                        if (ageText.isNotEmpty() && (ageValue ?: 0) < 18) {
                            Text("You must be 18 or older to use LiveConnect.")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_age")
                )

                // Phone number with country code picker (required, private, 1 account per phone)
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
                            .padding(horizontal = 12.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${dialCountry.flag} ${dialCountry.dialCode}", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    OutlinedTextField(
                        value = phoneDigits,
                        onValueChange = { phoneDigits = it.filter(Char::isDigit).take(15) },
                        label = { Text("Phone number (private) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("onboarding_phone")
                    )
                }

                // Terms & Privacy agreement checkbox
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { acceptedTerms = !acceptedTerms },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = acceptedTerms,
                        onCheckedChange = { acceptedTerms = it },
                        modifier = Modifier.testTag("onboarding_terms_checkbox")
                    )
                    Text(
                        text = "I am 18+ and agree to the ",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Terms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { legalDoc = LegalDocType.Terms }
                    )
                    Text(" & ", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Privacy Policy",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { legalDoc = LegalDocType.PrivacyPolicy }
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = {
                        onSubmit(displayName, username, avatarUri, bio, country, gender, ageValue, fullPhone)
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_submit")
                ) {
                    Text("Save & Continue")
                }

                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier.align(Alignment.CenterHorizontally).height(48.dp)
                ) {
                    Text("Sign out", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerModal(
    title: String,
    onSelect: (CountryEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val list = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) CountryCatalog.ALL_COUNTRIES
        else CountryCatalog.ALL_COUNTRIES.filter {
            it.name.lowercase().contains(q) || it.dialCode.contains(q) || it.iso.lowercase().contains(q)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Search country or code…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(list, key = { it.iso }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(item) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.flag, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(12.dp))
                        Text(item.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(item.dialCode, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
