package com.example.ui.family

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.FamilyConstants
import com.example.data.model.FamilyJoinRequest
import com.example.data.model.FamilyMember
import com.example.data.model.FamilySummary
import com.example.data.model.MuteDuration
import com.example.ui.chat.rememberDecodedBitmap
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun FamilyInfoDrawerModal(
    family: FamilySummary,
    currentUserId: String,
    state: FamilyUiState,
    onSearchMembers: (String) -> Unit,
    onLoadMoreMembers: () -> Unit,
    onOpenShareDm: () -> Unit,
    onInviteBatch: (List<String>, () -> Unit) -> Unit,
    onSearchInviteCandidates: (String) -> Unit,
    onResetLink: () -> Unit,
    onToggleLinkEnabled: (Boolean) -> Unit,
    onReviewRequest: (FamilyJoinRequest, Boolean) -> Unit,
    onReviewAllRequests: (Boolean) -> Unit,
    onSetRelationTag: (String, String) -> Unit,
    onSetMemberRole: (FamilyMember, Boolean) -> Unit,
    onRemoveMember: (FamilyMember) -> Unit,
    onAllowRejoin: (FamilyMember) -> Unit,
    onTransferOwnership: (FamilyMember) -> Unit,
    onMute: (MuteDuration) -> Unit,
    onToggleJoinApproval: (Boolean) -> Unit,
    onToggleOnlyAdmins: (Boolean) -> Unit,
    onLeaveFamily: () -> Unit,
    onDeleteFamily: () -> Unit,
    onReportFamily: () -> Unit,
    onRenameFamily: (String) -> Unit = {},
    onChangePhoto: (Uri) -> Unit = {},
    onClearChat: () -> Unit = {},
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var showInvitePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showClearChatConfirm by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember(family.name) { mutableStateOf(family.name) }
    var showMutePicker by remember { mutableStateOf(false) }
    var relationTarget by remember { mutableStateOf<FamilyMember?>(null) }
    var transferTarget by remember { mutableStateOf<FamilyMember?>(null) }
    var selectedInviteIds by remember { mutableStateOf(setOf<String>()) }
    var inviteSearch by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onChangePhoto(uri)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .heightIn(max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Family Info", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("family_info_close")) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Identity header
                    item(key = "header") {
                        Spacer(Modifier.height(4.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val bmp = rememberDecodedBitmap(family.photoUrl)
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .testTag("family_info_photo_picker")
                                    .then(
                                        if (family.isAdminOrOwner) {
                                            Modifier.clickable {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(bitmap = bmp.asImageBitmap(), contentDescription = family.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    } else {
                                        Text(family.name.trim().take(1).uppercase().ifEmpty { "F" }, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (family.isAdminOrOwner) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.CameraAlt,
                                            contentDescription = "Change family photo",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    family.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (family.isAdminOrOwner) {
                                    IconButton(
                                        onClick = {
                                            renameDraft = family.name
                                            showRenameDialog = true
                                        },
                                        modifier = Modifier.testTag("family_rename_button")
                                    ) {
                                        Icon(
                                            Icons.Outlined.Edit,
                                            contentDescription = "Edit family name",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                "${family.memberCount} / ${family.maxMembers} members · Your role: ${family.myRole.replaceFirstChar { it.uppercase() }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Invite Link & Actions
                    item(key = "invite_section") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Text("Invite Link", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text("Code: ${family.inviteCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    text = if (family.inviteLinkEnabled) family.inviteLink else "Invite link disabled by admin",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("family_link", family.inviteLink))
                                            onToast("Invite link copied")
                                        },
                                        enabled = family.inviteLinkEnabled,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                    Button(
                                        onClick = {
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Join our family \"${family.name}\" on LiveConnect: ${family.inviteLink}")
                                            }
                                            context.startActivity(Intent.createChooser(send, "Share Family Link"))
                                        },
                                        enabled = family.inviteLinkEnabled,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Share")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onOpenShareDm,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_share_dm_button")
                                ) {
                                    Text("Share Invite via Direct Message")
                                }
                                Button(
                                    onClick = { showInvitePicker = !showInvitePicker },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_invite_members_button")
                                ) {
                                    Icon(Icons.Outlined.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Invite Members (${state.remainingDailyInvites}/50 left today)")
                                }
                                if (showInvitePicker) {
                                    val maxSel = minOf(FamilyConstants.FAMILY_MAX_INVITE_BATCH, state.remainingDailyInvites)
                                    OutlinedTextField(
                                        value = inviteSearch,
                                        onValueChange = {
                                            inviteSearch = it
                                            onSearchInviteCandidates(it)
                                        },
                                        placeholder = { Text("Search mutual followers...") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    state.inviteCandidates.take(12).forEach { cand ->
                                        val checked = cand.id in selectedInviteIds
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                selectedInviteIds = if (checked) selectedInviteIds - cand.id
                                                else if (selectedInviteIds.size < maxSel) selectedInviteIds + cand.id
                                                else selectedInviteIds
                                            }.padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            UserAvatar(displayName = cand.displayName, avatarUrl = cand.avatarUrl, size = 34.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("${cand.displayName} (@${cand.username})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                            Checkbox(checked = checked, onCheckedChange = { want ->
                                                selectedInviteIds = if (!want) selectedInviteIds - cand.id
                                                else if (selectedInviteIds.size < maxSel) selectedInviteIds + cand.id
                                                else selectedInviteIds
                                            })
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            onInviteBatch(selectedInviteIds.toList()) {
                                                selectedInviteIds = emptySet()
                                                showInvitePicker = false
                                            }
                                        },
                                        enabled = selectedInviteIds.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text("Send ${selectedInviteIds.size} Invite(s)")
                                    }
                                }
                                if (family.isAdminOrOwner) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Enable invite link", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Switch(checked = family.inviteLinkEnabled, onCheckedChange = onToggleLinkEnabled)
                                    }
                                    OutlinedButton(
                                        onClick = onResetLink,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reset Invite Link")
                                    }
                                }
                            }
                        }
                    }

                    // Admin switches & Mute
                    item(key = "settings_section") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp)).clickable { showMutePicker = true }.padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text("Mute Alerts", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(if (family.isMuted) "Muted" else "Off", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                if (family.isAdminOrOwner) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Require join approval", style = MaterialTheme.typography.bodyMedium)
                                            Text("Review link/code/invite requests", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(checked = family.joinApprovalRequired, onCheckedChange = onToggleJoinApproval)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Only admins can send", style = MaterialTheme.typography.bodyMedium)
                                            Text("Limit messaging to Owner & Admins", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(checked = family.onlyAdminsCanSend, onCheckedChange = onToggleOnlyAdmins)
                                    }
                                }
                            }
                        }
                    }

                    // Pending Requests (Admin/Owner)
                    if (family.isAdminOrOwner && state.pendingRequests.isNotEmpty()) {
                        item(key = "requests_header") {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Join Requests (${state.pendingRequests.size})", style = MaterialTheme.typography.titleSmall, color = StatusWarning, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { onReviewAllRequests(true) }) { Text("Approve All") }
                                    TextButton(onClick = { onReviewAllRequests(false) }) { Text("Reject All", color = StatusError) }
                                }
                            }
                        }
                        items(state.pendingRequests, key = { "req_${it.userId}" }) { req ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StatusWarning.copy(alpha = 0.08f),
                                modifier = Modifier.fillMaxWidth().border(1.dp, StatusWarning.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(displayName = req.displayName, avatarUrl = req.avatarUrl, size = 38.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(req.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text("@${req.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onReviewRequest(req, true) }) {
                                        Icon(Icons.Outlined.Check, contentDescription = "Approve", tint = StatusSuccess)
                                    }
                                    IconButton(onClick = { onReviewRequest(req, false) }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Reject", tint = StatusError)
                                    }
                                }
                            }
                        }
                    }

                    // Searchable Members List (30 per page)
                    item(key = "members_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Members (${family.memberCount})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = state.membersQuery,
                                onValueChange = onSearchMembers,
                                placeholder = { Text("Search members or relation tag...") },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("family_member_search")
                            )
                        }
                    }

                    items(state.members, key = { "mem_${it.userId}" }) { member ->
                        MemberRowItem(
                            member = member,
                            isMe = member.userId == currentUserId,
                            viewerIsOwner = family.isOwner,
                            viewerIsAdminOrOwner = family.isAdminOrOwner,
                            onSetRelationTag = { relationTarget = member },
                            onToggleAdmin = { onSetMemberRole(member, member.role != "admin") },
                            onRemove = { onRemoveMember(member) },
                            onTransferOwnership = { transferTarget = member }
                        )
                    }

                    if (state.membersHasMore) {
                        item(key = "load_more_members") {
                            OutlinedButton(
                                onClick = onLoadMoreMembers,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text("Load more members") }
                        }
                    }

                    // Removed Members with "Allow Rejoin"
                    if (family.isAdminOrOwner && state.removedMembers.isNotEmpty()) {
                        item(key = "removed_header") {
                            Text("Removed Members (${state.removedMembers.size})", style = MaterialTheme.typography.titleSmall, color = StatusError, fontWeight = FontWeight.Bold)
                        }
                        items(state.removedMembers, key = { "rem_${it.userId}" }) { rem ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(displayName = rem.displayName, avatarUrl = rem.avatarUrl, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rem.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text("@${rem.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    OutlinedButton(onClick = { onAllowRejoin(rem) }, modifier = Modifier.height(48.dp)) {
                                        Text("Allow Rejoin")
                                    }
                                }
                            }
                        }
                    }

                    // Danger Zone: Leave / Delete / Report
                    item(key = "danger_zone") {
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showClearChatConfirm = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_clear_chat_button")
                            ) {
                                Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Chat (my side)")
                            }
                            OutlinedButton(
                                onClick = onReportFamily,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_report_button")
                            ) {
                                Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Report Family")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (family.isOwner) {
                                        onToast("Transfer ownership to another member before leaving.")
                                    } else {
                                        onLeaveFamily()
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusWarning),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_leave_button")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Leave Family")
                            }
                            if (family.isOwner) {
                                Button(
                                    onClick = { showDeleteConfirm = true },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("family_delete_button")
                                ) {
                                    Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Delete Family")
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }

    // Relation Tag picker (17 presets)
    relationTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { relationTarget = null },
            title = { Text("Set Relation Tag · ${target.displayName}") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FamilyConstants.FAMILY_RELATION_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = target.relationTag == preset,
                            onClick = {
                                onSetRelationTag(target.userId, preset)
                                relationTarget = null
                            },
                            label = { Text(preset) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { relationTarget = null }) { Text("Close") } }
        )
    }

    // Transfer Ownership confirmation dialog ("Confirm Transfer")
    transferTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { transferTarget = null },
            title = { Text("Transfer Ownership?") },
            text = {
                Text("${target.displayName} (@${target.username}) will become the new Owner of ${family.name}. You will become an Admin.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onTransferOwnership(target)
                        transferTarget = null
                    },
                    modifier = Modifier.testTag("confirm_transfer_ownership_button")
                ) {
                    Text("Confirm Transfer")
                }
            },
            dismissButton = { TextButton(onClick = { transferTarget = null }) { Text("Cancel") } }
        )
    }

    // Delete Family confirmation
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete \"${family.name}\"?") },
            text = { Text("All messages and memberships will be removed and every member will be notified. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteFamily()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Delete Forever") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }

    // Clear Chat (my side) confirmation
    if (showClearChatConfirm) {
        AlertDialog(
            onDismissRequest = { showClearChatConfirm = false },
            title = { Text("Clear Chat History?") },
            text = { Text("This clears all current messages from your view only. Other family members will still see them.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearChatConfirm = false
                        onClearChat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusWarning),
                    modifier = Modifier.testTag("confirm_clear_family_chat_button")
                ) { Text("Clear Chat") }
            },
            dismissButton = { TextButton(onClick = { showClearChatConfirm = false }) { Text("Cancel") } }
        )
    }

    // Rename Family dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Edit Family Name") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { if (it.length <= 80) renameDraft = it },
                    label = { Text("Family name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("family_rename_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameDraft.trim()
                        if (trimmed.length >= 2) {
                            onRenameFamily(trimmed)
                            showRenameDialog = false
                        }
                    },
                    enabled = renameDraft.trim().length >= 2,
                    modifier = Modifier.testTag("family_rename_confirm")
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } }
        )
    }

    // Mute Alerts picker
    if (showMutePicker) {
        AlertDialog(
            onDismissRequest = { showMutePicker = false },
            title = { Text("Mute Family Alerts") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FamilyConstants.FAMILY_MUTE_OPTIONS.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onMute(opt)
                                    showMutePicker = false
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(opt.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMutePicker = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MemberRowItem(
    member: FamilyMember,
    isMe: Boolean,
    viewerIsOwner: Boolean,
    viewerIsAdminOrOwner: Boolean,
    onSetRelationTag: () -> Unit,
    onToggleAdmin: () -> Unit,
    onRemove: () -> Unit,
    onTransferOwnership: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(displayName = member.displayName, avatarUrl = member.avatarUrl, isOnline = member.isOnline, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (isMe) "${member.displayName} (You)" else member.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (member.isVerified) VerifiedBadge(size = 14.dp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("@${member.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val roleColor = when (member.role) {
                            "owner" -> StatusWarning
                            "admin" -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        Text(member.role.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = roleColor, fontWeight = FontWeight.SemiBold)
                        member.relationTag?.let { tag ->
                            Text("· $tag", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isMe || viewerIsAdminOrOwner) {
                    TextButton(onClick = onSetRelationTag) { Text("Set Relation Tag") }
                }
                if (viewerIsOwner && !isMe && member.role != "owner") {
                    TextButton(onClick = onToggleAdmin) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (member.role == "admin") "Remove Admin" else "Make Admin")
                    }
                    TextButton(onClick = onTransferOwnership) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Transfer Ownership")
                    }
                }
                if (viewerIsAdminOrOwner && !isMe && member.role != "owner") {
                    TextButton(onClick = onRemove) {
                        Icon(Icons.Outlined.PersonRemove, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", color = StatusError)
                    }
                }
            }
        }
    }
}
