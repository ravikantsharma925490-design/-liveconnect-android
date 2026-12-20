package com.example.ui.social

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.VERIFICATION_CATEGORIES
import com.example.data.model.VerificationRequestItem
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestVerificationModal(
    defaultFullName: String,
    isAlreadyVerified: Boolean,
    latestRequest: VerificationRequestItem?,
    isBusy: Boolean,
    onSubmit: (fullName: String, category: String, reason: String, link: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var fullName by remember(defaultFullName) { mutableStateOf(defaultFullName) }
    var category by remember { mutableStateOf(VERIFICATION_CATEGORIES.first()) }
    var showCategories by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var showFormAfterReject by remember { mutableStateOf(false) }

    val status = latestRequest?.status
    val showStatusOnly = isAlreadyVerified || status == "pending" || status == "approved" ||
        (status == "rejected" && !showFormAfterReject)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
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
                VerifiedBadge(size = 22.dp)
                Spacer(Modifier.width(8.dp))
                Text("Verify my account", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Close") }
            }

            if (isAlreadyVerified || status == "approved") {
                StatusBanner(
                    title = "Account Verified",
                    body = "Your profile has the blue verified badge shown across LiveConnect.",
                    accent = StatusSuccess
                )
            } else if (showStatusOnly && latestRequest != null) {
                val accent = if (status == "pending") StatusWarning else StatusError
                StatusBanner(
                    title = if (status == "pending") "Verification Pending" else "Request Rejected",
                    body = buildString {
                        append("Category: ${latestRequest.category}\n")
                        append("Submitted: ${latestRequest.createdAt.take(10)}")
                        if (!latestRequest.rejectionReason.isNullOrBlank()) {
                            append("\n\nAdmin note: ${latestRequest.rejectionReason}")
                        }
                    },
                    accent = accent
                )
                if (status == "rejected") {
                    Button(
                        onClick = { showFormAfterReject = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Submit a new request")
                    }
                }
            } else {
                Text(
                    "Send a verification request to receive the blue tick. Only one pending request is allowed at a time. Admin review arrives in Part 7.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(100) },
                    label = { Text("Full name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Column {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { showCategories = true }
                    )
                    DropdownMenu(expanded = showCategories, onDismissRequest = { showCategories = false }) {
                        VERIFICATION_CATEGORIES.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = { category = cat; showCategories = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(520) },
                    label = { Text("Why should this account be verified? (min 10 chars)") },
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("verification_reason_input")
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it.take(500) },
                    label = { Text("Optional supporting link (https://…)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onSubmit(fullName, category, reason, link.ifBlank { null }) },
                    enabled = !isBusy && fullName.trim().length >= 2 && reason.trim().length >= 10,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("submit_verification_button")
                ) {
                    Text(if (isBusy) "Submitting…" else "Request Verification")
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(title: String, body: String, accent: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.1f),
        modifier = Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = accent)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
