package com.example.ui.moderation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountModerationStatus
import com.example.data.model.AccountStatusBundle
import com.example.data.model.AdminConstants
import com.example.data.model.AnnouncementItem
import com.example.data.model.OfficialMessageItem
import com.example.data.model.SupportTicketItem
import com.example.moderation.ModerationService
import com.example.ui.chat.rememberDecodedBitmap
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay

@Composable
fun BannedScreen(
    moderation: AccountModerationStatus,
    onSubmitAppeal: (String, () -> Unit) -> Unit,
    onOpenAppealFlow: () -> Unit = {},
    onPollRestoration: () -> Unit = {},
    onSignOut: () -> Unit
) {
    var appealText by remember { mutableStateOf("") }
    val isPermanent = moderation.status == "disabled"
    val badgeColor = if (isPermanent) StatusError else StatusWarning
    val badgeText = if (isPermanent) "Permanent Ban · Disabled" else "Temporary Suspension"

    LaunchedEffect(moderation.status) {
        while (moderation.status == "suspended" || moderation.status == "disabled") {
            delay(12_000L)
            onPollRestoration()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(badgeColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = badgeColor, modifier = Modifier.size(36.dp))
        }
        Text(badgeText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = badgeColor)

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Rule broken: ${ModerationService.ruleLabel(moderation.ruleBroken ?: "community_guidelines")}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Reason: ${moderation.banReason ?: "Community safety enforcement."}", style = MaterialTheme.typography.bodyMedium)
                moderation.banUntil?.let { Text("Suspension ends: ${it.take(10)}", style = MaterialTheme.typography.bodySmall, color = StatusWarning) }
                moderation.scheduledDeletionAt?.let {
                    Text("Account data scheduled for deletion on ${it.take(10)} unless an appeal is approved.", style = MaterialTheme.typography.bodySmall, color = StatusError)
                }
            }
        }

        val latest = moderation.latestAppeal
        if (latest != null) {
            val appColor = when (latest.status) {
                "approved" -> StatusSuccess
                "rejected" -> StatusError
                else -> StatusWarning
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = appColor.copy(alpha = 0.10f),
                modifier = Modifier.fillMaxWidth().border(1.dp, appColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Appeal Status: ${latest.status.uppercase()}", style = MaterialTheme.typography.titleSmall, color = appColor, fontWeight = FontWeight.Bold)
                    Text(latest.reason, style = MaterialTheme.typography.bodySmall)
                    if (!latest.adminNote.isNullOrBlank()) {
                        Text("Admin note: ${latest.adminNote}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Button(
            onClick = onOpenAppealFlow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_appeal_center_button")
        ) {
            Icon(Icons.Outlined.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Open Appeal & Verification Center")
        }

        if (moderation.canAppeal) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Quick Appeal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = appealText,
                        onValueChange = { if (it.length <= 2000) appealText = it },
                        label = { Text("Explain why your account should be restored") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("appeal_reason_input")
                    )
                    Button(
                        onClick = { onSubmitAppeal(appealText) { appealText = "" } },
                        enabled = appealText.trim().length >= 10,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_appeal_button")
                    ) { Text("Submit Quick Appeal") }
                }
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Sign Out")
        }
    }
}

@Composable
fun AnnouncementBanner(
    announcement: AnnouncementItem,
    onOpenOfficial: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenOfficial)
    ) {
        Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(announcement.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(announcement.message, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Dismiss announcement", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun OfficialChatWindow(
    messages: List<OfficialMessageItem>,
    onBack: () -> Unit,
    onDeleteForMe: (String) -> Unit,
    onClearForMe: () -> Unit = {},
    onMarkAsRead: () -> Unit = {}
) {
    BackHandler { onBack() }
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("official_chat_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("LiveConnect Official", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            VerifiedBadge(size = 16.dp)
                        }
                        Text("Official announcements · Read-only", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("official_chat_menu_button")
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Official chat options")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Mark as read") },
                                onClick = {
                                    menuExpanded = false
                                    onMarkAsRead()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear chat for me", color = StatusError) },
                                onClick = {
                                    menuExpanded = false
                                    onClearForMe()
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "No official announcements yet. Important updates from the LiveConnect team will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    val bmp = rememberDecodedBitmap(msg.imageUrl)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("LiveConnect Official", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                VerifiedBadge(size = 13.dp)
                                Spacer(Modifier.weight(1f))
                                Text(msg.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                IconButton(onClick = { onDeleteForMe(msg.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete for me", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Announcement image",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                                )
                            }
                            if (msg.text.isNotBlank()) {
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text("Only LiveConnect Official can send messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AccountStatusAndStrikesPane(
    moderation: AccountModerationStatus,
    bundle: AccountStatusBundle = AccountStatusBundle(moderation = moderation),
    warningThreshold: Int = 3,
    isExportingData: Boolean = false,
    onSubmitAppeal: (String, () -> Unit) -> Unit = { _, _ -> },
    onOpenAppealFlow: () -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    onExportData: () -> Unit = {},
    onDeactivateAccount: () -> Unit = {}
) {
    var showDeactivateConfirm by remember { mutableStateOf(false) }
    val statusColor = when (moderation.status) {
        "active" -> StatusSuccess
        "restricted" -> StatusWarning
        else -> StatusError
    }

    val ladderSteps = listOf(
        "Good Standing" to "0 strikes · Full access",
        "Warning" to "Formal safety notice recorded",
        "Restricted" to "Messaging & calling paused",
        "Suspended" to "Temporary full lock",
        "Disabled" to "Permanent ban · 30-day review"
    )
    val activeStepIdx = when (moderation.status) {
        "disabled" -> 4
        "suspended" -> 3
        "restricted" -> 2
        else -> if (moderation.strikeCount > 0 || moderation.warnings.isNotEmpty()) 1 else 0
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Account Status Banner
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = statusColor)
                        Text("Status: ${moderation.status.uppercase()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = statusColor)
                    }
                    Text("Strikes: ${moderation.strikeCount} / $warningThreshold", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
                if (!moderation.banReason.isNullOrBlank()) {
                    Text("Note: ${moderation.banReason}", style = MaterialTheme.typography.bodySmall)
                }
                moderation.restrictedUntil?.let { Text("Restriction ends: ${it.take(10)}", style = MaterialTheme.typography.bodySmall, color = StatusWarning) }
                moderation.banUntil?.let { Text("Suspension ends: ${it.take(10)}", style = MaterialTheme.typography.bodySmall, color = StatusError) }
                Button(
                    onClick = onOpenAppealFlow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("status_request_review_button")
                ) {
                    Icon(Icons.Outlined.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (moderation.latestAppeal?.status == "pending") "Track Appeal Status" else "Request Review / Appeal")
                }
            }
        }

        // 2. 5-Step Strike Enforcement Ladder
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("5-Step Strike Enforcement Ladder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                ladderSteps.forEachIndexed { idx, (title, sub) ->
                    val isCurrent = idx == activeStepIdx
                    val rungColor = when {
                        idx <= 0 -> StatusSuccess
                        idx in 1..2 -> StatusWarning
                        else -> StatusError
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) rungColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface)
                            .border(
                                1.dp,
                                if (isCurrent) rungColor else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${idx + 1}. $title", style = MaterialTheme.typography.bodyMedium, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium)
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isCurrent) {
                            Text("CURRENT", style = MaterialTheme.typography.labelSmall, color = rungColor, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 3. 6-Item Feature Permission Grid
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Feature Permissions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                bundle.permissions.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { perm ->
                            val c = if (perm.allowed) StatusSuccess else StatusError
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(perm.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text(perm.detail, style = MaterialTheme.typography.labelSmall, color = c, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 4. Warnings & Enforcement History
        if (moderation.warnings.isNotEmpty() || bundle.history.isNotEmpty()) {
            Text("Violations & History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            moderation.warnings.forEach { w ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Warning · ${ModerationService.ruleLabel(w.ruleBroken)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = StatusWarning)
                        Text(w.reason, style = MaterialTheme.typography.bodySmall)
                        Text(w.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
            bundle.history.forEach { h ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${h.actionType.uppercase()} (${h.statusApplied}) · ${ModerationService.ruleLabel(h.ruleBroken)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = StatusInfo)
                        if (h.reason.isNotBlank()) Text(h.reason, style = MaterialTheme.typography.bodySmall)
                        Text(h.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        moderation.latestAppeal?.let { apl ->
            Surface(shape = RoundedCornerShape(12.dp), color = StatusInfo.copy(alpha = 0.1f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Latest Appeal: ${apl.status.uppercase()}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = StatusInfo)
                    Text(apl.reason, style = MaterialTheme.typography.bodySmall)
                    if (!apl.adminNote.isNullOrBlank()) Text("Admin note: ${apl.adminNote}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 5. Data Export, Templates & Temporary Deactivation
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        OutlinedButton(
            onClick = onExportData,
            enabled = !isExportingData,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_data_button")
        ) {
            if (isExportingData) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download Your Data (JSON)")
            }
        }
        OutlinedButton(
            onClick = onOpenTemplates,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_templates_button")
        ) {
            Icon(Icons.Outlined.MailOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Email & Notification Templates")
        }
        OutlinedButton(
            onClick = { showDeactivateConfirm = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("deactivate_account_button")
        ) {
            Icon(Icons.Outlined.PauseCircle, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Temporarily Deactivate Account", color = StatusError)
        }
    }

    if (showDeactivateConfirm) {
        AlertDialog(
            onDismissRequest = { showDeactivateConfirm = false },
            title = { Text("Temporarily Deactivate Account?") },
            text = { Text("Your profile will be hidden and all active sessions will be signed out until you sign back in.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateConfirm = false
                        onDeactivateAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                    modifier = Modifier.height(48.dp)
                ) { Text("Deactivate") }
            },
            dismissButton = {
                TextButton(onClick = { showDeactivateConfirm = false }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun SupportTicketsHelpPane(
    tickets: List<SupportTicketItem>,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    onCreateTicket: (category: String, subject: String, message: String, onDone: () -> Unit) -> Unit,
    onReplyTicket: (ticketId: String, message: String, onDone: () -> Unit) -> Unit,
    onCloseTicket: (ticketId: String) -> Unit
) {
    var category by remember { mutableStateOf("general") }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var replyDrafts by remember { mutableStateOf(mapOf<String, String>()) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().clickable { onOpenPrivacy() }
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Gavel, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Privacy Policy & 18+ Safety", style = MaterialTheme.typography.titleSmall)
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().clickable { onOpenTerms() }
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Gavel, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Terms & Community Guidelines", style = MaterialTheme.typography.titleSmall)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Contact Support / Report a Problem", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminConstants.TICKET_CATEGORIES.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.height(48.dp)
                )
            }
        }
        OutlinedTextField(
            value = subject,
            onValueChange = { subject = it.take(120) },
            label = { Text("Subject") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = message,
            onValueChange = { message = it.take(3000) },
            label = { Text("Describe your issue") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth().testTag("support_ticket_message_input")
        )
        Button(
            onClick = { onCreateTicket(category, subject, message) { subject = ""; message = "" } },
            enabled = message.trim().length >= 5,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("support_ticket_submit")
        ) { Text("Create Support Ticket") }

        if (tickets.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("My Tickets (${tickets.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            tickets.forEach { t ->
                val statusColor = when (t.status) {
                    "answered" -> StatusSuccess
                    "closed" -> MaterialTheme.colorScheme.outline
                    else -> StatusWarning
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(t.status.uppercase(), style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                        }
                        Text(t.message, style = MaterialTheme.typography.bodySmall)
                        t.replies.forEach { r ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (r.senderRole == "user") MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(r.senderName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(r.message, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (t.status != "closed") {
                            val draft = replyDrafts[t.id].orEmpty()
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { replyDrafts = replyDrafts + (t.id to it) },
                                    placeholder = { Text("Reply...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        onReplyTicket(t.id, draft) { replyDrafts = replyDrafts - t.id }
                                    },
                                    enabled = draft.isNotBlank(),
                                    modifier = Modifier.height(48.dp)
                                ) { Text("Send") }
                            }
                            TextButton(onClick = { onCloseTicket(t.id) }) {
                                Text("Close Ticket", color = StatusError)
                            }
                        }
                    }
                }
            }
        }
    }
}
