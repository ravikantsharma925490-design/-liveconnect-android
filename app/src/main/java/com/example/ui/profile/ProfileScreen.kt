package com.example.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FollowCounts
import com.example.data.model.SocialHandleItem
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.i18n.CountryCatalog
import com.example.i18n.LanguageCatalog
import com.example.i18n.t
import com.example.social.PresenceFormatter
import com.example.ui.auth.CountryPickerModal
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusPurple
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusTeal
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay

private val GENDER_OPTIONS = listOf(
    "Male" to "👨 Male",
    "Female" to "👩 Female",
    "Non-Binary" to "🧑 Non-Binary",
    "Other" to "✨ Other",
    "Prefer not to say" to "🔒 Prefer not to say"
)

private fun genderDisplay(raw: String): String =
    GENDER_OPTIONS.firstOrNull { it.first.equals(raw, ignoreCase = true) }?.second ?: raw

@Composable
fun ProfileTabContent(
    user: UserAccount,
    profile: UserProfile,
    socialHandles: List<SocialHandleItem>,
    followCounts: FollowCounts = FollowCounts(),
    verificationStatus: String? = null,
    isDarkTheme: Boolean = false,
    languageCode: String = "en",
    blockedCount: Int = 0,
    unreadSecurityAlerts: Int = 0,
    strikeCount: Int = 0,
    onOpenEditProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSettingsPage: (String?) -> Unit = { onOpenSettings() },
    onOpenLanguagePicker: () -> Unit = {},
    onToggleTheme: () -> Unit = {},
    onUpdatePrivacy: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onOpenFollowers: () -> Unit = {},
    onOpenFollowing: () -> Unit = {},
    onOpenRequests: () -> Unit = {},
    onOpenShareQr: () -> Unit = {},
    onOpenVerification: () -> Unit = {},
    onOpenSupportTickets: () -> Unit = { onOpenSettingsPage("help") },
    onSaveSocialHandles: (List<SocialHandleItem>) -> Unit = {},
    onSignOut: () -> Unit = {}
) {
    var confirmLogout by remember { mutableStateOf(false) }
    val currentLang = remember(languageCode) { LanguageCatalog.byCode(languageCode) }
    val joinedYear = remember(user.createdAt) { user.createdAt.take(4).ifBlank { "2026" } }
    val effectivelyOnline = PresenceFormatter.isEffectivelyOnline(profile.isOnline, profile.lastSeen)
    val pulseTransition = rememberInfiniteTransition(label = "profile_online")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(animation = tween(1000), repeatMode = RepeatMode.Reverse),
        label = "online_pulse"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Exact Web Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t("profile.title", "My Profile"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Identity, privacy controls & account settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Action Buttons row matching Web exact order: Edit Profile, Share QR, Settings Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpenEditProfile,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("edit_profile_button")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("profile.edit", "Edit Profile"), fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Surface(
                    onClick = onOpenShareQr,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .testTag("profile_share_qr_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.QrCode2,
                            contentDescription = "Share profile QR",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Surface(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .testTag("open_settings_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "Settings and Privacy Menu",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        if (unreadSecurityAlerts > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(BrandBlue)
                                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                            )
                        }
                    }
                }
            }

            // Hero Profile Card (rounded-3xl matching Web)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 92.dp Avatar with emerald online dot
                        Box(contentAlignment = Alignment.Center) {
                            UserAvatar(
                                displayName = profile.displayName,
                                avatarUrl = profile.avatarUrl,
                                isOnline = effectivelyOnline,
                                size = 92.dp
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (profile.isVerified) {
                                    Spacer(Modifier.width(6.dp))
                                    VerifiedBadge(size = 18.dp)
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Text(
                                    text = "@${profile.username}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (profile.bio.isNotBlank()) {
                            Text(
                                text = profile.bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Clickable Followers / Following pills
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CountPill(
                                count = followCounts.followers,
                                label = t("profile.followers", "Followers"),
                                onClick = onOpenFollowers
                            )
                            CountPill(
                                count = followCounts.following,
                                label = t("profile.following", "Following"),
                                onClick = onOpenFollowing
                            )
                            if (followCounts.pendingIncomingRequests > 0) {
                                CountPill(
                                    count = followCounts.pendingIncomingRequests,
                                    label = "Requests",
                                    onClick = onOpenRequests
                                )
                            }
                        }

                        // Gender & Country badges (NO age, NO phone)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!profile.gender.isNullOrBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Text(
                                        text = genderDisplay(profile.gender),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (!profile.country.isNullOrBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Public,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = profile.country,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f))
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(StatusSuccess)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (effectivelyOnline) "Online" else "Away",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = StatusSuccess
                        )
                        Text(
                            text = "  •  Active Now  •  Joined $joinedYear",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // EXACT 11-Row Quick Settings & Preferences Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 1. App Language
                    QuickActionRow(
                        icon = Icons.Outlined.Language,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "App Language",
                        trailingText = "${LanguageCatalog.flagFor(languageCode)} ${currentLang.nativeName}",
                        testTag = "quick_language_row",
                        onClick = onOpenLanguagePicker
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 2. Dark Mode Theme
                    QuickToggleRow(
                        icon = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                        iconTint = StatusIndigo,
                        title = "Dark Mode Theme",
                        checked = isDarkTheme,
                        testTag = "quick_theme_switch",
                        onCheckedChange = { onToggleTheme() }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 3. Private Account
                    QuickToggleRow(
                        icon = Icons.Outlined.Lock,
                        iconTint = StatusWarning,
                        title = "Private Account",
                        badgeText = if (profile.isPrivate) "Private" else "Public",
                        badgeColor = if (profile.isPrivate) StatusWarning else StatusSuccess,
                        checked = profile.isPrivate,
                        testTag = "quick_private_switch",
                        onCheckedChange = { nextPrivate ->
                            onUpdatePrivacy(nextPrivate, profile.findFriendsEnabled, profile.useMyLocation)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 4. Use my location
                    QuickToggleRow(
                        icon = Icons.Outlined.LocationOn,
                        iconTint = StatusSuccess,
                        title = "Use my location",
                        checked = profile.useMyLocation,
                        testTag = "quick_location_switch",
                        onCheckedChange = { nextLoc ->
                            onUpdatePrivacy(profile.isPrivate, profile.findFriendsEnabled, nextLoc)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 5. Notifications
                    QuickActionRow(
                        icon = Icons.Outlined.Notifications,
                        iconTint = StatusInfo,
                        title = "Notifications",
                        testTag = "quick_notifications_row",
                        onClick = { onOpenSettingsPage("notifications") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 6. Permissions
                    QuickActionRow(
                        icon = Icons.Outlined.Shield,
                        iconTint = StatusPurple,
                        title = "Permissions",
                        testTag = "quick_permissions_row",
                        onClick = { onOpenSettingsPage("permissions") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 7. Account Status & Strikes
                    QuickActionRow(
                        icon = Icons.Outlined.VerifiedUser,
                        iconTint = StatusSuccess,
                        title = "Account Status & Strikes",
                        trailingText = if (strikeCount > 0) "$strikeCount strike(s)" else "Good standing",
                        trailingColor = if (strikeCount > 0) StatusWarning else StatusSuccess,
                        testTag = "quick_status_row",
                        onClick = { onOpenSettingsPage("status") }
                    )

                    // 8. Request Verification (hidden if verified)
                    if (!profile.isVerified) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        QuickActionRow(
                            icon = null,
                            customIcon = { VerifiedBadge(size = 18.dp) },
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = "Request Verification",
                            badgeText = when (verificationStatus) {
                                "pending" -> "Pending"
                                "rejected" -> "Rejected"
                                else -> null
                            },
                            badgeColor = if (verificationStatus == "rejected") StatusError else StatusWarning,
                            testTag = "request_verification_row",
                            onClick = onOpenVerification
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 9. Support Tickets
                    QuickActionRow(
                        icon = Icons.Outlined.SupportAgent,
                        iconTint = StatusTeal,
                        title = "Support Tickets",
                        testTag = "quick_support_row",
                        onClick = onOpenSupportTickets
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 10. Blocked Accounts
                    QuickActionRow(
                        icon = Icons.Outlined.Block,
                        iconTint = StatusError,
                        title = "Blocked Accounts",
                        badgeText = if (blockedCount > 0) blockedCount.toString() else null,
                        badgeColor = StatusError,
                        testTag = "quick_blocked_row",
                        onClick = { onOpenSettingsPage("blocked") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 11. Help Center & Privacy
                    QuickActionRow(
                        icon = Icons.Outlined.HelpOutline,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Help Center & Privacy",
                        testTag = "quick_help_row",
                        onClick = { onOpenSettingsPage("help") }
                    )
                }
            }

            // Bottom Red Log Out Card with inline 2-button confirmation
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                if (confirmLogout) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Sign out of LiveConnect on this device?",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { confirmLogout = false },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = {
                                    confirmLogout = false
                                    onSignOut()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StatusError,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("profile_confirm_logout")
                            ) {
                                Text("Confirm Sign Out", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { confirmLogout = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("profile_logout_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Logout,
                            contentDescription = null,
                            tint = StatusError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = t("settings.logout", "Log Out"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusError
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CountPill(
    count: Int,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector?,
    iconTint: Color,
    title: String,
    trailingText: String? = null,
    trailingColor: Color? = null,
    badgeText: String? = null,
    badgeColor: Color? = null,
    customIcon: (@Composable () -> Unit)? = null,
    testTag: String = "",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            if (customIcon != null) {
                customIcon()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!badgeText.isNullOrBlank() && badgeColor != null) {
            Surface(
                shape = CircleShape,
                color = badgeColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = trailingColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun QuickToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    badgeText: String? = null,
    badgeColor: Color? = null,
    checked: Boolean,
    testTag: String = "",
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!badgeText.isNullOrBlank() && badgeColor != null) {
                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
            delay(350L)
            usernameOk = onCheckUsername(clean)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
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
                Text(
                    t("profile.edit", "Edit Profile"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close")
                }
            }

            // Centered Avatar preview matching Web
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(
                    displayName = displayName.ifBlank { "U" },
                    avatarUrl = avatarUri,
                    isOnline = true,
                    size = 64.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("edit_profile_pick_photo")
                    ) {
                        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (!avatarUri.isNullOrBlank()) "Change photo" else "Upload photo")
                    }
                    if (!avatarUri.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { avatarUri = "" },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("edit_profile_remove_photo")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove photo", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remove photo", color = StatusError)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(32) },
                label = { Text("Username") },
                prefix = { Text("@") },
                trailingIcon = {
                    if (usernameOk == true) Icon(Icons.Outlined.CheckCircle, contentDescription = "Available", tint = StatusSuccess)
                },
                supportingText = {
                    when (usernameOk) {
                        true -> Text("Username available", color = StatusSuccess)
                        false -> Text("Min 3 chars (a-z, 0-9, _) or already taken", color = StatusError)
                        null -> Unit
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(300) },
                label = { Text("Bio (${bio.length}/300)") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = "${CountryCatalog.byName(country).flag} $country",
                onValueChange = {},
                readOnly = true,
                label = { Text("Country") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().clickable { showCountry = true }
            )

            // 5-option Gender selector matching Web
            Text(
                text = "Gender",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GENDER_OPTIONS.forEach { (value, label) ->
                    FilterChip(
                        selected = gender.equals(value, ignoreCase = true),
                        onClick = { gender = value },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            Button(
                onClick = { onSave(displayName, username, avatarUri, bio, country, gender) },
                enabled = !isBusy && displayName.isNotBlank() && usernameOk == true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("edit_profile_save")
            ) {
                Text(
                    if (isBusy) t("common.saving", "Saving…") else t("common.save", "Save Changes"),
                    fontWeight = FontWeight.Bold
                )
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
