package com.example.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.outlined.Campaign
import com.example.data.model.AnnouncementItem
import com.example.data.model.ConversationItem
import com.example.data.model.MuteDuration
import com.example.ui.components.EmptyState
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.moderation.AnnouncementBanner
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessagesTabScreen(
    state: ChatUiState,
    onQueryChange: (String) -> Unit,
    onOpenConversation: (ConversationItem) -> Unit,
    onNewChatClick: () -> Unit,
    onToggleMultiSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearMultiSelect: () -> Unit,
    onTogglePin: (String) -> Unit,
    onDelete: (String) -> Unit,
    onMute: (String, MuteDuration) -> Unit,
    onBlock: (String) -> Unit,
    onClearChat: (String) -> Unit,
    onPinSelected: () -> Unit,
    onMuteSelected: (MuteDuration) -> Unit,
    onClearSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    officialLastText: String = "",
    officialLastTime: String = "",
    officialUnreadCount: Int = 0,
    onOpenOfficialChat: () -> Unit = {},
    topAnnouncement: AnnouncementItem? = null,
    onDismissAnnouncement: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var muteTargetId by remember { mutableStateOf<String?>(null) }
    var muteBulk by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (state.isMultiSelectActive) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClearMultiSelect) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            "${state.multiSelectIds.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onPinSelected) {
                            Icon(Icons.Outlined.PushPin, contentDescription = "Pin selected")
                        }
                        IconButton(onClick = { muteBulk = true; muteTargetId = "__bulk__" }) {
                            Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = "Mute selected")
                        }
                        IconButton(onClick = onClearSelected) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = "Clear selected")
                        }
                        IconButton(onClick = onDeleteSelected) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete selected", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            } else {
                if (topAnnouncement != null) {
                    AnnouncementBanner(
                        announcement = topAnnouncement,
                        onOpenOfficial = onOpenOfficialChat,
                        onDismiss = { onDismissAnnouncement(topAnnouncement.id) }
                    )
                }
                OutlinedTextField(
                    value = state.conversationQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search messages") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.conversationQuery.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("messages_search_input")
                )
            }

            val showOfficialRow = state.conversationQuery.isBlank() ||
                "liveconnect official".contains(state.conversationQuery.trim().lowercase())

            when {
                state.isLoadingConversations -> {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        LoadingSkeletonList(itemCount = 6)
                    }
                }
                state.filteredConversations.isEmpty() -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (showOfficialRow) {
                            OfficialPinnedConversationRow(
                                lastText = officialLastText,
                                lastTime = officialLastTime,
                                unreadCount = officialUnreadCount,
                                onClick = onOpenOfficialChat
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(start = 78.dp)
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                EmptyState(
                                    icon = Icons.AutoMirrored.Outlined.Chat,
                                    title = "No conversations yet",
                                    description = if (state.conversationQuery.isNotBlank())
                                        "No chats match your search."
                                    else "Start a direct chat with a mutual follower or create a group."
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = onNewChatClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(48.dp).testTag("start_a_chat_button")
                                ) {
                                    Text("Start a chat")
                                }
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (showOfficialRow) {
                            item(key = "__liveconnect_official__") {
                                OfficialPinnedConversationRow(
                                    lastText = officialLastText,
                                    lastTime = officialLastTime,
                                    unreadCount = officialUnreadCount,
                                    onClick = onOpenOfficialChat
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(start = 78.dp)
                                )
                            }
                        }
                        items(state.filteredConversations, key = { it.id }) { conv ->
                            var menuOpen by remember(conv.id) { mutableStateOf(false) }
                            val selected = conv.id in state.multiSelectIds

                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.background
                                        )
                                        .combinedClickable(
                                            onClick = {
                                                if (state.isMultiSelectActive) onToggleMultiSelect(conv.id)
                                                else onOpenConversation(conv)
                                            },
                                            onLongClick = { menuOpen = true }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag("conversation_item_${conv.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(contentAlignment = Alignment.BottomEnd) {
                                        UserAvatar(
                                            displayName = conv.title,
                                            isOnline = if (conv.isGroup) null else conv.isOnline,
                                            size = 50.dp
                                        )
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.surface)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = conv.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (conv.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (conv.isVerified) {
                                                Spacer(Modifier.width(4.dp))
                                                VerifiedBadge(size = 14.dp)
                                            }
                                            if (conv.isPinned) {
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    Icons.Filled.PushPin,
                                                    contentDescription = "Pinned",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            if (conv.isMuted) {
                                                Spacer(Modifier.width(4.dp))
                                                Icon(
                                                    Icons.AutoMirrored.Outlined.VolumeOff,
                                                    contentDescription = "Muted",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = conv.lastMessageText.ifBlank {
                                                if (conv.isGroup) "${conv.memberCount} members" else "Say hello!"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (conv.unreadCount > 0) MaterialTheme.colorScheme.onSurface
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (conv.unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatConversationTime(conv.lastMessageAt.ifBlank { conv.updatedAt }),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (conv.unreadCount > 0) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (conv.unreadCount > 0) {
                                            Spacer(Modifier.height(4.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (conv.isMuted) MaterialTheme.colorScheme.outline
                                                        else MaterialTheme.colorScheme.primary
                                                    )
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (conv.unreadCount > 99) "99+" else "${conv.unreadCount}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                // ConversationActionMenu — EXACT 6 ITEMS in EXACT order requested:
                                // Pin, Delete, Mute, Block, Select All, Clear Chat
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(if (conv.isPinned) "Unpin" else "Pin") },
                                        leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                                        onClick = { menuOpen = false; onTogglePin(conv.id) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = { menuOpen = false; onDelete(conv.id) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Mute") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            muteBulk = false
                                            muteTargetId = conv.id
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Block", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        enabled = !conv.isGroup && conv.otherUserId != null,
                                        onClick = {
                                            menuOpen = false
                                            conv.otherUserId?.let { onBlock(it) }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Select All") },
                                        leadingIcon = { Icon(Icons.Outlined.SelectAll, contentDescription = null) },
                                        onClick = { menuOpen = false; onSelectAll() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Clear Chat") },
                                        leadingIcon = { Icon(Icons.Outlined.CleaningServices, contentDescription = null) },
                                        onClick = { menuOpen = false; onClearChat(conv.id) }
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(start = 78.dp)
                            )
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewChatClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_chat_fab")
        ) {
            Icon(Icons.Outlined.Edit, contentDescription = "New chat")
        }
    }

    if (muteTargetId != null) {
        MuteDurationDialog(
            onSelect = { duration ->
                val target = muteTargetId
                muteTargetId = null
                if (muteBulk) onMuteSelected(duration)
                else if (target != null) onMute(target, duration)
            },
            onDismiss = { muteTargetId = null }
        )
    }
}

@Composable
fun MuteDurationDialog(
    onSelect: (MuteDuration) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mute notifications") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MuteDuration.entries.forEach { d ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(d) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (d == MuteDuration.OFF) Icons.Outlined.DoneAll else Icons.AutoMirrored.Outlined.VolumeOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (d == MuteDuration.OFF) "Unmute (Off)" else d.label,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun formatConversationTime(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val instant = Instant.parse(iso)
        val zone = ZoneId.systemDefault()
        val zdt = instant.atZone(zone)
        val today = LocalDate.now(zone)
        when (zdt.toLocalDate()) {
            today -> zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
            today.minusDays(1) -> "Yesterday"
            else -> zdt.format(DateTimeFormatter.ofPattern("MMM d"))
        }
    }.getOrDefault("")
}

@Composable
private fun OfficialPinnedConversationRow(
    lastText: String,
    lastTime: String,
    unreadCount: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("conversation_item_official"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.Campaign,
                contentDescription = "LiveConnect Official",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "LiveConnect Official",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                VerifiedBadge(size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = "Pinned",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = lastText.ifBlank { "Official updates & announcements · Read-only" },
                style = MaterialTheme.typography.bodySmall,
                color = if (unreadCount > 0) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (lastTime.isNotBlank()) {
                Text(
                    text = formatConversationTime(lastTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unreadCount > 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (unreadCount > 0) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else "$unreadCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
