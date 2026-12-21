package com.example.ui.moderation

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConstants
import com.example.data.model.OfficialSocialHandle
import com.example.data.model.SupportTicketItem
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

private data class FaqEntry(
    val id: String,
    val category: String,
    val question: String,
    val answer: String
)

private val HELP_FAQ_CATEGORIES = listOf("All", "Account", "Messaging", "Calls", "Families", "Safety")

private val HELP_FAQS = listOf(
    FaqEntry(
        id = "faq_mutual",
        category = "Messaging",
        question = "Why can't I message or call someone right away?",
        answer = "To protect privacy, 1-to-1 chats and calls require mutual follow (both accounts follow each other) or an accepted follow request on private accounts."
    ),
    FaqEntry(
        id = "faq_privacy",
        category = "Account",
        question = "How do Public vs Private accounts work?",
        answer = "Public accounts let anyone follow immediately. Private accounts hold incoming follow requests until you approve or decline them in your Follows & Requests modal."
    ),
    FaqEntry(
        id = "faq_2fa",
        category = "Account",
        question = "How do I protect my account with Two-Step Verification?",
        answer = "Open Settings > Security to link an authenticator app (TOTP), generate one-time backup codes, and review active devices."
    ),
    FaqEntry(
        id = "faq_media",
        category = "Messaging",
        question = "What media limits apply to photos, videos, and voice notes?",
        answer = "Profile avatars are compressed under 1 MB, chat photos under 2 MB, voice notes up to 10 MB, and videos up to 50 MB."
    ),
    FaqEntry(
        id = "faq_calls",
        category = "Calls",
        question = "Why isn't audio or video working during a call?",
        answer = "Make sure Microphone and Camera permissions are enabled in Settings > Device Permissions, and switch audio routes (Earpiece/Speaker) from the call screen."
    ),
    FaqEntry(
        id = "faq_families",
        category = "Families",
        question = "How do Family group chats and invite links work?",
        answer = "Owners can enable or pause invite links, require approval for new members, assign relation tags (Mom, Bro, Bestie), and switch admin-only posting."
    ),
    FaqEntry(
        id = "faq_strikes",
        category = "Safety",
        question = "How do moderation warnings, strikes, and appeals work?",
        answer = "Policy violations add strikes (Warning -> Restricted -> Suspended -> Disabled). You can view your status and submit an appeal under Settings > Account Status & Strikes."
    )
)

@Composable
fun HelpCenterPane(
    tickets: List<SupportTicketItem>,
    officialSocialHandles: List<OfficialSocialHandle>,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenSupportTickets: (String?) -> Unit,
    onSubmitProblemReport: (category: String, description: String, onSuccess: () -> Unit) -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    var faqQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var expandedFaqId by remember { mutableStateOf<String?>(null) }
    var showReportForm by remember { mutableStateOf(false) }
    var reportCategory by remember { mutableStateOf("bug") }
    var reportText by remember { mutableStateOf("") }

    val openTicketsCount = remember(tickets) {
        tickets.count { it.status != "closed" && it.status != "resolved" }
    }
    val filteredFaqs = remember(faqQuery, selectedCategory) {
        val q = faqQuery.trim().lowercase()
        HELP_FAQS.filter { item ->
            val catOk = selectedCategory == "All" || item.category.equals(selectedCategory, ignoreCase = true)
            val queryOk = q.isEmpty() ||
                item.question.lowercase().contains(q) ||
                item.answer.lowercase().contains(q) ||
                item.category.lowercase().contains(q)
            catOk && queryOk
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Primary Support Tickets & Report Problem CTA card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Need help from LiveConnect Support?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (openTicketsCount > 0) "$openTicketsCount active support ticket(s)" else "Track support threads or submit an issue",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onOpenSupportTickets(null) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("help_open_tickets_button")
                    ) {
                        Text(if (tickets.isNotEmpty()) "Support Tickets (${tickets.size})" else "Support Tickets", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showReportForm = !showReportForm },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp).testTag("help_toggle_report_button")
                    ) {
                        Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Report Bug")
                    }
                }
            }
        }

        AnimatedVisibility(visible = showReportForm) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Report a Problem", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = reportCategory,
                        onValueChange = { reportCategory = it },
                        label = { Text("Category (bug, audio, video, crash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reportText,
                        onValueChange = { reportText = it.take(2000) },
                        label = { Text("Describe the issue (min 10 characters)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("help_report_input")
                    )
                    Button(
                        onClick = {
                            onSubmitProblemReport(reportCategory, reportText) {
                                reportText = ""
                                showReportForm = false
                            }
                        },
                        enabled = reportText.trim().length >= 10,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("help_report_submit")
                    ) {
                        Text("Submit Problem Report")
                    }
                }
            }
        }

        // Categorized FAQs
        Text("Frequently Asked Questions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = faqQuery,
            onValueChange = { faqQuery = it },
            placeholder = { Text("Search FAQs...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (faqQuery.isNotEmpty()) {
                    IconButton(onClick = { faqQuery = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("help_faq_search")
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HELP_FAQ_CATEGORIES.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat) },
                    modifier = Modifier.height(48.dp)
                )
            }
        }

        filteredFaqs.forEach { faq ->
            val expanded = expandedFaqId == faq.id
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { expandedFaqId = if (expanded) null else faq.id }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = faq.category.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = faq.question,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand"
                        )
                    }
                    AnimatedVisibility(visible = expanded) {
                        Text(
                            text = faq.answer,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        // Quick Troubleshooting & Safety Guidelines
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = StatusInfo, modifier = Modifier.size(20.dp))
                    Text("Quick Troubleshooting", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Text("• Not receiving alerts? Allow Notification permission in Settings > Notifications.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• Calls have no sound? Check Microphone & Camera permissions in Device Permissions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• Offline messages or status delayed? Toggle Airplane mode or reopen chat to refresh Firestore sync.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(20.dp))
                    Text("Safety Guidelines", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Text("• LiveConnect is strictly 18+. Never share personal phone numbers, OTPs, or financial details.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• Use Block & Report inside profiles, direct chats, or Family chats to keep your spaces safe.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Official Social Handles synced live from app_config/settings
        if (officialSocialHandles.isNotEmpty()) {
            Text("Official LiveConnect Channels", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    officialSocialHandles.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetUrl = item.url.trim()
                                    if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                        }.onFailure {
                                            onShowToast("${item.label}: ${item.handle}")
                                        }
                                    } else {
                                        onShowToast("${item.label}: ${item.handle}")
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(item.handle.ifBlank { item.url }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Outlined.OpenInNew, contentDescription = "Open ${item.label}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        if (idx < officialSocialHandles.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }

        // Legal Documents
        Text("Legal & Policies", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable { onOpenPrivacy() }
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Privacy Policy & 18+ Safety", style = MaterialTheme.typography.titleSmall)
                    Text("How your profile, security & data are protected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable { onOpenTerms() }
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Terms & Community Guidelines", style = MaterialTheme.typography.titleSmall)
                    Text("Eligibility, acceptable conduct & enforcement", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportTicketsModal(
    tickets: List<SupportTicketItem>,
    selectedTicketId: String?,
    onSelectTicket: (String?) -> Unit,
    onCreateTicket: (category: String, subject: String, message: String, onDone: () -> Unit) -> Unit,
    onReplyTicket: (ticketId: String, message: String, onDone: () -> Unit) -> Unit,
    onCloseTicket: (ticketId: String) -> Unit,
    onDismiss: () -> Unit
) {
    var creatingNew by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("general") }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var replyDraft by remember(selectedTicketId) { mutableStateOf("") }

    val selectedTicket = remember(tickets, selectedTicketId) {
        selectedTicketId?.let { id -> tickets.firstOrNull { it.id == id } }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedTicket != null || creatingNew) {
                    IconButton(
                        onClick = {
                            creatingNew = false
                            onSelectTicket(null)
                        },
                        modifier = Modifier.testTag("support_modal_back")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
                Text(
                    text = when {
                        creatingNew -> "New Support Ticket"
                        selectedTicket != null -> selectedTicket.subject
                        else -> "Support Tickets"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTicket == null && !creatingNew) {
                    IconButton(
                        onClick = { creatingNew = true },
                        modifier = Modifier.testTag("support_new_ticket_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Create new ticket", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("support_modal_close")) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))

            when {
                creatingNew -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Category", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("support_ticket_subject_input")
                        )
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it.take(3000) },
                            label = { Text("Describe your issue (min 5 characters)") },
                            minLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("support_ticket_message_input")
                        )
                        Button(
                            onClick = {
                                onCreateTicket(category, subject, message) {
                                    subject = ""
                                    message = ""
                                    creatingNew = false
                                }
                            },
                            enabled = message.trim().length >= 5,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("support_ticket_submit")
                        ) {
                            Text("Submit Support Ticket")
                        }
                    }
                }

                selectedTicket != null -> {
                    val statusInfo = resolveTicketDisplayStatus(selectedTicket)
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = selectedTicket.category.replace('_', ' ').uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = statusInfo.second.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = statusInfo.first,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusInfo.second,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(selectedTicket.message, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Opened ${selectedTicket.createdAt.take(10)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        items(selectedTicket.replies, key = { it.id }) { r ->
                            val isUser = r.senderRole == "user"
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isUser) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (isUser) "You" else "${r.senderName} (${r.senderRole.replace('_', ' ')})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isUser) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = r.createdAt.take(16).replace('T', ' '),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(r.message, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (selectedTicket.status != "closed" && selectedTicket.status != "resolved") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = replyDraft,
                                    onValueChange = { replyDraft = it.take(2000) },
                                    placeholder = { Text("Write a follow-up reply...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("support_reply_input")
                                )
                                Button(
                                    onClick = {
                                        onReplyTicket(selectedTicket.id, replyDraft) { replyDraft = "" }
                                    },
                                    enabled = replyDraft.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(52.dp).testTag("support_reply_send")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send reply", modifier = Modifier.size(18.dp))
                                }
                            }
                            TextButton(
                                onClick = { onCloseTicket(selectedTicket.id) },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Mark Resolved / Close Ticket", color = StatusError)
                            }
                        }
                    } else {
                        Text(
                            text = "This ticket is closed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                }

                else -> {
                    if (tickets.isEmpty()) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            Text("No support tickets yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Need help with your account, calls, or safety? Create a ticket to message our support team.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { creatingNew = true }, modifier = Modifier.height(48.dp)) {
                                Text("Create Support Ticket")
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(tickets, key = { it.id }) { t ->
                                val statusInfo = resolveTicketDisplayStatus(t)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectTicket(t.id) }
                                        .testTag("support_ticket_card_${t.id}")
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = t.subject,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = statusInfo.second.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = statusInfo.first,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = statusInfo.second,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = t.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${t.category.replace('_', ' ')} · ${t.replies.size} repl${if (t.replies.size == 1) "y" else "ies"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = t.updatedAt.take(10),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(14.dp)) }
                        }
                    }
                }
            }
        }
    }
}

private fun resolveTicketDisplayStatus(ticket: SupportTicketItem): Pair<String, Color> {
    return when {
        ticket.status == "closed" || ticket.status == "resolved" -> "CLOSED" to StatusInfo
        ticket.status == "answered" || ticket.replies.lastOrNull()?.senderRole in setOf("admin", "support", "moderator", "super_admin") ->
            "IN PROGRESS" to StatusSuccess
        else -> "OPEN" to StatusWarning
    }
}
