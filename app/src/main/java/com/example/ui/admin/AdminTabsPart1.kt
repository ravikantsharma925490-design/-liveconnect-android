package com.example.ui.admin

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConstants
import com.example.data.model.AdminDashboardStats
import com.example.data.model.AdminFamilyItem
import com.example.data.model.AdminReportItem
import com.example.data.model.AdminRole
import com.example.moderation.ModerationService
import com.example.ui.chat.rememberDecodedBitmap
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

private val CardBg = Color(0xFF0F172A)
private val CardBorder = Color(0xFF1E293B)

@Composable
fun AdminDashboardTab(stats: AdminDashboardStats) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Live Overview", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
        }
        item {
            val metrics = listOf(
                Triple("Total Users", stats.totalUsers.toString(), StatusInfo),
                Triple("New Today", stats.newUsersToday.toString(), StatusSuccess),
                Triple("Online Now", stats.onlineNow.toString(), StatusSuccess),
                Triple("Active", stats.activeAccounts.toString(), StatusSuccess),
                Triple("Restricted", stats.restrictedAccounts.toString(), StatusWarning),
                Triple("Suspended", stats.suspendedAccounts.toString(), StatusError),
                Triple("Disabled", stats.disabledAccounts.toString(), StatusError),
                Triple("Messages", stats.totalMessages.toString(), StatusInfo),
                Triple("Calls Today", stats.callsToday.toString(), StatusInfo),
                Triple("Families", stats.totalFamilies.toString(), StatusSuccess),
                Triple("Open Reports", stats.openReports.toString(), StatusWarning),
                Triple("Appeals", stats.pendingAppeals.toString(), StatusWarning),
                Triple("Verifications", stats.pendingVerifications.toString(), StatusInfo),
                Triple("Open Tickets", stats.openTickets.toString(), StatusWarning)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (label, value, color) ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CardBg,
                                modifier = Modifier.weight(1f).border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                    Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { SimpleBarChart("Signups (Last 7 Days)", stats.signupsSeries, StatusSuccess) }
        item { SimpleBarChart("Message Activity (Last 7 Days)", stats.activitySeries, StatusInfo) }
    }
}

@Composable
private fun SimpleBarChart(title: String, data: List<Pair<String, Int>>, barColor: Color) {
    val maxVal = (data.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardBg,
        modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Row(
                modifier = Modifier.fillMaxWidth().height(110.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                data.forEach { (label, value) ->
                    val frac = (value.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text("$value", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height((72f * frac).dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(barColor)
                        )
                        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                    }
                }
            }
        }
    }
}

@Composable
fun AdminUsersTab(state: AdminUiState, vm: AdminViewModel) {
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var modActionDialog by remember { mutableStateOf<Pair<String, String>?>(null) } // action to userId
    var ruleKey by remember { mutableStateOf(AdminConstants.RULE_LABELS.keys.first()) }
    var reason by remember { mutableStateOf("") }
    val canModerate = state.activeRole == AdminRole.SUPER_ADMIN || state.activeRole == AdminRole.MODERATOR

    val detail = state.selectedUserDetail
    if (detail != null) {
        val u = detail.user
        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = vm::closeUserDetail) { Text("← Back to Users") }
                    Text(u.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    if (u.isVerified) VerifiedBadge(size = 16.dp)
                }
            }
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = CardBg, modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(14.dp))) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("@${u.username} · ${u.email}", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
                        Text("Status: ${u.status.uppercase()} · Strikes: ${u.strikeCount} · Role: ${u.adminRole}", color = StatusInfo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Followers: ${detail.followersCount} · Following: ${detail.followingCount} · Families: ${detail.familiesCount} · Reports: ${detail.reportsAgainstCount}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                        if (detail.devices.isNotEmpty()) Text("Devices: ${detail.devices.joinToString()}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                        if (detail.familyNames.isNotEmpty()) Text("Families: ${detail.familyNames.joinToString()}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (canModerate) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            Button(onClick = { modActionDialog = "warn" to u.id }) { Text("Warn") }
                            Button(onClick = { modActionDialog = "restrict" to u.id }) { Text("Restrict") }
                            Button(onClick = { modActionDialog = "suspend" to u.id }, colors = ButtonDefaults.buttonColors(containerColor = StatusWarning)) { Text("Suspend") }
                            Button(onClick = { modActionDialog = "permanent_ban" to u.id }, colors = ButtonDefaults.buttonColors(containerColor = StatusError)) { Text("Permanent Ban") }
                            Button(onClick = { vm.moderateUser(u.id, "restore", "community_guidelines", "Account restored by admin") }, colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess)) { Text("Restore") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            OutlinedButton(onClick = { vm.toggleVerify(u.id, !u.isVerified) }) { Text(if (u.isVerified) "Remove Badge" else "Verify Badge") }
                            OutlinedButton(onClick = { vm.resetStrikes(u.id) }) { Text("Reset Strikes") }
                            OutlinedButton(onClick = { vm.forceLogout(u.id) }) { Text("Force Logout") }
                            if (state.activeRole == AdminRole.SUPER_ADMIN) {
                                OutlinedButton(onClick = { vm.deleteUser(u.id) }) { Text("Delete Account", color = StatusError) }
                            }
                        }
                    }
                }
            } else {
                item { Text("Support role has view-only moderation access.", style = MaterialTheme.typography.bodySmall, color = StatusWarning) }
            }
            if (detail.warnings.isNotEmpty()) {
                item { Text("Warnings (${detail.warnings.size})", color = StatusWarning, fontWeight = FontWeight.Bold) }
                items(detail.warnings, key = { it.id }) { w ->
                    Surface(shape = RoundedCornerShape(10.dp), color = CardBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(ModerationService.ruleLabel(w.ruleBroken), style = MaterialTheme.typography.labelMedium, color = StatusWarning)
                            Text(w.reason, style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                    }
                }
            }
            if (detail.bans.isNotEmpty()) {
                item { Text("Moderation History (${detail.bans.size})", color = StatusInfo, fontWeight = FontWeight.Bold) }
                items(detail.bans, key = { it.id }) { b ->
                    Surface(shape = RoundedCornerShape(10.dp), color = CardBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${b.actionType.uppercase()} · Strike ${b.strikeNumber} · ${if (b.isActive) "Active" else "Closed"}", style = MaterialTheme.typography.labelMedium, color = StatusInfo)
                            Text(b.reason, style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    vm.searchAdminUsers(it, statusFilter)
                },
                placeholder = { Text("Search users by name, @username, email, country...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf("all") + AdminConstants.ACCOUNT_STATUSES).forEach { st ->
                    FilterChip(
                        selected = statusFilter == st,
                        onClick = { statusFilter = st; vm.searchAdminUsers(query, st) },
                        label = { Text(st.replaceFirstChar { it.uppercase() }) },
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.users, key = { it.id }) { u ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardBg,
                        modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(12.dp)).clickable { vm.openUserDetail(u.id) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(u.displayName, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    if (u.isVerified) VerifiedBadge(size = 14.dp)
                                }
                                Text("@${u.username} · ${u.email}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(u.status.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (u.status == "active") StatusSuccess else StatusWarning)
                                Text("Strikes: ${u.strikeCount}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                            }
                        }
                    }
                }
            }
        }
    }

    modActionDialog?.let { (action, uid) ->
        AlertDialog(
            onDismissRequest = { modActionDialog = null },
            title = { Text("Apply ${action.replace('_', ' ').replaceFirstChar { it.uppercase() }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdminConstants.RULE_LABELS.forEach { (k, label) ->
                            FilterChip(selected = ruleKey == k, onClick = { ruleKey = k }, label = { Text(label, maxLines = 1) })
                        }
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.moderateUser(uid, action, ruleKey, reason.ifBlank { ModerationService.ruleLabel(ruleKey) })
                    reason = ""
                    modActionDialog = null
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { modActionDialog = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminReportsTab(state: AdminUiState, vm: AdminViewModel) {
    var statusFilter by remember { mutableStateOf("all") }
    var noteDrafts by remember { mutableStateOf(mapOf<String, String>()) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("all") + AdminConstants.REPORT_STATUSES).forEach { st ->
                FilterChip(selected = statusFilter == st, onClick = { statusFilter = st; vm.filterReports(st, "all") }, label = { Text(st) }, modifier = Modifier.height(48.dp))
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.reports, key = { it.id }) { r ->
                val bmp = rememberDecodedBitmap(r.reportedMessageMediaUrl)
                val note = noteDrafts[r.id].orEmpty()
                Surface(shape = RoundedCornerShape(14.dp), color = CardBg, modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(14.dp))) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${r.category} · ${r.status.uppercase()} (${r.targetType})", color = StatusWarning, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        Text("Reported: ${r.reportedDisplayName.ifBlank { r.reportedUserId }} by ${r.reporterId}", color = Color.White, style = MaterialTheme.typography.bodySmall)
                        if (r.details.isNotBlank()) Text(r.details, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
                        if (bmp != null) {
                            Image(bitmap = bmp.asImageBitmap(), contentDescription = "Reported media", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(10.dp)))
                        }
                        if (r.status == "pending" || r.status == "under_review") {
                            OutlinedTextField(value = note, onValueChange = { noteDrafts = noteDrafts + (r.id to it) }, label = { Text("Admin note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { vm.actOnReport(r, "dismiss", note) }) { Text("Reject") }
                                OutlinedButton(onClick = { vm.actOnReport(r, "delete_message", note) }) { Text("Delete Msg") }
                                Button(onClick = { vm.actOnReport(r, "warn", note) }) { Text("Warn") }
                                Button(onClick = { vm.actOnReport(r, "suspend", note) }, colors = ButtonDefaults.buttonColors(containerColor = StatusWarning)) { Text("Suspend") }
                                Button(onClick = { vm.actOnReport(r, "ban", note) }, colors = ButtonDefaults.buttonColors(containerColor = StatusError)) { Text("Ban") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminFamiliesTab(state: AdminUiState, vm: AdminViewModel) {
    var suspendTarget by remember { mutableStateOf<AdminFamilyItem?>(null) }
    var suspendReason by remember { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.families, key = { it.id }) { fam ->
            Surface(shape = RoundedCornerShape(14.dp), color = CardBg, modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fam.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (fam.isSuspended) "SUSPENDED" else "ACTIVE", color = if (fam.isSuspended) StatusError else StatusSuccess, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Text("${fam.memberCount} members · Owner: ${fam.ownerId.take(12)} · Reports: ${fam.reportsCount}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                    if (fam.isSuspended && fam.suspendedReason.isNotBlank()) Text("Reason: ${fam.suspendedReason}", color = StatusError, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (fam.isSuspended) {
                            Button(onClick = { vm.toggleFamilySuspend(fam, false, "") }, colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess)) { Text("Unsuspend") }
                        } else {
                            Button(onClick = { suspendTarget = fam }, colors = ButtonDefaults.buttonColors(containerColor = StatusWarning)) { Text("Suspend") }
                        }
                        OutlinedButton(onClick = { vm.deleteFamilyAdmin(fam.id) }) { Text("Delete", color = StatusError) }
                    }
                }
            }
        }
    }

    suspendTarget?.let { fam ->
        AlertDialog(
            onDismissRequest = { suspendTarget = null },
            title = { Text("Suspend ${fam.name}?") },
            text = { OutlinedTextField(value = suspendReason, onValueChange = { suspendReason = it }, label = { Text("Suspension reason shown to members") }) },
            confirmButton = {
                Button(onClick = {
                    vm.toggleFamilySuspend(fam, true, suspendReason.ifBlank { "Suspended for policy review." })
                    suspendReason = ""
                    suspendTarget = null
                }, colors = ButtonDefaults.buttonColors(containerColor = StatusError)) { Text("Suspend Family") }
            },
            dismissButton = { TextButton(onClick = { suspendTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminAppealsTab(state: AdminUiState, vm: AdminViewModel) {
    var noteDrafts by remember { mutableStateOf(mapOf<String, String>()) }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.appeals, key = { it.id }) { apl ->
            val note = noteDrafts[apl.id].orEmpty()
            Surface(shape = RoundedCornerShape(14.dp), color = CardBg, modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${apl.userDisplayName} · ${apl.status.uppercase()}", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Original: ${apl.originalReason}", color = StatusWarning, style = MaterialTheme.typography.bodySmall)
                    Text("Appeal: ${apl.reason}", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
                    if (apl.status == "pending") {
                        OutlinedTextField(value = note, onValueChange = { noteDrafts = noteDrafts + (apl.id to it) }, label = { Text("Admin note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.decideAppeal(apl, true, note) }, colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess)) { Text("Approve & Restore") }
                            OutlinedButton(onClick = { vm.decideAppeal(apl, false, note) }) { Text("Reject", color = StatusError) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminTicketsTab(state: AdminUiState, vm: AdminViewModel) {
    var replyDrafts by remember { mutableStateOf(mapOf<String, String>()) }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.tickets, key = { it.id }) { t ->
            val draft = replyDrafts[t.id].orEmpty()
            Surface(shape = RoundedCornerShape(14.dp), color = CardBg, modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.subject, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(t.status.uppercase(), color = if (t.status == "open") StatusWarning else StatusSuccess, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${t.displayName} (${t.category}) · ${t.userEmail}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                    Text(t.message, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
                    t.replies.forEach { r ->
                        Text("${r.senderName}: ${r.message}", color = if (r.senderRole == "user") Color(0xFF94A3B8) else StatusInfo, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = draft, onValueChange = { replyDrafts = replyDrafts + (t.id to it) }, placeholder = { Text("Reply...") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { vm.replyTicketAsAdmin(t.id, draft); replyDrafts = replyDrafts - t.id }, enabled = draft.isNotBlank()) { Text("Reply") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.setTicketStatusAsAdmin(t.id, if (t.status == "closed") "open" else "closed") }) {
                            Text(if (t.status == "closed") "Reopen" else "Close Ticket")
                        }
                    }
                }
            }
        }
    }
}
