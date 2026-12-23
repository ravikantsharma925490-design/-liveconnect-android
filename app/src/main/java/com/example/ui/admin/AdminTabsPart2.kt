package com.example.ui.admin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConstants
import com.example.data.model.AdminRole
import com.example.data.model.OfficialSocialHandle
import com.example.moderation.ModerationService
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.io.File
import java.io.FileOutputStream

@Composable
fun AdminVerificationsTab(state: AdminUiState, vm: AdminViewModel) {
    var noteDrafts by remember { mutableStateOf(mapOf<String, String>()) }
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val cardBorder = MaterialTheme.colorScheme.outlineVariant

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.verifications, key = { it.id }) { req ->
            val note = noteDrafts[req.id].orEmpty()
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${req.fullName} (@${req.username}) · ${req.status.uppercase()}", fontWeight = FontWeight.Bold)
                    Text(req.reason, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    req.link?.takeIf { it.isNotBlank() }?.let { Text("Link: $it", color = StatusInfo, style = MaterialTheme.typography.labelSmall) }
                    if (req.status == "pending") {
                        OutlinedTextField(value = note, onValueChange = { noteDrafts = noteDrafts + (req.id to it) }, label = { Text("Note / rejection reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.decideVerification(req, true, note) }, colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess), modifier = Modifier.height(48.dp)) { Text("Approve Blue Badge") }
                            OutlinedButton(onClick = { vm.decideVerification(req, false, note) }, modifier = Modifier.height(48.dp)) { Text("Reject", color = StatusError) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminOfficialChatTab(state: AdminUiState, vm: AdminViewModel) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var imagePath by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var annTitle by remember { mutableStateOf("") }
    var annMessage by remember { mutableStateOf("") }
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val cardBorder = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val canBroadcastOfficial = state.activeRole == AdminRole.SUPER_ADMIN ||
        (state.activeRole == AdminRole.MODERATOR && state.officialChatModeratorsEnabled)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val dest = File(context.cacheDir, "official_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { inp -> FileOutputStream(dest).use { out -> inp.copyTo(out) } }
                imagePath = dest.absolutePath
            }
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (editingId != null) "Edit Official Message" else "Official Chat Broadcast", fontWeight = FontWeight.Bold)
                    if (!canBroadcastOfficial) {
                        Text(
                            "Moderator posting in Official Chat is currently disabled by Super Admin (enable in Settings & PIN).",
                            color = StatusWarning,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedTextField(value = draft, onValueChange = { draft = it }, label = { Text("Official chat message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editingId == null) {
                            OutlinedButton(
                                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                enabled = canBroadcastOfficial,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(if (imagePath != null) "Image Attached" else "Attach Image")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { editingId = null; draft = "" },
                                modifier = Modifier.height(48.dp)
                            ) { Text("Cancel") }
                        }
                        Button(
                            onClick = {
                                val eid = editingId
                                if (eid != null) {
                                    vm.editOfficial(eid, draft)
                                    editingId = null
                                } else {
                                    vm.sendOfficial(draft, imagePath)
                                    imagePath = null
                                }
                                draft = ""
                            },
                            enabled = canBroadcastOfficial && (draft.isNotBlank() || imagePath != null),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(if (editingId != null) "Save Edit" else "Send Broadcast")
                        }
                    }
                }
            }
        }

        items(state.adminOfficialMessages, key = { "official_${it.id}" }) { m ->
            Surface(shape = RoundedCornerShape(12.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(m.text, style = MaterialTheme.typography.bodyMedium)
                    if (m.senderEmail.isNotBlank()) {
                        Text("By ${m.senderEmail} · ${m.senderRole}", color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (canBroadcastOfficial) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editingId = m.id; draft = m.text }, modifier = Modifier.height(48.dp)) { Text("Edit") }
                            TextButton(onClick = { vm.deleteOfficialAdmin(m.id) }, modifier = Modifier.height(48.dp)) { Text("Delete", color = StatusError) }
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(color = cardBorder, modifier = Modifier.padding(vertical = 4.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Global Announcements (Super Admin)", fontWeight = FontWeight.Bold)
                    if (state.activeRole == AdminRole.SUPER_ADMIN) {
                        OutlinedTextField(
                            value = annTitle,
                            onValueChange = { annTitle = it.take(120) },
                            label = { Text("Announcement title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = annMessage,
                            onValueChange = { annMessage = it.take(1000) },
                            label = { Text("Announcement message") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                vm.createAnnouncement(annTitle, annMessage) {
                                    annTitle = ""
                                    annMessage = ""
                                }
                            },
                            enabled = annTitle.trim().isNotBlank() && annMessage.trim().isNotBlank(),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Publish Global Announcement")
                        }
                    } else {
                        Text(
                            "Only Super Admin can publish or delete global announcements.",
                            color = muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        items(state.adminAnnouncements, key = { "ann_${it.id}" }) { ann ->
            Surface(shape = RoundedCornerShape(12.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(12.dp))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ann.title, color = StatusInfo, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text(ann.message, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${ann.createdByEmail.ifBlank { ann.createdBy }} · ${ann.createdAt.take(19)}",
                        color = muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (state.activeRole == AdminRole.SUPER_ADMIN) {
                        TextButton(onClick = { vm.deleteAnnouncement(ann.id) }, modifier = Modifier.height(48.dp)) {
                            Text("Delete Announcement", color = StatusError)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminBannedWordsTab(state: AdminUiState, vm: AdminViewModel) {
    var editingWordId by remember { mutableStateOf<String?>(null) }
    var word by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("block") }
    var mode by remember { mutableStateOf("substring") }
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val cardBorder = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text(if (editingWordId != null) "Edit banned word or phrase" else "Add banned word or phrase") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_banned_word_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = action == "block", onClick = { action = "block" }, label = { Text("Block") }, modifier = Modifier.height(48.dp))
                    FilterChip(selected = action == "flag", onClick = { action = "flag" }, label = { Text("Flag") }, modifier = Modifier.height(48.dp))
                    FilterChip(selected = mode == "substring", onClick = { mode = "substring" }, label = { Text("Contains") }, modifier = Modifier.height(48.dp))
                    FilterChip(selected = mode == "exact", onClick = { mode = "exact" }, label = { Text("Exact") }, modifier = Modifier.height(48.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            vm.saveBannedWord(editingWordId, word, mode, action)
                            editingWordId = null
                            word = ""
                        },
                        enabled = word.isNotBlank(),
                        modifier = Modifier.height(48.dp).testTag("admin_save_banned_word")
                    ) {
                        Text(if (editingWordId != null) "Save Changes" else "Add Word")
                    }
                    if (editingWordId != null) {
                        OutlinedButton(
                            onClick = {
                                editingWordId = null
                                word = ""
                                action = "block"
                                mode = "substring"
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Cancel Edit")
                        }
                    }
                }
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.bannedWords, key = { it.id }) { bw ->
                Surface(shape = RoundedCornerShape(10.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bw.word, fontWeight = FontWeight.SemiBold)
                            Text("${bw.action.uppercase()} · ${bw.matchMode}", color = if (bw.action == "block") StatusError else StatusWarning, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = {
                                editingWordId = bw.id
                                word = bw.word
                                action = bw.action
                                mode = bw.matchMode
                            },
                            modifier = Modifier.height(48.dp).testTag("admin_edit_banned_word_${bw.id}")
                        ) { Text("Edit") }
                        TextButton(onClick = { vm.deleteBannedWord(bw.id) }, modifier = Modifier.height(48.dp)) {
                            Text("Delete", color = StatusError)
                        }
                    }
                }
            }
            if (state.bannedIdentifiers.isNotEmpty()) {
                item { Text("Banned Identifiers (${state.bannedIdentifiers.size})", color = StatusError, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
                items(state.bannedIdentifiers, key = { it.id }) { bi ->
                    Text("${bi.identifierType}: ${bi.identifierValue}", color = muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun AdminRolesTab(state: AdminUiState, vm: AdminViewModel) {
    var targetQuery by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("moderator") }
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val cardBorder = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Assign Admin Role", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = targetQuery, onValueChange = { targetQuery = it }, label = { Text("Username or email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = role == "moderator", onClick = { role = "moderator" }, label = { Text("Moderator") }, modifier = Modifier.height(48.dp))
                    FilterChip(selected = role == "support", onClick = { role = "support" }, label = { Text("Support") }, modifier = Modifier.height(48.dp))
                }
                Button(onClick = { vm.assignAdminRole(targetQuery, role); targetQuery = "" }, enabled = targetQuery.isNotBlank(), modifier = Modifier.height(48.dp)) { Text("Assign Role") }
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.adminRoles, key = { it.userId }) { ar ->
                Surface(shape = RoundedCornerShape(12.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ar.displayName} (@${ar.username})", fontWeight = FontWeight.SemiBold)
                            Text("${ar.email} · ${ar.adminRole}", color = StatusInfo, style = MaterialTheme.typography.labelSmall)
                        }
                        if (!ar.email.equals(AdminConstants.SUPER_ADMIN_EMAIL, ignoreCase = true)) {
                            TextButton(onClick = { vm.assignAdminRole(ar.email, "none") }, modifier = Modifier.height(48.dp)) { Text("Remove", color = StatusError) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminAuditLogsTab(state: AdminUiState, vm: AdminViewModel) {
    var query by remember { mutableStateOf("") }
    var subTab by remember { mutableStateOf("logs") } // logs | warnings
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = subTab == "logs",
                onClick = { subTab = "logs"; vm.searchAuditLogs(query) },
                label = { Text("Activity Logs (${state.auditLogs.size})") },
                modifier = Modifier.height(48.dp).testTag("admin_subtab_logs")
            )
            FilterChip(
                selected = subTab == "warnings",
                onClick = { subTab = "warnings"; vm.filterWarnings(query) },
                label = { Text("Warnings Overview (${state.warningsOverview.size})") },
                modifier = Modifier.height(48.dp).testTag("admin_subtab_warnings")
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                if (subTab == "logs") vm.searchAuditLogs(it) else vm.filterWarnings(it)
            },
            placeholder = {
                Text(
                    if (subTab == "logs") "Filter by action, admin ID, reason, or date..."
                    else "Filter warnings by user, rule, or reason..."
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (subTab == "logs") {
                items(state.auditLogs, key = { it.id }) { log ->
                    Surface(shape = RoundedCornerShape(10.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${log.action} · ${log.createdAt.take(19)}", color = StatusInfo, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text("Admin: ${log.adminId.take(10)} → Target: ${log.targetUserId.take(14)}", color = muted, style = MaterialTheme.typography.labelSmall)
                            if (log.reason.isNotBlank()) Text(log.reason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                items(state.warningsOverview, key = { it.id }) { w ->
                    Surface(shape = RoundedCornerShape(10.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${w.displayName}${if (w.username.isNotBlank()) " (@${w.username})" else ""}",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (w.acknowledged) "ACKNOWLEDGED" else "UNREAD",
                                    color = if (w.acknowledged) StatusSuccess else StatusWarning,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(ModerationService.ruleLabel(w.ruleBroken), color = StatusWarning, style = MaterialTheme.typography.labelSmall)
                            Text(w.reason, style = MaterialTheme.typography.bodySmall)
                            Text("By ${w.adminId.take(12)} · ${w.createdAt.take(19)}", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminSettingsPinTab(state: AdminUiState, vm: AdminViewModel) {
    var newPin by remember { mutableStateOf("") }
    var configKey by remember { mutableStateOf("chat_themes_config") }
    var configValue by remember { mutableStateOf(state.settingsMap["chat_themes_config"].orEmpty()) }
    var moderatorsEnabled by remember(state.officialChatModeratorsEnabled) { mutableStateOf(state.officialChatModeratorsEnabled) }
    var handlesDraft by remember(state.officialSocialHandles) { mutableStateOf(state.officialSocialHandles) }
    var maintenanceMode by remember(state.runtimeConfig.maintenanceMode) { mutableStateOf(state.runtimeConfig.maintenanceMode) }
    var maintenanceMessage by remember(state.runtimeConfig.maintenanceMessage) { mutableStateOf(state.runtimeConfig.maintenanceMessage) }
    var warningThresholdText by remember(state.runtimeConfig.warningThreshold) { mutableStateOf(state.runtimeConfig.warningThreshold.toString()) }
    var warningAutoAction by remember(state.runtimeConfig.warningAutoAction) { mutableStateOf(state.runtimeConfig.warningAutoAction) }
    var warningSuspendDaysText by remember(state.runtimeConfig.warningSuspendDays) { mutableStateOf(state.runtimeConfig.warningSuspendDays.toString()) }
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    val cardBorder = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set / Change 6-Digit Admin PIN", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New 6-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = { vm.setupOrChangePin(newPin); newPin = "" }, enabled = newPin.length == 6, modifier = Modifier.height(48.dp)) {
                        Text("Update Admin PIN")
                    }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Maintenance Mode & Warning Escalation", fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Under Maintenance Mode", style = MaterialTheme.typography.bodyMedium)
                            Text("Blocks all non-staff users with a maintenance screen", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = maintenanceMode,
                            onCheckedChange = { maintenanceMode = it },
                            modifier = Modifier.testTag("maintenance_mode_switch")
                        )
                    }
                    OutlinedTextField(
                        value = maintenanceMessage,
                        onValueChange = { maintenanceMessage = it.take(400) },
                        label = { Text("Maintenance banner message") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = warningThresholdText,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) warningThresholdText = it },
                        label = { Text("Warning strike threshold (default 3)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Auto-Action on Threshold", color = muted, style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = warningAutoAction == "suspend",
                            onClick = { warningAutoAction = "suspend" },
                            label = { Text("Temporary Suspension") },
                            modifier = Modifier.height(48.dp)
                        )
                        FilterChip(
                            selected = warningAutoAction == "ban",
                            onClick = { warningAutoAction = "ban" },
                            label = { Text("Permanent Ban") },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                    if (warningAutoAction == "suspend") {
                        OutlinedTextField(
                            value = warningSuspendDaysText,
                            onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) warningSuspendDaysText = it },
                            label = { Text("Auto-suspension duration (days, default 7)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            val thresh = warningThresholdText.toIntOrNull()?.coerceIn(1, 20) ?: 3
                            val days = warningSuspendDaysText.toIntOrNull()?.coerceIn(1, 90) ?: 7
                            vm.saveSafetySettings(
                                maintenanceMode = maintenanceMode,
                                maintenanceMessage = maintenanceMessage,
                                warningThreshold = thresh,
                                warningAutoAction = warningAutoAction,
                                warningSuspendDays = days
                            )
                        },
                        modifier = Modifier.height(48.dp).testTag("save_safety_settings_button")
                    ) {
                        Text("Save Safety & Maintenance Settings")
                    }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Official Chat & Social Handles (app_config/settings)", fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Allow Moderators in Official Chat", style = MaterialTheme.typography.bodyMedium)
                            Text("Grants moderators permission to post & edit official messages", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(checked = moderatorsEnabled, onCheckedChange = { moderatorsEnabled = it })
                    }
                    handlesDraft.forEachIndexed { idx, item ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = item.handle,
                                onValueChange = { v ->
                                    handlesDraft = handlesDraft.mapIndexed { i, h -> if (i == idx) h.copy(handle = v) else h }
                                },
                                label = { Text("${item.label} handle") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = item.url,
                                onValueChange = { v ->
                                    handlesDraft = handlesDraft.mapIndexed { i, h -> if (i == idx) h.copy(url = v) else h }
                                },
                                label = { Text("URL") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                    }
                    Button(
                        onClick = { vm.saveOfficialConfig(moderatorsEnabled, handlesDraft) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Save Official Config")
                    }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth().border(1.dp, cardBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("App Settings & app_config (e.g. Chat Themes)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = configKey, onValueChange = { configKey = it }, label = { Text("Setting key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = configValue, onValueChange = { configValue = it }, label = { Text("Value / JSON") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { vm.updateAppSetting(configKey, configValue) }, enabled = configKey.isNotBlank(), modifier = Modifier.height(48.dp)) {
                        Text("Save Setting")
                    }
                }
            }
        }
        item { HorizontalDivider(color = cardBorder) }
        items(state.settingsMap.entries.toList(), key = { it.key }) { (k, v) ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(k, color = StatusInfo, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(150.dp))
                Spacer(Modifier.width(8.dp))
                Text(v.take(100), color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            }
        }
    }
}
