package com.example.ui.calls

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallMissed
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.outlined.AddIcCall
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.MUTUAL_FOLLOW_LOCK_MESSAGE
import com.example.data.model.SocialUserCard
import com.example.data.model.formatCallDuration
import com.example.ui.chat.formatConversationTime
import com.example.ui.components.EmptyState
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusError

@Composable
fun CallsTabScreen(
    state: CallsUiState,
    canCall: (SocialUserCard) -> Boolean,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onNewCallClick: () -> Unit,
    onCloseNewCall: () -> Unit,
    onSearchNewCall: (String) -> Unit,
    onStartCall: (userId: String, type: CallType) -> Unit,
    onDeleteCall: (String) -> Unit,
    onClearAll: () -> Unit,
    onSelectDetail: (CallRecord?) -> Unit,
    onReportCall: (CallRecord) -> Unit = {}
) {
    var showClearConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header with title, headline, Refresh & Clear All
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Calls", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("calls_refresh_button")) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh calls")
                    }
                    if (state.history.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirm = true }, modifier = Modifier.testTag("calls_clear_all_button")) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear all calls", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text(
                    text = "Instant crystal-clear HD audio and video calls powered by WebRTC",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search calls...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("calls_search_input")
                )
            }

            when {
                state.isLoadingHistory -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.history.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyState(
                                icon = Icons.Outlined.Call,
                                title = "No calls yet",
                                description = "Start an audio or video call with a mutual follower."
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = onNewCallClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp).testTag("start_a_call_button")
                            ) {
                                Text("Start a Call")
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.history, key = { it.id }) { rec ->
                            val isMissed = rec.isMissed
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDetail(rec) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("call_row_${rec.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(displayName = rec.peerDisplayName, avatarUrl = rec.peerAvatarUrl, size = 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            rec.peerDisplayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isMissed) StatusError else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (rec.peerIsVerified) {
                                            Spacer(Modifier.width(4.dp))
                                            VerifiedBadge(size = 14.dp)
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val dirIcon = when {
                                            isMissed -> Icons.AutoMirrored.Outlined.CallMissed
                                            rec.isOutgoing -> Icons.AutoMirrored.Outlined.CallMade
                                            else -> Icons.AutoMirrored.Outlined.CallReceived
                                        }
                                        Icon(
                                            dirIcon,
                                            contentDescription = null,
                                            tint = if (isMissed) StatusError else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        val dirText = when {
                                            isMissed -> "Missed"
                                            rec.isOutgoing -> "Outgoing"
                                            else -> "Incoming"
                                        }
                                        val durPart = if (rec.durationSec > 0) " · ${formatCallDuration(rec.durationSec)}" else ""
                                        val typePart = if (rec.callType == CallType.VIDEO) "Video" else "Audio"
                                        Text(
                                            "$dirText $typePart · ${formatConversationTime(rec.startedAt)}$durPart",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isMissed) StatusError else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { onStartCall(rec.peerUserId, rec.callType) }) {
                                    Icon(
                                        if (rec.callType == CallType.VIDEO) Icons.Outlined.Videocam else Icons.Outlined.Call,
                                        contentDescription = "Call back",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { onDeleteCall(rec.id) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete call",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(start = 76.dp)
                            )
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewCallClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("new_call_fab")
        ) {
            Icon(Icons.Outlined.AddIcCall, contentDescription = "New Call")
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear All Calls?") },
            text = { Text("This clears your call history from your side only.") },
            confirmButton = {
                Button(
                    onClick = { showClearConfirm = false; onClearAll() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    state.selectedCallDetail?.let { detail ->
        AlertDialog(
            onDismissRequest = { onSelectDetail(null) },
            title = { Text(detail.peerDisplayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${detail.callType.label} · ${detail.status.wire.replaceFirstChar { it.uppercase() }}")
                    Text("Time: ${formatConversationTime(detail.startedAt)}", style = MaterialTheme.typography.bodySmall)
                    if (detail.durationSec > 0) {
                        Text("Duration: ${formatCallDuration(detail.durationSec)}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(
                        onClick = {
                            onSelectDetail(null)
                            onReportCall(detail)
                        },
                        modifier = Modifier.height(48.dp).testTag("call_detail_report_button")
                    ) {
                        Icon(Icons.Outlined.Flag, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Report User", color = StatusError)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSelectDetail(null); onStartCall(detail.peerUserId, detail.callType) },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Call Back")
                }
            },
            dismissButton = {
                TextButton(onClick = { onSelectDetail(null) }, modifier = Modifier.height(48.dp)) { Text("Close") }
            }
        )
    }

    if (state.showNewCallModal) {
        NewCallPickerModal(
            candidates = state.newCallCandidates,
            isLoading = state.isSearchingCandidates,
            canCall = canCall,
            onSearch = onSearchNewCall,
            onStartCall = onStartCall,
            onDismiss = onCloseNewCall
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewCallPickerModal(
    candidates: List<SocialUserCard>,
    isLoading: Boolean,
    canCall: (SocialUserCard) -> Boolean,
    onSearch: (String) -> Unit,
    onStartCall: (String, CallType) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("New Call", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; onSearch(it) },
                placeholder = { Text("Search mutual followers") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(candidates, key = { it.id }) { u ->
                        val unlocked = canCall(u)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(displayName = u.displayName, avatarUrl = u.avatarUrl, isOnline = u.isOnline, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(u.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (unlocked) "@${u.username}" else MUTUAL_FOLLOW_LOCK_MESSAGE,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (unlocked) {
                                IconButton(onClick = { onStartCall(u.id, CallType.AUDIO) }) {
                                    Icon(Icons.Outlined.Call, contentDescription = "Audio call", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onStartCall(u.id, CallType.VIDEO) }) {
                                    Icon(Icons.Outlined.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                Icon(Icons.Outlined.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
