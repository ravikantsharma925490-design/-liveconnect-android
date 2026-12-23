package com.example.ui.moderation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AccountModerationStatus
import com.example.data.model.AdminAppealItem
import com.example.data.model.ModerationTemplatePreview
import com.example.data.model.UnreadWarningBannerItem
import com.example.moderation.ModerationService
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun WarningsBannerModal(
    warnings: List<UnreadWarningBannerItem>,
    onAcknowledge: () -> Unit
) {
    if (warnings.isEmpty()) return
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(max = 640.dp)
                    .border(1.5.dp, StatusWarning, RoundedCornerShape(24.dp))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(StatusWarning.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Official Account Warning", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "${warnings.size} unread safety notice${if (warnings.size > 1) "s" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarning
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        warnings.forEach { w ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            text = "Strike #${w.strikeNumber} · ${ModerationService.ruleLabel(w.ruleBroken)}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StatusWarning,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (w.createdAt.isNotBlank()) {
                                            Text(w.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(w.reason, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        Text(
                            text = "Repeated violations trigger automatic temporary restrictions, suspensions, or permanent bans. Review our Community Guidelines in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = onAcknowledge,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusWarning),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ack_warnings_button")
                    ) {
                        Text("I Understand")
                    }
                }
            }
        }
    }
}

@Composable
fun AccountRestoredModal(
    strikeCount: Int,
    threshold: Int,
    onContinue: () -> Unit
) {
    Dialog(
        onDismissRequest = onContinue,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .border(1.5.dp, StatusSuccess, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(60.dp).clip(CircleShape).background(StatusSuccess.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(34.dp))
                    }
                    Text("Account Restored", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = StatusSuccess)
                    Text(
                        text = "Your account access has been fully restored. All messaging, calling, and discovery features are available again.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "Current strikes: $strikeCount / $threshold",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                    Text(
                        text = "Please continue following our Community Guidelines to avoid future restrictions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onContinue,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("restored_continue_button")
                    ) {
                        Text("Continue to LiveConnect")
                    }
                }
            }
        }
    }
}

@Composable
fun AppealFlowModal(
    moderation: AccountModerationStatus,
    appeals: List<AdminAppealItem>,
    isSubmitting: Boolean,
    onSubmit: (reason: String, fileBytes: ByteArray?, fileName: String?, mimeType: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var reason by remember { mutableStateOf("") }
    var docBytes by remember { mutableStateOf<ByteArray?>(null) }
    var docName by remember { mutableStateOf<String?>(null) }
    var docMime by remember { mutableStateOf<String?>(null) }
    var docError by remember { mutableStateOf<String?>(null) }

    val latest = moderation.latestAppeal ?: appeals.firstOrNull()
    val hasPending = latest?.status == "pending" || appeals.any { it.status == "pending" }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        docError = null
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        val allowed = setOf("image/jpeg", "image/jpg", "image/png", "application/pdf")
        if (mime !in allowed) {
            docError = "Only JPG, PNG, or PDF files are supported."
            return@rememberLauncherForActivityResult
        }
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            docError = "Unable to read selected file."
            return@rememberLauncherForActivityResult
        }
        if (bytes.size > 5 * 1024 * 1024) {
            docError = "Verification document must be 5 MB or smaller."
            return@rememberLauncherForActivityResult
        }
        val resolvedName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "verification_doc"
        docBytes = bytes
        docName = resolvedName
        docMime = mime
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .heightIn(max = 720.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("Appeal & Verification Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close appeal modal")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 3-step appeal tracker
                        val stepIndex = when (latest?.status) {
                            "approved", "rejected" -> 3
                            "pending" -> 2
                            else -> 0
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Appeal Review Tracker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    AppealStepPill("1. Submitted", active = stepIndex >= 1, color = StatusInfo)
                                    AppealStepPill("2. In Review", active = stepIndex >= 2, color = StatusWarning)
                                    AppealStepPill(
                                        label = if (latest?.status == "rejected") "3. Rejected" else "3. Approved",
                                        active = stepIndex >= 3,
                                        color = if (latest?.status == "rejected") StatusError else StatusSuccess
                                    )
                                }
                                if (latest != null) {
                                    if (latest.decisionDueAt.isNotBlank() && latest.status == "pending") {
                                        Text(
                                            "48-hour SLA · Target decision by ${latest.decisionDueAt.take(16).replace('T', ' ')}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusWarning
                                        )
                                    }
                                    if (!latest.adminNote.isNullOrBlank()) {
                                        Text("Reviewer note: ${latest.adminNote}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }

                        if (hasPending) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StatusWarning.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth().border(1.dp, StatusWarning.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Text(
                                    text = "You currently have a pending appeal under review. Our moderation team reviews appeals within 48 hours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        } else if (moderation.canAppeal || moderation.status != "active") {
                            Text("Submit an Appeal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = reason,
                                onValueChange = { if (it.length <= 2000) reason = it },
                                label = { Text("Explain what happened (10–2000 chars)") },
                                supportingText = { Text("${reason.length} / 2000") },
                                minLines = 4,
                                modifier = Modifier.fillMaxWidth().testTag("appeal_flow_reason_input")
                            )

                            OutlinedButton(
                                onClick = { docPicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf")) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (docName == null) "Attach Verification Doc (JPG/PNG/PDF ≤ 5 MB)" else "Attached: $docName")
                            }

                            if (docName != null) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text("${docName} (${(docBytes?.size ?: 0) / 1024} KB)", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                                    IconButton(onClick = { docBytes = null; docName = null; docMime = null }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove attachment")
                                    }
                                }
                            }
                            if (docError != null) {
                                Text(docError!!, style = MaterialTheme.typography.labelSmall, color = StatusError)
                            }

                            Button(
                                onClick = {
                                    onSubmit(reason.trim(), docBytes, docName, docMime)
                                },
                                enabled = !isSubmitting && reason.trim().length in 10..2000,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("appeal_flow_submit_button")
                            ) {
                                if (isSubmitting) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Text("Submit Appeal")
                                }
                            }
                        } else {
                            Text(
                                "Your account is currently in good standing and has no active restrictions requiring an appeal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusSuccess
                            )
                        }

                        if (appeals.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("Appeal History (${appeals.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            appeals.forEach { item ->
                                val stColor = when (item.status) {
                                    "approved" -> StatusSuccess
                                    "rejected" -> StatusError
                                    else -> StatusWarning
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(item.status.uppercase(), style = MaterialTheme.typography.labelMedium, color = stColor, fontWeight = FontWeight.Bold)
                                            Text(item.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text(item.reason, style = MaterialTheme.typography.bodySmall)
                                        if (!item.verificationDocName.isNullOrBlank()) {
                                            Text("Attachment: ${item.verificationDocName}", style = MaterialTheme.typography.labelSmall, color = StatusInfo)
                                        }
                                        if (!item.adminNote.isNullOrBlank()) {
                                            Text("Admin note: ${item.adminNote}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppealStepPill(label: String, active: Boolean, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) color.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) color else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun ModerationTemplatesModal(
    templates: List<ModerationTemplatePreview>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedIdx by remember { mutableIntStateOf(0) }
    var copiedFeedback by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .heightIn(max = 720.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.MailOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("Email & Notification Templates", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close templates")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (templates.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        val active = templates[selectedIdx.coerceIn(0, templates.lastIndex)]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            templates.forEachIndexed { idx, tpl ->
                                FilterChip(
                                    selected = idx == selectedIdx,
                                    onClick = { selectedIdx = idx; copiedFeedback = false },
                                    label = { Text(tpl.label) },
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // In-app notification card preview
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("In-App Push / Banner Preview (${active.badge})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    Text(active.notificationTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(active.notificationBody, style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Email Subject: ${active.emailSubject}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Moderation Email HTML", active.emailHtml))
                                        copiedFeedback = true
                                    },
                                    modifier = Modifier.height(48.dp).testTag("copy_template_html_button")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (copiedFeedback) "Copied" else "Copy HTML")
                                }
                            }

                            // Strictly sandboxed HTML email preview (no JS, no file/content access)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            settings.javaScriptEnabled = false
                                            settings.allowFileAccess = false
                                            settings.allowContentAccess = false
                                            settings.setSupportMultipleWindows(false)
                                        }
                                    },
                                    update = { webView ->
                                        webView.loadDataWithBaseURL(null, active.emailHtml, "text/html", "utf-8", null)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UnderMaintenanceScreen(
    message: String,
    isChecking: Boolean,
    showSignOut: Boolean,
    onCheckStatus: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)
        ) {
            Box(
                modifier = Modifier.size(80.dp).clip(CircleShape).background(StatusWarning.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Build, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(40.dp))
            }
            Text("Scheduled Maintenance", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(18.dp)
                )
            }
            Button(
                onClick = onCheckStatus,
                enabled = !isChecking,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("maintenance_check_status_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Check Status")
                }
            }
            if (showSignOut) {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("maintenance_sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}
