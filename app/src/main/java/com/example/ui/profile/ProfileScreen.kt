package com.example.ui.profile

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.dp
import com.example.data.model.FollowCounts
import com.example.data.model.SocialHandleItem
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.i18n.CountryCatalog
import com.example.i18n.t
import com.example.social.PresenceFormatter
import com.example.ui.auth.CountryPickerModal
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusSuccess
import kotlinx.coroutines.delay

@Composable
fun ProfileTabContent(
    user: UserAccount,
    profile: UserProfile,
    socialHandles: List<SocialHandleItem>,
    followCounts: FollowCounts = FollowCounts(),
    verificationStatus: String? = null,
    onOpenEditProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFollowers: () -> Unit = {},
    onOpenFollowing: () -> Unit = {},
    onOpenRequests: () -> Unit = {},
    onOpenShareQr: () -> Unit = {},
    onOpenVerification: () -> Unit = {},
    onSaveSocialHandles: (List<SocialHandleItem>) -> Unit
) {
    var editingSocial by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Profile Hero Card (never exposes age or phone!)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val effectivelyOnline = PresenceFormatter.isEffectivelyOnline(profile.isOnline, profile.lastSeen)
                        UserAvatar(
                            displayName = profile.displayName,
                            avatarUrl = profile.avatarUrl,
                            isOnline = effectivelyOnline,
                            size = 72.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (profile.isVerified) {
                                    Spacer(Modifier.width(6.dp))
                                    VerifiedBadge(size = 18.dp)
                                }
                            }
                            Text(
                                text = "@${profile.username}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = PresenceFormatter.formatLastSeen(
                                    isOnline = profile.isOnline,
                                    lastSeenIso = profile.lastSeen,
                                    onlineLabel = "Online now"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (effectivelyOnline) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (profile.bio.isNotBlank()) {
                        Text(
                            text = profile.bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Public metadata row (NO age, NO phone number)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!profile.country.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(4.dp))
                                Text(profile.country, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (!profile.gender.isNullOrBlank()) {
                            Text("· ${profile.gender}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text("Joined ${user.createdAt.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // Live Followers / Following counts + Pending Requests
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatBlock("${followCounts.followers}", t("profile.followers", "Followers"), onClick = onOpenFollowers)
                        StatBlock("${followCounts.following}", t("profile.following", "Following"), onClick = onOpenFollowing)
                        if (followCounts.pendingIncomingRequests > 0) {
                            StatBlock("${followCounts.pendingIncomingRequests}", "Requests", onClick = onOpenRequests)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenEditProfile,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("edit_profile_button")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("profile.edit", "Edit Profile"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenShareQr,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("profile_share_qr_button")
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = "Share profile QR", modifier = Modifier.size(20.dp))
                        }
                        OutlinedButton(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("open_settings_button")
                        ) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp))
                        }
                    }

                    // Verification Badge Request row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onOpenVerification() }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("request_verification_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VerifiedBadge(size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (profile.isVerified || verificationStatus == "approved") {
                                "Verified account"
                            } else if (verificationStatus == "pending") {
                                "Verification pending review"
                            } else {
                                "Request Verification"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = when {
                                profile.isVerified || verificationStatus == "approved" -> "Active"
                                verificationStatus == "pending" -> "Pending"
                                verificationStatus == "rejected" -> "Retry"
                                else -> "Apply"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Social Media Handles section
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(t("profile.social", "Social Links"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            text = "Manage",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { editingSocial = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("manage_social_links")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    socialHandles.filter { it.enabled }.ifEmpty { socialHandles.take(2) }.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                text = item.handle.ifBlank { "Not set" },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.handle.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (editingSocial) {
        SocialHandlesEditorModal(
            handles = socialHandles,
            onSave = {
                onSaveSocialHandles(it)
                editingSocial = false
            },
            onDismiss = { editingSocial = false }
        )
    }
}

@Composable
private fun StatBlock(value: String, label: String, onClick: () -> Unit = {}) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileModal(
    profile: UserProfile,
    isBusy: Boolean,
    onCheckUsername: suspend (String) -> Boolean,
    onSave: (displayName: String, username: String, avatarUrl: String?, bio: String, country: String, gender: String) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember { mutableStateOf(profile.displayName) }
    var username by remember { mutableStateOf(profile.username) }
    var avatarUri by remember { mutableStateOf(profile.avatarUrl) }
    var bio by remember { mutableStateOf(profile.bio) }
    var country by remember { mutableStateOf(profile.country ?: "India") }
    var gender by remember { mutableStateOf(profile.gender ?: "Prefer not to say") }
    var usernameOk by remember { mutableStateOf<Boolean?>(true) }
    var showCountry by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) avatarUri = uri.toString()
    }

    LaunchedEffect(username) {
        val clean = username.trim().lowercase()
        if (clean == profile.username) {
            usernameOk = true
        } else if (!clean.matches(Regex("^[a-z0-9_]{3,32}$"))) {
            usernameOk = false
        } else {
            delay(250L)
            usernameOk = onCheckUsername(clean)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("profile.edit", "Edit Profile"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Close") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("edit_profile_pick_photo")
                ) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (!avatarUri.isNullOrBlank()) "Change photo" else "Pick profile photo")
                }
                if (!avatarUri.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { avatarUri = "" },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp).testTag("edit_profile_remove_photo")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove photo", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove")
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display name") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(32) },
                label = { Text("Username") },
                prefix = { Text("@") },
                trailingIcon = {
                    if (usernameOk == true) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StatusSuccess)
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(300) },
                label = { Text("Bio") },
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = "${CountryCatalog.byName(country).flag} $country",
                onValueChange = {},
                readOnly = true,
                label = { Text("Country") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().clickable { showCountry = true }
            )
            OutlinedTextField(
                value = gender,
                onValueChange = { gender = it },
                label = { Text("Gender") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onSave(displayName, username, avatarUri, bio, country, gender) },
                enabled = !isBusy && displayName.isNotBlank() && usernameOk == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("edit_profile_save")
            ) {
                Text(if (isBusy) t("common.saving", "Saving…") else t("common.save", "Save"))
            }
        }
    }

    if (showCountry) {
        CountryPickerModal(
            title = "Select Country",
            onSelect = { country = it.name; showCountry = false },
            onDismiss = { showCountry = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SocialHandlesEditorModal(
    handles: List<SocialHandleItem>,
    onSave: (List<SocialHandleItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(handles) { mutableStateOf(handles) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Social Media Handles", style = MaterialTheme.typography.titleLarge)
            draft.forEachIndexed { idx, item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Switch(
                                checked = item.enabled,
                                onCheckedChange = { checked ->
                                    draft = draft.toMutableList().apply { this[idx] = item.copy(enabled = checked) }
                                }
                            )
                        }
                        OutlinedTextField(
                            value = item.handle,
                            onValueChange = { value ->
                                draft = draft.toMutableList().apply { this[idx] = item.copy(handle = value) }
                            },
                            label = { Text("Handle or URL") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            Button(
                onClick = { onSave(draft) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save social links")
            }
        }
    }
}
