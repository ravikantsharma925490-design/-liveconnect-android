package com.example.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ConversationItem
import com.example.data.model.ConversationMember
import com.example.data.model.MuteDuration
import com.example.data.model.SocialUserCard
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoDrawer(
    conversation: ConversationItem,
    currentUserId: String,
    members: List<ConversationMember>,
    candidates: List<SocialUserCard>,
    canAddUser: (SocialUserCard) -> Boolean,
    onRename: (String) -> Unit,
    onAddMember: (SocialUserCard) -> Unit,
    onRemoveMember: (ConversationMember) -> Unit,
    onToggleAdmin: (ConversationMember, Boolean) -> Unit,
    onMute: (MuteDuration) -> Unit,
    onLeaveGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    val myMember = members.firstOrNull { it.userId == currentUserId }
    val amAdminOrOwner = myMember?.role == "owner" || myMember?.role == "admin" || conversation.ownerId == currentUserId
    var editingName by remember { mutableStateOf(false) }
    var draftName by remember(conversation.title) { mutableStateOf(conversation.title) }
    var memberQuery by remember { mutableStateOf("") }
    var showAddPanel by remember { mutableStateOf(false) }
    var showMuteDialog by remember { mutableStateOf(false) }

    val filteredMembers = remember(members, memberQuery) {
        val q = memberQuery.trim().lowercase()
        if (q.isEmpty()) members
        else members.filter { it.displayName.lowercase().contains(q) || it.username.lowercase().contains(q) }
    }
    val existingIds = remember(members) { members.map { it.userId }.toSet() }
    val addable = remember(candidates, existingIds) {
        candidates.filter { it.id !in existingIds && canAddUser(it) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                UserAvatar(displayName = conversation.title, size = 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (editingName) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = draftName,
                                onValueChange = { draftName = it.take(80) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                if (draftName.trim().length >= 2) onRename(draftName.trim())
                                editingName = false
                            }) {
                                Icon(Icons.Outlined.Check, contentDescription = "Save name")
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(conversation.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (amAdminOrOwner) {
                                IconButton(onClick = { editingName = true }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Rename group", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Text("${members.size} members", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { showMuteDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (conversation.isMuted) "Muted" else "Mute")
                }
                if (amAdminOrOwner) {
                    Button(
                        onClick = { showAddPanel = !showAddPanel },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showAddPanel) "Members" else "Add")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (showAddPanel) {
                Text("Add mutual followers", style = MaterialTheme.typography.titleSmall)
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    if (addable.isEmpty()) {
                        item {
                            Text(
                                "No more mutual followers available to add.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(addable, key = { it.id }) { u ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAddMember(u) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(displayName = u.displayName, size = 40.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(u.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("@${u.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Outlined.PersonAdd, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = memberQuery,
                    onValueChange = { memberQuery = it },
                    placeholder = { Text("Search members") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    items(filteredMembers, key = { it.userId }) { m ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(displayName = m.displayName, isOnline = m.isOnline, size = 40.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (m.userId == currentUserId) "${m.displayName} (You)" else m.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (m.isVerified) {
                                        Spacer(Modifier.width(4.dp))
                                        VerifiedBadge(size = 14.dp)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("@${m.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (m.role == "owner" || m.role == "admin") {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = if (m.role == "owner") "Owner" else "Admin",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (amAdminOrOwner && m.userId != currentUserId && m.role != "owner") {
                                IconButton(onClick = { onToggleAdmin(m, m.role != "admin") }) {
                                    Icon(
                                        Icons.Outlined.AdminPanelSettings,
                                        contentDescription = if (m.role == "admin") "Remove admin" else "Make admin",
                                        tint = if (m.role == "admin") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onRemoveMember(m) }) {
                                    Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove member", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onLeaveGroup,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text("Leave group", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showMuteDialog) {
        MuteDurationDialog(
            onSelect = { showMuteDialog = false; onMute(it) },
            onDismiss = { showMuteDialog = false }
        )
    }
}
