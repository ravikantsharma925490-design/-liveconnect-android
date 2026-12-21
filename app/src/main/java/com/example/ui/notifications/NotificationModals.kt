package com.example.ui.notifications

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.NotificationItem
import com.example.data.model.NotificationSettings
import com.example.data.model.NotificationType
import com.example.ui.chat.formatConversationTime
import com.example.ui.social.UserAvatar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

private enum class NotificationCategoryFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    SOCIAL("Social"),
    CHATS_CALLS("Chats & Calls"),
    FAMILY("Family"),
    SYSTEM("System")
}

private fun NotificationType.matchesFilter(filter: NotificationCategoryFilter): Boolean = when (filter) {
    NotificationCategoryFilter.ALL -> true
    NotificationCategoryFilter.UNREAD -> true
    NotificationCategoryFilter.SOCIAL -> this in setOf(
        NotificationType.FOLLOW,
        NotificationType.FOLLOW_BACK,
        NotificationType.FOLLOW_REQUEST,
        NotificationType.FOLLOW_REQUEST_ACCEPTED
    )
    NotificationCategoryFilter.CHATS_CALLS -> this in setOf(
        NotificationType.MESSAGE,
        NotificationType.CALL_AUDIO,
        NotificationType.CALL_VIDEO
    )
    NotificationCategoryFilter.FAMILY -> this in setOf(
        NotificationType.FAMILY_INVITE,
        NotificationType.FAMILY_MESSAGE,
        NotificationType.FAMILY_MENTION,
        NotificationType.FAMILY_JOIN_REQUEST,
        NotificationType.FAMILY_JOIN_APPROVED,
        NotificationType.FAMILY_JOIN_REJECTED,
        NotificationType.FAMILY_MESSAGE_REPORT,
        NotificationType.FAMILY_DELETED
    )
    NotificationCategoryFilter.SYSTEM -> this in setOf(
        NotificationType.ACCOUNT_WARNING,
        NotificationType.ACCOUNT_RESTRICTED,
        NotificationType.ACCOUNT_SUSPENDED,
        NotificationType.ACCOUNT_DISABLED,
        NotificationType.ACCOUNT_RESTORED,
        NotificationType.APPEAL_UPDATE,
        NotificationType.VERIFICATION_APPROVED,
        NotificationType.VERIFICATION_REJECTED,
        NotificationType.ANNOUNCEMENT,
        NotificationType.OFFICIAL_CHAT,
        NotificationType.SUPPORT_REPLY,
        NotificationType.SECURITY_ALERT
    )
}

@Composable
private fun notificationBadgeVisual(type: NotificationType): Pair<ImageVector, Color> = when (type) {
    NotificationType.FOLLOW,
    NotificationType.FOLLOW_BACK,
    NotificationType.FOLLOW_REQUEST,
    NotificationType.FOLLOW_REQUEST_ACCEPTED -> Icons.Outlined.PersonAdd to MaterialTheme.colorScheme.primary
    NotificationType.MESSAGE -> Icons.Outlined.ChatBubbleOutline to StatusSuccess
    NotificationType.CALL_AUDIO -> Icons.Outlined.Call to StatusSuccess
    NotificationType.CALL_VIDEO -> Icons.Outlined.Videocam to MaterialTheme.colorScheme.primary
    NotificationType.FAMILY_MENTION -> Icons.Outlined.AlternateEmail to MaterialTheme.colorScheme.secondary
    NotificationType.FAMILY_INVITE,
    NotificationType.FAMILY_MESSAGE,
    NotificationType.FAMILY_JOIN_REQUEST -> Icons.Outlined.Groups to MaterialTheme.colorScheme.primary
    NotificationType.FAMILY_JOIN_APPROVED -> Icons.Outlined.CheckCircleOutline to StatusSuccess
    NotificationType.FAMILY_JOIN_REJECTED,
    NotificationType.FAMILY_MESSAGE_REPORT,
    NotificationType.FAMILY_DELETED -> Icons.Outlined.WarningAmber to StatusWarning
    NotificationType.ACCOUNT_WARNING,
    NotificationType.ACCOUNT_RESTRICTED,
    NotificationType.ACCOUNT_SUSPENDED,
    NotificationType.ACCOUNT_DISABLED -> Icons.Outlined.Gavel to StatusError
    NotificationType.ACCOUNT_RESTORED,
    NotificationType.APPEAL_UPDATE -> Icons.Outlined.CheckCircleOutline to StatusSuccess
    NotificationType.VERIFICATION_APPROVED -> Icons.Outlined.Verified to MaterialTheme.colorScheme.primary
    NotificationType.VERIFICATION_REJECTED -> Icons.Outlined.Close to StatusError
    NotificationType.OFFICIAL_CHAT,
    NotificationType.ANNOUNCEMENT -> Icons.Outlined.Campaign to MaterialTheme.colorScheme.tertiary
    NotificationType.SUPPORT_REPLY -> Icons.Outlined.SupportAgent to MaterialTheme.colorScheme.primary
    NotificationType.SECURITY_ALERT -> Icons.Outlined.Security to StatusWarning
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterModal(
    items: List<NotificationItem>,
    onMarkAllRead: () -> Unit,
    onTapItem: (NotificationItem) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf(NotificationCategoryFilter.ALL) }
    val filteredItems = remember(items, selectedFilter) {
        when (selectedFilter) {
            NotificationCategoryFilter.ALL -> items
            NotificationCategoryFilter.UNREAD -> items.filter { !it.isRead }
            else -> items.filter { it.type.matchesFilter(selectedFilter) }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Notifications", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (items.any { !it.isRead }) {
                    TextButton(onClick = onMarkAllRead, modifier = Modifier.testTag("mark_all_notifications_read")) {
                        Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all read")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NotificationCategoryFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        NotificationCategoryFilter.ALL -> items.size
                        NotificationCategoryFilter.UNREAD -> items.count { !it.isRead }
                        else -> items.count { it.type.matchesFilter(filter) }
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(if (count > 0 && filter != NotificationCategoryFilter.ALL) "${filter.label} ($count)" else filter.label)
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("notif_filter_${filter.name.lowercase()}")
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.NotificationsNone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp)
                    )
                    Text("You're all caught up", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (selectedFilter == NotificationCategoryFilter.ALL)
                            "New calls, messages, follows, and alerts appear here."
                        else "No notifications in ${selectedFilter.label}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                    items(filteredItems, key = { it.id }) { n ->
                        val (badgeIcon, badgeColor) = notificationBadgeVisual(n.type)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (!n.isRead) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable { onTapItem(n) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("notification_row_${n.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(46.dp)) {
                                UserAvatar(
                                    displayName = n.actorDisplayName,
                                    avatarUrl = n.actorAvatarUrl,
                                    size = 42.dp
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = badgeIcon,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        n.title.ifBlank { n.actorDisplayName },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (!n.isRead) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (!n.isRead) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                                Text(
                                    n.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val ts = formatConversationTime(n.createdAt)
                                if (ts.isNotBlank()) {
                                    Text(
                                        ts,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDeleteItem(n.id) },
                                modifier = Modifier.testTag("delete_notification_${n.id}")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete notification",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationSettingsPane(
    settings: NotificationSettings,
    onChange: (NotificationSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NotifToggleCard(
            title = "Message sounds",
            subtitle = "Play alert tone for new incoming messages",
            checked = settings.messageSounds,
            onCheckedChange = { onChange(settings.copy(messageSounds = it)) }
        )
        NotifToggleCard(
            title = "Call ringtones",
            subtitle = "Play ringtone and ringback tones during calls",
            checked = settings.callRingtones,
            onCheckedChange = { onChange(settings.copy(callRingtones = it)) }
        )
        NotifToggleCard(
            title = "Vibration",
            subtitle = "Vibrate device on incoming calls",
            checked = settings.vibration,
            onCheckedChange = { onChange(settings.copy(vibration = it)) }
        )
        NotifToggleCard(
            title = "Push alerts",
            subtitle = "Show system notification alerts when allowed",
            checked = settings.pushAlerts,
            onCheckedChange = { onChange(settings.copy(pushAlerts = it)) }
        )
    }
}

@Composable
private fun NotifToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun PushPermissionBanner(
    onPermissionResult: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> onPermissionResult(granted) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Turn on notifications", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text("Never miss incoming calls or messages.", style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onPermissionResult(true)
                    }
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Allow")
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
            }
        }
    }
}
